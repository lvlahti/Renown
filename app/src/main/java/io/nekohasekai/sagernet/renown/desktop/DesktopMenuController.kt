package io.nekohasekai.sagernet.renown.desktop

import android.content.Intent
import android.view.Menu
import android.view.View
import androidx.appcompat.widget.PopupMenu
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.test.TestSpec
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupRepo
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import io.nekohasekai.sagernet.ktx.runOnMainDispatcher
import io.nekohasekai.sagernet.outbound.config.ExitThrough
import io.nekohasekai.sagernet.renown.route.OfficialRoutePresets
import io.nekohasekai.sagernet.renown.ui.CommandPaletteDialog
import io.nekohasekai.sagernet.ui.ConfigurationFragment
import io.nekohasekai.sagernet.ui.GroupSettingsActivity
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.ScannerActivity
import io.nekohasekai.sagernet.ui.SettingsFragment
import io.nekohasekai.sagernet.ui.iplist.IpListsActivity
import io.nekohasekai.sagernet.ui.profiles.ProfileTests
import io.nekohasekai.sagernet.ui.route.RouteProfileActivity
import io.nekohasekai.sagernet.ui.route.RouteQuickSwitch
import io.nekohasekai.sagernet.ui.route.RouteTesterActivity
import io.nekohasekai.sagernet.ui.scan.WarpFinderActivity
import io.nekohasekai.sagernet.ui.test.TestSessionClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reproduces Throne Desktop's exact 5-menu top-bar hierarchy (`mainwindow_menus.cpp`):
 *   1. Program
 *   2. Settings
 *   3. Groups
 *   4. Routing
 *   5. Tools
 *
 * Touch-friendly dropdown menus and contextual submenus giving direct access to every
 * major workflow without relying on a hidden navigation drawer.
 */
class DesktopMenuController(
    private val activity: MainActivity,
    private val onControlsChanged: () -> Unit,
) {

    // ---- 1. Program Menu (menu_program) ----
    fun showProgramMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        val m = popup.menu
        m.add(0, 101, 0, R.string.add_profile) // New profile
        m.add(0, 102, 1, R.string.action_import) // Paste from clipboard
        m.add(0, 103, 2, R.string.action_import_file) // Import from file
        m.add(0, 104, 3, R.string.add_profile_methods_scan_qr_code) // Scan QR code

        val remember = m.add(1, 105, 4, R.string.desktop_remember_enable).apply {
            isCheckable = true
            isChecked = DataStore.rememberEnable
        }
        val lanEnabled = DataStore.inboundAddress == "0.0.0.0" || DataStore.inboundAddress == "::"
        val allowLan = m.add(1, 106, 5, R.string.allow_access).apply {
            isCheckable = true
            isChecked = lanEnabled
        }

        m.add(2, 107, 6, R.string.menu_about)
        m.add(2, 108, 7, R.string.desktop_exit)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                101 -> {
                    ensureServersShown()?.triggerAddManualProfile()
                }
                102 -> {
                    ensureServersShown()?.triggerImportClipboard()
                }
                103 -> {
                    ensureServersShown()?.triggerImportFile()
                }
                104 -> {
                    activity.startActivity(Intent(activity, ScannerActivity::class.java))
                }
                105 -> {
                    DataStore.rememberEnable = !remember.isChecked
                    onControlsChanged()
                }
                106 -> {
                    DataStore.inboundAddress = if (allowLan.isChecked) "127.0.0.1" else "0.0.0.0"
                    activity.needReload()
                    onControlsChanged()
                }
                107 -> activity.displayFragmentWithId(R.id.nav_about)
                108 -> {
                    if (DataStore.serviceState.canStop) SagerNet.stopService()
                    activity.finishAffinity()
                }
            }
            true
        }
        popup.show()
    }

    // ---- 2. Settings Menu (menu_preferences) ----
    fun showSettingsMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        val m = popup.menu
        m.add(0, 201, 0, R.string.desktop_settings_basic)
        m.add(0, 202, 1, R.string.desktop_settings_routing)
        m.add(0, 203, 2, R.string.desktop_settings_tun)
        m.add(0, 204, 3, R.string.desktop_settings_presets)
        m.add(0, 205, 4, R.string.desktop_settings_integration)
        popup.setOnMenuItemClickListener { item ->
            val tabIndex = when (item.itemId) {
                201 -> SettingsFragment.TAB_BASIC
                202 -> SettingsFragment.TAB_ROUTING
                203 -> SettingsFragment.TAB_TUN
                204 -> SettingsFragment.TAB_PRESETS
                205 -> SettingsFragment.TAB_INTEGRATION
                else -> SettingsFragment.TAB_BASIC
            }
            activity.openDesktopSettings(tabIndex)
            true
        }
        popup.show()
    }

    // ---- 3. Groups Menu (menuTesting) ----
    fun showGroupsMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        val m = popup.menu
        val configFrag = currentConfigFragment()
        val group = configFrag?.currentGroup()

        m.add(0, 301, 0, R.string.grp_new_group)
        if (group != null) {
            m.add(0, 302, 1, R.string.grp_edit_group)
        }
        val testSub = m.addSubMenu(1, 310, 2, R.string.profiles_test)
        testSub.add(0, 311, 0, R.string.profiles_test_url)
        testSub.add(0, 312, 1, R.string.profiles_test_speed)
        testSub.add(0, 313, 2, R.string.service_check)
        testSub.add(0, 314, 3, R.string.profiles_test_ip)
        testSub.add(0, 315, 4, R.string.profiles_resolve_domains)
        testSub.add(0, 316, 5, R.string.profiles_test_stop)
        testSub.add(0, 317, 6, R.string.clear_traffic_statistics)

        val cleanSub = m.addSubMenu(1, 320, 3, R.string.profiles_remove)
        cleanSub.add(0, 321, 0, R.string.profiles_remove_duplicates)
        cleanSub.add(0, 322, 1, R.string.profiles_remove_unavailable)
        cleanSub.add(0, 323, 2, R.string.profiles_remove_invalid)
        cleanSub.add(0, 324, 3, R.string.profiles_remove_insecure)

        if (group != null && group.isSubscription) {
            m.add(2, 331, 4, R.string.profiles_update_subscription)
        }
        m.add(2, 332, 5, R.string.update_all_subscription)
        m.add(2, 333, 6, R.string.menu_group)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                301 -> activity.startActivity(Intent(activity, GroupSettingsActivity::class.java))
                302 -> group?.let {
                    activity.startActivity(
                        Intent(activity, GroupSettingsActivity::class.java)
                            .putExtra(GroupSettingsActivity.EXTRA_GROUP_ID, it.id)
                    )
                }
                311 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_test_url)
                312 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_test_speed)
                313 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_test_service)
                314 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_test_ip)
                315 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_resolve_domains)
                316 -> TestSessionClient.stop()
                317 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_clear_traffic_statistics)
                321 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_remove_duplicates)
                322 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_remove_unavailable)
                323 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_remove_invalid)
                324 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_remove_insecure)
                331 -> ensureServersShown()?.triggerGroupMenuAction(R.id.action_update_subscription)
                332 -> activity.displayFragmentWithId(R.id.nav_group)
                333 -> activity.displayFragmentWithId(R.id.nav_group)
            }
            true
        }
        popup.show()
    }

    // ---- 4. Routing Menu (menuRouting_Menu + Official Presets + Bypass Iran) ----
    fun showRoutingMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        val m = popup.menu
        val activeRoute = RouteManager.current()
        val allRoutes = RouteManager.all()

        m.add(0, 401, 0, R.string.desktop_settings_routing)
        m.add(0, 402, 1, R.string.desktop_route_edit_current)

        // Official zero-setup routing presets (including Bypass Iran, Bypass China, Bypass Russia, Default, Proxy presets)
        val presetsSub = m.addSubMenu(0, 410, 2, R.string.desktop_official_presets)
        OfficialRoutePresets.ALL.forEachIndexed { idx, spec ->
            val isActive = OfficialRoutePresets.matches(activeRoute, spec)
            val label = if (isActive) "✓ ${spec.displayName}" else spec.displayName
            presetsSub.add(0, 4100 + idx, idx, label)
        }

        // Exit through: Selected profile vs Cloudflare WARP
        val exitSub = m.addSubMenu(1, 420, 3, R.string.exit_through)
        val warpOn = DataStore.exitThrough == ExitThrough.WARP
        exitSub.add(1, 421, 0, R.string.desktop_exit_through_profile).apply {
            isCheckable = true
            isChecked = !warpOn
        }
        exitSub.add(1, 422, 1, R.string.desktop_exit_through_warp).apply {
            isCheckable = true
            isChecked = warpOn
        }
        exitSub.setGroupCheckable(1, true, true)

        val adblockItem = m.add(1, 403, 4, R.string.adblock_enable).apply {
            isCheckable = true
            isChecked = DataStore.adblockEnable
        }

        // Choose saved routing profile (matching Throne Desktop's Choose profile list)
        val maxDirect = 5
        val shownRoutes = if (allRoutes.size <= maxDirect) allRoutes else {
            val head = allRoutes.take(maxDirect - 1).toMutableList()
            if (head.none { it.id == activeRoute.id }) {
                head.add(activeRoute)
            }
            head
        }
        shownRoutes.forEachIndexed { idx, profile ->
            val label = profile.name.ifBlank { "#${profile.id}" }
            m.add(2, 4200 + idx, 10 + idx, label).apply {
                isCheckable = true
                isChecked = profile.id == activeRoute.id
            }
        }
        m.setGroupCheckable(2, true, true)

        m.add(3, 404, 50, R.string.route_tester)
        m.add(3, 405, 51, R.string.menu_route) // Manage all routing profiles

        popup.setOnMenuItemClickListener { item ->
            when {
                item.itemId == 401 -> activity.openDesktopSettings(SettingsFragment.TAB_ROUTING)
                item.itemId == 402 -> {
                    activity.startActivity(
                        Intent(activity, RouteProfileActivity::class.java)
                            .putExtra(RouteProfileActivity.EXTRA_PROFILE_ID, activeRoute.id)
                    )
                }
                item.itemId in 4100 until (4100 + OfficialRoutePresets.ALL.size) -> {
                    val spec = OfficialRoutePresets.ALL[item.itemId - 4100]
                    activateOfficialPreset(spec.id)
                }
                item.itemId == 421 -> {
                    DataStore.exitThrough = ExitThrough.SERVER
                    activity.needReload()
                    onControlsChanged()
                }
                item.itemId == 422 -> {
                    DataStore.exitThrough = ExitThrough.WARP
                    activity.needReload()
                    onControlsChanged()
                }
                item.itemId == 403 -> {
                    DataStore.adblockEnable = !adblockItem.isChecked
                    activity.needReload()
                    onControlsChanged()
                }
                item.itemId in 4200 until (4200 + shownRoutes.size) -> {
                    val chosen = shownRoutes[item.itemId - 4200]
                    switchToRouteProfile(chosen.id, chosen.name)
                }
                item.itemId == 404 -> {
                    activity.startActivity(Intent(activity, RouteTesterActivity::class.java))
                }
                item.itemId == 405 -> {
                    activity.displayFragmentWithId(R.id.nav_route)
                }
            }
            true
        }
        popup.show()
    }

    /** Quick routing preset picker dialog (opened from the route dropdown pill in the main top bar). */
    fun showQuickRoutingPresetPicker() {
        val active = RouteManager.current()
        val presets = OfficialRoutePresets.ALL
        val savedCustom = RouteManager.all().filter { p -> presets.none { OfficialRoutePresets.matches(p, it) } }

        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        for (spec in presets) {
            val mark = if (OfficialRoutePresets.matches(active, spec)) "✓ " else ""
            labels.add("$mark${spec.displayName}")
            actions.add { activateOfficialPreset(spec.id) }
        }
        for (custom in savedCustom) {
            val mark = if (custom.id == active.id) "✓ " else ""
            val tag = if (custom.is_raw) " [Raw]" else ""
            labels.add("$mark${custom.name.ifBlank { "#${custom.id}" }}$tag")
            actions.add { switchToRouteProfile(custom.id, custom.name) }
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.desktop_official_presets)
            .setItems(labels.toTypedArray()) { _, which ->
                actions.getOrNull(which)?.invoke()
            }
            .setNeutralButton(R.string.menu_route) { _, _ ->
                activity.displayFragmentWithId(R.id.nav_route)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun activateOfficialPreset(presetId: String) {
        runOnDefaultDispatcher {
            val profile = OfficialRoutePresets.activate(presetId)
            val kept = RouteQuickSwitch.switchTo(profile.id)
            onMainUi {
                onControlsChanged()
                activity.snackbar(RouteQuickSwitch.switchedMessage(activity, profile.name, kept)).show()
            }
        }
    }

    fun toggleBypassIran() {
        runOnDefaultDispatcher {
            val profile = OfficialRoutePresets.toggleBypassIran()
            val kept = RouteQuickSwitch.switchTo(profile.id)
            onMainUi {
                onControlsChanged()
                activity.snackbar(RouteQuickSwitch.switchedMessage(activity, profile.name, kept)).show()
            }
        }
    }

    private fun switchToRouteProfile(routeId: Long, name: String) {
        runOnDefaultDispatcher {
            val profile = RouteManager.get(routeId) ?: return@runOnDefaultDispatcher
            if (profile.is_raw) {
                val validation = io.nekohasekai.sagernet.renown.route.RawRouteValidator.validate(
                    rawJson = profile.raw_route,
                    defaultFinalTag = io.nekohasekai.sagernet.route.OutboundIds.toName(profile.default_outbound_id),
                    catalog = RouteManager.catalog(),
                    rulesetMirror = DataStore.rulesetMirror,
                )
                if (validation is io.nekohasekai.sagernet.renown.route.RawRouteValidator.ValidationResult.Incompatible) {
                    onMainUi {
                        MaterialAlertDialogBuilder(activity)
                            .setTitle(profile.name.ifBlank { activity.getString(R.string.menu_route) })
                            .setMessage(validation.summary(profile.name))
                            .setPositiveButton(android.R.string.ok, null)
                            .setNegativeButton("Switch to Default (Proxy)") { _, _ ->
                                activateOfficialPreset(OfficialRoutePresets.ID_DEFAULT)
                            }
                            .show()
                    }
                    return@runOnDefaultDispatcher
                }
            }
            val kept = RouteQuickSwitch.switchTo(routeId)
            onMainUi {
                onControlsChanged()
                activity.snackbar(RouteQuickSwitch.switchedMessage(activity, name, kept)).show()
            }
        }
    }

    // ---- 5. Tools Menu (menuTools) ----
    fun showToolsMenu(anchor: View) {
        val popup = PopupMenu(activity, anchor)
        val m = popup.menu
        m.add(0, 501, 0, R.string.command_palette)
        if (DataStore.apiDashboardEnabled) {
            m.add(0, 502, 1, R.string.menu_dashboard)
        }
        m.add(0, 503, 2, R.string.profiles_test_speed_current).apply {
            isEnabled = DataStore.serviceState.connected
        }
        m.add(1, 504, 3, R.string.menu_otp_manager)
        m.add(1, 505, 4, R.string.menu_traffic_history)
        m.add(2, 506, 5, R.string.menu_connections)
        m.add(2, 507, 6, R.string.menu_runtime_stats)
        m.add(2, 508, 7, R.string.menu_log)
        m.add(3, 509, 8, R.string.webdav_part_ip_lists)
        m.add(3, 510, 9, R.string.desktop_warp_finder)
        m.add(3, 511, 10, R.string.menu_tools)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                501 -> CommandPaletteDialog.show(activity)
                502 -> activity.displayFragmentWithId(R.id.nav_traffic)
                503 -> {
                    if (!TestSessionClient.startCurrent(TestSpec.KIND_SPEED)) {
                        activity.snackbar(R.string.profiles_test_busy).show()
                    } else {
                        ProfileTests.showTestedColumnOfRunning(TestSpec.KIND_SPEED)
                    }
                }
                504 -> activity.displayFragmentWithId(R.id.nav_otp_manager)
                505 -> activity.displayFragmentWithId(R.id.nav_traffic_history)
                506 -> activity.displayFragmentWithId(R.id.nav_connections)
                507 -> activity.displayFragmentWithId(R.id.nav_runtime_stats)
                508 -> activity.displayFragmentWithId(R.id.nav_logcat)
                509 -> activity.startActivity(Intent(activity, IpListsActivity::class.java))
                510 -> activity.startActivity(Intent(activity, WarpFinderActivity::class.java))
                511 -> activity.displayFragmentWithId(R.id.nav_tools)
            }
            true
        }
        popup.show()
    }

    private fun currentConfigFragment(): ConfigurationFragment? =
        activity.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment

    private fun ensureServersShown(): ConfigurationFragment? {
        val current = currentConfigFragment()
        if (current != null) return current
        activity.displayFragmentWithId(R.id.nav_configuration)
        activity.supportFragmentManager.executePendingTransactions()
        return currentConfigFragment()
    }

    private fun onMainUi(block: () -> Unit) {
        runOnMainDispatcher {
            if (!activity.isFinishing && !activity.isDestroyed) block()
        }
    }
}
