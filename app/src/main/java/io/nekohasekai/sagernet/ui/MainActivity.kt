package io.nekohasekai.sagernet.ui

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.RemoteException
import android.os.SystemClock
import android.text.format.Formatter
import android.view.KeyEvent
import android.view.View
import android.widget.CheckBox
import android.widget.TextView
import androidx.activity.addCallback
import androidx.annotation.IdRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceDataStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.aidl.TrafficDataBatch
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.bg.VpnAuthClient
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.database.SettingsMapper
import io.nekohasekai.sagernet.database.SettingsRegistry
import io.nekohasekai.sagernet.database.backup.BackupEntry
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.databinding.LayoutMainBinding
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.alert
import io.nekohasekai.sagernet.ktx.isPreview
import io.nekohasekai.sagernet.ktx.launchCustomTab
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import io.nekohasekai.sagernet.outbound.config.ExitThrough
import io.nekohasekai.sagernet.outbound.`import`.ProfileImport
import io.nekohasekai.sagernet.renown.connections.ConnectionsFragment
import io.nekohasekai.sagernet.renown.desktop.DesktopMenuController
import io.nekohasekai.sagernet.renown.desktop.DesktopMonitoringPanel
import io.nekohasekai.sagernet.renown.desktop.DesktopStartStopButton
import io.nekohasekai.sagernet.renown.otp.OtpManagerFragment
import io.nekohasekai.sagernet.renown.route.OfficialRoutePresets
import io.nekohasekai.sagernet.renown.stats.RuntimeStatsFragment
import io.nekohasekai.sagernet.renown.stats.TrafficHistoryFragment
import io.nekohasekai.sagernet.ui.route.RouteImports
import io.nekohasekai.sagernet.ui.settings.DnsSettingsFragment
import io.nekohasekai.sagernet.ui.settings.XrayGeoSettingsFragment
import io.nekohasekai.sagernet.utils.AppShortcuts
import io.nekohasekai.sagernet.utils.PlatformNotifications
import io.nekohasekai.sagernet.utils.WifiStateAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Throne Desktop-inspired main window for Renown on Android.
 *
 * Hosts:
 * - 5-menu Desktop Top Bar (Program, Settings, Groups, Routing, Tools) + square StartStopButton
 * - Compact connection & routing controls (Tun mode, Local proxy, 1-tap Bypass Iran, Route preset, WARP, AdBlock)
 * - Group tabs & desktop Server Table (ConfigurationFragment) or sub-screens (Settings, Routes, Groups, About)
 * - Integrated collapsible & resizable Monitoring Panel (Logs, Connections, Traffic Graph, Runtime Stats, Traffic History)
 * - Docked 3-column Desktop Status Bar (running profile/ping, inbound/route, live Proxy+Direct speeds)
 */
class MainActivity : ThemedActivity(),
    SagerConnection.Callback,
    OnPreferenceDataStoreChangeListener {

    companion object {
        /** Texts to import (the QR scanner): URLs and deep links one by one, the rest as one import. */
        const val EXTRA_IMPORT_TEXTS = "importTexts"
    }

    lateinit var binding: LayoutMainBinding
    private var currentMainFragment: ToolbarFragment? = null

    private lateinit var desktopMenu: DesktopMenuController
    private lateinit var monitoringPanel: DesktopMonitoringPanel
    private lateinit var startStopButton: DesktopStartStopButton
    private lateinit var cbTunMode: CheckBox
    private lateinit var cbProxyMode: CheckBox
    private lateinit var btnBypassIran: TextView
    private lateinit var btnRoutePicker: TextView
    private lateinit var cbWarpMode: CheckBox
    private lateinit var cbAdblockMode: CheckBox
    private lateinit var statusRunning: TextView
    private lateinit var statusInbound: TextView
    private lateinit var statusSpeed: TextView
    private lateinit var subscreenBar: View
    private lateinit var subscreenTitle: TextView

    private var syncingControls = false
    private var lastPingMs: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MessageStore.setCurrentActivity(this)

        binding = LayoutMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Apply top & bottom system bar insets cleanly to the desktop chrome
        val topBar = binding.root.findViewById<View>(R.id.desktop_topbar)
        val statusBar = binding.root.findViewById<View>(R.id.desktop_status_bar)
        val initialTopPad = topBar.paddingTop
        val initialBottomPad = statusBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.updatePadding(top = initialTopPad + sysBars.top)
            statusBar.updatePadding(bottom = initialBottomPad + sysBars.bottom)
            insets
        }

        desktopMenu = DesktopMenuController(this) { syncDesktopControls() }
        monitoringPanel = DesktopMonitoringPanel(
            activity = this,
            root = binding.root.findViewById(R.id.monitoring_panel_root),
            scope = lifecycleScope,
        )

        bindDesktopChrome()

        if (savedInstanceState == null) {
            displayFragmentWithId(R.id.nav_configuration)
        } else {
            currentMainFragment =
                supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
            syncSubscreenBar(currentMainFragment)
        }

        onBackPressedDispatcher.addCallback {
            if (supportFragmentManager.findFragmentById(R.id.fragment_holder) is ConfigurationFragment) {
                moveTaskToBack(true)
            } else {
                displayFragmentWithId(R.id.nav_configuration)
            }
        }

        changeState(BaseService.State.Idle, animate = false)
        syncDesktopControls()
        connection.connect(this, this)
        DataStore.configurationStore.registerChangeListener(this)

        if (savedInstanceState == null) intent?.let(::handleImportIntent)
        SubscriptionReportDialog.observe(this)

        if (savedInstanceState == null) {
            firstStart.start()
            if (intent?.getBooleanExtra(PlatformNotifications.EXTRA_WIFI_PERMISSION, false) == true) wifiFlow.run()
        }
        runOnDefaultDispatcher { AppShortcuts.publish(applicationContext) }

        if (isPreview && DataStore.previewHintDismissedVersion != BuildConfig.VERSION_NAME) {
            MaterialAlertDialogBuilder(this)
                .setTitle(BuildConfig.VERSION_NAME)
                .setMessage(R.string.preview_version_hint)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.preview_hint_dont_show_again) { _, _ ->
                    DataStore.previewHintDismissedVersion = BuildConfig.VERSION_NAME
                }
                .show()
        }
    }

    private fun bindDesktopChrome() {
        val root = binding.root
        startStopButton = root.findViewById(R.id.btn_start_stop)
        cbTunMode = root.findViewById(R.id.cb_tun_mode)
        cbProxyMode = root.findViewById(R.id.cb_proxy_mode)
        btnBypassIran = root.findViewById(R.id.btn_bypass_iran)
        btnRoutePicker = root.findViewById(R.id.btn_route_picker)
        cbWarpMode = root.findViewById(R.id.cb_warp_mode)
        cbAdblockMode = root.findViewById(R.id.cb_adblock_mode)
        statusRunning = root.findViewById(R.id.status_running)
        statusInbound = root.findViewById(R.id.status_inbound)
        statusSpeed = root.findViewById(R.id.status_speed)
        subscreenBar = root.findViewById(R.id.desktop_subscreen_bar)
        subscreenTitle = root.findViewById(R.id.subscreen_title)

        // 5 Throne Desktop top-bar menus
        root.findViewById<View>(R.id.btn_menu_program).setOnClickListener { desktopMenu.showProgramMenu(it) }
        root.findViewById<View>(R.id.btn_menu_settings).setOnClickListener { desktopMenu.showSettingsMenu(it) }
        root.findViewById<View>(R.id.btn_menu_groups).setOnClickListener { desktopMenu.showGroupsMenu(it) }
        root.findViewById<View>(R.id.btn_menu_routing).setOnClickListener { desktopMenu.showRoutingMenu(it) }
        root.findViewById<View>(R.id.btn_menu_tools).setOnClickListener { desktopMenu.showToolsMenu(it) }

        startStopButton.setOnClickListener { toggleService() }

        root.findViewById<View>(R.id.btn_back_to_servers).setOnClickListener {
            displayFragmentWithId(R.id.nav_configuration)
        }

        // Tun mode / Local proxy checkboxes (mutually exclusive Android modes matching Windows Tun + System Proxy)
        cbTunMode.setOnCheckedChangeListener { _, isChecked ->
            if (syncingControls) return@setOnCheckedChangeListener
            val targetMode = if (isChecked) Key.MODE_VPN else Key.MODE_PROXY
            if (DataStore.serviceMode != targetMode) {
                DataStore.serviceMode = targetMode
                syncDesktopControls()
                if (DataStore.serviceState.canStop) SagerNet.reloadService()
            } else {
                syncDesktopControls()
            }
        }
        cbProxyMode.setOnCheckedChangeListener { _, isChecked ->
            if (syncingControls) return@setOnCheckedChangeListener
            val targetMode = if (isChecked) Key.MODE_PROXY else Key.MODE_VPN
            if (DataStore.serviceMode != targetMode) {
                DataStore.serviceMode = targetMode
                syncDesktopControls()
                if (DataStore.serviceState.canStop) SagerNet.reloadService()
            } else {
                syncDesktopControls()
            }
        }

        // Dedicated 1-tap Bypass Iran toggle (Section 8)
        btnBypassIran.setOnClickListener {
            desktopMenu.toggleBypassIran()
        }
        btnBypassIran.setOnLongClickListener {
            desktopMenu.showQuickRoutingPresetPicker()
            true
        }

        // Official & custom routing profile dropdown picker
        btnRoutePicker.setOnClickListener {
            desktopMenu.showQuickRoutingPresetPicker()
        }

        // WARP toggle
        cbWarpMode.setOnCheckedChangeListener { _, isChecked ->
            if (syncingControls) return@setOnCheckedChangeListener
            val next = if (isChecked) ExitThrough.WARP else ExitThrough.SERVER
            if (DataStore.exitThrough != next) {
                DataStore.exitThrough = next
                needReload()
                syncDesktopControls()
            }
        }

        // AdBlock toggle
        cbAdblockMode.setOnCheckedChangeListener { _, isChecked ->
            if (syncingControls) return@setOnCheckedChangeListener
            if (DataStore.adblockEnable != isChecked) {
                DataStore.adblockEnable = isChecked
                needReload()
                syncDesktopControls()
            }
        }

        // Status bar interactions (matching Throne Desktop label_running / label_inbound)
        statusRunning.setOnClickListener {
            if (DataStore.serviceState.connected) {
                runStatusBarLatencyTest()
            } else {
                toggleService()
            }
        }
        statusInbound.setOnClickListener {
            desktopMenu.showQuickRoutingPresetPicker()
        }
    }

    fun syncDesktopControls() {
        lifecycleScope.launch {
            val (routeName, bypassIranActive, runningLabel, inboundLabel) = withContext(Dispatchers.IO) {
                val route = runCatching { RouteManager.current() }.getOrNull()
                val rName = route?.name?.ifBlank { "Default" } ?: "Default"
                val isIr = OfficialRoutePresets.isBypassIran(route)
                val profile = runCatching { SagerDatabase.proxyDao.getById(DataStore.selectedProxy) }.getOrNull()
                val group = profile?.let { runCatching { SagerDatabase.groupDao.getById(it.groupId) }.getOrNull() }
                val runningStr = when (DataStore.serviceState) {
                    BaseService.State.Connected -> {
                        val g = group?.displayName()?.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: ""
                        val p = profile?.displayName()?.ifBlank { "Profile" } ?: "Connected"
                        val ping = lastPingMs?.let { " · ${it}ms" } ?: ""
                        "$g$p$ping"
                    }
                    BaseService.State.Connecting -> getString(R.string.connecting)
                    BaseService.State.Stopping -> getString(R.string.stopping)
                    else -> {
                        val p = profile?.displayName()?.takeIf { it.isNotBlank() }
                        if (p != null) "${getString(R.string.desktop_status_not_running)} · $p"
                        else getString(R.string.desktop_status_not_running)
                    }
                }
                val inbound = if (DataStore.mixedInboundDisabled) {
                    "Mixed: Off"
                } else {
                    "Mixed: ${DataStore.inboundAddress.ifBlank { "127.0.0.1" }}:${DataStore.inboundSocksPort}"
                }
                val inbStr = "$inbound\nRoute: $rName"
                Quad(rName, isIr, runningStr, inbStr)
            }

            syncingControls = true
            val isVpn = DataStore.serviceMode == Key.MODE_VPN
            cbTunMode.isChecked = isVpn
            cbProxyMode.isChecked = !isVpn
            cbWarpMode.isChecked = DataStore.exitThrough == ExitThrough.WARP
            cbAdblockMode.isChecked = DataStore.adblockEnable

            btnBypassIran.text = getString(
                if (bypassIranActive) R.string.desktop_bypass_iran_on else R.string.desktop_bypass_iran
            )
            btnBypassIran.setBackgroundResource(
                if (bypassIranActive) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill
            )
            btnRoutePicker.text = "${getString(R.string.desktop_route_badge, routeName)} ▾"
            btnRoutePicker.setBackgroundResource(
                if (!routeName.equals("Default", ignoreCase = true)) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill
            )
            statusRunning.text = runningLabel
            statusInbound.text = inboundLabel
            startStopButton.refreshModeRing()
            syncingControls = false
        }
    }

    private fun runStatusBarLatencyTest() {
        val service = connection.service ?: return
        statusRunning.text = getString(R.string.connection_test_testing)
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { service.urlTest() } }
            res.onSuccess { ms ->
                lastPingMs = ms
                snackbar(getString(R.string.connection_test_available, ms)).show()
            }.onFailure { err ->
                lastPingMs = null
                snackbar(err.readableMessage).show()
            }
            syncDesktopControls()
        }
    }

    override fun onResume() {
        super.onResume()
        MessageStore.setCurrentActivity(this)
        DataStore.serviceError.takeIf { it.isNotEmpty() }?.let(::showServiceError)
        syncDesktopControls()
        monitoringPanel.refreshNow()

        if (DataStore.hideFromRecentApps) {
            applyHideFromRecentApps(DataStore.hideFromRecentApps)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        val restoredFragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        if (restoredFragment != null && restoredFragment !== currentMainFragment) {
            currentMainFragment = restoredFragment
            syncSubscreenBar(restoredFragment)
        }
    }

    fun applyHideFromRecentApps(hide: Boolean) {
        try {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val tasks = activityManager.appTasks
            if (tasks.isNotEmpty()) {
                tasks[0].setExcludeFromRecents(hide)
            }
        } catch (e: Exception) {
            Logs.w("Failed to set excludeFromRecents: ${e.message}")
        }
    }

    /** Preserved for compatibility with CoreSettingsScreens.kt when toggling API dashboard. */
    fun refreshNavMenu(@Suppress("UNUSED_PARAMETER") dashboard: Boolean) {
        syncDesktopControls()
    }

    /** Open Desktop Settings directly to one of Throne Desktop's 5 dialog tabs. */
    fun openDesktopSettings(tabIndex: Int) {
        displayFragment(SettingsFragment.forDesktopTab(tabIndex))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(PlatformNotifications.EXTRA_WIFI_PERMISSION, false)) {
            wifiFlow.run()
            return
        }
        handleImportIntent(intent)
    }

    private fun handleImportIntent(intent: Intent) {
        intent.getStringArrayListExtra(EXTRA_IMPORT_TEXTS)?.let {
            SubscribeFlows.importTexts(this, it)
            return
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> openLink(intent.data ?: return)
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (stream != null) {
                    openFile(stream)
                } else {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { SubscribeFlows.importText(this, it) }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val streams = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                if (streams.size == 1) openFile(streams[0]) else SubscribeFlows.importUris(this, streams)
            }
        }
    }

    private fun openLink(uri: Uri) {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "content" || scheme == "file") return openFile(uri)
        val link = uri.toString()
        if (SubscribeFlows.subscribeLink(link) != null) displayFragmentWithId(R.id.nav_group)
        if (scheme == "clash" || scheme == "throne" && !uri.host.equals("add", ignoreCase = true)) {
            SubscribeFlows.importText(this, link)
        } else {
            runOnDefaultDispatcher { importProfile(uri) }
        }
    }

    private fun openFile(uri: Uri) {
        runOnDefaultDispatcher {
            if (!BackupEntry.open(this@MainActivity, uri)) SubscribeFlows.importUris(this@MainActivity, listOf(uri))
        }
    }

    fun importRouteLink(text: String) {
        RouteImports.importLink(this, text) { displayFragmentWithId(R.id.nav_route) }
    }

    fun openSettingsScreen(fragmentClass: String, title: CharSequence) {
        displayFragment(SettingsFragment.forScreen(fragmentClass, title))
    }

    fun urlTest(): Int {
        if (!DataStore.serviceState.connected || connection.service == null) {
            error("not started")
        }
        return connection.service!!.urlTest()
    }

    suspend fun importProfile(uri: Uri) {
        val link = uri.toString()
        val result = try {
            ProfileImport.parse(link, SettingsMapper.xrayVlessPreference(), SettingsMapper.buildContext())
        } catch (e: Exception) {
            onMainDispatcher { alert(e.readableMessage).show() }
            return
        }
        for (message in result.messages) Logs.w(message)
        val profile = result.outbounds.firstOrNull()
        if (profile == null) {
            val report = result.report()
            onMainDispatcher {
                if (report.hasProblems()) {
                    SubscriptionReportDialog.show(this@MainActivity, getString(R.string.validation_import_title), report.text())
                } else {
                    alert(getString(R.string.no_proxies_found)).show()
                }
            }
            return
        }

        onMainDispatcher {
            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.profile_import)
                .setMessage(getString(R.string.profile_import_message, profile.displayName()))
                .setPositiveButton(R.string.yes) { _, _ ->
                    displayFragmentWithId(R.id.nav_configuration)
                    SubscribeFlows.importText(this@MainActivity, link)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    @SuppressLint("CommitTransaction")
    fun displayFragment(fragment: ToolbarFragment) {
        currentMainFragment = fragment
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_holder, fragment)
            .commitAllowingStateLoss()
        syncSubscreenBar(fragment)
    }

    private fun syncSubscreenBar(fragment: ToolbarFragment?) {
        val onServers = fragment is ConfigurationFragment
        subscreenBar.isVisible = !onServers
        monitoringPanel.setVisible(onServers)
        if (!onServers) {
            subscreenTitle.text = when (fragment) {
                is SettingsFragment -> getString(R.string.settings)
                is RouteFragment -> getString(R.string.menu_route)
                is GroupFragment -> getString(R.string.menu_group)
                is AboutFragment -> getString(R.string.menu_about)
                is ConnectionsFragment -> getString(R.string.menu_connections)
                is RuntimeStatsFragment -> getString(R.string.menu_runtime_stats)
                is TrafficHistoryFragment -> getString(R.string.menu_traffic_history)
                is OtpManagerFragment -> getString(R.string.menu_otp_manager)
                is LogcatFragment -> getString(R.string.menu_log)
                is DashboardFragment -> getString(R.string.menu_dashboard)
                is ToolsFragment -> getString(R.string.menu_tools)
                else -> ""
            }
        }
    }

    private fun refreshConfigurationProfileState() {
        val fragment = currentMainFragment
            ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)
        (fragment as? ConfigurationFragment)?.refreshProfileState()
    }

    /** Preserved no-op hook for ProfileListFragment scroll callback (status bar stays docked on desktop). */
    fun driveBottomBar(@Suppress("UNUSED_PARAMETER") scrollDy: Int) = Unit

    fun displayFragmentWithId(@IdRes id: Int): Boolean {
        when (id) {
            R.id.nav_configuration -> displayFragment(ConfigurationFragment())
            R.id.nav_group -> displayFragment(GroupFragment())
            R.id.nav_route -> displayFragment(RouteFragment())
            R.id.nav_settings -> displayFragment(SettingsFragment())
            R.id.nav_connections -> displayFragment(ConnectionsFragment())
            R.id.nav_runtime_stats -> displayFragment(RuntimeStatsFragment())
            R.id.nav_traffic_history -> displayFragment(TrafficHistoryFragment())
            R.id.nav_otp_manager -> displayFragment(OtpManagerFragment())
            R.id.nav_traffic -> displayFragment(DashboardFragment())
            R.id.nav_tools -> displayFragment(ToolsFragment())
            R.id.nav_logcat -> displayFragment(LogcatFragment())
            R.id.nav_live_graphs -> displayFragment(LiveGraphsFragment())
            R.id.nav_faq -> {
                launchCustomTab("https://github.com/lvlahti/Renown/tree/main/docs")
                return false
            }
            R.id.nav_about -> displayFragment(AboutFragment())
            else -> return false
        }
        return true
    }

    private fun changeState(
        state: BaseService.State,
        msg: String? = null,
        @Suppress("UNUSED_PARAMETER") animate: Boolean = false,
    ) {
        val previousState = DataStore.serviceState
        DataStore.serviceState = state
        if (state == BaseService.State.Connected && previousState != BaseService.State.Connected) {
            RuntimeStatsFragment.connectedSinceElapsedMs = SystemClock.elapsedRealtime()
            lastPingMs = null
        } else if (!state.connected && state != BaseService.State.Connecting) {
            RuntimeStatsFragment.connectedSinceElapsedMs = 0L
            lastPingMs = null
            statusSpeed.text = "Proxy: 0 B/s\nDirect: 0 B/s"
        }
        refreshConfigurationProfileState()
        when (val fragment = currentMainFragment ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)) {
            is RouteFragment -> fragment.onServiceStateChanged()
            is DashboardFragment -> fragment.onServiceStateChanged()
        }

        startStopButton.setServiceState(state)
        syncDesktopControls()
        monitoringPanel.refreshNow()

        if (state == BaseService.State.Connecting) errorBar?.dismiss()
        if (msg == null) return
        if (msg == DataStore.serviceError) showServiceError(msg) else snackbar(getString(R.string.vpn_error, msg)).show()
    }

    private var errorBar: Snackbar? = null
    private var errorShown = ""

    private fun showServiceError(message: String) {
        if (errorBar?.isShownOrQueued == true && errorShown == message) return
        errorShown = message
        val bar = snackbar(message).setDuration(Snackbar.LENGTH_INDEFINITE)
        if (DataStore.serviceErrorDns) {
            bar.setAction(R.string.settings_dns) {
                openSettingsScreen(DnsSettingsFragment::class.java.name, getString(R.string.settings_dns))
            }
        } else if (DataStore.serviceErrorGeo) {
            bar.setAction(R.string.xray_geo_assets_action) {
                openSettingsScreen(XrayGeoSettingsFragment::class.java.name, getString(R.string.xray_geo_assets))
            }
        } else if (DataStore.serviceErrorRuleSets) {
            bar.setAction(R.string.rule_set_deferred_action) { confirmStartWithoutRuleSets() }
        } else {
            bar.setAction(R.string.menu_log) {
                if (currentMainFragment is ConfigurationFragment) {
                    monitoringPanel.selectTab(DesktopMonitoringPanel.TAB_LOGS)
                } else {
                    displayFragmentWithId(R.id.nav_logcat)
                }
            }
        }
        errorBar = bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar, event: Int) {
                if (event == DISMISS_EVENT_SWIPE || event == DISMISS_EVENT_ACTION) {
                    DataStore.serviceError = ""
                    DataStore.serviceErrorDns = false
                    DataStore.serviceErrorGeo = false
                    DataStore.serviceErrorRuleSets = false
                }
            }
        }).also { it.show() }
    }

    private fun confirmStartWithoutRuleSets() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rule_set_deferred_title)
            .setMessage(R.string.rule_set_deferred_message)
            .setPositiveButton(R.string.connect) { _, _ ->
                if (DataStore.serviceState.canStop) return@setPositiveButton
                DataStore.startWithoutRuleSets = System.currentTimeMillis()
                startFromUi()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun showGroup(id: Long) {
        (supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment)?.showGroup(id)
    }

    override fun snackbarInternal(text: CharSequence): Snackbar =
        Snackbar.make(binding.coordinator, text, Snackbar.LENGTH_LONG)

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        changeState(state, msg, true)
    }

    val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)
    override fun onServiceConnected(service: ISagerNetService) = changeState(
        try {
            BaseService.State.values()[service.state]
        } catch (_: RemoteException) {
            BaseService.State.Idle
        }
    )

    override fun onServiceDisconnected() = changeState(BaseService.State.Idle)
    override fun onBinderDied() {
        connection.disconnect(this)
        connection.connect(this, this)
    }

    private val connect = registerForActivityResult(VpnRequestActivity.StartService()) {
        if (it) snackbar(R.string.vpn_permission_denied).show()
    }

    private val firstStart = FirstStartPrompts(this)
    private val wifiFlow = WifiPermissionFlow(this)

    fun toggleService() {
        if (DataStore.serviceState.canStop) SagerNet.stopService() else startFromUi()
    }

    private fun startFromUi() {
        if (DataStore.wifiPermissionAsked || WifiStateAccess.status(this) == WifiStateAccess.Status.OK) {
            return launchConnect()
        }
        lifecycleScope.launch {
            val usesWifi = withContext(Dispatchers.IO) {
                runCatching {
                    val groupId = ProfileManager.getProfile(DataStore.selectedProxy)?.groupId ?: -1L
                    RouteManager.routeFor(groupId).rules.any { rule ->
                        !rule.disabled && (rule.wifi_ssid.any { it.isNotBlank() } || rule.wifi_bssid.any { it.isNotBlank() })
                    }
                }.getOrDefault(false)
            }
            if (usesWifi) {
                DataStore.wifiPermissionAsked = true
                wifiFlow.run { launchConnect() }
            } else {
                launchConnect()
            }
        }
    }

    private fun launchConnect() {
        try {
            connect.launch(null)
        } catch (_: ActivityNotFoundException) {
            VpnRequestActivity.showConsentUnavailable(this)
        } catch (_: SecurityException) {
            VpnRequestActivity.showConsentUnavailable(this)
        }
    }

    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        val pUp = Formatter.formatShortFileSize(this, stats.txRateProxy)
        val pDn = Formatter.formatShortFileSize(this, stats.rxRateProxy)
        val dUp = Formatter.formatShortFileSize(this, stats.txRateDirect)
        val dDn = Formatter.formatShortFileSize(this, stats.rxRateDirect)
        statusSpeed.text = "Proxy: ↑$pUp ↓$pDn\nDirect: ↑$dUp ↓$dDn"
        monitoringPanel.pushLiveSpeed(stats.rxRateProxy, stats.txRateProxy, stats.rxRateDirect, stats.txRateDirect)
    }

    override suspend fun cbTrafficUpdate(data: TrafficDataBatch) {
        ProfileManager.postUpdate(data.items)
    }

    override fun cbVpnAuthUpdate() {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) promptVpnSignIn()
    }

    private fun promptVpnSignIn() {
        val challenge = VpnAuthClient.unprompted() ?: return
        VpnAuthClient.markPrompted(challenge)
        startActivity(VpnAuthActivity.intent(this, challenge.tag))
    }

    override fun cbSelectorUpdate(id: Long) {
        val old = DataStore.selectedProxy
        DataStore.selectedProxy = id
        DataStore.currentProfile = id
        refreshConfigurationProfileState()
        syncDesktopControls()
        runOnDefaultDispatcher {
            ProfileManager.postUpdate(old, true)
            ProfileManager.postUpdate(id, true)
        }
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        when (key) {
            Key.SERVICE_MODE -> {
                onBinderDied()
                syncDesktopControls()
            }
            SettingsRegistry.CURRENT_ROUTE_ID.key,
            SettingsRegistry.ADBLOCK_ENABLE.key,
            SettingsRegistry.EXIT_THROUGH.key -> syncDesktopControls()
            Key.PROXY_APPS, Key.BYPASS_MODE, Key.INDIVIDUAL,
            SettingsRegistry.CUSTOM_INBOUND.key, SettingsRegistry.DNS_OBJECT.key -> {
                if (DataStore.serviceState.canStop) {
                    snackbar(getString(R.string.need_reload)).setAction(R.string.apply) {
                        SagerNet.reloadService()
                    }.show()
                }
            }
        }
    }

    override fun onStart() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND)
        super.onStart()
        promptVpnSignIn()
        monitoringPanel.startPolling()
    }

    override fun onStop() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_BACKGROUND)
        monitoringPanel.stopPolling()
        super.onStop()
    }

    override fun onDestroy() {
        monitoringPanel.stopPolling()
        super.onDestroy()
        DataStore.configurationStore.unregisterChangeListener(this)
        connection.disconnect(this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && SagerNet.isTv) {
            toggleService()
            return true
        }
        if (super.onKeyDown(keyCode, event)) return true
        val fragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        return fragment != null && fragment.onKeyDown(keyCode, event)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
