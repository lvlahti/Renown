package io.nekohasekai.sagernet.renown.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelHealthBackoffTest {

    @Test
    fun requiresConsecutiveFailuresBeforeRecovery() {
        val policy = TunnelHealthMonitor.BackoffPolicy(
            baseIntervalMs = 60_000L,
            maxIntervalMs = 600_000L,
            failureThreshold = 2,
        )

        val (recover1, delay1) = policy.onProbeFailure()
        assertFalse(recover1)
        assertEquals(TunnelHealthMonitor.CONFIRM_RETRY_MS, delay1)

        val (recover2, delay2) = policy.onProbeFailure()
        assertTrue(recover2)
        assertEquals(60_000L, delay2)

        // Success resets recovery count and returns to base cadence
        assertEquals(60_000L, policy.onProbeSuccess())
        assertEquals(0, policy.consecutiveFailures)
        assertEquals(0, policy.recoveryCount)
    }

    @Test
    fun exponentialBackoffIsCappedAtMaxInterval() {
        val policy = TunnelHealthMonitor.BackoffPolicy(
            baseIntervalMs = 60_000L,
            maxIntervalMs = 300_000L,
            failureThreshold = 1,
        )

        val delays = (1..5).map { policy.onProbeFailure().second }
        assertEquals(listOf(60_000L, 120_000L, 240_000L, 300_000L, 300_000L), delays)
    }

    @Test
    fun screenOffUsesRelaxedBackgroundIntervalInsteadOfSkipping() {
        val policy = TunnelHealthMonitor.BackoffPolicy(baseIntervalMs = 60_000L)
        assertEquals(60_000L, policy.healthyIntervalMs(screenInteractive = true))
        val bgInterval = policy.healthyIntervalMs(screenInteractive = false)
        assertTrue(bgInterval in TunnelHealthMonitor.MIN_BACKGROUND_INTERVAL_MS..TunnelHealthMonitor.MAX_BACKGROUND_INTERVAL_MS)
        assertEquals(180_000L, bgInterval)
    }

    @Test
    fun reconnectBudgetSurvivesMonitorRecreationAndExpires() {
        val budget = TunnelHealthMonitor.ReconnectBudget()
        fun policy() = TunnelHealthMonitor.BackoffPolicy(
            failureThreshold = 1,
            maxFullReconnectsPerWindow = 2,
            circuitWindowMs = 900_000L,
            reconnectBudget = budget,
        )
        fun attempt(time: Long): TunnelHealthMonitor.RecoveryAction {
            val p = policy()
            assertEquals(TunnelHealthMonitor.RecoveryAction.RESET_NETWORK, p.onProbeFailureDecision(time).action)
            return p.onProbeFailureDecision(time + 1).action
        }
        assertEquals(TunnelHealthMonitor.RecoveryAction.FULL_RECONNECT, attempt(1000))
        assertEquals(TunnelHealthMonitor.RecoveryAction.FULL_RECONNECT, attempt(2000))
        assertEquals(TunnelHealthMonitor.RecoveryAction.RESET_NETWORK, attempt(3000))
        assertEquals(TunnelHealthMonitor.RecoveryAction.FULL_RECONNECT, attempt(902000))
    }

    @Test
    fun escalatesFromResetNetworkToFullReconnectWithCircuitBreaker() {
        val policy = TunnelHealthMonitor.BackoffPolicy(
            baseIntervalMs = 60_000L,
            maxIntervalMs = 900_000L,
            failureThreshold = 1,
            maxFullReconnectsPerWindow = 2,
            circuitWindowMs = 900_000L,
        )
        var t = 1_000_000L

        // 1st failure -> soft resetNetwork
        assertEquals(
            TunnelHealthMonitor.RecoveryAction.RESET_NETWORK,
            policy.onProbeFailureDecision(t).action,
        )
        t += 60_000L

        // 2nd failure (soft reset didn't fix it) -> escalates to FULL_RECONNECT (#1)
        assertEquals(
            TunnelHealthMonitor.RecoveryAction.FULL_RECONNECT,
            policy.onProbeFailureDecision(t).action,
        )
        t += 60_000L

        // 3rd failure -> soft reset
        assertEquals(
            TunnelHealthMonitor.RecoveryAction.RESET_NETWORK,
            policy.onProbeFailureDecision(t).action,
        )
        t += 60_000L

        // 4th failure -> escalates to FULL_RECONNECT (#2, reaches window cap)
        assertEquals(
            TunnelHealthMonitor.RecoveryAction.FULL_RECONNECT,
            policy.onProbeFailureDecision(t).action,
        )
        t += 60_000L

        // 5th failure -> soft reset
        assertEquals(
            TunnelHealthMonitor.RecoveryAction.RESET_NETWORK,
            policy.onProbeFailureDecision(t).action,
        )
        t += 60_000L

        // 6th failure inside same window -> circuit breaker blocks unbounded FULL_RECONNECT loop
        assertEquals(
            TunnelHealthMonitor.RecoveryAction.RESET_NETWORK,
            policy.onProbeFailureDecision(t).action,
        )
    }
}
