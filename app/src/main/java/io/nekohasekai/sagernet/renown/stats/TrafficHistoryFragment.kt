package io.nekohasekai.sagernet.renown.stats

import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.renown.desktop.TimeSeriesChartView
import io.nekohasekai.sagernet.ui.ToolbarFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Traffic History & Cumulative Statistics screen.
 *
 * Explicitly separates:
 * 1. Real time-series traffic buckets (`traffic_samples`, 5-minute resolution, 1H/24H/7D/30D)
 * 2. Cumulative lifetime totals by profile and group (`profiles.traffic_dl/traffic_up`)
 */
class TrafficHistoryFragment : ToolbarFragment(R.layout.layout_traffic_history) {

    private data class TrafficRow(
        val title: String,
        val subtitle: String,
        val rx: Long,
        val tx: Long,
    ) {
        val total: Long get() = rx + tx
    }

    private lateinit var timeSeriesChart: TimeSeriesChartView
    private lateinit var windowSummary: TextView
    private lateinit var totalText: TextView
    private lateinit var enableSwitch: SwitchMaterial
    private lateinit var byProfileBtn: TextView
    private lateinit var byGroupBtn: TextView
    private lateinit var rangeButtons: List<Pair<TrafficTimeSeries.Range, TextView>>
    private lateinit var listView: RecyclerView
    private lateinit var emptyView: TextView

    private val adapter = TrafficRowAdapter()
    private var groupByGroup = false
    private var selectedRange = TrafficTimeSeries.Range.HOURS_24
    private var loadJob: Job? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        toolbar?.apply {
            setTitle(R.string.menu_traffic_history)
            menu.clear()
            menu.add(0, 1, 0, R.string.traffic_reset_all).setOnMenuItemClickListener {
                confirmResetAll()
                true
            }
        }

        timeSeriesChart = view.findViewById(R.id.traffic_time_series_chart)
        windowSummary = view.findViewById(R.id.traffic_window_summary)
        totalText = view.findViewById(R.id.traffic_total_text)
        enableSwitch = view.findViewById(R.id.traffic_enable_switch)
        byProfileBtn = view.findViewById(R.id.btn_by_profile)
        byGroupBtn = view.findViewById(R.id.btn_by_group)
        listView = view.findViewById(R.id.traffic_list)
        emptyView = view.findViewById(R.id.traffic_empty)

        rangeButtons = listOf(
            TrafficTimeSeries.Range.HOUR_1 to view.findViewById(R.id.btn_range_1h),
            TrafficTimeSeries.Range.HOURS_24 to view.findViewById(R.id.btn_range_24h),
            TrafficTimeSeries.Range.DAYS_7 to view.findViewById(R.id.btn_range_7d),
            TrafficTimeSeries.Range.DAYS_30 to view.findViewById(R.id.btn_range_30d),
        )
        for ((range, btn) in rangeButtons) {
            btn.setOnClickListener {
                selectedRange = range
                updateButtons()
                loadData()
            }
        }

        listView.layoutManager = LinearLayoutManager(requireContext())
        listView.adapter = adapter

        enableSwitch.isChecked = DataStore.enableStats
        enableSwitch.setOnCheckedChangeListener { _, checked ->
            if (DataStore.enableStats != checked) {
                DataStore.enableStats = checked
                needReload()
            }
        }

        byProfileBtn.setOnClickListener {
            groupByGroup = false
            updateButtons()
            loadData()
        }
        byGroupBtn.setOnClickListener {
            groupByGroup = true
            updateButtons()
            loadData()
        }

        updateButtons()
        loadData()
    }

    private fun updateButtons() {
        for ((range, btn) in rangeButtons) {
            btn.setBackgroundResource(
                if (range == selectedRange) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill
            )
        }
        byProfileBtn.setBackgroundResource(if (!groupByGroup) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill)
        byGroupBtn.setBackgroundResource(if (groupByGroup) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill)
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        loadJob = null
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        loadData()
    }

    private fun loadData() {
        val byGroup = groupByGroup
        val range = selectedRange
        val now = System.currentTimeMillis()
        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val (buckets, rows, sumRx, sumTx) = try {
                withContext(Dispatchers.IO) {
                val samples = SagerDatabase.trafficSampleDao.samplesSince(now - range.durationMs)
                val agg = TrafficTimeSeries.aggregate(samples, range, now)

                val profiles = SagerDatabase.proxyDao.getAll()
                val groups = SagerDatabase.groupDao.allGroups().associateBy { it.id }
                val totalRx = profiles.sumOf { it.rx }
                val totalTx = profiles.sumOf { it.tx }

                val computed = if (byGroup) {
                    profiles.groupBy { it.groupId }.mapNotNull { (gid, list) ->
                        val rx = list.sumOf { it.rx }
                        val tx = list.sumOf { it.tx }
                        if (rx == 0L && tx == 0L) return@mapNotNull null
                        val gName = groups[gid]?.displayName() ?: "Group #$gid"
                        TrafficRow(gName, "${list.size} profiles", rx, tx)
                    }.sortedByDescending { it.total }
                } else {
                    profiles.filter { it.rx > 0L || it.tx > 0L }.map { p ->
                        val gName = groups[p.groupId]?.displayName().orEmpty()
                        TrafficRow(
                            title = p.displayName(),
                            subtitle = listOf(p.type, gName).filter { it.isNotBlank() }.joinToString(" · "),
                            rx = p.rx,
                            tx = p.tx,
                        )
                    }.sortedByDescending { it.total }
                }
                Quadruple(agg, computed, totalRx, totalTx)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                windowSummary.setText(R.string.monitor_stats_unavailable)
                return@launch
            }

            val ctx = context ?: return@launch
            val pattern = when (range) {
                TrafficTimeSeries.Range.HOUR_1, TrafficTimeSeries.Range.HOURS_24 -> "HH:mm"
                TrafficTimeSeries.Range.DAYS_7, TrafficTimeSeries.Range.DAYS_30 -> "MM/dd"
            }
            timeSeriesChart.submit(buckets, pattern)
            val winProxy = buckets.sumOf { it.totalProxy }
            val winDirect = buckets.sumOf { it.totalDirect }
            windowSummary.text = "Recorded (${range.label}): Proxy ${Formatter.formatShortFileSize(ctx, winProxy)} · Direct ${Formatter.formatShortFileSize(ctx, winDirect)}"

            totalText.text = getString(
                R.string.traffic_total_summary,
                Formatter.formatShortFileSize(ctx, sumRx),
                Formatter.formatShortFileSize(ctx, sumTx),
                Formatter.formatShortFileSize(ctx, sumRx + sumTx),
            )
            adapter.submit(rows)
            emptyView.isVisible = rows.isEmpty()
            listView.isVisible = rows.isNotEmpty()
        }
    }

    private fun confirmResetAll() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.traffic_reset_all)
            .setMessage(R.string.traffic_reset_confirm)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        val all = SagerDatabase.proxyDao.getAll()
                        SagerDatabase.instance.runInTransaction {
                            for (p in all) {
                                if (p.rx != 0L || p.tx != 0L) {
                                    SagerDatabase.proxyDao.addTraffic(p.id, -p.rx, -p.tx)
                                }
                            }
                            SagerDatabase.trafficSampleDao.deleteAll()
                        }
                    }
                    snackbar(R.string.traffic_reset_all).show()
                    loadData()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private class TrafficRowAdapter : RecyclerView.Adapter<TrafficRowAdapter.Holder>() {

        private val items = ArrayList<TrafficRow>()
        private var maxTotal = 1L

        fun submit(next: List<TrafficRow>) {
            items.clear()
            items.addAll(next)
            maxTotal = next.maxOfOrNull { it.total }?.coerceAtLeast(1L) ?: 1L
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_traffic_row, parent, false)
            return Holder(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = items[position]
            val ctx = holder.itemView.context
            holder.title.text = row.title
            holder.total.text = Formatter.formatShortFileSize(ctx, row.total)
            val prefix = if (row.subtitle.isNotBlank()) "${row.subtitle} · " else ""
            holder.detail.text = "${prefix}↓${Formatter.formatShortFileSize(ctx, row.rx)}   ↑${Formatter.formatShortFileSize(ctx, row.tx)}"
            holder.bar.max = 1000
            holder.bar.progress = ((row.total * 1000L) / maxTotal).toInt().coerceIn(0, 1000)
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.traffic_row_title)
            val total: TextView = view.findViewById(R.id.traffic_row_total)
            val bar: ProgressBar = view.findViewById(R.id.traffic_row_bar)
            val detail: TextView = view.findViewById(R.id.traffic_row_detail)
        }
    }
}
