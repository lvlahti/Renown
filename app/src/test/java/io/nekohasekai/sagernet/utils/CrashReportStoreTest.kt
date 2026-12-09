package io.nekohasekai.sagernet.utils

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashReportStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun processReportsRemainSeparateAndLatestReplacesOld() {
        CrashReportStore.write(temp.root, "main", "old")
        CrashReportStore.write(temp.root, "bg", "service failure")
        CrashReportStore.write(temp.root, "main", "new")
        val reports = CrashReportStore.reports(temp.root).associate { it.name to it.readText() }
        assertEquals(mapOf("main.txt" to "new", "bg.txt" to "service failure"), reports)
    }

    @Test fun reportIsBounded() {
        CrashReportStore.write(temp.root, "main", "x".repeat(200_000))
        val report = CrashReportStore.reports(temp.root).single()
        assertTrue(report.length() < 66_000)
        assertTrue(report.readText().endsWith("[report truncated]\n"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun arbitraryPathIsRejected() {
        CrashReportStore.write(temp.root, "../outside", "invalid")
    }
}
