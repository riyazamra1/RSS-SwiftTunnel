package com.example.vpn

import com.example.model.WireGuardProfile
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class WarpEndpointHints(
    val v4Host: String,
    val ports: List<Int>
)

/**
 * Automatically registers a genuine Curve25519 keypair with Cloudflare's public WARP
 * registration endpoint so users get real one-click WireGuard encryption with zero
 * manual .conf editing, plus multi-port / anycast IP fallback for UDP-filtering carriers.
 */
object WarpAutoProvisioner {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
    private const val REG_ENDPOINT = "https://api.cloudflareclient.com/v0a2158/reg"

    private val FALLBACK_WARP_HOSTS = listOf(
        "162.159.192.9",
        "162.159.192.1",
        "162.159.193.1",
        "162.159.195.1"
    )

    private val FALLBACK_WARP_PORTS = listOf(
        2408,
        500,
        4500,
        1701,
        854,
        894,
        908
    )

    private val hintsByProfileId = ConcurrentHashMap<String, WarpEndpointHints>()

    fun getHints(profileId: String): WarpEndpointHints? = hintsByProfileId[profileId]

    /**
     * Parses a host:port string cleanly, including bracketed IPv6 endpoints.
     */
    fun splitHostPort(endpoint: String, defaultPort: Int = 2408): Pair<String, Int> {
        val trimmed = endpoint.trim()
        if (trimmed.isBlank()) return "" to defaultPort
        if (trimmed.startsWith("[") && trimmed.contains("]:")) {
            val h = trimmed.substringAfter("[").substringBefore("]:").trim()
            val p = trimmed.substringAfter("]:").toIntOrNull()?.takeIf { it in 1..65535 } ?: defaultPort
            return h to p
        }
        val colonIdx = trimmed.lastIndexOf(':')
        return if (colonIdx > 0) {
            val h = trimmed.substring(0, colonIdx).trim()
            val p = trimmed.substring(colonIdx + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: defaultPort
            h to p
        } else {
            trimmed to defaultPort
        }
    }

    /**
     * Builds an ordered, deduplicated list of Cloudflare WARP endpoints prioritizing
     * distinct (anycast IP, alternate UDP port) pairs first so carrier UDP-2408 drops
     * are bypassed within the very first fallback attempts.
     */
    fun buildWarpEndpointCandidates(
        primaryEndpoint: String,
        v4Host: String? = null,
        ports: List<Int> = emptyList()
    ): List<String> {
        val (primaryHost, primaryPort) = splitHostPort(primaryEndpoint, 2408)
        val cleanPrimaryHost = primaryHost.ifBlank { "engage.cloudflareclient.com" }
        val cleanV4 = v4Host?.let { splitHostPort(it, 0).first }?.takeIf { it.isNotBlank() }

        val orderedPorts = buildList {
            add(primaryPort)
            addAll(ports.filter { it in 1..65535 })
            addAll(FALLBACK_WARP_PORTS)
        }.distinct()

        val orderedHosts = buildList {
            cleanV4?.let { add(it) }
            addAll(FALLBACK_WARP_HOSTS)
            add(cleanPrimaryHost)
        }.distinct()

        val result = LinkedHashSet<String>()
        result.add("$cleanPrimaryHost:$primaryPort")

        // First wave: rotate each alternate port across distinct Cloudflare anycast IPs
        val altPorts = orderedPorts.filter { it != primaryPort }
        val directHosts = orderedHosts.filter { it != cleanPrimaryHost }.ifEmpty { orderedHosts }
        for ((idx, port) in altPorts.withIndex()) {
            val host = directHosts[idx % directHosts.size]
            result.add("$host:$port")
        }

        // Second wave: direct IP on the primary port in case hostname DNS is blocked
        for (host in orderedHosts) {
            result.add("$host:$primaryPort")
        }

        // Third wave: full host x port matrix
        for (port in orderedPorts) {
            for (host in orderedHosts) {
                result.add("$host:$port")
            }
        }
        return result.toList()
    }

    suspend fun registerFreeTunnel(): Result<WireGuardProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val keyPair = KeyPair()
            val privateKeyB64 = keyPair.privateKey.toBase64()
            val publicKeyB64 = keyPair.publicKey.toBase64()

            val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val nowIso = isoFormat.format(Date())
            val installId = UUID.randomUUID().toString().replace("-", "").take(22)

            val payload = JSONObject().apply {
                put("key", publicKeyB64)
                put("install_id", installId)
                put("fcm_token", "$installId:APA91b${UUID.randomUUID().toString().replace("-", "")}")
                put("tos", nowIso)
                put("model", "Android")
                put("serial_number", installId)
                put("locale", "en_US")
            }

            val request = Request.Builder()
                .url(REG_ENDPOINT)
                .header("CF-Client-Version", "a-6.10-2158")
                .header("Accept-Encoding", "identity")
                .header("User-Agent", "okhttp/3.12.1")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Auto-connect unavailable (HTTP ${response.code}). Select a country from the list instead.")
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val config = root.getJSONObject("config")
                val peer = config.getJSONArray("peers").getJSONObject(0)
                val peerPublicKey = peer.getString("public_key")
                val endpointObj = peer.getJSONObject("endpoint")

                val rawV4 = endpointObj.optString("v4").trim()
                val cleanV4Host = splitHostPort(rawV4, 0).first
                val advertisedPorts = buildList {
                    val arr = endpointObj.optJSONArray("ports")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val p = arr.optInt(i, -1)
                            if (p in 1..65535) add(p)
                        }
                    }
                }

                val hostEndpoint = endpointObj.optString("host").trim()
                    .takeIf { it.contains(':') && !it.endsWith(":0") }
                    ?: if (cleanV4Host.isNotBlank()) "$cleanV4Host:${advertisedPorts.firstOrNull() ?: 2408}" else "engage.cloudflareclient.com:2408"

                val addressesObj = config.getJSONObject("interface").getJSONObject("addresses")
                val ipv4 = addressesObj.getString("v4").trim()
                val ipv6 = addressesObj.optString("v6").trim()
                val addressList = buildString {
                    append("$ipv4/32")
                    if (ipv6.isNotBlank()) {
                        append(", $ipv6/128")
                    }
                }

                val rawConf = buildString {
                    appendLine("[Interface]")
                    appendLine("PrivateKey = $privateKeyB64")
                    appendLine("Address = $addressList")
                    appendLine("DNS = 1.1.1.1, 1.0.0.1")
                    appendLine("MTU = 1280")
                    appendLine()
                    appendLine("[Peer]")
                    appendLine("PublicKey = $peerPublicKey")
                    appendLine("AllowedIPs = 0.0.0.0/0, ::/0")
                    appendLine("Endpoint = $hostEndpoint")
                    appendLine("PersistentKeepalive = 25")
                }

                // Validate strictly with the official WireGuard Config parser
                val parsed = RealWireGuardManager.parseProfileFromConf("Auto Fastest (Smart Edge)", rawConf)
                val profile = parsed.getOrThrow()
                hintsByProfileId[profile.id] = WarpEndpointHints(
                    v4Host = cleanV4Host,
                    ports = advertisedPorts
                )
                profile
            }
        }
    }
}
