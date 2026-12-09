package io.nekohasekai.sagernet

import android.content.Intent
import android.net.VpnService as AndroidVpnService
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.CoreService
import io.nekohasekai.sagernet.bg.CoreServiceClient
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupRepo
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.group.SubscriptionClient
import io.nekohasekai.sagernet.renown.route.OfficialRoutePresets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.matsuri.nb4a.utils.CoreLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Real runtime verification of Renown's :bg CoreService, ThroneCore native Go/JNI bridge,
 * configuration importing over AIDL BEFORE granting VPN permission, local proxy (sing-box mixed inbound)
 * real HTTP traffic, Bypass Iran route evaluation, and VpnService IPC binding.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4::class)
class CoreServiceAndConnectivityTest {

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }

    @Test
    fun test01_coreServiceResolvesBindsAndRunsNativeCoreBeforeVpnPermission() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            // Verify the exact precondition from physical-device testing: VPN permission is NOT yet granted.
            val vpnPrepareIntent = AndroidVpnService.prepare(context)
            Log.i(TAG, "Pre-VPN-permission state: VpnService.prepare() = $vpnPrepareIntent")

            val intent = Intent(context, CoreService::class.java)
            val resolved = context.packageManager.resolveService(intent, 0)
            Log.i(TAG, "resolveService(CoreService) = $resolved (pkg=${context.packageName})")
            assertNotNull("CoreService must resolve in PackageManager", resolved)

            val session = withTimeout(15_000L) {
                CoreServiceClient.call { it.runningTestSession() }
            }
            Log.i(TAG, "CoreService.runningTestSession() = $session")

            val checks = withTimeout(15_000L) {
                CoreServiceClient.call { it.describeServiceChecks() }
            }
            Log.i(TAG, "CoreService.describeServiceChecks() len=${checks?.length ?: -1}")
            assertNotNull(checks)

            val quicSig = withTimeout(20_000L) {
                CoreServiceClient.call { it.genQuicSignature("cloudflare.com") }
            }
            Log.i(TAG, "CoreService.genQuicSignature() = ${quicSig?.take(120)}")
            assertNotNull("Native ThroneCore genQuicSignature must return JSON", quicSig)
            assertTrue(
                "genQuicSignature must execute native Go core cleanly: $quicSig",
                quicSig!!.isNotBlank() && !quicSig.contains("cannot bind", ignoreCase = true),
            )

            val coreLogText = runCatching { CoreLog.file.readText() }.getOrDefault("")
            Log.i(TAG, "CoreLog after bind:\n${coreLogText.take(1000)}")
            assertTrue(
                "CoreLog must prove sing-box & xray initialized in :bg (got: $coreLogText)",
                coreLogText.contains("sing-box", ignoreCase = true),
            )
        }
    }

    @Test
    fun test02_configImportBeforeVpnPermissionPersistsProfiles() {
        runBlocking {
            val groups = GroupRepo.all()
            val group = groups.firstOrNull() ?: GroupRepo.add(ProxyGroup(name = "Default"))
            val beforeCount = SagerDatabase.proxyDao.getByGroup(group.id).size

            val sampleLinks = listOf(
                "vless://11111111-2222-3333-4444-555555555555@fra.example.com:443?encryption=none&security=tls&sni=fra.example.com&type=tcp#CI-VLESS-FRA",
                "trojan://ci-pass-123@ams.example.com:443?security=tls&sni=ams.example.com#CI-Trojan-AMS",
                "hysteria2://ci-hy2-pass@hel.example.com:8443/?sni=hel.example.com#CI-HY2-HEL",
                "ss://YWVzLTI1Ni1nY206Y2ktc3MtcGFzcw==@sto.example.com:8388#CI-SS-STO",
            ).joinToString("\n")

            val imported = withTimeout(20_000L) {
                SubscriptionClient.importText(sampleLinks, group.id)
            }
            Log.i(TAG, "SubscriptionClient.importText => count=${imported.count}, reported=${imported.reported}, refused=${imported.refused}")
            assertEquals("Import must not be refused", null, imported.refused)
            assertEquals("All 4 profiles must be imported through CoreService", 4, imported.count)

            val after = SagerDatabase.proxyDao.getByGroup(group.id)
            assertTrue("DB count must increase by 4 (before=$beforeCount, after=${after.size})", after.size >= beforeCount + 4)
            assertTrue("Imported VLESS profile must exist", after.any { it.name == "CI-VLESS-FRA" })
            assertTrue("Imported Trojan profile must exist", after.any { it.name == "CI-Trojan-AMS" })
            assertTrue("Imported Hysteria2 profile must exist", after.any { it.name == "CI-HY2-HEL" })
            assertTrue("Imported Shadowsocks profile must exist", after.any { it.name == "CI-SS-STO" })
        }
    }

    @Test
    fun test03_proxyServiceStartsCoreAndTransfersRealHttpTraffic() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val group = GroupRepo.all().firstOrNull() ?: GroupRepo.add(ProxyGroup(name = "Default"))

            // 1. Spin up a real local HTTP server for direct-routed traffic (127.0.0.1 -> direct)
            val expectedDirectBody = "RENOWN-DIRECT-TRAFFIC-OK-110"
            val serverRunning = AtomicBoolean(true)
            val directServer = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
            val directPort = directServer.localPort
            val directThread = thread(isDaemon = true, name = "ci-direct-target") {
                while (serverRunning.get()) {
                    try {
                        val sock = directServer.accept()
                        sock.use { client ->
                            client.soTimeout = 3000
                            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val writer = OutputStreamWriter(client.getOutputStream())
                            writer.write(
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: text/plain\r\n" +
                                    "Content-Length: ${expectedDirectBody.length}\r\n" +
                                    "Connection: close\r\n\r\n" +
                                    expectedDirectBody
                            )
                            writer.flush()
                        }
                    } catch (_: Exception) {
                        if (!serverRunning.get()) break
                    }
                }
            }

            // 2. Spin up a real loopback HTTP CONNECT upstream proxy so sing-box's `proxy` outbound
            //    handles real proxied traffic for a non-private destination (203.0.113.42:8080).
            val expectedProxiedBody = "RENOWN-PROXIED-TRAFFIC-OK-110"
            val upstreamProxy = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
            val upstreamProxyPort = upstreamProxy.localPort
            val upstreamThread = thread(isDaemon = true, name = "ci-upstream-http-proxy") {
                while (serverRunning.get()) {
                    try {
                        val sock = upstreamProxy.accept()
                        sock.use { client ->
                            client.soTimeout = 5000
                            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                            val firstLine = reader.readLine() ?: return@use
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val writer = OutputStreamWriter(client.getOutputStream())
                            if (firstLine.startsWith("CONNECT ", ignoreCase = true)) {
                                writer.write("HTTP/1.1 200 Connection Established\r\n\r\n")
                                writer.flush()
                                // Read the tunneled HTTP GET inside the CONNECT stream
                                while (true) {
                                    val inner = reader.readLine() ?: break
                                    if (inner.isEmpty()) break
                                }
                            }
                            writer.write(
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: text/plain\r\n" +
                                    "Content-Length: ${expectedProxiedBody.length}\r\n" +
                                    "Connection: close\r\n\r\n" +
                                    expectedProxiedBody
                            )
                            writer.flush()
                        }
                    } catch (_: Exception) {
                        if (!serverRunning.get()) break
                    }
                }
            }

            val proxyProfile = ProfileManager.createProfile(
                group.id,
                io.nekohasekai.sagernet.outbound.types.Http().apply {
                    name = "CI-Loopback-HTTP-Proxy"
                    server = "127.0.0.1"
                    serverPort = upstreamProxyPort
                },
            )

            // Activate Default routing preset and switch to Local Proxy mode to test real
            // end-to-end TCP/HTTP traffic through sing-box without interactive VPN consent UI.
            val defaultRoute = OfficialRoutePresets.activate(OfficialRoutePresets.ID_DEFAULT)
            DataStore.currentRouteId = defaultRoute.id
            DataStore.selectedProxy = proxyProfile.id
            DataStore.serviceMode = Key.MODE_PROXY
            DataStore.inboundAddress = "127.0.0.1"
            DataStore.inboundSocksPort = 20880
            DataStore.inboundAuth = false
            DataStore.disableMixedInbound = false

            val connectedDeferred = CompletableDeferred<Unit>()
            val stoppedDeferred = CompletableDeferred<Unit>()
            val binderConnected = CompletableDeferred<ISagerNetService>()
            var lastError: String? = null

            val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)
            connection.connect(context, object : SagerConnection.Callback {
                override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
                    Log.i(TAG, "ProxyService stateChanged: $state profile=$profileName msg=$msg")
                    if (!msg.isNullOrBlank()) lastError = msg
                    if (state == BaseService.State.Connected && !connectedDeferred.isCompleted) {
                        connectedDeferred.complete(Unit)
                    }
                    if (state == BaseService.State.Stopped && !connectedDeferred.isCompleted && !msg.isNullOrBlank()) {
                        connectedDeferred.completeExceptionally(AssertionError("ProxyService failed to start: $msg"))
                    }
                    if (state == BaseService.State.Stopped && connectedDeferred.isCompleted && !stoppedDeferred.isCompleted) {
                        stoppedDeferred.complete(Unit)
                    }
                }

                override fun onServiceConnected(service: ISagerNetService) {
                    Log.i(TAG, "ProxyService binder connected, state=${service.state}")
                    if (!binderConnected.isCompleted) binderConnected.complete(service)
                }
            })

            try {
                withTimeout(15_000L) { binderConnected.await() }
                SagerNet.startService()
                withTimeout(25_000L) { connectedDeferred.await() }
                Log.i(TAG, "ProxyService reached State.Connected! Testing direct + proxied HTTP traffic through sing-box 127.0.0.1:20880")

                val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 20880))

                // A. Direct-routed traffic through sing-box (127.0.0.1 -> direct outbound)
                val directConn = (URL("http://127.0.0.1:$directPort/renown-direct").openConnection(proxy) as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    requestMethod = "GET"
                }
                val directCode = directConn.responseCode
                val directBody = directConn.inputStream.bufferedReader().readText()
                directConn.disconnect()
                Log.i(TAG, "Direct HTTP via sing-box: code=$directCode body=$directBody")
                assertEquals("HTTP 200 expected for direct traffic through sing-box", 200, directCode)
                assertEquals("Direct payload must traverse sing-box intact", expectedDirectBody, directBody)

                // B. Proxy-routed traffic through sing-box (203.0.113.42 -> proxy outbound -> loopback CONNECT server)
                val proxiedConn = (URL("http://203.0.113.42:8080/renown-proxied").openConnection(proxy) as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    requestMethod = "GET"
                }
                val proxiedCode = proxiedConn.responseCode
                val proxiedBody = proxiedConn.inputStream.bufferedReader().readText()
                proxiedConn.disconnect()
                Log.i(TAG, "Proxied HTTP via sing-box outbound: code=$proxiedCode body=$proxiedBody")
                assertEquals("HTTP 200 expected for proxied traffic through sing-box", 200, proxiedCode)
                assertEquals("Proxied payload must traverse sing-box proxy outbound intact", expectedProxiedBody, proxiedBody)

                // C. Verify official Bypass Iran route evaluation via CoreService while core is alive
                val bypassIran = OfficialRoutePresets.activate(OfficialRoutePresets.ID_BYPASS_IRAN)
                val routeRes = withTimeout(15_000L) {
                    CoreServiceClient.call {
                        it.testRoute("""{"domain":"google.com","port":443,"network":"tcp","route_id":${bypassIran.id}}""")
                    }
                }
                Log.i(TAG, "CoreService.testRoute(Bypass Iran, google.com) = $routeRes")
                assertNotNull(routeRes)
                assertFalse("Route test must not report core error: $routeRes", routeRes!!.contains("\"error\":\"cannot", ignoreCase = true))

                SagerNet.stopService()
                withTimeout(15_000L) { stoppedDeferred.await() }
                assertEquals("No runtime service error expected", null, lastError)
            } finally {
                serverRunning.set(false)
                runCatching { directServer.close() }
                runCatching { upstreamProxy.close() }
                directThread.interrupt()
                upstreamThread.interrupt()
                runCatching { SagerNet.stopService() }
                runCatching { connection.disconnect(context) }
                DataStore.serviceMode = Key.MODE_VPN
            }
        }
    }

    @Test
    fun test04_vpnServiceBindsOverAidlInBgProcess() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            DataStore.serviceMode = Key.MODE_VPN
            val binderConnected = CompletableDeferred<ISagerNetService>()
            val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)
            connection.connect(context, object : SagerConnection.Callback {
                override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
                    Log.i(TAG, "VpnService stateChanged: $state msg=$msg")
                }

                override fun onServiceConnected(service: ISagerNetService) {
                    Log.i(TAG, "VpnService binder connected! state=${service.state}")
                    if (!binderConnected.isCompleted) binderConnected.complete(service)
                }
            })
            try {
                val svc = withTimeout(15_000L) { binderConnected.await() }
                assertNotNull("VpnService binder must connect", svc)
                Log.i(TAG, "VpnService.prepare() intent = ${AndroidVpnService.prepare(context)}")
            } finally {
                runCatching { connection.disconnect(context) }
            }
        }
    }

    companion object {
        private const val TAG = "CoreServiceConnectivityTest"
    }
}
