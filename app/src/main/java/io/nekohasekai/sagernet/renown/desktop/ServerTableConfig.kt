package io.nekohasekai.sagernet.renown.desktop

import io.nekohasekai.sagernet.database.DataStore
import java.util.Locale

/**
 * Throne Desktop server table column model, filter parser, and multi-column sorting engine.
 *
 * Mirrors `ProfilesTableModel` (Type, Address, Port, Name, Latency, Exit IP/Country, Speed, Traffic, Status)
 * and `ProfilesFilterProxyModel` (`port=443`, `port=80:443`, `!IR`, country/protocol/name matching).
 */
object ServerTableConfig {

    const val KEY_TABLE_COLUMNS = "renown_desktop_table_columns"
    const val KEY_PANEL_VISIBLE = "renown_desktop_panel_visible"
    const val KEY_PANEL_TAB = "renown_desktop_panel_tab"
    const val KEY_PANEL_HEIGHT_RATIO = "renown_desktop_panel_ratio"

    const val COL_TYPE = 1 shl 0
    const val COL_ADDRESS = 1 shl 1
    const val COL_PORT = 1 shl 2
    const val COL_NAME = 1 shl 3
    const val COL_LATENCY = 1 shl 4
    const val COL_EXIT = 1 shl 5
    const val COL_SPEED = 1 shl 6
    const val COL_TRAFFIC = 1 shl 7
    const val COL_STATUS = 1 shl 8

    /** Portrait default: Status, Type, Name, Latency, Traffic (fits cleanly without horizontal crush). */
    const val DEFAULT_PORTRAIT_MASK = COL_STATUS or COL_TYPE or COL_NAME or COL_LATENCY or COL_TRAFFIC

    /** Landscape / Tablet default: adds Address, Port, Exit IP, Speed (full Throne Desktop table). */
    const val DEFAULT_WIDE_MASK =
        COL_STATUS or COL_TYPE or COL_NAME or COL_ADDRESS or COL_PORT or COL_LATENCY or COL_EXIT or COL_SPEED or COL_TRAFFIC

    enum class SortColumn {
        ORDER,
        TYPE,
        NAME,
        ADDRESS,
        PORT,
        LATENCY,
        DL_SPEED,
        UL_SPEED,
        TRAFFIC,
        COUNTRY,
        STATUS,
    }

    /** Lightweight row snapshot for pure JVM sorting and filtering tests. */
    data class RowSnapshot(
        val id: Long,
        val name: String,
        val type: String,
        val address: String,
        val port: Int,
        val latencyMs: Int,
        val dlSpeedBps: Long,
        val ulSpeedBps: Long,
        val trafficBytes: Long,
        val country: String,
        val isActive: Boolean,
        val isPinned: Boolean,
        val originalOrder: Long,
    )

    fun getColumnMask(isWideScreen: Boolean): Int {
        val defaultMask = if (isWideScreen) DEFAULT_WIDE_MASK else DEFAULT_PORTRAIT_MASK
        val saved = DataStore.configurationStore.getInt(KEY_TABLE_COLUMNS, -1)
        return if (saved <= 0) defaultMask else (saved or COL_NAME)
    }

    fun setColumnMask(mask: Int) {
        DataStore.configurationStore.putInt(KEY_TABLE_COLUMNS, mask or COL_NAME)
    }

    fun resetColumnMask() {
        DataStore.configurationStore.putInt(KEY_TABLE_COLUMNS, -1)
    }

    /**
     * Throne Desktop filter engine (`ProfilesFilterProxyModel.cpp`):
     * - Multiple space-separated tokens are AND-ed together.
     * - `port=443` matches exact port; `port=80:443` matches inclusive port range.
     * - `!token` negates a match (e.g. `!IR` excludes Iran exit country or name containing IR).
     * - Plain tokens match case-insensitively across name, type, address, port, and country.
     */
    fun matchesFilter(row: RowSnapshot, rawQuery: String): Boolean {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return true
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (rawToken in tokens) {
            val negated = rawToken.startsWith("!") && rawToken.length > 1
            val token = if (negated) rawToken.substring(1) else rawToken
            val matched = matchesSingleToken(row, token)
            if (negated && matched) return false
            if (!negated && !matched) return false
        }
        return true
    }

    private fun matchesSingleToken(row: RowSnapshot, token: String): Boolean {
        val lower = token.lowercase(Locale.US)
        if (lower.startsWith("port=")) {
            val expr = lower.removePrefix("port=").trim()
            val colon = expr.indexOf(':')
            return if (colon > 0) {
                val minP = expr.substring(0, colon).toIntOrNull() ?: return false
                val maxP = expr.substring(colon + 1).toIntOrNull() ?: return false
                row.port in minP..maxP
            } else {
                val exact = expr.toIntOrNull() ?: return false
                row.port == exact
            }
        }
        if (lower.startsWith("type=")) {
            val expected = lower.removePrefix("type=").trim()
            return row.type.lowercase(Locale.US).contains(expected)
        }
        return row.name.lowercase(Locale.US).contains(lower) ||
            row.type.lowercase(Locale.US).contains(lower) ||
            row.address.lowercase(Locale.US).contains(lower) ||
            row.country.lowercase(Locale.US).contains(lower) ||
            (row.port > 0 && row.port.toString() == lower)
    }

    /**
     * Sorts [rows] while keeping pinned rows grouped at the top (matching Throne Desktop's
     * `ProfilesTableModel` pinned block semantics).
     */
    fun sortRows(
        rows: List<RowSnapshot>,
        column: SortColumn,
        descending: Boolean = false,
    ): List<RowSnapshot> {
        val dir = if (descending) -1 else 1
        return rows.sortedWith { a, b ->
            // Pinned profiles always stay above unpinned profiles.
            if (a.isPinned != b.isPinned) return@sortedWith if (a.isPinned) -1 else 1
            val cmp = when (column) {
                SortColumn.ORDER -> a.originalOrder.compareTo(b.originalOrder)
                SortColumn.TYPE -> a.type.compareTo(b.type, ignoreCase = true)
                SortColumn.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                SortColumn.ADDRESS -> a.address.compareTo(b.address, ignoreCase = true)
                SortColumn.PORT -> a.port.compareTo(b.port)
                SortColumn.LATENCY -> compareLatency(a.latencyMs, b.latencyMs)
                SortColumn.DL_SPEED -> a.dlSpeedBps.compareTo(b.dlSpeedBps)
                SortColumn.UL_SPEED -> a.ulSpeedBps.compareTo(b.ulSpeedBps)
                SortColumn.TRAFFIC -> a.trafficBytes.compareTo(b.trafficBytes)
                SortColumn.COUNTRY -> a.country.compareTo(b.country, ignoreCase = true)
                SortColumn.STATUS -> (if (a.isActive) 1 else 0).compareTo(if (b.isActive) 1 else 0)
            }
            if (cmp != 0) cmp * dir else a.originalOrder.compareTo(b.originalOrder)
        }
    }

    /** Positive latencies sort ascending first; untested (0) and unavailable (<0) sink to bottom. */
    private fun compareLatency(a: Int, b: Int): Int {
        val ka = when {
            a > 0 -> a
            a == 0 -> Int.MAX_VALUE - 1
            else -> Int.MAX_VALUE
        }
        val kb = when {
            b > 0 -> b
            b == 0 -> Int.MAX_VALUE - 1
            else -> Int.MAX_VALUE
        }
        return ka.compareTo(kb)
    }

    /** Parse rate strings like "34.13Mbps" or "850Kbps" into bits per second for accurate speed sorting. */
    fun parseSpeedToBps(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val match = Regex("""(\d+(?:\.\d+)?)\s*([KMG]?)bps""", RegexOption.IGNORE_CASE).find(text.trim())
            ?: return 0L
        val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
        val mult = when (match.groupValues[2].uppercase(Locale.US)) {
            "G" -> 1_000_000_000.0
            "M" -> 1_000_000.0
            "K" -> 1_000.0
            else -> 1.0
        }
        return (value * mult).toLong()
    }
}
