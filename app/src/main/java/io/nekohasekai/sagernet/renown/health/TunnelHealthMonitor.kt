package io.nekohasekai.sagernet.renown.health

import android.os.SystemClock
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.proto.exitsThroughVpn
import io.nekohasekai.sagernet.bg.proto.urlTestCurrent
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Automatic VPN Tunnel Health Monitoring and Recovery (upstream ThroneForAndroid #184).
 *
 * v1.1 improvements:
 * - Continues monitoring when the display is off using a power-aware relaxed background cadence
 *   (3x base interval, clamped 180s–300s) instead of blindly skipping all screen-off checks.
 * - Escalating recovery: soft `resetNetwork()` first; if soft reset fails to restore connectivity,
 *   escalates to a full tunnel reconnect protected by a sliding-window circuit breaker so offline
 *   networks never trigger uncontrolled reconnection loops or drain battery.
 * - Owns and cleanly cancels its CoroutineScope on `stop()`.
 */
class TunnelHealthMonitor(
    private val data: BaseService.Data,
    private val onFullReconnect: () -> Unit = { SagerNet.reloadService() },
    externalScope: CoroutineScope? = null,
) {

    enum class RecoveryAction {
        NONE,
        RESET_NETWORK,
        FULL_RECONNECT,
    }

    data class RecoveryDecision(
        val action: RecoveryAction,
        val nextDelayMs: Long,
    )

    /**
     * Pure deterministic state machine for adaptive cadence, escalating recovery,
     * and circuit-breaker backoff. Fully testable on JVM without Android framework mocks.
     */
    class ReconnectBudget {
        private val timestamps = ArrayDeque<Long>()

        @Synchronized
        fun tryAcquire(nowMs: Long, limit: Int, windowMs: Long): Boolean {
            while (timestamps.isNotEmpty() && nowMs - timestamps.first() >= windowMs) {
                timestamps.removeFirst()
            }
            if (timestamps.size >= limit) return false
            timestamps.addLast(nowMs)
            return true
        }
    }

    class BackoffPolicy(
        private val baseIntervalMs: Long = DEFAULT_INTERVAL_MS,
        private val maxIntervalMs: Long = MAX_INTERVAL_MS,
        private val failureThreshold: Int = FAILURE_THRESHOLD,
        private val maxFullReconnectsPerWindow: Int = MAX_FULL_RECONNECTS_PER_WINDOW,
        private val circuitWindowMs: Long = CIRCUIT_WINDOW_MS,
        private val reconnectBudget: ReconnectBudget = ReconnectBudget(),
    ) {
        var consecutiveFailures: Int = 0
            private set
        var recoveryCount: Int = 0
            private set
        private var softResetAttemptedSinceLastSuccess: Boolean = false

        /** Interval to wait before the next healthy probe, adapting to screen interactive state. */
        fun healthyIntervalMs(screenInteractive: Boolean): Long {
            if (screenInteractive) return baseIntervalMs
            return (baseIntervalMs * BACKGROUND_INTERVAL_MULTIPLIER)
                .coerceIn(MIN_BACKGROUND_INTERVAL_MS, MAX_BACKGROUND_INTERVAL_MS)
        }

        fun onProbeSuccess(screenInteractive: Boolean = true): Long {
            consecutiveFailures = 0
            recoveryCount = 0
            softResetAttemptedSinceLastSuccess = false
            return healthyIntervalMs(screenInteractive)
        }

        /** Backwards-compatible helper preserved for existing tests. */
        fun onProbeFailure(): Pair<Boolean, Long> {
            val d = onProbeFailureDecision(nowMs = System.currentTimeMillis(), screenInteractive = true)
            return (d.action != RecoveryAction.NONE) to d.nextDelayMs
        }

        fun onProbeFailureDecision(
            nowMs: Long,
            screenInteractive: Boolean = true,
        ): RecoveryDecision {
            consecutiveFailures++
            if (consecutiveFailures < failureThreshold) {
                return RecoveryDecision(RecoveryAction.NONE, CONFIRM_RETRY_MS)
            }

            consecutiveFailures = 0
            recoveryCount++
            val shift = (recoveryCount - 1).coerceAtMost(4)
            val baseForMode = healthyIntervalMs(screenInteractive)
            val nextDelay = (baseForMode shl shift).coerceAtMost(maxIntervalMs)

            val action = if (!softResetAttemptedSinceLastSuccess) {
                softResetAttemptedSinceLastSuccess = true
                RecoveryAction.RESET_NETWORK
            } else if (reconnectBudget.tryAcquire(nowMs, maxFullReconnectsPerWindow, circuitWindowMs)) {
                // Reset soft-reset flag so next cycle tries soft reset again before another full reconnect.
                softResetAttemptedSinceLastSuccess = false
                RecoveryAction.FULL_RECONNECT
            } else {
                // Circuit breaker tripped: fall back to low-cost resetNetwork with capped backoff.
                RecoveryAction.RESET_NETWORK
            }

            return RecoveryDecision(action, nextDelay)
        }
    }

    companion object {
        const val KEY_ENABLED = "renown_tunnel_health_monitor"
        const val KEY_INTERVAL_SEC = "renown_tunnel_health_interval"
        const val DEFAULT_INTERVAL_SEC = 60
        const val MIN_INTERVAL_SEC = 30
        const val DEFAULT_INTERVAL_MS = DEFAULT_INTERVAL_SEC * 1000L
        const val BACKGROUND_INTERVAL_MULTIPLIER = 3L
        const val MIN_BACKGROUND_INTERVAL_MS = 180_000L
        const val MAX_BACKGROUND_INTERVAL_MS = 300_000L
        const val MAX_INTERVAL_MS = 15 * 60 * 1000L
        const val CONFIRM_RETRY_MS = 10_000L
        const val FAILURE_THRESHOLD = 2
        const val MAX_FULL_RECONNECTS_PER_WINDOW = 3
        const val CIRCUIT_WINDOW_MS = 15 * 60 * 1000L

        // ProxyInstance is recreated by each reconnect, but this budget survives in the service process.
        private val processReconnectBudget = ReconnectBudget()

        fun isEnabled(): Boolean = DataStore.configurationStore.getBoolean(KEY_ENABLED, false)

        fun intervalSeconds(): Int {
            val raw = DataStore.configurationStore.getString(KEY_INTERVAL_SEC, null)?.trim()?.toIntOrNull()
                ?: DataStore.configurationStore.getInt(KEY_INTERVAL_SEC, DEFAULT_INTERVAL_SEC)
            return raw.coerceIn(MIN_INTERVAL_SEC, 600)
        }
    }

    private val ownsScope = externalScope == null
    private val scope: CoroutineScope = externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    /** Request an immediate probe (e.g. after Doze exit or Wi-Fi <-> Mobile transition). */
    fun triggerImmediateCheck() {
        wakeSignal.trySend(Unit)
    }

    fun start() {
        job?.cancel()
        if (!isEnabled()) return
        val baseMs = intervalSeconds() * 1000L
        val policy = BackoffPolicy(baseIntervalMs = baseMs, reconnectBudget = processReconnectBudget)
        job = scope.launch {
            var nextDelay = baseMs
            while (isActive) {
                withTimeoutOrNull(nextDelay) {
                    wakeSignal.receive()
                }
                if (!isActive || !isEnabled()) break
                if (data.state != BaseService.State.Connected) {
                    nextDelay = baseMs
                    continue
                }
                val interactive = runCatching { SagerNet.power.isInteractive }.getOrDefault(true)
                val proxy = data.proxy ?: continue
                if (!proxy.isInitialized()) continue

                val ok = runCatching {
                    val latency = urlTestCurrent(
                        proxy.box,
                        proxy.core,
                        DataStore.testUrl,
                        DataStore.urlTestTimeoutMs.coerceAtMost(8_000),
                        exitsThroughVpn(proxy.profile),
                    )
                    latency > 0
                }.getOrDefault(false)

                // A stopped or replaced instance must never request recovery for its successor.
                if (!isActive || data.proxy !== proxy || data.state != BaseService.State.Connected) break
                if (ok) {
                    nextDelay = policy.onProbeSuccess(screenInteractive = interactive)
                } else {
                    val decision = policy.onProbeFailureDecision(
                        nowMs = SystemClock.elapsedRealtime(),
                        screenInteractive = interactive,
                    )
                    nextDelay = decision.nextDelayMs
                    when (decision.action) {
                        RecoveryAction.NONE -> Unit
                        RecoveryAction.RESET_NETWORK -> {
                            Logs.w("TunnelHealthMonitor: consecutive probes failed (interactive=$interactive); resetting upstream connections")
                            runCatching { proxy.boxOrNull?.resetNetwork() }
                                .onFailure { Logs.w("TunnelHealthMonitor resetNetwork failed", it) }
                        }
                        RecoveryAction.FULL_RECONNECT -> {
                            Logs.w("TunnelHealthMonitor: soft reset did not restore tunnel; requesting bounded full reconnect")
                            runCatching { onFullReconnect() }
                                .onFailure { Logs.w("TunnelHealthMonitor full reconnect failed", it) }
                            break
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        if (ownsScope) {
            scope.cancel()
        }
    }
}
