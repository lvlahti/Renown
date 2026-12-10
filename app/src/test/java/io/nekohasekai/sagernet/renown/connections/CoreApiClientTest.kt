package io.nekohasekai.sagernet.renown.connections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class CoreApiClientTest {

    @Test
    fun parsesSingBoxConnectionsSnapshot() {
        val json = """
            {
              "downloadTotal": 1048576,
              "uploadTotal": 262144,
              "connections": [
                {
                  "id": "conn-1",
                  "metadata": {
                    "network": "tcp",
                    "type": "tun",
                    "sourceIP": "172.19.0.1",
                    "sourcePort": "51234",
                    "destinationIP": "1.1.1.1",
                    "destinationPort": "443",
                    "host": "cloudflare.com",
                    "processPath": "com.android.chrome"
                  },
                  "upload": 1200,
                  "download": 9800,
                  "start": "2026-12-09T08:00:00Z",
                  "chains": ["proxy", "front"],
                  "rule": "domain_suffix",
                  "rulePayload": "cloudflare.com"
                }
              ]
            }
        """.trimIndent()

        val snap = CoreApiClient.parseConnectionsJson(json)
        assertEquals(1048576L, snap.downloadTotal)
        assertEquals(262144L, snap.uploadTotal)
        assertEquals(1, snap.connections.size)

        val c = snap.connections[0]
        assertEquals("conn-1", c.id)
        assertEquals("cloudflare.com:443", c.displayTarget)
        assertEquals("1.1.1.1", c.displayIp)
        assertEquals("proxy", c.displayOutbound)
        assertEquals(11000L, c.totalBytes)
        assertEquals("domain_suffix", c.rule)
        assertTrue(c.startEpochMs > 0L)
    }

    @Test
    fun connectionIdsCannotTurnSingleDeleteIntoOtherRequests() {
        assertTrue(CoreApiClient.validConnectionId("conn-1"))
        for (id in listOf("", ".", "..", "../connections", "foo/bar", "foo?x=1", "%2f", "a#b")) {
            org.junit.Assert.assertFalse(CoreApiClient.validConnectionId(id))
        }
    }

    @Test
    fun onlyEnabledClashEndpointIsUsed() {
        assertNull(CoreApiClient.clashEndpoint(-9090, "secret"))
        assertNull(CoreApiClient.clashEndpoint(0, "secret"))
        assertEquals(9090 to "secret", CoreApiClient.clashEndpoint(9090, "secret"))
    }

    @Test
    fun rejectsHtmlMalformedJsonAndUnexpectedObjects() {
        for (raw in listOf("<!doctype html><html>Dashboard</html>", "{", "", "[]",
            "{}", """{"connections":"bad"}""", """{"error":"unauthorized"}""")) {
            assertNull(CoreApiClient.parseResponse(raw))
        }
        assertNotNull(CoreApiClient.parseResponse("""{"connections":null,"downloadTotal":0}"""))
    }

    @Test
    fun htmlHttpResponseDoesNotCrashAndNextValidResponseRecovers() {
        assertNull(httpSnapshot(200, "text/html", "<!doctype html><html>Dashboard</html>"))
        assertNull(httpSnapshot(200, "application/json", "<!doctype html>"))
        assertNull(httpSnapshot(401, "application/json", """{"error":"unauthorized"}"""))
        assertNull(httpSnapshot(302, "text/html", "redirect"))
        val snapshot = httpSnapshot(200, "application/json",
            """{"connections":[],"downloadTotal":12,"uploadTotal":3}""")
        assertEquals(12L, snapshot?.downloadTotal)
        assertEquals(3L, snapshot?.uploadTotal)
    }

    private fun httpSnapshot(status: Int, mime: String, body: String): CoreApiClient.Snapshot? {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val worker = thread(isDaemon = true) {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    socket.getOutputStream().apply {
                        write(("HTTP/1.1 $status Test\r\nContent-Type: $mime\r\n" +
                            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        write(bytes)
                        flush()
                    }
                }
            }
            return try {
                CoreApiClient.fetchConnections(server.localPort, "test-secret")
            } finally {
                server.close()
                worker.join(5000)
            }
        }
    }

    @Test
    fun handlesNullOrEmptyConnectionsGracefully() {
        val snap = CoreApiClient.parseConnectionsJson("""{"downloadTotal":0,"uploadTotal":0,"connections":null}""")
        assertTrue(snap.connections.isEmpty())
    }
}
