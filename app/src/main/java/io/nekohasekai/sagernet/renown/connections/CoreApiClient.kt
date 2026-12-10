package io.nekohasekai.sagernet.renown.connections

import io.nekohasekai.sagernet.database.DataStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONException
import java.io.IOException
import java.net.Proxy
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Local loopback REST client for the Clash API `/connections` (not the sing-box gRPC dashboard),
 * backing Renown's native Connections screen without requiring WebView overhead.
 */
object CoreApiClient {
    private const val MAX_SNAPSHOT_BYTES = 4L * 1024 * 1024
    private val connectionIdPattern = Regex("[A-Za-z0-9_-]{1,128}")
    internal fun validConnectionId(id: String) = connectionIdPattern.matches(id)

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
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(5, TimeUnit.SECONDS)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    /** The native sing-box dashboard speaks gRPC; /connections is a Clash REST endpoint only. */
    fun activeEndpoint(): Pair<Int, String>? =
        clashEndpoint(DataStore.coreBoxClashApi, DataStore.coreBoxClashApiSecret)

    internal fun clashEndpoint(port: Int, secret: String): Pair<Int, String>? =
        if (port in 1..65535) port to secret else null

    fun fetchConnections(): Snapshot? {
        val (port, secret) = activeEndpoint() ?: return null
        return fetchConnections(port, secret)
    }

    /** A missing, malformed or unavailable response is not an empty successful snapshot. */
    internal fun fetchConnections(port: Int, secret: String): Snapshot? {
        return try {
            val req = buildRequest("http://127.0.0.1:$port/connections", secret).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                if (body.contentType()?.subtype.equals("html", ignoreCase = true)) return null
                if (body.contentLength() > MAX_SNAPSHOT_BYTES) return null
                val source = body.source()
                if (source.request(MAX_SNAPSHOT_BYTES + 1)) return null
                parseResponse(source.readUtf8())
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    internal fun parseResponse(raw: String): Snapshot? {
        return try {
            val root = JSONObject(raw)
            if (!root.has("connections") ||
                (!root.isNull("connections") && root.optJSONArray("connections") == null)) {
                return null
            }
            parseConnectionsJson(raw)
        } catch (_: JSONException) {
            null
        }
    }

    fun closeConnection(id: String): Boolean {
        val (port, secret) = activeEndpoint() ?: return false
        if (!validConnectionId(id)) return false
        return runCatching {
            val req = buildRequest("http://127.0.0.1:$port/connections/$id", secret).delete().build()
            client.newCall(req).execute().use { it.isSuccessful || it.code == 204 }
        }.getOrDefault(false)
    }

    fun closeAllConnections(): Boolean {
        val (port, secret) = activeEndpoint() ?: return false
        return runCatching {
            val req = buildRequest("http://127.0.0.1:$port/connections", secret).delete().build()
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
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        if (secret.isNotBlank()) {
            builder.header("Authorization", "Bearer $secret")
        }
        return builder
    }
}
