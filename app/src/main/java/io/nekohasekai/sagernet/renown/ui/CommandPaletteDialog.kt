package io.nekohasekai.sagernet.renown.ui

import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupRepo
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.ScannerActivity
import io.nekohasekai.sagernet.ui.route.RouteTesterActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Native Android port of Throne Desktop's Command Palette (`CommandPalette.cpp`).
 * Instant fuzzy search over profiles, groups, quick actions, and navigation screens.
 */
object CommandPaletteDialog {

    data class PaletteItem(
        val title: String,
        val subtitle: String,
        val searchText: String,
        val action: () -> Unit,
    )

    fun show(activity: MainActivity) {
        activity.lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) { buildItems(activity) }
            showDialog(activity, items)
        }
    }

    private fun buildItems(activity: MainActivity): List<PaletteItem> {
        val out = ArrayList<PaletteItem>()

        // Core quick actions
        val isRunning = DataStore.serviceState.canStop
        out.add(
            PaletteItem(
                title = activity.getString(if (isRunning) R.string.disconnect else R.string.connect),
                subtitle = "Action",
                searchText = "connect disconnect toggle start stop vpn proxy",
                action = { activity.toggleService() },
            )
        )
        val nextMode = if (DataStore.serviceMode == Key.MODE_VPN) Key.MODE_PROXY else Key.MODE_VPN
        val nextModeLabel = if (nextMode == Key.MODE_VPN) activity.getString(R.string.mode_vpn_short) else activity.getString(R.string.mode_proxy_short)
        out.add(
            PaletteItem(
                title = "Switch to $nextModeLabel mode",
                subtitle = "Action · Connection Mode",
                searchText = "mode vpn tun proxy switch",
                action = {
                    DataStore.serviceMode = nextMode
                    if (DataStore.serviceState.canStop) SagerNet.reloadService()
                },
            )
        )
        out.add(
            PaletteItem(
                title = "${activity.getString(R.string.home_adblock_short)}: ${if (DataStore.adblockEnable) "Disable" else "Enable"}",
                subtitle = "Action · Routing",
                searchText = "adblock block ads routing toggle",
                action = {
                    DataStore.adblockEnable = !DataStore.adblockEnable
                    activity.needReload()
                },
            )
        )
        out.add(
            PaletteItem(
                title = activity.getString(R.string.add_profile_methods_scan_qr_code),
                subtitle = "Action · Import",
                searchText = "scan qr camera import profile",
                action = { activity.startActivity(Intent(activity, ScannerActivity::class.java)) },
            )
        )
        out.add(
            PaletteItem(
                title = activity.getString(R.string.route_tester),
                subtitle = "Tool · Routing Lookup",
                searchText = "route tester lookup rule match",
                action = { activity.startActivity(Intent(activity, RouteTesterActivity::class.java)) },
            )
        )

        // Navigation destinations
        val navTargets = listOf(
            R.id.nav_configuration to R.string.menu_configuration,
            R.id.nav_group to R.string.menu_group,
            R.id.nav_route to R.string.menu_route,
            R.id.nav_connections to R.string.menu_connections,
            R.id.nav_runtime_stats to R.string.menu_runtime_stats,
            R.id.nav_traffic_history to R.string.menu_traffic_history,
            R.id.nav_otp_manager to R.string.menu_otp_manager,
            R.id.nav_live_graphs to R.string.live_graphs,
            R.id.nav_logcat to R.string.menu_log,
            R.id.nav_tools to R.string.menu_tools,
            R.id.nav_settings to R.string.settings,
            R.id.nav_about to R.string.menu_about,
        )
        for ((navId, titleRes) in navTargets) {
            val label = activity.getString(titleRes)
            out.add(
                PaletteItem(
                    title = label,
                    subtitle = "Navigate",
                    searchText = "open goto navigate $label",
                    action = { activity.displayFragmentWithId(navId) },
                )
            )
        }

        // Groups
        val groups = SagerDatabase.groupDao.allGroups()
        for (g in groups) {
            val gName = g.displayName()
            out.add(
                PaletteItem(
                    title = gName,
                    subtitle = "Group",
                    searchText = "group $gName",
                    action = {
                        GroupRepo.setCurrent(g.id)
                        activity.displayFragmentWithId(R.id.nav_configuration)
                    },
                )
            )
        }

        // Profiles (capped for instant UI responsiveness)
        val groupMap = groups.associateBy { it.id }
        for (p in SagerDatabase.proxyDao.getAll().take(500)) {
            val pName = p.displayName()
            val gName = groupMap[p.groupId]?.displayName().orEmpty()
            out.add(
                PaletteItem(
                    title = pName,
                    subtitle = "Profile · ${p.type} · $gName",
                    searchText = "profile $pName ${p.type} $gName ${p.displayAddress()}",
                    action = {
                        GroupRepo.setCurrent(p.groupId)
                        DataStore.selectedProxy = p.id
                        if (DataStore.serviceState.canStop) SagerNet.reloadService() else SagerNet.startService()
                    },
                )
            )
        }

        return out
    }

    fun filterItems(items: List<PaletteItem>, query: String): List<PaletteItem> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return items.take(40)
        return items.filter { item ->
            val hay = "${item.title} ${item.subtitle} ${item.searchText}".lowercase()
            tokens.all { hay.contains(it) }
        }.take(60)
    }

    private fun showDialog(activity: MainActivity, allItems: List<PaletteItem>) {
        val ctx: Context = activity
        val density = ctx.resources.displayMetrics.density
        val pad = (12 * density).toInt()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val search = EditText(ctx).apply {
            hint = ctx.getString(R.string.command_palette_hint)
            isSingleLine = true
        }
        val listView = ListView(ctx)
        root.addView(search)
        root.addView(listView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (340 * density).toInt()))

        var current = filterItems(allItems, "")
        val listAdapter = ArrayAdapter<String>(
            ctx,
            android.R.layout.simple_list_item_2,
            android.R.id.text1,
            ArrayList(current.map { "${it.title}\n${it.subtitle}" }),
        )
        listView.adapter = listAdapter

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.command_palette)
            .setView(root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                current = filterItems(allItems, s?.toString().orEmpty())
                listAdapter.clear()
                if (current.isEmpty()) {
                    listAdapter.add(ctx.getString(R.string.command_palette_empty))
                } else {
                    listAdapter.addAll(current.map { "${it.title} — ${it.subtitle}" })
                }
                listAdapter.notifyDataSetChanged()
            }
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position in current.indices) {
                val chosen = current[position]
                dialog.dismiss()
                chosen.action()
            }
        }

        dialog.show()
    }
}
