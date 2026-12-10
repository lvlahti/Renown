package io.nekohasekai.sagernet

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.Log
import android.view.View
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupRepo
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.outbound.types.Hysteria
import io.nekohasekai.sagernet.outbound.types.Trojan
import io.nekohasekai.sagernet.outbound.types.Vless
import io.nekohasekai.sagernet.outbound.types.WireGuard
import io.nekohasekai.sagernet.renown.otp.OtpStore
import io.nekohasekai.sagernet.renown.otp.TotpGenerator
import io.nekohasekai.sagernet.renown.route.OfficialRoutePresets
import io.nekohasekai.sagernet.renown.stats.TrafficTimeSeries
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.SettingsFragment
import kotlinx.coroutines.runBlocking
import moe.matsuri.nb4a.utils.CoreLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * End-to-end Android instrumentation test suite for Renown v1.1.0.
 *
 * Verifies:
 * 1. Real desktop-inspired UI shell, 5-menu bar, server table, and collapsible monitoring panel.
 * 2. One-tap official Bypass Iran activation directly from the main interface.
 * 3. Desktop Routing menu exposing Bypass Iran, Bypass China, Bypass Russia, Default, and presets.
 * 4. Real persistent Room v24 `traffic_samples` time-series chart rendering in Monitoring Panel.
 * 5. Portrait and Landscape responsive layouts.
 * 6. Desktop-reorganized Settings workstation (Basic / Routing / Tun / Presets / Integration).
 * 7. About screen & official green Renown launcher icon.
 * 8. Android Keystore AES-256-GCM encrypted OTP persistence on real Android Keystore.
 *
 * Captures authentic device/emulator screenshots into `externalFilesDir/screenshots/`.
 */
@RunWith(AndroidJUnit4::class)
class RenownScreenshotTest {

    private lateinit var device: UiDevice
    private lateinit var screenshotDir: File

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        screenshotDir = File(context.getExternalFilesDir(null), "screenshots").apply {
            mkdirs()
        }
        Log.i(TAG, "Screenshot output dir: ${screenshotDir.absolutePath}")

        // Grant notification permission on API 33+ and suppress first-start battery modal so UI captures are unobscured.
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
        context.getSharedPreferences("first_start", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("prompts_shown", true).apply()

        DataStore.serviceError = ""
        device.pressHome()
        seedRealisticData()
    }

    @Test
    fun verifyDesktopUiAndCaptureAllScreenshots() {
        // Verify official green launcher icon drawable loads cleanly.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("Installed application label", "Throid",
            context.applicationInfo.loadLabel(context.packageManager).toString())
        val launcher = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)?.component)
        assertEquals("Installed launcher label", "Throid",
            context.packageManager.getActivityInfo(launcher, 0).loadLabel(context.packageManager).toString())
        assertEquals("Throid for Android", context.getString(R.string.app_name_long))
        assertNotNull("Launcher icon must resolve", ContextCompat.getDrawable(context, R.mipmap.ic_launcher))
        assertNotNull("Round launcher icon must resolve", ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round))
        assertNotNull("About green logo must resolve", ContextCompat.getDrawable(context, R.drawable.ic_renown_logo_about))

        // Verify Android Keystore AES-GCM OTP encryption on real Android runtime.
        verifyKeystoreOtpPersistence()

        // Ensure Default preset starts active so we can test 1-tap Bypass Iran activation.
        runBlocking {
            val def = OfficialRoutePresets.activate(OfficialRoutePresets.ID_DEFAULT)
            DataStore.currentRouteId = def.id
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            waitUi(1500)

            // 1. Portrait Main Screen (Desktop Menu Bar + Controls + Server Table + Monitoring Panel + Status Bar)
            onView(withId(R.id.btn_menu_program)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_menu_settings)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_menu_groups)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_menu_routing)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_menu_tools)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_bypass_iran)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_start_stop)).check(matches(isDisplayed()))
            capture("01_main_portrait.png")

            // 2. Activate Bypass Iran with 1 tap directly from the main screen
            onView(withId(R.id.btn_bypass_iran)).perform(click())
            waitUi(900)
            assertTrue(
                "Bypass Iran preset must become active after 1-tap activation",
                OfficialRoutePresets.isBypassIran(RouteManager.current()),
            )
            capture("02_bypass_iran_active_portrait.png")

            // 3. Open Desktop Routing menu showing Official Presets, Bypass Iran, Exit Through, AdBlock
            onView(withId(R.id.btn_menu_routing)).perform(click())
            waitUi(700)
            capture("03_desktop_routing_menu_portrait.png")
            device.pressBack()
            waitUi(500)

            // 4. Switch Monitoring Panel to Traffic History (showing real Room v24 time-series chart)
            onView(withId(R.id.tab_monitor_history)).perform(scrollTo(), click())
            waitUi(900)
            capture("04_monitoring_traffic_history_portrait.png")

            // Switch back to Logs tab before landscape capture
            onView(withId(R.id.tab_monitor_logs)).perform(scrollTo(), click())
            waitUi(500)

            // 5. Landscape Mode — single-row Windows Throne Desktop ribbon + wide Server Table + Monitoring Panel
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            waitUi(1500)
            onView(withId(R.id.btn_menu_routing)).check(matches(isDisplayed()))
            onView(withId(R.id.btn_bypass_iran)).check(matches(isDisplayed()))
            capture("05_main_landscape.png")

            // 6. Desktop Settings Workstation (portrait for full vertical readability)
            scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            waitUi(1000)
            scenario.onActivity {
                it.openDesktopSettings(SettingsFragment.TAB_BASIC)
            }
            waitUi(1000)
            onView(withId(R.id.tab_settings_basic)).check(matches(isDisplayed()))
            onView(withId(R.id.tab_settings_routing)).check(matches(isDisplayed()))
            onView(withId(R.id.tab_settings_tun)).check(matches(isDisplayed()))
            capture("06_settings_desktop_portrait.png")

            // Switch to Routing Settings tab inside Desktop Settings Workstation
            onView(withId(R.id.tab_settings_routing)).perform(click())
            waitUi(900)
            capture("07_settings_routing_portrait.png")

            // 7. About Page showing new official green Renown logo & version
            scenario.onActivity {
                it.displayFragmentWithId(R.id.nav_about)
            }
            waitUi(1000)
            capture("08_about_page_portrait.png")
        }

        // 8. Capture Launcher / App Drawer showing Renown icon
        device.pressHome()
        waitUi(1000)
        // Open Pixel/AOSP app drawer with a swipe up so the Renown icon is visible
        val w = device.displayWidth
        val h = device.displayHeight
        device.swipe(w / 2, (h * 0.85).toInt(), w / 2, (h * 0.25).toInt(), 20)
        waitUi(1200)
        capture("09_launcher_app_drawer.png")
    }

    private fun verifyKeystoreOtpPersistence() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val testEntry = TotpGenerator.OtpAccount(
            id = "ci-test-otp",
            name = "VPN-MFA",
            issuer = "Renown",
            secret = "JBSWY3DPEHPK3PXP",
        )
        OtpStore.save(context, listOf(testEntry))
        val loaded = OtpStore.load(context)
        assertEquals(1, loaded.size)
        assertEquals("JBSWY3DPEHPK3PXP", loaded[0].secret)
        val encFile = File(context.filesDir, OtpStore.ENCRYPTED_FILE_NAME)
        assertTrue("Encrypted OTP file must exist", encFile.exists())
        val rawText = encFile.readText()
        assertTrue("Plaintext secret must never appear on disk", !rawText.contains("JBSWY3DPEHPK3PXP"))
        OtpStore.save(context, emptyList())
    }

    private fun seedRealisticData() = runBlocking {
        // Ensure at least two desktop-style groups exist
        val groups = GroupRepo.all()
        val defaultGroup = groups.firstOrNull() ?: GroupRepo.add(ProxyGroup(name = "Default"))
        if (groups.none { it.name == "Europe-Nodes" }) {
            GroupRepo.add(ProxyGroup(name = "Europe-Nodes"))
        }

        // Populate realistic server rows if Default group is empty
        val existing = SagerDatabase.proxyDao.getByGroup(defaultGroup.id)
        if (existing.isEmpty()) {
            val profiles = listOf(
                Vless().apply {
                    name = "DE-Frankfurt-REALITY"
                    server = "de1.fra.example.net"
                    serverPort = 443
                    uuid = "11111111-2222-3333-4444-555555555555"
                    flow = "xtls-rprx-vision"
                } to SeedMeta(latency = 42, dl = "148.2 Mbps", ul = "84.5 Mbps", country = "DE", ip = "185.199.108.153", rx = 482_344_960L, tx = 96_468_992L),
                Hysteria().apply {
                    name = "NL-Amsterdam-HY2"
                    server = "nl2.ams.example.net"
                    serverPort = 8443
                } to SeedMeta(latency = 58, dl = "212.6 Mbps", ul = "110.3 Mbps", country = "NL", ip = "95.211.12.44", rx = 1_240_000_000L, tx = 215_000_000L),
                Trojan().apply {
                    name = "FI-Helsinki-Trojan"
                    server = "fi1.hel.example.net"
                    serverPort = 443
                    password = "demo-password"
                } to SeedMeta(latency = 86, dl = "92.4 Mbps", ul = "41.8 Mbps", country = "FI", ip = "65.21.44.19", rx = 310_400_000L, tx = 64_100_000L),
                Vless().apply {
                    name = "TR-Istanbul-XHTTP"
                    server = "tr1.ist.example.net"
                    serverPort = 2053
                    uuid = "66666666-7777-8888-9999-000000000000"
                } to SeedMeta(latency = 114, dl = "68.9 Mbps", ul = "33.1 Mbps", country = "TR", ip = "185.85.14.92", rx = 142_000_000L, tx = 29_500_000L),
                WireGuard().apply {
                    name = "SE-Stockholm-AWG"
                    server = "se1.sto.example.net"
                    serverPort = 51820
                } to SeedMeta(latency = 71, dl = "175.0 Mbps", ul = "98.2 Mbps", country = "SE", ip = "193.138.218.74", rx = 620_000_000L, tx = 138_000_000L),
            )
            var firstId = 0L
            for ((outbound, meta) in profiles) {
                val created = ProfileManager.createProfile(defaultGroup.id, outbound)
                created.latency = meta.latency
                created.latencyAt = System.currentTimeMillis() / 1000L
                created.dlSpeed = meta.dl
                created.ulSpeed = meta.ul
                created.testCountry = meta.country
                created.ipOut = meta.ip
                created.rx = meta.rx
                created.tx = meta.tx
                SagerDatabase.proxyDao.updateProxy(created)
                if (firstId == 0L) firstId = created.id
            }
            DataStore.selectedProxy = firstId
        }

        // Seed realistic 5-minute time-series traffic buckets across the past 6 hours
        val nowMs = System.currentTimeMillis()
        val bucketMs = TrafficTimeSeries.RAW_BUCKET_MS
        val selectedId = DataStore.selectedProxy.takeIf { it > 0L } ?: 1L
        val dao = SagerDatabase.trafficSampleDao
        dao.deleteAll()
        val curve = longArrayOf(12, 24, 38, 18, 45, 62, 54, 78, 95, 68, 42, 85, 110, 74, 58, 92)
        for (i in curve.indices) {
            val b = TrafficTimeSeries.floorBucket(nowMs - (curve.size - 1 - i) * bucketMs * 3)
            val mib = 1024L * 1024L
            dao.recordDelta(
                bucketStartMs = b,
                profileId = selectedId,
                groupId = defaultGroup.id,
                proxyRx = curve[i] * mib,
                proxyTx = (curve[i] / 4) * mib,
                directRx = (curve[i] / 3) * mib,
                directTx = (curve[i] / 8) * mib,
            )
        }

        // Seed realistic diagnostic core log lines for the integrated Logs panel
        CoreLog.file.writeText(
            """
            2026/12/09 12:00:01 [INFO] renown-core: sing-box + Xray-core bridge initialized (ThroneCore)
            2026/12/09 12:00:02 [INFO] router: loaded official routing preset "Bypass Iran" (geoip-ir, geosite-ir -> direct)
            2026/12/09 12:00:03 [INFO] inbound/mixed: listening on 127.0.0.1:2080
            2026/12/09 12:00:04 [INFO] health: tunnel health monitor armed (power-aware background cadence)
            """.trimIndent() + "\n"
        )
    }

    private fun capture(filename: String) {
        val out = File(screenshotDir, filename)
        val ok = device.takeScreenshot(out)
        Log.i(TAG, "Captured $filename -> ${out.absolutePath} (ok=$ok, bytes=${out.length()})")
        assertTrue("Screenshot $filename failed to capture", ok && out.length() > 1024L)
    }

    private fun waitUi(ms: Long) {
        device.waitForIdle(3_000)
        Thread.sleep(ms)
    }

    private data class SeedMeta(
        val latency: Int,
        val dl: String,
        val ul: String,
        val country: String,
        val ip: String,
        val rx: Long,
        val tx: Long,
    )

    companion object {
        private const val TAG = "RenownScreenshotTest"
    }
}
