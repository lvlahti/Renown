package io.nekohasekai.sagernet.renown.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for TunnelHealthMonitor bounded exponential backoff (upstream Android issue #184). */
class TunnelHealthBackoffTest {

    @Test
    fun requiresConsecutiveFailuresBeforeRecoveryAndBacksOff() {
        val policy = TunnelHealthMonitor.BackoffPolicy(
            baseIntervalMs = 60_000L,
            maxIntervalMs = 600_000L,
            failureThreshold = 2,
        )

        // First failure: confirm after 10s, do not recover yet
        val (recover1, delay1) = policy.onProbeFailure()
        assertFalse(recover1)
        assertEquals(TunnelHealthMonitor.CONFIRM_RETRY_MS, delay1)

        // Second consecutive failure: trigger recovery, wait baseInterval (60s)
        val (recover2, delay2) = policy.onProbeFailure()
        assertTrue(recover2)
        assertEquals(60_000L, delay2)
        assertEquals(1, policy.recoveryCount)

        // Next consecutive failures back off to 120s
        assertFalse(policy.onProbeFailure().first)
        val (recover3, delay3) = policy.onProbeFailure()
        assertTrue(recover3)
        assertEquals(120_000L, delay3)
        assertEquals(2, policy.recoveryCount)

        // Healthy probe resets counters cleanly
        assertEquals(60_000L, policy.onProbeSuccess())
        assertEquals(0, policy.consecutiveFailures)
        assertEquals(0, policy.recoveryCount)
    }

    @Test
    fun backoffCapsAtMaxInterval() {
        val policy = TunnelHealthMonitor.BackoffPolicy(
            baseIntervalMs = 60_000L,
            maxIntervalMs = 180_000L,
            failureThreshold = 1,
        )
        assertEquals(60_000L, policy.onProbeFailure().second)
        assertEquals(120_000L, policy.onProbeFailure().second)
        assertEquals(180_000L, policy.onProbeFailure().second)
        assertEquals(180_000L, policy.onProbeFailure().second)
    }
}
