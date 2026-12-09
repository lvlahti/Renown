package io.nekohasekai.sagernet.renown.stats

import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.switchmaterial.SwitchMaterial
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.ToolbarFragment
import io.nekohasekai.sagernet.widget.applyListInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Native Android port of Throne Desktop's Traffic Statistics dialog (`dialog_traffic_stats.ui`),
 * adding per-group traffic aggregation (Desktop #2221) and direct stats toggle (Android #189).
 */
class TrafficHistoryFragment : ToolbarFragment(R.layout.layout_traffic_history), Toolbar.OnMenuItemClickListener {

    private companion object {
        const val MENU_RESET = 301
    }

    data class TrafficRow(
        val title: String,
        val subtitle: String,
        val rx: Long,
        val tx: Long,
    ) {
        val total: Long get() = rx + tx
    }

    private lateinit var modeGroup: ChipGroup
    private lateinit var enableSwitch: SwitchMaterial
    private lateinit var totalHeader: TextView
    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView

    private val adapter = TrafficAdapter()
    private var groupMode: Boolean = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        toolbar?.apply {
            setTitle(R.string.menu_traffic_history)
            menu.clear()
            menu.add(Menu.NONE, MENU_RESET, Menu.NONE, R.string.traffic_reset_all)
                .setIcon(R.drawable.ic_action_delete)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            setOnMenuItemClickListener(this@TrafficHistoryFragment)
        }

        modeGroup = view.findViewById(R.id.traffic_mode_group)
        enableSwitch = view.findViewById(R.id.traffic_enable_switch)
        totalHeader = view.findViewById(R.id.traffic_total_header)
        recycler = view.findViewById(R.id.traffic_list)
        emptyView = view.findViewById(R.id.traffic_empty)

        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
        recycler.applyListInsets()

        enableSwitch.isChecked = DataStore.enableStats
        enableSwitch.setOnCheckedChangeListener { _, isChecked ->
            DataStore.enableStats = isChecked
            needReload()
        }

        modeGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            groupMode = checkedIds.contains(R.id.chip_by_group)
            reload()
        }

        reload()
    }

    private fun reload() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) {
                val groups = SagerDatabase.groupDao.allGroups().associateBy { it.id }
                val profiles = SagerDatabase.proxyDao.getAll()
                if (!groupMode) {
                    profiles.filter { it.rx > 0L || it.tx > 0L }
                        .map { p ->
                            val gName = groups[p.groupId]?.displayName().orEmpty()
                            TrafficRow(
                                title = p.displayName(),
                                subtitle = listOfNotNull(p.type.takeIf { it.isNotBlank() }, gName.takeIf { it.isNotBlank() }).joinToString(" · "),
                                rx = p.rx,
                                tx = p.tx,
                            )
                        }
                        .sortedByDescending { it.total }
                } else {
                    val byGroup = LinkedHashMap<Long, Pair<Long, Long>>()
                    val counts = HashMap<Long, Int>()
                    for (p in profiles) {
                        val prev = byGroup[p.groupId] ?: (0L to 0L)
                        byGroup[p.groupId] = (prev.first + p.rx) to (prev.second + p.tx)
                        counts[p.groupId] = (counts[p.groupId] ?: 0) + 1
                    }
                    byGroup.entries
                        .filter { it.value.first > 0L || it.value.second > 0L }
                        .map { (gid, pair) ->
                            val gName = groups[gid]?.displayName() ?: "Group #$gid"
                            val count = counts[gid] ?: 0
                            TrafficRow(
                                title = gName,
                                subtitle = "$count profiles",
                                rx = pair.first,
                                tx = pair.second,
                            )
                        }
                        .sortedByDescending { it.total }
                }
            }

            val sumRx = rows.sumOf { it.rx }
            val sumTx = rows.sumOf { it.tx }
            val sumAll = sumRx + sumTx
            totalHeader.text = getString(
                R.string.traffic_total_summary,
                Formatter.formatShortFileSize(ctx, sumRx),
                Formatter.formatShortFileSize(ctx, sumTx),
                Formatter.formatShortFileSize(ctx, sumAll),
            )
            val maxTotal = rows.maxOfOrNull { it.total } ?: 1L
            adapter.submit(rows, maxTotal)
            emptyView.isVisible = rows.isEmpty()
            recycler.isVisible = rows.isNotEmpty()
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        if (item.itemId == MENU_RESET) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.traffic_reset_all)
                .setMessage(R.string.traffic_reset_confirm)
                .setPositiveButton(R.string.yes) { _, _ -> resetAllStats() }
                .setNegativeButton(R.string.no, null)
                .show()
            return true
        }
        return false
    }

    private fun resetAllStats() {
        viewLifecycleOwner.lifecycleScope.launch {
            val ids = withContext(Dispatchers.IO) {
                val all = SagerDatabase.proxyDao.getAll()
                val nonZero = all.filter { it.rx > 0L || it.tx > 0L }.map { it.id }.toLongArray()
                if (nonZero.isNotEmpty()) {
                    SagerDatabase.instance.runInTransaction {
                        for (p in all) {
                            if (p.rx != 0L || p.tx != 0L) {
                                SagerDatabase.proxyDao.addTraffic(p.id, -p.rx, -p.tx)
                            }
                        }
                    }
                }
                nonZero
            }
            if (ids.isNotEmpty()) {
                runCatching { (activity as? MainActivity)?.connection?.service?.resetTraffic(ids) }
            }
            reload()
            snackbar(R.string.traffic_reset_all).show()
        }
    }

    private class TrafficAdapter : RecyclerView.Adapter<TrafficAdapter.Holder>() {
        private var items: List<TrafficRow> = emptyList()
        private var maxTotal: Long = 1L

        fun submit(list: List<TrafficRow>, max: Long) {
            items = list
            maxTotal = max.coerceAtLeast(1L)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_traffic_row, parent, false)
            return Holder(v)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val titleView: TextView = itemView.findViewById(R.id.traffic_row_title)
            private val totalView: TextView = itemView.findViewById(R.id.traffic_row_total)
            private val detailView: TextView = itemView.findViewById(R.id.traffic_row_detail)
            private val bar: LinearProgressIndicator = itemView.findViewById(R.id.traffic_row_bar)

            fun bind(row: TrafficRow) {
                val ctx = itemView.context
                titleView.text = row.title
                totalView.text = Formatter.formatShortFileSize(ctx, row.total)
                val rxStr = Formatter.formatShortFileSize(ctx, row.rx)
                val txStr = Formatter.formatShortFileSize(ctx, row.tx)
                detailView.text = "${row.subtitle} · ↓ $rxStr  ↑ $txStr"
                bar.progress = ((row.total.toDouble() / maxTotal.toDouble()) * 1000.0).toInt().coerceIn(4, 1000)
            }
        }
    }
}
