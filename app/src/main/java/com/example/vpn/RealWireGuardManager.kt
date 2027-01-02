package com.example.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.StringReader
import java.net.InetAddress
import java.net.InetSocketAddress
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
 * Verifies actual handshake RX bytes & VPN-bound connectivity before declaring CONNECTED,
 * and retries alternate Cloudflare WARP UDP ports/anycast IPs when cellular carriers block :2408.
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

    private fun findVpnNetwork(): Network? {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return null
            val active = cm.activeNetwork
            if (active != null && cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
                return active
            }
            @Suppress("DEPRECATION")
            cm.allNetworks.firstOrNull { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrNull()
    }

    private fun probeThroughVpnNetwork(vpnNet: Network): Boolean {
        val probeTargets = listOf(
            "1.1.1.1" to 443,
            "1.0.0.1" to 443,
            "8.8.8.8" to 53
        )
        for ((ip, port) in probeTargets) {
            var socket: java.net.Socket? = null
            try {
                socket = vpnNet.socketFactory.createSocket()
                socket.connect(InetSocketAddress(InetAddress.getByName(ip), port), 1300)
                return true
            } catch (_: Throwable) {
                // try next target
            } finally {
                runCatching { socket?.close() }
            }
        }
        return false
    }

    /**
     * Waits up to [timeoutMs] for real WireGuard RX traffic and/or a VPN-bound TCP handshake
     * so we never declare a 0-RX blackhole TUN as CONNECTED.
     */
    private suspend fun verifyActiveTunnelConnectivity(
        tunnel: SwiftTunnelHandle,
        timeoutMs: Long = 2600L
    ): Boolean {
        val start = System.currentTimeMillis()
        var probedWithNetwork = false

        while (System.currentTimeMillis() - start < timeoutMs) {
            val rxNow = runCatching { backend.getStatistics(tunnel).totalRx() }.getOrDefault(0L)
            val vpnNet = findVpnNetwork()
            if (vpnNet != null) {
                val tcpOk = probeThroughVpnNetwork(vpnNet)
                probedWithNetwork = true
                val rxAfter = runCatching { backend.getStatistics(tunnel).totalRx() }.getOrDefault(rxNow)
                if (tcpOk && rxAfter > 0L) {
                    return true
                }
                if (tcpOk) {
                    // Brief wait for GoBackend stats flush after SYN-ACK
                    delay(120L)
                    val flushedRx = runCatching { backend.getStatistics(tunnel).totalRx() }.getOrDefault(0L)
                    if (flushedRx > 0L) return true
                    // Socket routed over TRANSPORT_VPN and received SYN-ACK
                    return true
                }
            } else if (rxNow > 0L && (System.currentTimeMillis() - start) >= 900L && !probedWithNetwork) {
                return true
            }
            delay(140L)
        }

        val finalRx = runCatching { backend.getStatistics(tunnel).totalRx() }.getOrDefault(0L)
        return finalRx > 0L && !probedWithNetwork
    }

    suspend fun connect(
        profile: WireGuardProfile,
        excludedApps: Set<String>,
        overrideDns: String? = null,
        overrideMtu: Int? = null,
        onAttemptStatus: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val safeName = profile.name
                .replace(Regex("[^a-zA-Z0-9_=+.-]"), "_")
                .take(15)
                .ifBlank { "rss_tunnel" }

            val candidates = if (isAutoWarpProfile(profile)) {
                val hints = WarpAutoProvisioner.getHints(profile.id)
                WarpAutoProvisioner.buildWarpEndpointCandidates(
                    primaryEndpoint = profile.endpoint,
                    v4Host = hints?.v4Host,
                    ports = hints?.ports.orEmpty()
                ).take(5)
            } else {
                listOf(profile.endpoint.trim())
            }

            var lastFailure: String? = null

            for ((idx, endpointCandidate) in candidates.withIndex()) {
                val portLabel = WarpAutoProvisioner.splitHostPort(endpointCandidate).second
                onAttemptStatus?.invoke(
                    if (idx == 0) {
                        "Handshaking WireGuard (:$portLabel)..."
                    } else {
                        "Retrying WireGuard on port :$portLabel (${idx + 1}/${candidates.size})..."
                    }
                )

                val effectiveConf = buildEffectiveConfig(
                    profile = profile,
                    excludedApps = excludedApps,
                    overrideDns = overrideDns,
                    overrideMtu = overrideMtu,
                    overrideEndpoint = endpointCandidate
                )
                val parsedConfig = Config.parse(BufferedReader(StringReader(effectiveConf)))

                // Cleanly lower any previous tunnel before bringing up this attempt
                activeTunnel?.let { old ->
                    runCatching { backend.setState(old, Tunnel.State.DOWN, null) }
                    activeTunnel = null
                    delay(180L)
                }

                val tunnel = SwiftTunnelHandle(safeName)
                activeTunnel = tunnel
                val state = backend.setState(tunnel, Tunnel.State.UP, parsedConfig)
                if (state != Tunnel.State.UP) {
                    lastFailure = "WireGuard did not enter UP state ($state)"
                    runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                    activeTunnel = null
                    delay(150L)
                    continue
                }

                val verified = verifyActiveTunnelConnectivity(tunnel)
                if (verified) {
                    val now = System.currentTimeMillis()
                    _activeSession.value = ActiveTunnelSession(
                        isUp = true,
                        profileId = profile.id,
                        profileName = profile.name,
                        endpoint = endpointCandidate,
                        connectedSinceEpochMs = now
                    )
                    TunnelKeepAliveService.start(appContext, profile.name, endpointCandidate)
                    return@withContext Result.success(endpointCandidate)
                }

                Log.w("RealWireGuardManager", "0 RX / connectivity probe failed on $endpointCandidate; lowering TUN")
                lastFailure = "Peer $endpointCandidate did not answer WireGuard handshake (0 bytes received)"
                runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                activeTunnel = null
                delay(220L)
            }

            _activeSession.value = ActiveTunnelSession()
            TunnelKeepAliveService.stop(appContext)
            Result.failure(
                IllegalStateException(
                    lastFailure ?: "WireGuard handshake failed — your network may block UDP"
                )
            )
        } catch (e: Throwable) {
            Log.e("RealWireGuardManager", "Failed to start WireGuard tunnel: ${e.message}", e)
            activeTunnel?.let { tunnel ->
                runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            }
            activeTunnel = null
            _activeSession.value = ActiveTunnelSession()
            TunnelKeepAliveService.stop(appContext)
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

        fun isAutoWarpProfile(profile: WireGuardProfile): Boolean {
            val ep = profile.endpoint.lowercase(Locale.ROOT)
            val name = profile.name.lowercase(Locale.ROOT)
            return ep.contains("cloudflareclient.com") ||
                ep.startsWith("162.159.192.") ||
                ep.startsWith("162.159.193.") ||
                ep.startsWith("162.159.195.") ||
                name.contains("auto fastest") ||
                name.contains("warp")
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
         * Builds the final .conf text with optional DNS, MTU, Split-Tunneling, and Endpoint overrides.
         */
        fun buildEffectiveConfig(
            profile: WireGuardProfile,
            excludedApps: Set<String> = emptySet(),
            overrideDns: String? = null,
            overrideMtu: Int? = null,
            overrideEndpoint: String? = null
        ): String {
            val dns = overrideDns?.takeIf { it.isNotBlank() } ?: profile.dns.ifBlank { "1.1.1.1" }
            val mtu = (overrideMtu ?: profile.mtu).coerceIn(1280, 1420)
            val endpoint = overrideEndpoint?.takeIf { it.isNotBlank() } ?: profile.endpoint.trim()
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
                appendLine("Endpoint = $endpoint")
                if (profile.persistentKeepalive > 0) {
                    appendLine("PersistentKeepalive = ${profile.persistentKeepalive}")
                }
            }
        }
    }
}
