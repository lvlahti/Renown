package io.nekohasekai.sagernet.renown.connections

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.ui.ToolbarFragment
import io.nekohasekai.sagernet.widget.applyListInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Native Android Active Connections viewer mirroring Throne Desktop's Connections tab.
 * Queries the local loopback sing-box / Clash API with search, numeric IP sorting (#2240),
 * connection inspection, and one-tap close / close-all controls.
 */
class ConnectionsFragment : ToolbarFragment(R.layout.layout_connections), Toolbar.OnMenuItemClickListener {

    private companion object {
        const val MENU_CLOSE_ALL = 201
        const val POLL_INTERVAL_MS = 1500L
    }

    enum class SortMode(val labelRes: Int) {
        NEWEST(R.string.connections_sort_newest),
        TRAFFIC(R.string.connections_sort_traffic),
        IP(R.string.connections_sort_ip),
        HOST(R.string.connections_sort_host),
    }

    private lateinit var filterEdit: EditText
    private lateinit var sortChip: Chip
    private lateinit var summaryView: TextView
    private lateinit var recycler: RecyclerView
    private lateinit var emptyContainer: View
    private lateinit var emptyText: TextView

    private val adapter = ConnectionAdapter()
    private var lastSnapshot: CoreApiClient.Snapshot? = null
    private var sortMode: SortMode = SortMode.NEWEST
    private var filterQuery: String = ""

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        toolbar?.apply {
            setTitle(R.string.menu_connections)
            menu.clear()
            menu.add(Menu.NONE, MENU_CLOSE_ALL, Menu.NONE, R.string.connections_close_all)
                .setIcon(R.drawable.ic_navigation_close)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            setOnMenuItemClickListener(this@ConnectionsFragment)
        }

        filterEdit = view.findViewById(R.id.conn_filter)
        sortChip = view.findViewById(R.id.conn_sort_chip)
        summaryView = view.findViewById(R.id.conn_summary)
        recycler = view.findViewById(R.id.conn_list)
        emptyContainer = view.findViewById(R.id.conn_empty_container)
        emptyText = view.findViewById(R.id.conn_empty_text)

        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
        recycler.applyListInsets()

        filterEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                filterQuery = s?.toString().orEmpty().trim()
                renderSnapshot()
            }
        })

        sortChip.setOnClickListener {
            val modes = SortMode.entries
            sortMode = modes[(sortMode.ordinal + 1) % modes.size]
            sortChip.setText(sortMode.labelRes)
            renderSnapshot()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    pollOnce()
                    delay(POLL_INTERVAL_MS)
                }
            }
        }
    }

    private suspend fun pollOnce() {
        if (!DataStore.serviceState.connected) {
            lastSnapshot = null
            showEmptyState(R.string.connections_not_running)
            return
        }
        if (CoreApiClient.activeEndpoint() == null) {
            lastSnapshot = null
            showEmptyState(R.string.connections_clash_required)
            return
        }
        val snap = withContext(Dispatchers.IO) {
            runCatching { CoreApiClient.fetchConnections() }.getOrNull()
        }
        lastSnapshot = snap
        renderSnapshot()
    }

    private fun showEmptyState(msgRes: Int) {
        summaryView.text = ""
        adapter.submit(emptyList())
        emptyText.setText(msgRes)
        emptyContainer.isVisible = true
        recycler.isVisible = false
    }

    private fun renderSnapshot() {
        val ctx = context ?: return
        val snap = lastSnapshot
        if (snap == null) {
            if (!DataStore.serviceState.connected) {
                showEmptyState(R.string.connections_not_running)
            } else if (CoreApiClient.activeEndpoint() == null) {
                showEmptyState(R.string.connections_clash_required)
            } else {
                showEmptyState(R.string.connections_api_unavailable)
            }
            return
        }

        val q = filterQuery.lowercase()
        val filtered = if (q.isEmpty()) {
            snap.connections
        } else {
            snap.connections.filter { c ->
                c.destinationHost.lowercase().contains(q) ||
                    c.destinationIp.lowercase().contains(q) ||
                    c.destinationPort.contains(q) ||
                    c.displayOutbound.lowercase().contains(q) ||
                    c.rule.lowercase().contains(q) ||
                    c.rulePayload.lowercase().contains(q) ||
                    c.processPath.lowercase().contains(q)
            }
        }

        val sorted = when (sortMode) {
            SortMode.NEWEST -> filtered.sortedByDescending { it.startEpochMs }
            SortMode.TRAFFIC -> filtered.sortedByDescending { it.totalBytes }
            SortMode.IP -> filtered.sortedWith { a, b -> IpAddressComparator.compare(a.displayIp, b.displayIp) }
            SortMode.HOST -> filtered.sortedBy { it.displayTarget.lowercase() }
        }

        val dl = Formatter.formatShortFileSize(ctx, snap.downloadTotal)
        val ul = Formatter.formatShortFileSize(ctx, snap.uploadTotal)
        summaryView.text = getString(R.string.connections_count_summary, sorted.size, dl, ul)

        adapter.submit(sorted)
        val empty = sorted.isEmpty()
        emptyText.setText(R.string.connections_empty)
        emptyContainer.isVisible = empty
        recycler.isVisible = !empty
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        if (item.itemId == MENU_CLOSE_ALL) {
            viewLifecycleOwner.lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) { CoreApiClient.closeAllConnections() }
                if (ok) {
                    snackbar(R.string.connections_closed).show()
                    pollOnce()
                }
            }
            return true
        }
        return false
    }

    private fun showDetails(conn: CoreApiClient.ActiveConnection) {
        val ctx = requireContext()
        val dl = Formatter.formatFileSize(ctx, conn.downloadBytes)
        val ul = Formatter.formatFileSize(ctx, conn.uploadBytes)
        val body = buildString {
            appendLine("Target: ${conn.displayTarget}")
            if (conn.destinationIp.isNotBlank()) appendLine("Dest IP: ${conn.destinationIp}")
            if (conn.sourceIp.isNotBlank()) appendLine("Source: ${conn.sourceIp}:${conn.sourcePort}")
            appendLine("Network: ${conn.network.uppercase()} (${conn.type})")
            appendLine("Outbound: ${conn.chains.joinToString(" → ").ifBlank { "direct" }}")
            val ruleText = if (conn.rulePayload.isNotBlank()) "${conn.rule} (${conn.rulePayload})" else conn.rule
            if (ruleText.isNotBlank()) appendLine("Rule: $ruleText")
            if (conn.processPath.isNotBlank()) appendLine("Process: ${conn.processPath}")
            append("Traffic: ↓$dl  ↑$ul")
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(conn.displayTarget)
            .setMessage(body)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.stop) { _, _ -> closeOne(conn.id) }
            .show()
    }

    private fun closeOne(id: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { CoreApiClient.closeConnection(id) }
            if (ok) pollOnce()
        }
    }

    private inner class ConnectionAdapter : RecyclerView.Adapter<ConnectionAdapter.Holder>() {
        private var items: List<CoreApiClient.ActiveConnection> = emptyList()

        fun submit(list: List<CoreApiClient.ActiveConnection>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_connection, parent, false)
            return Holder(v)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val targetView: TextView = itemView.findViewById(R.id.conn_target)
            private val metaView: TextView = itemView.findViewById(R.id.conn_meta)
            private val trafficView: TextView = itemView.findViewById(R.id.conn_traffic)
            private val closeBtn: ImageButton = itemView.findViewById(R.id.conn_close)

            fun bind(conn: CoreApiClient.ActiveConnection) {
                val ctx = itemView.context
                targetView.text = conn.displayTarget
                val metaParts = buildList {
                    if (conn.network.isNotBlank()) add(conn.network.uppercase())
                    add(conn.displayOutbound)
                    if (conn.rule.isNotBlank()) add(conn.rule)
                    if (conn.processPath.isNotBlank()) add(conn.processPath.substringAfterLast('/'))
                }
                metaView.text = metaParts.joinToString(" · ")
                val dl = Formatter.formatShortFileSize(ctx, conn.downloadBytes)
                val ul = Formatter.formatShortFileSize(ctx, conn.uploadBytes)
                trafficView.text = "↓ $dl   ↑ $ul"

                itemView.setOnClickListener { showDetails(conn) }
                closeBtn.setOnClickListener { closeOne(conn.id) }
            }
        }
    }
}
