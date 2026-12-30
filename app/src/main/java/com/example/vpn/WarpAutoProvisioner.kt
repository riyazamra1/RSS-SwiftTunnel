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
import java.util.concurrent.TimeUnit

/**
 * Automatically registers a genuine Curve25519 keypair with Cloudflare's public WARP
 * registration endpoint so users get real one-click WireGuard encryption with zero
 * manual .conf editing.
 */
object WarpAutoProvisioner {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
    private const val REG_ENDPOINT = "https://api.cloudflareclient.com/v0a2158/reg"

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
                val hostEndpoint = endpointObj.optString("host")
                    .ifBlank { endpointObj.optString("v4") }
                    .ifBlank { "engage.cloudflareclient.com:2408" }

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
                parsed.getOrThrow()
            }
        }
    }
}
