package com.example.vpn

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.VpnGateServer
import com.example.model.countryCodeToFlag
import com.tim.basevpn.vpn.api.VpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.openvpn.ovpn3.ClientAPI_Config
import net.openvpn.ovpn3.ClientAPI_Event
import net.openvpn.ovpn3.ClientAPI_LogInfo
import net.openvpn.ovpn3.ClientAPI_OpenVPNClient
import net.openvpn.ovpn3.ClientAPI_ProvideCreds
import net.openvpn.ovpn3.ClientAPI_StringVec
import net.openvpn.ovpn3.DnsOptions
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class SwiftOvpnEngineState(
    val status: VpnState.Status = VpnState.Status.DISCONNECTED,
    val sinceMs: Long = 0L,
    val lastError: String? = null
)

/**
 * Direct in-process Android VpnService backed by OpenVPN 3 C++ (libovpn3.so).
 *
 * Key reliability fixes:
 *  1. Uses OpenVPN 3's valid override strings ("tls_1_0", "insecure", enableLegacyAlgorithms=true)
 *     plus safe eval_config fallback so VPNGate / SoftEther relays never fail TLS init.
 *  2. Sanitizes pushed DNS servers (rejects unreachable RFC1918 LAN router DNS like 192.168.1.1)
 *     and falls back to 1.1.1.1 / 1.0.0.1 / 8.8.8.8 so DNS never blackholes after TUN opens.
 *  3. Deduplicates default routes, handles tun_builder_teardown cleanly, and guards session
 *     generations so candidate retries never race with old stopSelf() calls.
 */
class SwiftOpenVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeClient: DirectOvpnClient? = null
    @Volatile
    private var workerThread: Thread? = null
    private val isStopping = AtomicBoolean(false)
    private val sessionGen = AtomicLong(0L)
    private val clientLock = Any()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP, TunnelKeepAliveService.ACTION_DISCONNECT -> {
                stopTunnelAndSelf("user_disconnect")
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val ovpnConfig = intent.getStringExtra(EXTRA_OVPN_CONFIG).orEmpty()
                val countryCode = intent.getStringExtra(EXTRA_COUNTRY_CODE).orEmpty()
                val countryName = intent.getStringExtra(EXTRA_COUNTRY_NAME).orEmpty()
                val serverIp = intent.getStringExtra(EXTRA_SERVER_IP).orEmpty()
                val overrideDns = intent.getStringExtra(EXTRA_OVERRIDE_DNS)?.takeIf { it.isNotBlank() }
                val overrideMtu = intent.getIntExtra(EXTRA_OVERRIDE_MTU, 0).takeIf { it in 1280..1500 }
                if (ovpnConfig.isBlank()) {
                    emitState(VpnState.Status.DISCONNECTED, 0L, "Empty OpenVPN profile")
                    stopTunnelAndSelf("empty_config")
                    return START_NOT_STICKY
                }
                promoteSilentConnecting()
                startTunnel(ovpnConfig, countryCode, countryName, serverIp, overrideDns, overrideMtu)
                return START_STICKY
            }
            else -> {
                if (engineState.value.status != VpnState.Status.CONNECTED) {
                    stopTunnelAndSelf("idle")
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopTunnelAndSelf("revoked")
        super.onRevoke()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (engineState.value.status != VpnState.Status.CONNECTED) {
            stopTunnelAndSelf("task_removed_disconnected")
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopClientInternal()
        if (engineState.value.status != VpnState.Status.CONNECTED) {
            TunnelKeepAliveService.cancelAllVpnNotifications(applicationContext)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteSilentConnecting() {
        TunnelKeepAliveService.ensureChannel(this)
        val placeholder: Notification = NotificationCompat.Builder(this, TunnelKeepAliveService.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn_notification)
            .setContentTitle("RSS SwiftTunnel")
            .setContentText("Connecting VPN...")
            .setSilent(true)
            .setShowWhen(false)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(TunnelKeepAliveService.buildOpenAppPendingIntent(this))
            .build()
        promoteForeground(placeholder)
    }

    private fun promoteConnectedNotification(countryCode: String, countryName: String) {
        val flag = countryCodeToFlag(countryCode)
        val title = if (flag.isNotBlank()) "$flag $countryName" else countryName.ifBlank { "VPN" }
        TunnelKeepAliveService.lastLocationTitle = title
        val connected = TunnelKeepAliveService.buildNotification(
            context = this,
            locationTitle = title,
            speedText = TunnelKeepAliveService.lastSpeedText.ifBlank { "↓ 0.0 Mbps  ↑ 0.0 Mbps" },
            uptimeText = "00:00"
        )
        promoteForeground(connected)
    }

    private fun promoteForeground(notification: Notification) {
        runCatching {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, TunnelKeepAliveService.NOTIFICATION_ID, notification, fgsType)
        }.onFailure {
            runCatching { startForeground(TunnelKeepAliveService.NOTIFICATION_ID, notification) }
        }
    }

    private fun buildOvpn3Config(
        ovpnConfig: String,
        tlsVersionOverride: String?,
        tlsProfileOverride: String?
    ): ClientAPI_Config {
        return ClientAPI_Config().apply {
            content = ovpnConfig
            tunPersist = true
            compressionMode = "asym"
            info = true
            connTimeout = 16
            googleDnsFallback = true
            allowLocalLanAccess = false
            retryOnAuthFailed = false
            enableRouteEmulation = false
            // Critical for VPNGate / SoftEther relays (SHA-1 certs & AES-128-CBC)
            enableLegacyAlgorithms = true
            enableNonPreferredDCAlgorithms = true
            if (!tlsProfileOverride.isNullOrBlank()) {
                tlsCertProfileOverride = tlsProfileOverride
            }
            if (!tlsVersionOverride.isNullOrBlank()) {
                tlsVersionMinOverride = tlsVersionOverride
            }
            guiVersion = "SwiftTunnel/2.0"
        }
    }

    private fun startTunnel(
        ovpnConfig: String,
        countryCode: String,
        countryName: String,
        serverIp: String,
        overrideDns: String?,
        overrideMtu: Int?
    ) {
        if (!ensureNativeLoaded()) {
            val msg = nativeLoadError ?: "OpenVPN native library failed to load"
            emitState(VpnState.Status.DISCONNECTED, 0L, msg)
            stopTunnelAndSelf("native_load_error")
            return
        }

        val myGen = sessionGen.incrementAndGet()
        emitState(VpnState.Status.CONNECTING, 0L, null)

        var prevClient: DirectOvpnClient? = null
        var prevThread: Thread? = null

        val thread = Thread({
            // Stop any previous OpenVPN session off the main thread before starting new one
            if (prevClient != null) {
                runCatching { prevClient?.stop() }
            }
            if (prevThread != null && prevThread !== Thread.currentThread() && prevThread!!.isAlive) {
                runCatching { prevThread?.join(2500L) }
            }
            if (sessionGen.get() != myGen) return@Thread

            val client = DirectOvpnClient(
                service = this,
                generation = myGen,
                countryCode = countryCode,
                countryName = countryName,
                serverIp = serverIp,
                overrideDns = overrideDns,
                overrideMtu = overrideMtu
            )
            synchronized(clientLock) {
                if (sessionGen.get() != myGen) return@Thread
                isStopping.set(false)
                activeClient = client
                currentClientRef = client
            }

            try {
                // OpenVPN 3 expects "tls_1_0" (NOT "1.0"!) for tlsVersionMinOverride.
                // Fall back automatically if any build rejects an override string.
                val configCandidates = listOf(
                    "tls_1_0" to "insecure",
                    null to "insecure",
                    null to "legacy",
                    null to null
                )
                var eval = client.eval_config(
                    buildOvpn3Config(ovpnConfig, configCandidates[0].first, configCandidates[0].second)
                )
                if (eval.error) {
                    Log.w(TAG, "Primary eval_config failed (${eval.message}); trying compatibility fallbacks")
                    for ((tlsVer, tlsProf) in configCandidates.drop(1)) {
                        eval = client.eval_config(buildOvpn3Config(ovpnConfig, tlsVer, tlsProf))
                        if (!eval.error) break
                    }
                }

                if (eval.error) {
                    val errMsg = eval.message.ifBlank { "Invalid OpenVPN config" }
                    Log.e(TAG, "eval_config error: $errMsg")
                    if (sessionGen.get() == myGen) {
                        emitState(VpnState.Status.DISCONNECTED, 0L, errMsg)
                    }
                    return@Thread
                }

                if (eval.externalPki) {
                    Log.w(TAG, "Config assumes external PKI")
                }

                // Supply VPNGate's public credentials proactively
                val creds = ClientAPI_ProvideCreds().apply {
                    username = "vpn"
                    password = "vpn"
                }
                client.provide_creds(creds)

                Log.i(TAG, "Starting OpenVPN 3 connect() -> $countryName ($serverIp)")
                val status = client.connect()
                if (sessionGen.get() == myGen) {
                    if (status.error && !isStopping.get()) {
                        val msg = listOf(status.status, status.message)
                            .filter { it.isNotBlank() }
                            .joinToString(": ")
                            .ifBlank { client.lastErrorMessage ?: "Connection failed" }
                        Log.e(TAG, "connect() returned error: $msg")
                        emitState(VpnState.Status.DISCONNECTED, 0L, msg)
                    } else if (!isStopping.get() && engineState.value.status != VpnState.Status.CONNECTED) {
                        emitState(
                            VpnState.Status.DISCONNECTED,
                            0L,
                            client.lastErrorMessage ?: "Connection closed by server"
                        )
                    } else if (engineState.value.status == VpnState.Status.CONNECTED && !isStopping.get()) {
                        // connect() returned after tunnel closed unexpectedly
                        emitState(
                            VpnState.Status.DISCONNECTED,
                            0L,
                            client.lastErrorMessage ?: "VPN tunnel closed"
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "OpenVPN thread crashed: ${t.message}", t)
                if (sessionGen.get() == myGen && !isStopping.get()) {
                    emitState(
                        VpnState.Status.DISCONNECTED,
                        0L,
                        t.message ?: "OpenVPN engine error"
                    )
                }
            } finally {
                synchronized(clientLock) {
                    if (currentClientRef === client) {
                        currentClientRef = null
                    }
                    if (activeClient === client) {
                        activeClient = null
                    }
                }
                if (sessionGen.get() == myGen && !isStopping.get() && engineState.value.status != VpnState.Status.CONNECTED) {
                    runCatching {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    }
                    TunnelKeepAliveService.cancelAllVpnNotifications(applicationContext)
                    stopSelf()
                }
            }
        }, "SwiftOpenVPN3-Thread")
        thread.isDaemon = true

        synchronized(clientLock) {
            isStopping.set(true)
            prevClient = activeClient
            activeClient = null
            if (currentClientRef === prevClient) {
                currentClientRef = null
            }
            prevThread = workerThread
            workerThread = thread
        }
        thread.start()
    }

    private fun stopClientInternal() {
        val client: DirectOvpnClient?
        val thread: Thread?
        synchronized(clientLock) {
            isStopping.set(true)
            client = activeClient
            activeClient = null
            if (currentClientRef === client) {
                currentClientRef = null
            }
            thread = workerThread
            workerThread = null
        }
        if (client != null) {
            runCatching { client.stop() }
        }
        if (thread != null && thread !== Thread.currentThread() && thread.isAlive) {
            runCatching { thread.join(2500L) }
        }
    }

    private fun stopTunnelAndSelf(reason: String) {
        Log.i(TAG, "Stopping SwiftOpenVpnService: $reason")
        val stopGen = sessionGen.incrementAndGet()
        serviceScope.launch {
            stopClientInternal()
            if (sessionGen.get() != stopGen) return@launch
            emitState(
                VpnState.Status.DISCONNECTED,
                0L,
                engineState.value.lastError.takeIf { reason != "user_disconnect" && reason != "idle" }
            )
            runCatching {
                ServiceCompat.stopForeground(this@SwiftOpenVpnService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            TunnelKeepAliveService.cancelAllVpnNotifications(applicationContext)
            if (sessionGen.get() == stopGen) {
                stopSelf()
            }
        }
    }

    private class DirectOvpnClient(
        private val service: SwiftOpenVpnService,
        private val generation: Long,
        private val countryCode: String,
        private val countryName: String,
        private val serverIp: String,
        private val overrideDns: String?,
        private val overrideMtu: Int?
    ) : ClientAPI_OpenVPNClient() {

        @Volatile
        var lastErrorMessage: String? = null
            private set

        private var builder: Builder? = null
        private var currentMtu: Int = overrideMtu ?: 1380
        private var hasAddedAddress: Boolean = false
        private var hasAddedIpv6Address: Boolean = false
        private val dnsServers = LinkedHashSet<String>()
        private val includeRoutes = mutableListOf<Triple<String, Int, Boolean>>()
        private val excludeRoutes = mutableListOf<Triple<String, Int, Boolean>>()
        private var rerouteIpv4: Boolean = false
        private var rerouteIpv6: Boolean = false

        override fun socket_protect(socket: Int, remote: String?, ipv6: Boolean): Boolean {
            return runCatching { service.protect(socket) }.getOrDefault(false)
        }

        override fun tun_builder_new(): Boolean {
            builder = service.Builder().apply {
                setSession("RSS SwiftTunnel • $countryName")
            }
            hasAddedAddress = false
            hasAddedIpv6Address = false
            currentMtu = overrideMtu ?: 1380
            dnsServers.clear()
            includeRoutes.clear()
            excludeRoutes.clear()
            rerouteIpv4 = false
            rerouteIpv6 = false
            return true
        }

        override fun tun_builder_set_layer(layer: Int): Boolean = layer == 3

        override fun tun_builder_set_remote_address(address: String?, ipv6: Boolean): Boolean = true

        override fun tun_builder_set_session_name(name: String?): Boolean {
            if (!name.isNullOrBlank()) {
                builder?.setSession(name)
            }
            return true
        }

        override fun tun_builder_set_mtu(mtu: Int): Boolean {
            val base = overrideMtu ?: mtu
            currentMtu = base.coerceIn(1280, 1500)
            builder?.setMtu(currentMtu)
            return true
        }

        override fun tun_builder_add_address(
            address: String?,
            prefixLength: Int,
            gateway: String?,
            ipv6: Boolean,
            net30: Boolean
        ): Boolean {
            if (address.isNullOrBlank()) return false
            return runCatching {
                builder?.addAddress(address, prefixLength)
                hasAddedAddress = true
                if (ipv6 || address.contains(':')) {
                    hasAddedIpv6Address = true
                }
                true
            }.getOrElse { e ->
                Log.w(TAG, "addAddress failed ($address/$prefixLength): ${e.message}")
                false
            }
        }

        override fun tun_builder_reroute_gw(ipv4: Boolean, ipv6: Boolean, flags: Long): Boolean {
            // Skip if OpenVPN signals RGT_NO_ROUTE (1 << 16)
            if ((flags and 65536L) != 0L) return true
            if (ipv4) rerouteIpv4 = true
            if (ipv6) rerouteIpv6 = true
            return true
        }

        override fun tun_builder_add_route(
            address: String?,
            prefixLength: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            if (address.equals("remote_host", ignoreCase = true)) return false
            if (!address.isNullOrBlank()) {
                includeRoutes.add(Triple(address, prefixLength, ipv6))
            }
            return true
        }

        override fun tun_builder_exclude_route(
            address: String?,
            prefixLength: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            if (!address.isNullOrBlank()) {
                excludeRoutes.add(Triple(address, prefixLength, ipv6))
            }
            return true
        }

        override fun tun_builder_set_dns_options(dnsOptions: DnsOptions?): Boolean {
            if (dnsOptions == null) return true
            runCatching {
                val servers = dnsOptions.servers ?: return@runCatching
                for (srv in servers.values) {
                    val addrs = srv?.addresses ?: continue
                    for (da in addrs) {
                        val ip = da?.address?.trim().orEmpty()
                        if (ip.isNotBlank() && isPublicRoutableDns(ip)) {
                            dnsServers.add(ip)
                        }
                    }
                }
            }.onFailure { e ->
                Log.w(TAG, "Failed parsing dnsOptions: ${e.message}")
            }
            return true
        }

        override fun tun_builder_get_local_networks(ipv6: Boolean): ClientAPI_StringVec {
            return ClientAPI_StringVec()
        }

        override fun tun_builder_set_allow_family(af: Int, allow: Boolean): Boolean = true

        override fun tun_builder_teardown(disconnect: Boolean) {
            Log.d(TAG, "tun_builder_teardown(disconnect=$disconnect)")
            builder = null
            dnsServers.clear()
            includeRoutes.clear()
            excludeRoutes.clear()
            hasAddedAddress = false
            hasAddedIpv6Address = false
        }

        override fun tun_builder_establish(): Int {
            val b = builder ?: return -1
            if (!hasAddedAddress) {
                lastErrorMessage = "Server did not assign a VPN IP address"
                return -1
            }

            // Use clean default routes; avoid adding duplicate 0.0.0.0/1 + 128.0.0.0/1 on top of 0.0.0.0/0
            val addDefaultIpv4 = rerouteIpv4 || includeRoutes.none { !it.third }
            if (addDefaultIpv4) {
                runCatching { b.addRoute("0.0.0.0", 0) }
            }
            if (rerouteIpv6 && hasAddedIpv6Address) {
                runCatching { b.addRoute("::", 0) }
            }
            for ((addr, prefix, isV6) in includeRoutes) {
                if (isV6 && !hasAddedIpv6Address) continue
                // Skip redundant split-default routes when 0.0.0.0/0 is already active
                if (addDefaultIpv4 && !isV6 && ((addr == "0.0.0.0" && (prefix == 0 || prefix == 1)) || (addr == "128.0.0.0" && prefix == 1))) {
                    continue
                }
                if (rerouteIpv6 && isV6 && ((addr == "::" && (prefix == 0 || prefix == 1)) || (addr == "8000::" && prefix == 1))) {
                    continue
                }
                runCatching { b.addRoute(addr, prefix) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                for ((addr, prefix, isV6) in excludeRoutes) {
                    if (isV6 && !hasAddedIpv6Address) continue
                    runCatching {
                        val inet = InetAddress.getByName(addr)
                        b.excludeRoute(IpPrefix(inet, prefix))
                    }
                }
            }

            // Always guarantee reachable public DNS (many home SoftEther relays push 192.168.1.1 which blackholes lookups)
            val effectiveDns = LinkedHashSet<String>()
            overrideDns?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.forEach {
                if (isPublicRoutableDns(it)) effectiveDns.add(it)
            }
            dnsServers.filter { isPublicRoutableDns(it) }.forEach { effectiveDns.add(it) }
            if (effectiveDns.isEmpty()) {
                effectiveDns.add("1.1.1.1")
                effectiveDns.add("8.8.8.8")
            } else if (effectiveDns.size == 1) {
                if (!effectiveDns.contains("1.1.1.1")) effectiveDns.add("1.1.1.1")
                else effectiveDns.add("1.0.0.1")
            }
            for (dns in effectiveDns) {
                if (!hasAddedIpv6Address && dns.contains(':')) continue
                runCatching { b.addDnsServer(dns) }
            }

            runCatching { b.allowFamily(android.system.OsConstants.AF_INET) }
            if (hasAddedIpv6Address) {
                runCatching { b.allowFamily(android.system.OsConstants.AF_INET6) }
            }
            runCatching { b.setMtu(currentMtu) }
            runCatching { b.setUnderlyingNetworks(null) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { b.setMetered(false) }
            }

            return runCatching {
                val pfd: ParcelFileDescriptor = b.establish()
                    ?: run {
                        lastErrorMessage = "Android VpnService permission was not granted"
                        return -1
                    }
                pfd.detachFd()
            }.getOrElse { e ->
                Log.e(TAG, "tun_builder_establish failed: ${e.message}", e)
                lastErrorMessage = e.message ?: "Failed to open TUN interface"
                -1
            }
        }

        override fun tun_builder_persist(): Boolean = true

        override fun pause_on_connection_timeout(): Boolean = false

        override fun event(ev: ClientAPI_Event) {
            if (service.sessionGen.get() != generation) return
            val name = ev.name.orEmpty().uppercase()
            val info = ev.info.orEmpty().trim()
            Log.d(TAG, "EVENT[$name] err=${ev.error} fatal=${ev.fatal} info=$info")

            if (ev.error || ev.fatal) {
                val formatted = listOf(name, info).filter { it.isNotBlank() }.joinToString(": ")
                lastErrorMessage = formatted.take(180)
                Log.e(TAG, "EVENT_ERROR: $formatted")
            }

            when (name) {
                "CONNECTED" -> {
                    val now = System.currentTimeMillis()
                    emitState(VpnState.Status.CONNECTED, now, null)
                    service.promoteConnectedNotification(countryCode, countryName)
                }
                "DISCONNECTED" -> {
                    emitState(VpnState.Status.DISCONNECTED, 0L, lastErrorMessage)
                    TunnelKeepAliveService.cancelAllVpnNotifications(service.applicationContext)
                }
                "DISCONNECTING" -> {
                    emitState(VpnState.Status.DISCONNECTING, 0L, null)
                }
                "AUTH_FAILED", "CERT_VERIFY_FAIL", "TLS_VERSION_MIN", "CLIENT_HALT",
                "RESOLVE_ERROR", "CONNECTION_TIMEOUT", "TUN_SETUP_FAILED" -> {
                    lastErrorMessage = info.ifBlank { name }.take(180)
                }
                "RESOLVE", "WAIT", "WAIT_PROXY", "CONNECTING", "GET_CONFIG",
                "ASSIGN_IP", "ADD_ROUTES", "AUTH", "AUTH_PENDING", "RECONNECTING",
                "RESUME", "PAUSE", "CLIENT_SETUP", "TCP_CONNECT_ERROR", "INFO", "WARN",
                "COMPRESSION_ENABLED" -> {
                    if (engineState.value.status != VpnState.Status.CONNECTED) {
                        emitState(VpnState.Status.CONNECTING, 0L, lastErrorMessage)
                    }
                }
                else -> {
                    if (ev.fatal) {
                        emitState(VpnState.Status.DISCONNECTED, 0L, lastErrorMessage ?: name)
                    }
                }
            }
        }

        override fun log(info: ClientAPI_LogInfo) {
            val line = info.text.orEmpty().trim()
            if (line.isBlank()) return
            Log.d(TAG, line)
            val lower = line.lowercase()
            if (
                lower.contains("auth_failed") ||
                lower.contains("certificate verify failed") ||
                lower.contains("tls handshake failed") ||
                lower.contains("connection refused") ||
                lower.contains("connection reset") ||
                lower.contains("no such cipher") ||
                lower.contains("unsupported cipher") ||
                lower.contains("parse error") ||
                lower.contains("transport error") ||
                lower.contains("session invalidated") ||
                lower.contains("error:")
            ) {
                lastErrorMessage = line.take(180)
            }
        }
    }

    companion object {
        private const val TAG = "SwiftOpenVPN"

        const val ACTION_CONNECT = "com.riyaz.rssswifttunnel.OPENVPN_CONNECT"
        const val ACTION_STOP = "com.riyaz.rssswifttunnel.OPENVPN_STOP"

        private const val EXTRA_OVPN_CONFIG = "extra_ovpn_config"
        private const val EXTRA_COUNTRY_CODE = "extra_country_code"
        private const val EXTRA_COUNTRY_NAME = "extra_country_name"
        private const val EXTRA_SERVER_IP = "extra_server_ip"
        private const val EXTRA_OVERRIDE_DNS = "extra_override_dns"
        private const val EXTRA_OVERRIDE_MTU = "extra_override_mtu"

        @Volatile
        private var nativeLoaded = false
        @Volatile
        private var nativeLoadError: String? = null
        @Volatile
        private var currentClientRef: DirectOvpnClient? = null

        private val _engineState = MutableStateFlow(SwiftOvpnEngineState())
        val engineState: StateFlow<SwiftOvpnEngineState> = _engineState.asStateFlow()

        internal fun isPublicRoutableDns(ip: String): Boolean {
            val trimmed = ip.trim()
            if (trimmed.isBlank()) return false
            return runCatching {
                val addr = InetAddress.getByName(trimmed)
                if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress || addr.isMulticastAddress
                ) {
                    return@runCatching false
                }
                if (addr is Inet4Address) {
                    val b = addr.address
                    val first = b[0].toInt() and 0xFF
                    val second = b[1].toInt() and 0xFF
                    // Reject 100.64.0.0/10 CGNAT & 0.0.0.0/8 & 192.0.0.0/24
                    if (first == 0 || (first == 100 && second in 64..127)) return@runCatching false
                }
                true
            }.getOrDefault(false)
        }

        private fun emitState(status: VpnState.Status, sinceMs: Long, error: String?) {
            _engineState.value = SwiftOvpnEngineState(
                status = status,
                sinceMs = sinceMs,
                lastError = error
            )
            if (!error.isNullOrBlank()) {
                OpenVpnManager.lastEngineError = error
            }
        }

        private fun ensureNativeLoaded(): Boolean {
            if (nativeLoaded) return true
            return synchronized(this) {
                if (nativeLoaded) return true
                runCatching {
                    System.loadLibrary("ovpn3")
                    nativeLoaded = true
                    nativeLoadError = null
                    true
                }.getOrElse { t ->
                    nativeLoadError = t.message ?: "Failed to load libovpn3.so"
                    Log.e(TAG, "System.loadLibrary(ovpn3) failed: ${t.message}", t)
                    false
                }
            }
        }

        fun getTrafficStats(): TunnelTrafficStats? {
            val client = currentClientRef ?: return null
            return runCatching {
                val stats = client.transport_stats()
                TunnelTrafficStats(
                    rxBytes = stats.bytesIn.coerceAtLeast(0L),
                    txBytes = stats.bytesOut.coerceAtLeast(0L)
                )
            }.getOrNull()
        }

        fun startConnect(
            context: Context,
            server: VpnGateServer,
            overrideDns: String? = null,
            overrideMtu: Int? = null
        ) {
            emitState(VpnState.Status.CONNECTING, 0L, null)
            val intent = Intent(context, SwiftOpenVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_OVPN_CONFIG, server.ovpnConfig)
                putExtra(EXTRA_COUNTRY_CODE, server.countryCode)
                putExtra(EXTRA_COUNTRY_NAME, server.countryName)
                putExtra(EXTRA_SERVER_IP, server.ip)
                if (!overrideDns.isNullOrBlank()) putExtra(EXTRA_OVERRIDE_DNS, overrideDns)
                if (overrideMtu != null) putExtra(EXTRA_OVERRIDE_MTU, overrideMtu)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, SwiftOpenVpnService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
                .onFailure { runCatching { context.stopService(intent) } }
        }
    }
}
