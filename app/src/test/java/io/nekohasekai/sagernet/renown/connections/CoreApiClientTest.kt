package io.nekohasekai.sagernet.renown.connections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun handlesNullOrEmptyConnectionsGracefully() {
        val snap = CoreApiClient.parseConnectionsJson("""{"downloadTotal":0,"uploadTotal":0,"connections":null}""")
        assertTrue(snap.connections.isEmpty())
    }
}
