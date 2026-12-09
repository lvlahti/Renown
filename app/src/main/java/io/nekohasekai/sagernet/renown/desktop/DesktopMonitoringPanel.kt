package io.nekohasekai.sagernet.renown.desktop

import android.annotation.SuppressLint
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.lifecycle.repeatOnLifecycle
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.aidl.LiveStatsBatch
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.renown.connections.CoreApiClient
import io.nekohasekai.sagernet.renown.health.TunnelHealthMonitor
import io.nekohasekai.sagernet.renown.stats.RuntimeStatsFragment
import io.nekohasekai.sagernet.renown.stats.TrafficTimeSeries
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.matsuri.nb4a.utils.CoreLog
import java.io.File
import java.util.Locale

/**
 * Controller for Throne Desktop's integrated lower monitoring panel (`stats_widget` + `QSplitter`).
 *
 * Supports:
 * - Dragging the splitter handle vertically to resize (110dp..420dp), double-tap to reset to 190dp.
 * - Collapsing/expanding while keeping the 5-tab bar accessible in one tap.
 * - Live streaming of Logs, Active Connections, Traffic Graph, Runtime Stats, and real Time-Series Traffic History.
 */
class DesktopMonitoringPanel(
    private val activity: MainActivity,
    private val root: View,
    private val scope: LifecycleCoroutineScope,
) {

    companion object {
        const val TAB_LOGS = 0
        const val TAB_CONNECTIONS = 1
        const val TAB_GRAPH = 2
        const val TAB_RUNTIME = 3
        const val TAB_HISTORY = 4
    }

    private val splitter: View = root.findViewById(R.id.monitor_splitter)
    private val toggleBtn: TextView = root.findViewById(R.id.monitor_toggle_btn)
    private val body: View = root.findViewById(R.id.monitor_content_body)

    private val tabViews: List<TextView> = listOf(
        root.findViewById(R.id.tab_monitor_logs),
        root.findViewById(R.id.tab_monitor_connections),
        root.findViewById(R.id.tab_monitor_graph),
        root.findViewById(R.id.tab_monitor_runtime),
        root.findViewById(R.id.tab_monitor_history),
    )
    private val panels: List<View> = listOf(
        root.findViewById(R.id.panel_logs),
        root.findViewById(R.id.panel_connections),
        root.findViewById(R.id.panel_graph),
        root.findViewById(R.id.panel_runtime),
        root.findViewById(R.id.panel_history),
    )

    // Logs widgets
    private val logFilterEdit: EditText = root.findViewById(R.id.monitor_log_filter)
    private val logErrChip: TextView = root.findViewById(R.id.monitor_log_level_err)
    private val logWarnChip: TextView = root.findViewById(R.id.monitor_log_level_warn)
    private val logClearBtn: TextView = root.findViewById(R.id.monitor_log_clear)
    private val logScroll: ScrollView = root.findViewById(R.id.monitor_log_scroll)
    private val logText: TextView = root.findViewById(R.id.monitor_log_text)

    // Connections widgets
    private val connSummary: TextView = root.findViewById(R.id.monitor_conn_summary)
    private val connOpenFull: TextView = root.findViewById(R.id.monitor_conn_open_full)
    private val connCloseAll: TextView = root.findViewById(R.id.monitor_conn_close_all)
    private val connListText: TextView = root.findViewById(R.id.monitor_conn_list_text)

    // Graph widgets
    private val graphSummary: TextView = root.findViewById(R.id.monitor_graph_summary)
    private val graphWindowBtn: TextView = root.findViewById(R.id.monitor_graph_window)
    private val liveChart: LiveSpeedChartView = root.findViewById(R.id.monitor_live_chart)

    // Runtime stats widgets
    private val runtimePingBtn: TextView = root.findViewById(R.id.monitor_runtime_ping_btn)
    private val runtimeText: TextView = root.findViewById(R.id.monitor_runtime_text)

    // History widgets
    private val historyLabel: TextView = root.findViewById(R.id.monitor_history_label)
    private val historyChart: TimeSeriesChartView = root.findViewById(R.id.monitor_history_chart)
    private val historyCumulative: TextView = root.findViewById(R.id.monitor_history_cumulative)
    private val histRangeButtons: List<Pair<TrafficTimeSeries.Range, TextView>> = listOf(
        TrafficTimeSeries.Range.HOUR_1 to root.findViewById(R.id.btn_hist_1h),
        TrafficTimeSeries.Range.HOURS_24 to root.findViewById(R.id.btn_hist_24h),
        TrafficTimeSeries.Range.DAYS_7 to root.findViewById(R.id.btn_hist_7d),
        TrafficTimeSeries.Range.DAYS_30 to root.findViewById(R.id.btn_hist_30d),
    )

    private var expanded = DataStore.configurationStore.getBoolean(ServerTableConfig.KEY_PANEL_VISIBLE, true)
    private var activeTab = DataStore.configurationStore.getInt(ServerTableConfig.KEY_PANEL_TAB, TAB_LOGS)
        .coerceIn(0, tabViews.lastIndex)
    private var logFilterText = ""
    private var onlyErrors = false
    private var onlyWarnings = false
    private var graphWindowIndex = 0
    private val graphWindows = listOf(60 to "1m", 120 to "2m", 300 to "5m", 600 to "10m")
    private var historyRange = TrafficTimeSeries.Range.HOURS_24
    private var lastPingLabel = "—"
    private val liveSpeedPoints = ArrayDeque<LiveSpeedChartView.Point>()
    private var pollJob: Job? = null
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private var lastSplitterTapMs = 0L

    init {
        setupSplitter()
        setupTabs()
        setupLogControls()
        setupConnectionControls()
        setupGraphControls()
        setupRuntimeControls()
        setupHistoryControls()
        applyExpandedState()
        selectTab(activeTab, persist = false)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSplitter() {
        val density = activity.resources.displayMetrics.density
        // Keep space for the server table even in short landscape and split-screen windows.
        val screenHeightDp = activity.resources.configuration.screenHeightDp
        val maxHeightPx = (minOf(420, screenHeightDp / 3) * density).toInt()
        val defaultHeightDp = if (screenHeightDp < 500) minOf(110, screenHeightDp / 4) else minOf(185, screenHeightDp / 3)
        val defaultHeightPx = minOf((defaultHeightDp * density).toInt(), maxHeightPx)
        val minHeightPx = minOf((84 * density).toInt(), defaultHeightPx)
        body.layoutParams = body.layoutParams.apply { height = defaultHeightPx }

        var startRawY = 0f
        var startHeight = defaultHeightPx
        var dragged = false

        splitter.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawY = event.rawY
                    startHeight = if (expanded) body.height.coerceAtLeast(minHeightPx) else defaultHeightPx
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = (startRawY - event.rawY).toInt()
                    if (kotlin.math.abs(deltaY) > 6 * density) {
                        dragged = true
                        if (!expanded) {
                            expanded = true
                            applyExpandedState()
                        }
                        val nextH = (startHeight + deltaY).coerceIn(minHeightPx, maxHeightPx)
                        body.layoutParams = body.layoutParams.apply { height = nextH }
                        body.requestLayout()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastSplitterTapMs < 320L && expanded) {
                            // Double-tap resets splitter height (matching QSplitter double-click)
                            body.layoutParams = body.layoutParams.apply { height = defaultHeightPx }
                            body.requestLayout()
                        } else {
                            toggleExpanded()
                        }
                        lastSplitterTapMs = now
                    }
                    true
                }
                else -> false
            }
        }
        toggleBtn.setOnClickListener { toggleExpanded() }
    }

    private fun setupTabs() {
        tabViews.forEachIndexed { idx, tv ->
            tv.setOnClickListener {
                if (!expanded) {
                    expanded = true
                    applyExpandedState()
                }
                selectTab(idx, persist = true)
            }
        }
    }

    private fun setupLogControls() {
        logFilterEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                logFilterText = s?.toString().orEmpty()
                refreshNow()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        logErrChip.setOnClickListener {
            onlyErrors = !onlyErrors
            if (onlyErrors) onlyWarnings = false
            updateLogChips()
            refreshNow()
        }
        logWarnChip.setOnClickListener {
            onlyWarnings = !onlyWarnings
            if (onlyWarnings) onlyErrors = false
            updateLogChips()
            refreshNow()
        }
        logClearBtn.setOnClickListener {
            scope.launch(Dispatchers.IO) {
                runCatching { CoreLog.clear() }
                withContext(Dispatchers.Main) { logText.text = "" }
            }
        }
        updateLogChips()
    }

    private fun updateLogChips() {
        logErrChip.setBackgroundResource(if (onlyErrors) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill)
        logWarnChip.setBackgroundResource(if (onlyWarnings) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill)
    }

    private fun setupConnectionControls() {
        connOpenFull.setOnClickListener {
            activity.displayFragmentWithId(R.id.nav_connections)
        }
        connCloseAll.setOnClickListener {
            scope.launch(Dispatchers.IO) {
                CoreApiClient.closeAllConnections()
                withContext(Dispatchers.Main) { refreshNow() }
            }
        }
    }

    private fun setupGraphControls() {
        graphWindowBtn.setOnClickListener {
            graphWindowIndex = (graphWindowIndex + 1) % graphWindows.size
            graphWindowBtn.text = graphWindows[graphWindowIndex].second
            refreshNow()
        }
    }

    private fun setupRuntimeControls() {
        runtimePingBtn.setOnClickListener {
            val service = activity.connection.service
            if (service == null || !DataStore.serviceState.connected) {
                activity.snackbar(R.string.connections_not_running).show()
                return@setOnClickListener
            }
            runtimePingBtn.isEnabled = false
            scope.launch {
                val res = withContext(Dispatchers.IO) { runCatching { service.urlTest() } }
                runtimePingBtn.isEnabled = true
                lastPingLabel = res.fold(
                    onSuccess = { "${it} ms" },
                    onFailure = { "Error" },
                )
                refreshNow()
            }
        }
    }

    private fun setupHistoryControls() {
        for ((range, btn) in histRangeButtons) {
            btn.setOnClickListener {
                historyRange = range
                updateHistoryRangeButtons()
                refreshNow()
            }
        }
        updateHistoryRangeButtons()
    }

    private fun updateHistoryRangeButtons() {
        for ((range, btn) in histRangeButtons) {
            btn.setBackgroundResource(
                if (range == historyRange) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill
            )
        }
    }

    fun toggleExpanded() {
        expanded = !expanded
        DataStore.configurationStore.putBoolean(ServerTableConfig.KEY_PANEL_VISIBLE, expanded)
        applyExpandedState()
    }

    fun setVisible(visible: Boolean) {
        root.isVisible = visible
        if (visible && expanded) startPolling() else stopPolling()
    }

    fun selectTab(index: Int, persist: Boolean = true) {
        activeTab = index.coerceIn(0, tabViews.lastIndex)
        if (persist) DataStore.configurationStore.putInt(ServerTableConfig.KEY_PANEL_TAB, activeTab)
        tabViews.forEachIndexed { idx, tv ->
            tv.setBackgroundResource(if (idx == activeTab) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill)
        }
        panels.forEachIndexed { idx, view ->
            view.isVisible = idx == activeTab
        }
        refreshNow()
    }

    fun pushLiveSpeed(proxyDown: Long, proxyUp: Long, directDown: Long, directUp: Long) {
        val maxPts = graphWindows[graphWindowIndex].first
        liveSpeedPoints.addLast(LiveSpeedChartView.Point(proxyDown + proxyUp, directDown + directUp))
        while (liveSpeedPoints.size > maxPts) liveSpeedPoints.removeFirst()
        if (expanded && activeTab == TAB_GRAPH) {
            liveChart.submit(liveSpeedPoints.toList())
            val pDown = Formatter.formatShortFileSize(activity, proxyDown)
            val pUp = Formatter.formatShortFileSize(activity, proxyUp)
            val dDown = Formatter.formatShortFileSize(activity, directDown)
            graphSummary.text = "Proxy ↓$pDown/s ↑$pUp/s · Direct ↓$dDown/s"
        }
    }

    private fun applyExpandedState() {
        body.isVisible = expanded
        toggleBtn.text = if (expanded) "▼" else "▲"
        if (expanded && root.isVisible) {
            startPolling()
            refreshNow()
        } else {
            stopPolling()
        }
    }

    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    if (root.isVisible && expanded) {
                        try {
                            refreshActiveTab()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // A failed optional monitor must not terminate the VPN UI.
                            Logs.w("Monitoring panel refresh failed", e)
                            when (activeTab) {
                                TAB_CONNECTIONS -> connSummary.text = "Connections unavailable"
                                TAB_RUNTIME -> runtimeText.text = "Runtime statistics unavailable"
                                TAB_HISTORY -> historyLabel.text = "Traffic history unavailable"
                                TAB_LOGS -> logText.text = "Logs unavailable"
                                TAB_GRAPH -> graphSummary.text = "Traffic graph unavailable"
                            }
                        }
                    }
                    withTimeoutOrNull(1500L) { refreshRequests.receive() }
                }
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun refreshNow() {
        if (!root.isVisible || !expanded) return
        // Coalesce rapid taps, service callbacks and typing into one serial refresh loop.
        refreshRequests.trySend(Unit)
        startPolling()
    }

    private suspend fun refreshActiveTab() {
        when (activeTab) {
            TAB_LOGS -> refreshLogs()
            TAB_CONNECTIONS -> refreshConnections()
            TAB_GRAPH -> refreshGraph()
            TAB_RUNTIME -> refreshRuntime()
            TAB_HISTORY -> refreshHistory()
        }
    }

    private suspend fun refreshLogs() {
        val query = logFilterText.trim()
        val errOnly = onlyErrors
        val warnOnly = onlyWarnings
        val rendered = withContext(Dispatchers.IO) {
            val raw = runCatching { String(CoreLog.read(0), Charsets.UTF_8) }.getOrDefault("")
            if (raw.isEmpty()) {
                return@withContext "No core logs yet. Connect a profile to stream live sing-box / Xray logs."
            }
            val lines = raw.lineSequence()
                .filter { line ->
                    val lower = line.lowercase(Locale.US)
                    val levelOk = when {
                        errOnly -> lower.contains("error") || lower.contains("fatal") || lower.contains("panic")
                        warnOnly -> lower.contains("warn") || lower.contains("error")
                        else -> true
                    }
                    levelOk && (query.isEmpty() || lower.contains(query.lowercase(Locale.US)))
                }
                .toList()
            val tail = if (lines.size > 160) lines.takeLast(160) else lines
            if (tail.isEmpty()) "No log lines match the current filter." else tail.joinToString("\n")
        }
        logText.text = rendered
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private suspend fun refreshConnections() {
        if (!DataStore.serviceState.connected) {
            connSummary.text = "Not running"
            connListText.text = activity.getString(R.string.connections_not_running)
            return
        }
        val endpoint = CoreApiClient.activeEndpoint()
        if (endpoint == null) {
            connSummary.text = "Clash API disabled"
            connListText.text = activity.getString(R.string.connections_clash_required)
            return
        }
        val snapshot = withContext(Dispatchers.IO) { CoreApiClient.fetchConnections() }
        if (snapshot == null) {
            connSummary.text = "Clash API unavailable"
            connListText.text = activity.getString(R.string.connections_api_unavailable)
            return
        }
        val downStr = Formatter.formatShortFileSize(activity, snapshot.downloadTotal)
        val upStr = Formatter.formatShortFileSize(activity, snapshot.uploadTotal)
        connSummary.text = "${snapshot.connections.size} active · ↓$downStr ↑$upStr"
        if (snapshot.connections.isEmpty()) {
            connListText.text = "No active connections."
            return
        }
        val sb = StringBuilder()
        sb.appendLine(String.format(Locale.US, "%-26s %-6s %-10s %10s", "DESTINATION", "PROTO", "OUTBOUND", "TRAFFIC"))
        sb.appendLine("────────────────────────────────────────────────────────")
        for (c in snapshot.connections.take(40)) {
            val dest = c.displayTarget.take(25)
            val proto = c.network.uppercase(Locale.US).take(5)
            val out = c.displayOutbound.take(9)
            val bytes = Formatter.formatShortFileSize(activity, c.totalBytes)
            sb.appendLine(String.format(Locale.US, "%-26s %-6s %-10s %10s", dest, proto, out, bytes))
        }
        connListText.text = sb.toString().trimEnd()
    }

    private fun refreshGraph() {
        liveChart.submit(liveSpeedPoints.toList())
        if (liveSpeedPoints.isEmpty()) {
            graphSummary.text = "Proxy: 0 B/s · Direct: 0 B/s"
        }
    }

    private suspend fun refreshRuntime() {
        val connected = DataStore.serviceState.connected
        val service = activity.connection.service
        val snapshot = withContext(Dispatchers.IO) {
            val profile = SagerDatabase.proxyDao.getById(DataStore.selectedProxy)
            val group = profile?.let { SagerDatabase.groupDao.getById(it.groupId) }
            val route = RouteManager.current()
            val batch = if (connected && service != null) {
                runCatching { service.liveStats(0L, 0L) }.getOrNull()
            } else null
            val dbFile = activity.getDatabasePath(Key.DB_PROFILE)
            val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
                File("${dbFile.path}-wal").let { if (it.exists()) it.length() else 0L }
            arrayOf(
                profile?.displayName().orEmpty().ifBlank { "—" },
                profile?.type.orEmpty().ifBlank { "—" },
                group?.displayName().orEmpty().ifBlank { "—" },
                route.name.ifBlank { "Default" },
                batch,
                dbBytes,
            )
        }

        val profileName = snapshot[0] as String
        val proto = snapshot[1] as String
        val groupName = snapshot[2] as String
        val routeName = snapshot[3] as String
        val batch = snapshot[4] as? LiveStatsBatch
        val dbBytes = snapshot[5] as Long

        val mode = if (DataStore.serviceMode == Key.MODE_VPN) "TUN / VPN" else "Local Proxy"
        val exitStr = if (DataStore.isWarpExit) "Cloudflare WARP" else "Selected Profile"
        val uptime = if (connected && RuntimeStatsFragment.connectedSinceElapsedMs > 0L) {
            val sec = ((SystemClock.elapsedRealtime() - RuntimeStatsFragment.connectedSinceElapsedMs) / 1000L).coerceAtLeast(0L)
            String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
        } else "—"

        val latestCount = batch?.times?.size ?: 0
        val fields = LiveStatsBatch.FIELDS
        val base = if (batch != null && latestCount > 0 && latestCount <= batch.values.size / fields)
            (latestCount - 1) * fields else -1
        val cpu = if (base >= 0 && batch != null && !batch.values[base + LiveStatsBatch.CPU].isNaN()) {
            String.format(Locale.US, "%.1f%%", batch.values[base + LiveStatsBatch.CPU])
        } else "—"
        val mem = if (base >= 0 && batch != null && !batch.values[base + LiveStatsBatch.MEMORY].isNaN()) {
            Formatter.formatShortFileSize(activity, batch.values[base + LiveStatsBatch.MEMORY].toLong())
        } else "—"
        val conns = if (base >= 0 && batch != null && !batch.values[base + LiveStatsBatch.CONNECTIONS].isNaN()) {
            batch.values[base + LiveStatsBatch.CONNECTIONS].toInt().toString()
        } else "0"

        runtimeText.text = buildString {
            appendLine("State   : ${DataStore.serviceState.name}  |  Mode: $mode  |  Uptime: $uptime")
            appendLine("Profile : [$groupName] $profileName ($proto)")
            appendLine("Routing : $routeName  |  Exit: $exitStr  |  AdBlock: ${if (DataStore.adblockEnable) "ON" else "OFF"}")
            appendLine("Ping    : $lastPingLabel  |  Conns: $conns  |  HealthMon: ${if (TunnelHealthMonitor.isEnabled()) "ON (${TunnelHealthMonitor.intervalSeconds()}s)" else "OFF"}")
            append("Process : Core CPU $cpu · RAM $mem · DB ${Formatter.formatShortFileSize(activity, dbBytes)}")
        }
    }

    private suspend fun refreshHistory() {
        val range = historyRange
        val now = System.currentTimeMillis()
        val (buckets, cumulativeRx, cumulativeTx) = withContext(Dispatchers.IO) {
            val samples = runCatching {
                SagerDatabase.trafficSampleDao.samplesSince(now - range.durationMs)
            }.getOrDefault(emptyList())
            val agg = TrafficTimeSeries.aggregate(samples, range, now)
            val profiles = runCatching { SagerDatabase.proxyDao.getAll() }.getOrDefault(emptyList())
            Triple(agg, profiles.sumOf { it.rx }, profiles.sumOf { it.tx })
        }

        val pattern = when (range) {
            TrafficTimeSeries.Range.HOUR_1, TrafficTimeSeries.Range.HOURS_24 -> "HH:mm"
            TrafficTimeSeries.Range.DAYS_7, TrafficTimeSeries.Range.DAYS_30 -> "MM/dd"
        }
        val windowProxy = buckets.sumOf { it.totalProxy }
        val windowDirect = buckets.sumOf { it.totalDirect }
        historyLabel.text = "Time-Series (${range.label}): Proxy ${Formatter.formatShortFileSize(activity, windowProxy)} · Direct ${Formatter.formatShortFileSize(activity, windowDirect)}"
        historyChart.submit(buckets, pattern)
        historyCumulative.text = "Cumulative Lifetime Totals: ↓${Formatter.formatShortFileSize(activity, cumulativeRx)}  ↑${Formatter.formatShortFileSize(activity, cumulativeTx)}  (${Formatter.formatShortFileSize(activity, cumulativeRx + cumulativeTx)})"
    }
}
