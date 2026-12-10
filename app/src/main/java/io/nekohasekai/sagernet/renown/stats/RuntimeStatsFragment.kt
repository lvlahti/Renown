package io.nekohasekai.sagernet.renown.stats

import android.os.Bundle
import android.os.SystemClock
import android.text.format.Formatter
import android.view.View
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.aidl.LiveStatsBatch
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.renown.health.TunnelHealthMonitor
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.ToolbarFragment
import io.nekohasekai.sagernet.widget.applyListInsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Native Android port of Throne Desktop's Runtime Stats tab (`RuntimeStatsWidget.ui`).
 * Displays real-time core telemetry (CPU, RAM, connections, Proxy/Direct throughput),
 * active profile metadata, routing/WARP exit state, DB storage size, and VPN protection status.
 */
class RuntimeStatsFragment : ToolbarFragment(R.layout.layout_runtime_stats) {

    private lateinit var runningDetails: TextView
    private lateinit var networkDetails: TextView
    private lateinit var processDetails: TextView
    private lateinit var systemDetails: TextView
    private lateinit var testButton: MaterialButton

    private var lastLatencyText: String = "—"

    companion object {
        @Volatile
        var connectedSinceElapsedMs: Long = 0L

        fun formatDuration(elapsedMs: Long): String {
            if (elapsedMs <= 0L) return "00:00:00"
            val totalSec = elapsedMs / 1000L
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        toolbar?.setTitle(R.string.menu_runtime_stats)
        view.findViewById<NestedScrollView>(R.id.runtime_scroll).applyListInsets()
        runningDetails = view.findViewById(R.id.rt_running_details)
        networkDetails = view.findViewById(R.id.rt_network_details)
        processDetails = view.findViewById(R.id.rt_process_details)
        systemDetails = view.findViewById(R.id.rt_system_details)
        testButton = view.findViewById(R.id.rt_test_btn)

        testButton.setOnClickListener { runLatencyTest() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    refreshSafely()
                    delay(1000L)
                }
            }
        }
    }

    private fun runLatencyTest() {
        val service = (activity as? MainActivity)?.connection?.service
        if (service == null || !DataStore.serviceState.connected) {
            snackbar(R.string.connections_not_running).show()
            return
        }
        testButton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { service.urlTest() }
            }
            testButton.isEnabled = true
            result.onSuccess { ms ->
                lastLatencyText = if (ms >= 0) "${ms} ms" else "Unavailable"
                if (ms >= 0) snackbar(getString(R.string.connection_test_available, ms)).show()
            }.onFailure { err ->
                lastLatencyText = "Error"
                snackbar(err.message ?: "Test failed").show()
            }
            refreshSafely()
        }
    }

    private suspend fun refreshSafely() {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            processDetails.setText(R.string.monitor_stats_unavailable)
        }
    }

    private suspend fun refresh() {
        val ctx = context ?: return
        val connected = DataStore.serviceState.connected
        val service = (activity as? MainActivity)?.connection?.service

        val data = withContext(Dispatchers.IO) {
            val profile = SagerDatabase.proxyDao.getById(DataStore.selectedProxy)
            val group = profile?.let { SagerDatabase.groupDao.getById(it.groupId) }
            val route = RouteManager.current()
            val batch = if (connected && service != null) {
                runCatching { service.liveStats(0L, 0L) }.getOrNull()
            } else {
                null
            }
            val dbFile = ctx.getDatabasePath(Key.DB_PROFILE)
            val walFile = File("${dbFile.path}-wal")
            val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
                (if (walFile.exists()) walFile.length() else 0L)
            val profileCount = SagerDatabase.proxyDao.getAll().size
            val groupCount = SagerDatabase.groupDao.allGroups().size
            TelemetrySnapshot(profile?.displayName().orEmpty(), profile?.type.orEmpty(), group?.displayName().orEmpty(), route.name, batch, dbBytes, profileCount, groupCount)
        }

        val modeLabel = if (DataStore.serviceMode == Key.MODE_VPN) getString(R.string.mode_vpn_short) else getString(R.string.mode_proxy_short)
        val uptimeStr = if (connected && connectedSinceElapsedMs > 0L) {
            formatDuration(SystemClock.elapsedRealtime() - connectedSinceElapsedMs)
        } else {
            "—"
        }
        val exitStr = if (DataStore.isWarpExit) "Cloudflare WARP" else getString(R.string.home_direct_short)

        runningDetails.text = buildString {
            appendLine("State:    ${DataStore.serviceState.name}")
            appendLine("Profile:  ${data.profileName.ifBlank { "—" }}")
            appendLine("Protocol: ${data.protocol.ifBlank { "—" }}")
            appendLine("Group:    ${data.groupName.ifBlank { "—" }}")
            appendLine("${getString(R.string.runtime_mode)}: $modeLabel")
            appendLine("${getString(R.string.runtime_uptime)}: $uptimeStr")
            appendLine("${getString(R.string.runtime_routing)}: ${data.routeName}")
            appendLine("${getString(R.string.runtime_exit_through)}: $exitStr")
            append("Ping:     $lastLatencyText")
        }

        val latestValues = extractLatestSample(data.batch)
        val proxyDown = latestValues?.get(LiveStatsBatch.PROXY_DOWN)?.takeIf { !it.isNaN() }?.toLong() ?: 0L
        val proxyUp = latestValues?.get(LiveStatsBatch.PROXY_UP)?.takeIf { !it.isNaN() }?.toLong() ?: 0L
        val directDown = latestValues?.get(LiveStatsBatch.DIRECT_DOWN)?.takeIf { !it.isNaN() }?.toLong() ?: 0L
        val directUp = latestValues?.get(LiveStatsBatch.DIRECT_UP)?.takeIf { !it.isNaN() }?.toLong() ?: 0L
        val conns = latestValues?.get(LiveStatsBatch.CONNECTIONS)?.takeIf { !it.isNaN() }?.toInt() ?: 0

        val inboundText = if (DataStore.mixedInboundDisabled) {
            getString(R.string.runtime_disabled)
        } else {
            "${DataStore.inboundAddress.ifBlank { "127.0.0.1" }}:${DataStore.inboundSocksPort}"
        }
        networkDetails.text = buildString {
            appendLine("Proxy:   ↓ ${Formatter.formatShortFileSize(ctx, proxyDown)}/s   ↑ ${Formatter.formatShortFileSize(ctx, proxyUp)}/s")
            appendLine("Direct:  ↓ ${Formatter.formatShortFileSize(ctx, directDown)}/s   ↑ ${Formatter.formatShortFileSize(ctx, directUp)}/s")
            appendLine("Active:  $conns connections")
            append("Inbound: $inboundText")
        }

        val cpuPct = latestValues?.get(LiveStatsBatch.CPU)?.takeIf { !it.isNaN() }
        val memBytes = latestValues?.get(LiveStatsBatch.MEMORY)?.takeIf { !it.isNaN() }?.toLong()
        processDetails.text = buildString {
            appendLine("Core CPU: ${if (cpuPct != null) String.format(Locale.US, "%.1f%%", cpuPct) else "—"}")
            appendLine("Core RAM: ${if (memBytes != null) Formatter.formatShortFileSize(ctx, memBytes) else "—"}")
            append("Stats:    ${if (DataStore.enableStats) getString(R.string.runtime_enabled) else getString(R.string.runtime_disabled)}")
        }

        val healthText = if (TunnelHealthMonitor.isEnabled()) {
            "${getString(R.string.runtime_enabled)} (${TunnelHealthMonitor.intervalSeconds()}s)"
        } else {
            getString(R.string.runtime_disabled)
        }
        val adblockText = if (DataStore.adblockEnable) getString(R.string.runtime_enabled) else getString(R.string.runtime_disabled)
        systemDetails.text = buildString {
            appendLine("${getString(R.string.runtime_db_size)}: ${Formatter.formatShortFileSize(ctx, data.dbBytes)}")
            appendLine("Stored:   ${data.profileCount} profiles in ${data.groupCount} groups")
            appendLine("AdBlock:  $adblockText")
            append("Health:   $healthText")
        }
    }

    private fun extractLatestSample(batch: LiveStatsBatch?): FloatArray? {
        if (batch == null || batch.times.isEmpty()) return null
        val n = batch.times.size
        if (n > batch.values.size / LiveStatsBatch.FIELDS) return null
        val start = (n - 1) * LiveStatsBatch.FIELDS
        return batch.values.copyOfRange(start, start + LiveStatsBatch.FIELDS)
    }

    private class TelemetrySnapshot(
        val profileName: String,
        val protocol: String,
        val groupName: String,
        val routeName: String,
        val batch: LiveStatsBatch?,
        val dbBytes: Long,
        val profileCount: Int,
        val groupCount: Int,
    )
}
