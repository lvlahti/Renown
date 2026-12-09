package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreServiceBindPolicyTest {

    @Test
    fun succeedsImmediatelyWithAppImportantStrategy() = runBlocking {
        val calls = mutableListOf<String>()
        val outcome = CoreServiceBindPolicy.acquireBinding(
            appContext = "APP",
            foregroundActivity = { "ACTIVITY" },
            tryBind = { ctx, important ->
                calls.add("$ctx:$important")
                ctx == "APP" && important
            },
            tryWake = {
                calls.add("WAKE:$it")
                true
            },
            sleepMs = { },
        )

        assertEquals("APP", outcome.boundContext)
        assertEquals(CoreServiceBindPolicy.Strategy.APP_IMPORTANT, outcome.strategy)
        assertEquals(listOf("APP:true"), calls)
    }

    @Test
    fun fallsBackToForegroundActivityWhenOemBlocksAppContextBind() = runBlocking {
        val calls = mutableListOf<String>()
        val outcome = CoreServiceBindPolicy.acquireBinding(
            appContext = "APP",
            foregroundActivity = { "MAIN_ACTIVITY" },
            tryBind = { ctx, important ->
                calls.add("$ctx:$important")
                ctx == "MAIN_ACTIVITY" && important
            },
            tryWake = {
                calls.add("WAKE:$it")
                true
            },
            sleepMs = { },
        )

        assertEquals("MAIN_ACTIVITY", outcome.boundContext)
        assertEquals(CoreServiceBindPolicy.Strategy.ACTIVITY_IMPORTANT, outcome.strategy)
        assertEquals(listOf("APP:true", "MAIN_ACTIVITY:true"), calls)
    }

    @Test
    fun fallsBackToPlainAutoCreateWhenImportantFlagRejected() = runBlocking {
        val outcome = CoreServiceBindPolicy.acquireBinding(
            appContext = "APP",
            foregroundActivity = { null },
            tryBind = { ctx, important -> ctx == "APP" && !important },
            tryWake = { false },
            sleepMs = { },
        )

        assertEquals("APP", outcome.boundContext)
        assertEquals(CoreServiceBindPolicy.Strategy.APP_AUTO_CREATE, outcome.strategy)
    }

    @Test
    fun wakesBgServiceAndRetriesWhenColdStartInitiallyRefused() = runBlocking {
        var woke = false
        val delays = mutableListOf<Long>()
        val outcome = CoreServiceBindPolicy.acquireBinding(
            appContext = "APP",
            foregroundActivity = { "MAIN_ACTIVITY" },
            tryBind = { ctx, important -> woke && ctx == "APP" && important },
            tryWake = { ctx ->
                assertEquals("MAIN_ACTIVITY", ctx)
                woke = true
                true
            },
            sleepMs = { delays.add(it) },
        )

        assertEquals("APP", outcome.boundContext)
        assertEquals(CoreServiceBindPolicy.Strategy.WAKE_AND_RETRY, outcome.strategy)
        assertEquals(listOf(CoreServiceBindPolicy.RETRY_DELAYS_MS[0]), delays)
        assertTrue(outcome.attempts.any { it == "wake1=true" })
    }

    @Test
    fun returnsNullWithFullDiagnosticsWhenEveryStrategyFails() = runBlocking {
        val delays = mutableListOf<Long>()
        val outcome = CoreServiceBindPolicy.acquireBinding(
            appContext = "APP",
            foregroundActivity = { "MAIN_ACTIVITY" },
            tryBind = { _, _ -> false },
            tryWake = { false },
            sleepMs = { delays.add(it) },
        )

        assertNull(outcome.boundContext)
        assertNull(outcome.strategy)
        assertEquals(CoreServiceBindPolicy.RETRY_DELAYS_MS.toList(), delays)
        assertTrue(outcome.attempts.size >= 8)
    }
}
