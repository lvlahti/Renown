package io.nekohasekai.sagernet.renown.connections

import io.nekohasekai.sagernet.database.DataStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Local loopback REST client for sing-box / Clash API `/connections`,
 * backing Renown's native Connections screen without requiring WebView overhead.
 */
object CoreApiClient {

    data class ActiveConnection(
        val id: String,
        val network: String,
        val type: String,
        val sourceIp: String,
        val sourcePort: String,
        val destinationHost: String,
        val destinationIp: String,
        val destinationPort: String,
        val processPath: String,
        val rule: String,
        val rulePayload: String,
        val chains: List<String>,
        val downloadBytes: Long,
        val uploadBytes: Long,
        val startEpochMs: Long,
    ) {
        val displayTarget: String
            get() {
                val hostOrIp = destinationHost.ifBlank { destinationIp }.ifBlank { "unknown" }
                return if (destinationPort.isNotBlank()) "$hostOrIp:$destinationPort" else hostOrIp
            }

        val displayIp: String get() = destinationIp.ifBlank { destinationHost }

        val displayOutbound: String get() = chains.firstOrNull().orEmpty().ifBlank { "direct" }

        val totalBytes: Long get() = downloadBytes + uploadBytes
    }

    data class Snapshot(
        val downloadTotal: Long,
        val uploadTotal: Long,
        val connections: List<ActiveConnection>,
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    /** Returns the active loopback API endpoint (port, secret), or null when both APIs are disabled. */
    fun activeEndpoint(): Pair<Int, String>? {
        if (DataStore.apiDashboardEnabled && DataStore.coreBoxApiPort > 0) {
            return DataStore.coreBoxApiPort to DataStore.coreBoxApiSecret
        }
        val clashPort = DataStore.coreBoxClashApi
        if (clashPort > 0) {
            return clashPort to DataStore.coreBoxClashApiSecret
        }
        return null
    }

    fun fetchConnections(): Snapshot? {
        val (port, secret) = activeEndpoint() ?: return null
        val req = buildRequest("http://127.0.0.1:$port/connections", secret).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return Snapshot(0L, 0L, emptyList())
            return parseConnectionsJson(body)
        }
    }

    fun closeConnection(id: String): Boolean {
        val (port, secret) = activeEndpoint() ?: return false
        val req = buildRequest("http://127.0.0.1:$port/connections/$id", secret).delete().build()
        return runCatching {
            client.newCall(req).execute().use { it.isSuccessful || it.code == 204 }
        }.getOrDefault(false)
    }

    fun closeAllConnections(): Boolean {
        val (port, secret) = activeEndpoint() ?: return false
        val req = buildRequest("http://127.0.0.1:$port/connections", secret).delete().build()
        return runCatching {
            client.newCall(req).execute().use { it.isSuccessful || it.code == 204 }
        }.getOrDefault(false)
    }

    fun parseConnectionsJson(rawJson: String): Snapshot {
        val root = JSONObject(rawJson)
        val dlTotal = root.optLong("downloadTotal", 0L)
        val ulTotal = root.optLong("uploadTotal", 0L)
        val arr = root.optJSONArray("connections")
        val list = ArrayList<ActiveConnection>(arr?.length() ?: 0)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val meta = item.optJSONObject("metadata") ?: JSONObject()
                val chainsArr = item.optJSONArray("chains")
                val chains = ArrayList<String>(chainsArr?.length() ?: 0)
                if (chainsArr != null) {
                    for (j in 0 until chainsArr.length()) {
                        val c = chainsArr.optString(j)
                        if (c.isNotBlank()) chains.add(c)
                    }
                }
                val startStr = item.optString("start")
                val startMs = runCatching { Instant.parse(startStr).toEpochMilli() }.getOrDefault(0L)
                list.add(
                    ActiveConnection(
                        id = item.optString("id"),
                        network = meta.optString("network"),
                        type = meta.optString("type"),
                        sourceIp = meta.optString("sourceIP"),
                        sourcePort = meta.optString("sourcePort"),
                        destinationHost = meta.optString("host"),
                        destinationIp = meta.optString("destinationIP"),
                        destinationPort = meta.optString("destinationPort"),
                        processPath = meta.optString("processPath"),
                        rule = item.optString("rule"),
                        rulePayload = item.optString("rulePayload"),
                        chains = chains,
                        downloadBytes = item.optLong("download", 0L),
                        uploadBytes = item.optLong("upload", 0L),
                        startEpochMs = startMs,
                    )
                )
            }
        }
        return Snapshot(dlTotal, ulTotal, list)
    }

    private fun buildRequest(url: String, secret: String): Request.Builder {
        val builder = Request.Builder().url(url)
        if (secret.isNotBlank()) {
            builder.header("Authorization", "Bearer $secret")
        }
        return builder
    }
}
