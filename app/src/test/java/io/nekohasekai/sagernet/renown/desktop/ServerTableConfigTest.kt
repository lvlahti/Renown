package io.nekohasekai.sagernet.renown.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerTableConfigTest {

    private val sampleRows = listOf(
        ServerTableConfig.RowSnapshot(1, "Germany FRA-1", "vless", "de1.example.com", 443, 85, 85_000_000, 30_000_000, 120_000, "DE", isActive = false, isPinned = false, originalOrder = 1),
        ServerTableConfig.RowSnapshot(2, "Iran Direct", "direct", "ir.example.ir", 80, 15, 10_000_000, 10_000_000, 50_000, "IR", isActive = false, isPinned = true, originalOrder = 2),
        ServerTableConfig.RowSnapshot(3, "Finland HEL-2", "hysteria2", "fi2.example.net", 8443, 140, 120_000_000, 55_000_000, 900_000, "FI", isActive = true, isPinned = false, originalOrder = 3),
        ServerTableConfig.RowSnapshot(4, "Offline Node", "trojan", "dead.example.org", 443, -1, 0, 0, 0, "US", isActive = false, isPinned = false, originalOrder = 4),
    )

    @Test
    fun desktopFilterSupportsPortRangeTypeAndNegation() {
        val port443 = sampleRows.filter { ServerTableConfig.matchesFilter(it, "port=443") }
        assertEquals(listOf(1L, 4L), port443.map { it.id })

        val portRange = sampleRows.filter { ServerTableConfig.matchesFilter(it, "port=80:500") }
        assertEquals(listOf(1L, 2L, 4L), portRange.map { it.id })

        val notIranAndVless = sampleRows.filter { ServerTableConfig.matchesFilter(it, "!IR type=vless") }
        assertEquals(listOf(1L), notIranAndVless.map { it.id })

        assertTrue(ServerTableConfig.matchesFilter(sampleRows[2], "hysteria2 fi"))
        assertFalse(ServerTableConfig.matchesFilter(sampleRows[1], "!IR"))
    }

    @Test
    fun sortingKeepsPinnedRowsFirstAndSinksUnavailableLatency() {
        val byLatency = ServerTableConfig.sortRows(sampleRows, ServerTableConfig.SortColumn.LATENCY, descending = false)
        // Pinned row (id=2) stays first; among unpinned, 85ms < 140ms < -1 (unavailable)
        assertEquals(listOf(2L, 1L, 3L, 4L), byLatency.map { it.id })

        val byTrafficDesc = ServerTableConfig.sortRows(sampleRows, ServerTableConfig.SortColumn.TRAFFIC, descending = true)
        assertEquals(listOf(2L, 3L, 1L, 4L), byTrafficDesc.map { it.id })

        val byDlSpeedDesc = ServerTableConfig.sortRows(sampleRows, ServerTableConfig.SortColumn.DL_SPEED, descending = true)
        assertEquals(listOf(2L, 3L, 1L, 4L), byDlSpeedDesc.map { it.id })
    }

    @Test
    fun parseSpeedToBpsHandlesKbpsMbpsGbps() {
        assertEquals(34_130_000L, ServerTableConfig.parseSpeedToBps("34.13Mbps"))
        assertEquals(850_000L, ServerTableConfig.parseSpeedToBps("850 Kbps"))
        assertEquals(1_500_000_000L, ServerTableConfig.parseSpeedToBps("1.5Gbps"))
        assertEquals(0L, ServerTableConfig.parseSpeedToBps("N/A"))
    }
}
