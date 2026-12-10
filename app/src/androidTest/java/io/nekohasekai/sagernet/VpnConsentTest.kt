package io.nekohasekai.sagernet

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupRepo
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.group.SubscriptionClient
import io.nekohasekai.sagernet.outbound.types.Direct
import io.nekohasekai.sagernet.renown.route.OfficialRoutePresets
import io.nekohasekai.sagernet.renown.desktop.ServerTableConfig
import io.nekohasekai.sagernet.renown.desktop.DesktopMonitoringPanel
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class VpnConsentTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun freshInstallDenialRetryConnectReconnectAndImport() {
        val confirmation = requireNotNull(VpnService.prepare(context)) {
            "This suite requires an install with no VPN permission"
        }
        val systemPackage = requireNotNull(confirmation.component).packageName
        val group = runBlocking {
            GroupRepo.all().firstOrNull() ?: GroupRepo.add(ProxyGroup(name = "Default"))
        }
        val directProfile = runBlocking {
            assertEquals(1, SubscriptionClient.importText(profileLink("BeforeConsent"), group.id).count)
            assertSubscriptionImport()
            DataStore.currentRouteId = OfficialRoutePresets.activate(OfficialRoutePresets.ID_DEFAULT).id
            ProfileManager.createProfile(group.id, Direct().apply { name = "CI VPN tunnel" })
        }
        GroupRepo.setCurrent(group.id)
        DataStore.selectedProxy = directProfile.id
        DataStore.serviceMode = Key.MODE_VPN
        DataStore.serviceError = ""
        // Reproduce the reported startup state: Dashboard on, Clash off, Connections tab selected.
        DataStore.coreBoxClashApi = -9090
        DataStore.configurationStore.putBoolean(ServerTableConfig.KEY_PANEL_VISIBLE, true)
        DataStore.configurationStore.putInt(ServerTableConfig.KEY_PANEL_TAB, DesktopMonitoringPanel.TAB_CONNECTIONS)
        context.getSharedPreferences("first_start", Context.MODE_PRIVATE)
            .edit().putBoolean("prompts_shown", true).commit()

        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            try {
                pressConnect()
                pressSystemButton(systemPackage, "button2")
                assertNotNull("Deny must leave VPN consent ungranted", VpnService.prepare(context))
                assertEquals(Key.MODE_VPN, DataStore.serviceMode)
                assertFalse("Deny must not establish a VPN", vpnNetworkPresent())

                pressConnect()
                pressSystemButton(systemPackage, "button1")
                assertConnected()
                assertNull("Accept must grant Android VPN consent", VpnService.prepare(context))
                assertTrue("Connections monitor must report disabled Clash without crashing",
                    device.wait(Until.hasObject(By.res(context.packageName, "monitor_conn_summary").text("Clash API disabled")), 10_000))

                pressConnect()
                await("VPN disconnect") { DataStore.serviceState == BaseService.State.Stopped && !vpnNetworkPresent() }
                pressConnect()
                assertConnected()
                assertFalse("Reconnect must reuse the Android consent", device.hasObject(By.pkg(systemPackage)))

                // A real device reported a crash/share loop when reopening while connected.
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                assertConnected()
                scenario.recreate()
                assertConnected()
                assertNotNull("Main UI must survive recreation while connected",
                    device.wait(Until.findObject(By.res(context.packageName, "btn_start_stop")), 10_000))

                runBlocking {
                    assertEquals(1, SubscriptionClient.importText(profileLink("AfterConsent"), group.id).count)
                }
            } finally {
                SagerNet.stopService()
            }
        }
    }

    private fun pressConnect() {
        val button = device.wait(Until.findObject(By.res(context.packageName, "btn_start_stop")), 10_000)
        assertNotNull("Connect button must be visible", button)
        button!!.click()
    }

    private fun pressSystemButton(systemPackage: String, id: String) {
        assertTrue("Android VPN consent activity must open", device.wait(Until.hasObject(By.pkg(systemPackage)), 10_000))
        val button = device.wait(Until.findObject(By.res("android", id)), 10_000)
        assertNotNull("Android consent button $id must be visible", button)
        button!!.click()
        assertTrue("Consent dialog must dismiss", device.wait(Until.gone(By.pkg(systemPackage)), 10_000))
    }

    private fun assertConnected() {
        await("VPN connected: ${DataStore.serviceError}") {
            DataStore.serviceState == BaseService.State.Connected && vpnNetworkPresent()
        }
    }

    @Suppress("DEPRECATION")
    private fun vpnNetworkPresent(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        return connectivity.allNetworks.any {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }

    private suspend fun assertSubscriptionImport() {
        val body = profileLink("LocalSubscription")
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 20_000
            val worker = thread(isDaemon = true, name = "ci-subscription-server") {
                runCatching {
                    server.accept().use { socket ->
                        socket.soTimeout = 5_000
                        val request = socket.getInputStream().bufferedReader()
                        while (!request.readLine().isNullOrEmpty()) Unit
                        socket.getOutputStream().apply {
                            write(("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n" +
                                body).toByteArray(Charsets.US_ASCII))
                            flush()
                        }
                    }
                }
            }
            try {
                val id = SubscriptionClient.subscribeUrl(
                    "http://127.0.0.1:${server.localPort}/subscription", "CI subscription", autoUpdate = false,
                )
                assertTrue("Subscription import must create a group", id > 0)
                await("Fetched subscription profile") { SagerDatabase.proxyDao.getByGroup(id).size == 1 }
            } finally {
                server.close()
                worker.join(5_000)
            }
        }
    }

    private fun profileLink(name: String) =
        "vless://11111111-2222-3333-4444-555555555555@127.0.0.1:443?encryption=none&type=tcp#$name"

    private fun await(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 25_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        assertTrue("Timed out waiting for $description", condition())
    }
}
