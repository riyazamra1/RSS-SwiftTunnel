package com.example.vpn

import android.content.Context
import android.util.Log
import com.example.model.WireGuardKeyPair
import com.example.model.WireGuardProfile
import com.example.model.detectCountryFromName
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Statistics
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class TunnelTrafficStats(
    val rxBytes: Long,
    val txBytes: Long
)

data class ActiveTunnelSession(
    val isUp: Boolean = false,
    val profileId: String = "",
    val profileName: String = "",
    val endpoint: String = "",
    val connectedSinceEpochMs: Long = 0L
)

class SwiftTunnelHandle(private val name: String) : Tunnel {
    @Volatile
    var currentState: Tunnel.State = Tunnel.State.DOWN
        private set

    override fun getName(): String = name

    override fun onStateChange(newState: Tunnel.State) {
        currentState = newState
    }
}

/**
 * Process-scoped real WireGuard tunnel manager backed by com.wireguard.android:tunnel GoBackend.
 * Lives across Activity/ViewModel teardown so closing or swiping the app away NEVER disconnects
 * an active tunnel.
 */
class RealWireGuardManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val backend: GoBackend by lazy { GoBackend(appContext) }
    @Volatile
    private var activeTunnel: SwiftTunnelHandle? = null

    private val _activeSession = MutableStateFlow(ActiveTunnelSession())
    val activeSession: StateFlow<ActiveTunnelSession> = _activeSession.asStateFlow()

    fun isTunnelUp(): Boolean {
        val tunnel = activeTunnel ?: return false
        return runCatching { backend.getState(tunnel) == Tunnel.State.UP }.getOrDefault(false)
    }

    fun getTrafficStats(): TunnelTrafficStats? {
        val tunnel = activeTunnel ?: return null
        return runCatching {
            val stats: Statistics = backend.getStatistics(tunnel)
            TunnelTrafficStats(rxBytes = stats.totalRx(), txBytes = stats.totalTx())
        }.getOrNull()
    }

    suspend fun connect(
        profile: WireGuardProfile,
        excludedApps: Set<String>,
        overrideDns: String? = null,
        overrideMtu: Int? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val effectiveConf = buildEffectiveConfig(
                profile = profile,
                excludedApps = excludedApps,
                overrideDns = overrideDns,
                overrideMtu = overrideMtu
            )
            val parsedConfig = Config.parse(BufferedReader(StringReader(effectiveConf)))

            val safeName = profile.name
                .replace(Regex("[^a-zA-Z0-9_=+.-]"), "_")
                .take(15)
                .ifBlank { "rss_tunnel" }

            // Cleanly lower any previous tunnel before bringing up the new one
            activeTunnel?.let { old ->
                runCatching { backend.setState(old, Tunnel.State.DOWN, null) }
            }

            val tunnel = SwiftTunnelHandle(safeName)
            activeTunnel = tunnel
            val state = backend.setState(tunnel, Tunnel.State.UP, parsedConfig)
            if (state == Tunnel.State.UP) {
                val now = System.currentTimeMillis()
                _activeSession.value = ActiveTunnelSession(
                    isUp = true,
                    profileId = profile.id,
                    profileName = profile.name,
                    endpoint = profile.endpoint,
                    connectedSinceEpochMs = now
                )
                TunnelKeepAliveService.start(appContext, profile.name, profile.endpoint)
                Result.success(Unit)
            } else {
                _activeSession.value = ActiveTunnelSession()
                Result.failure(IllegalStateException("WireGuard tunnel did not reach UP state (state=$state)"))
            }
        } catch (e: Throwable) {
            Log.e("RealWireGuardManager", "Failed to start WireGuard tunnel: ${e.message}", e)
            _activeSession.value = ActiveTunnelSession()
            Result.failure(e)
        }
    }

    suspend fun disconnect(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            activeTunnel?.let { tunnel ->
                runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            }
            activeTunnel = null
            _activeSession.value = ActiveTunnelSession()
            TunnelKeepAliveService.stop(appContext)
            Result.success(Unit)
        } catch (e: Throwable) {
            Log.e("RealWireGuardManager", "Error stopping WireGuard tunnel: ${e.message}", e)
            _activeSession.value = ActiveTunnelSession()
            TunnelKeepAliveService.stop(appContext)
            Result.failure(e)
        }
    }

    companion object {
        @Volatile
        private var instance: RealWireGuardManager? = null

        fun getInstance(context: Context): RealWireGuardManager {
            return instance ?: synchronized(this) {
                instance ?: RealWireGuardManager(context.applicationContext).also { instance = it }
            }
        }

        /**
         * Generates a genuine Curve25519 WireGuard keypair using com.wireguard.crypto.KeyPair.
         */
        fun generateRealKeyPair(): WireGuardKeyPair {
            val kp = KeyPair()
            val date = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
            return WireGuardKeyPair(
                publicKey = kp.publicKey.toBase64(),
                privateKey = kp.privateKey.toBase64(),
                generatedAtLabel = date
            )
        }

        /**
         * Parses and validates a raw WireGuard .conf file using the official Config parser.
         */
        fun parseProfileFromConf(
            name: String,
            rawConf: String,
            countryHint: String = ""
        ): Result<WireGuardProfile> {
            return runCatching {
                val cleanConf = rawConf.trim()
                require(cleanConf.isNotEmpty()) { "Config text is empty" }
                val config = Config.parse(BufferedReader(StringReader(cleanConf)))
                val iface = config.`interface`
                val firstPeer = config.peers.firstOrNull()
                    ?: throw IllegalArgumentException("Missing [Peer] section in config")
                val endpoint = firstPeer.endpoint.orElse(null)?.toString()
                    ?: throw IllegalArgumentException("Missing Endpoint in [Peer] section")
                val dnsList = iface.dnsServers.joinToString(", ") { it.hostAddress ?: "" }
                    .ifBlank { "1.1.1.1" }
                val addressList = iface.addresses.joinToString(", ") { it.toString() }
                val mtu = iface.mtu.orElse(1380)
                val allowedIps = firstPeer.allowedIps.joinToString(", ") { it.toString() }
                    .ifBlank { "0.0.0.0/0, ::/0" }

                val finalName = name.trim().ifBlank { endpoint.substringBefore(':') }
                val cleanHint = countryHint.trim()
                val (detectedLabel, detectedCode) = if (cleanHint.isNotEmpty()) {
                    val match = detectCountryFromName(cleanHint)
                    if (match.first.isNotEmpty()) match else (cleanHint to "")
                } else {
                    detectCountryFromName(finalName)
                }

                WireGuardProfile(
                    id = UUID.randomUUID().toString(),
                    name = finalName,
                    endpoint = endpoint,
                    publicKey = firstPeer.publicKey.toBase64(),
                    privateKey = iface.keyPair.privateKey.toBase64(),
                    address = addressList,
                    dns = dnsList,
                    mtu = mtu,
                    allowedIps = allowedIps,
                    presharedKey = firstPeer.preSharedKey.orElse(null)?.toBase64().orEmpty(),
                    persistentKeepalive = firstPeer.persistentKeepalive.orElse(25),
                    rawConfig = cleanConf,
                    countryLabel = detectedLabel,
                    countryCode = detectedCode
                )
            }
        }

        /**
         * Builds the final .conf text with optional DNS, MTU, and Split-Tunneling overrides.
         */
        fun buildEffectiveConfig(
            profile: WireGuardProfile,
            excludedApps: Set<String> = emptySet(),
            overrideDns: String? = null,
            overrideMtu: Int? = null
        ): String {
            val dns = overrideDns?.takeIf { it.isNotBlank() } ?: profile.dns.ifBlank { "1.1.1.1" }
            val mtu = (overrideMtu ?: profile.mtu).coerceIn(1280, 1420)
            return buildString {
                appendLine("[Interface]")
                appendLine("PrivateKey = ${profile.privateKey.trim()}")
                appendLine("Address = ${profile.address.trim()}")
                appendLine("DNS = $dns")
                appendLine("MTU = $mtu")
                if (excludedApps.isNotEmpty()) {
                    appendLine("ExcludedApplications = ${excludedApps.joinToString(", ")}")
                }
                appendLine()
                appendLine("[Peer]")
                appendLine("PublicKey = ${profile.publicKey.trim()}")
                if (profile.presharedKey.isNotBlank()) {
                    appendLine("PresharedKey = ${profile.presharedKey.trim()}")
                }
                appendLine("AllowedIPs = ${profile.allowedIps.trim().ifBlank { "0.0.0.0/0, ::/0" }}")
                appendLine("Endpoint = ${profile.endpoint.trim()}")
                if (profile.persistentKeepalive > 0) {
                    appendLine("PersistentKeepalive = ${profile.persistentKeepalive}")
                }
            }
        }
    }
}
