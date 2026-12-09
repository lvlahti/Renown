package io.nekohasekai.sagernet.renown.health

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.proto.exitsThroughVpn
import io.nekohasekai.sagernet.bg.proto.urlTestCurrent
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Automatic VPN Tunnel Health Monitoring and Recovery (upstream ThroneForAndroid issue #184).
 *
 * Periodically verifies active tunnel reachability while the screen is on and resets stale upstream
 * connections on consecutive failures with bounded exponential backoff so it never enters an
 * uncontrolled reconnection loop or drains battery during Doze.
 */
class TunnelHealthMonitor(
    private val data: BaseService.Data,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
) {

    /** Pure state machine for consecutive failure tracking and exponential recovery cooldowns. */
    class BackoffPolicy(
        private val baseIntervalMs: Long = DEFAULT_INTERVAL_MS,
        private val maxIntervalMs: Long = MAX_INTERVAL_MS,
        private val failureThreshold: Int = FAILURE_THRESHOLD,
    ) {
        var consecutiveFailures: Int = 0
            private set
        var recoveryCount: Int = 0
            private set

        fun onProbeSuccess(): Long {
            consecutiveFailures = 0
            recoveryCount = 0
            return baseIntervalMs
        }

        /** Returns Pair(shouldRecoverNow, nextDelayMs). */
        fun onProbeFailure(): Pair<Boolean, Long> {
            consecutiveFailures++
            return if (consecutiveFailures >= failureThreshold) {
                consecutiveFailures = 0
                recoveryCount++
                val shift = (recoveryCount - 1).coerceAtMost(4)
                val nextDelay = (baseIntervalMs shl shift).coerceAtMost(maxIntervalMs)
                true to nextDelay
            } else {
                // Quick confirmation probe after 10 seconds before triggering recovery.
                false to CONFIRM_RETRY_MS
            }
        }
    }

    companion object {
        const val KEY_ENABLED = "renown_tunnel_health_monitor"
        const val KEY_INTERVAL_SEC = "renown_tunnel_health_interval"
        const val DEFAULT_INTERVAL_SEC = 60
        const val MIN_INTERVAL_SEC = 30
        const val DEFAULT_INTERVAL_MS = DEFAULT_INTERVAL_SEC * 1000L
        const val MAX_INTERVAL_MS = 10 * 60 * 1000L
        const val CONFIRM_RETRY_MS = 10_000L
        const val FAILURE_THRESHOLD = 2

        fun isEnabled(): Boolean = DataStore.configurationStore.getBoolean(KEY_ENABLED, false)

        fun intervalSeconds(): Int =
            DataStore.configurationStore.getInt(KEY_INTERVAL_SEC, DEFAULT_INTERVAL_SEC)
                .coerceIn(MIN_INTERVAL_SEC, 600)
    }

    private var job: Job? = null

    fun start() {
        stop()
        if (!isEnabled()) return
        val baseMs = intervalSeconds() * 1000L
        val policy = BackoffPolicy(baseIntervalMs = baseMs)
        job = scope.launch {
            var nextDelay = baseMs
            while (isActive) {
                delay(nextDelay)
                if (!isEnabled()) break
                if (data.state != BaseService.State.Connected) continue
                // Never waste battery or trigger false positives while screen is off / Doze.
                if (!SagerNet.power.isInteractive) {
                    nextDelay = baseMs
                    continue
                }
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

                if (ok) {
                    nextDelay = policy.onProbeSuccess()
                } else {
                    val (recover, delayMs) = policy.onProbeFailure()
                    nextDelay = delayMs
                    if (recover) {
                        Logs.w("TunnelHealthMonitor: consecutive probes failed; resetting upstream connections")
                        runCatching { proxy.boxOrNull?.resetNetwork() }
                            .onFailure { Logs.w("TunnelHealthMonitor resetNetwork failed", it) }
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
