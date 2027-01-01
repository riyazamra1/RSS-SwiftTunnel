package com.example.vpn

import android.content.Context
import android.util.Log
import com.example.model.VpnGateServer
import com.example.model.countryCodeToFlag
import com.tim.basevpn.vpn.api.VpnClientApiFactory
import com.tim.basevpn.vpn.api.VpnClientApiHandle
import com.tim.basevpn.vpn.api.VpnConfig
import com.tim.basevpn.vpn.api.VpnState
import com.tim.openvpn.OpenVpnProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ActiveOpenVpnSession(
    val status: VpnState.Status = VpnState.Status.DISCONNECTED,
    val countryCode: String = "",
    val countryName: String = "",
    val serverIp: String = "",
    val hostName: String = "",
    val speedMbps: Double = 0.0,
    val connectedSinceEpochMs: Long = 0L
) {
    val isUp: Boolean get() = status == VpnState.Status.CONNECTED
    val isBusy: Boolean get() = status == VpnState.Status.CONNECTING || status == VpnState.Status.CONNECTING_IPC
}

/**
 * Process-scoped real OpenVPN engine backed by io.github.tim06:vpnprotocols-openvpn (OpenVPN 3 C++).
 * Runs in :openvpn service process with stopWithTask="false" so country tunnels stay connected
 * even when the user closes or swipes the app away.
 */
class OpenVpnManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var apiHandle: VpnClientApiHandle? = null

    private val _session = MutableStateFlow(ActiveOpenVpnSession())
    val session: StateFlow<ActiveOpenVpnSession> = _session.asStateFlow()

    @Synchronized
    private fun ensureHandle(): VpnClientApiHandle? {
        apiHandle?.let { return it }
        val created = runCatching {
            VpnClientApiFactory.createAppScoped(appContext, OpenVpnProtocol.descriptor)
        }.onFailure {
            Log.e("OpenVpnManager", "Failed to create OpenVPN IPC handle: ${it.message}", it)
        }.getOrNull()

        if (created != null) {
            apiHandle = created
            scope.launch {
                runCatching {
                    created.api.observeState().collect { state ->
                        val cur = _session.value
                        val since = when {
                            state.status == VpnState.Status.CONNECTED && state.sinceMs > 0L -> state.sinceMs
                            state.status == VpnState.Status.CONNECTED && cur.connectedSinceEpochMs > 0L -> cur.connectedSinceEpochMs
                            state.status == VpnState.Status.CONNECTED -> System.currentTimeMillis()
                            state.status == VpnState.Status.DISCONNECTED -> 0L
                            else -> cur.connectedSinceEpochMs
                        }
                        _session.value = cur.copy(
                            status = state.status,
                            connectedSinceEpochMs = since
                        )
                        if (state.status == VpnState.Status.DISCONNECTED &&
                            !RealWireGuardManager.getInstance(appContext).isTunnelUp()
                        ) {
                            TunnelKeepAliveService.stop(appContext)
                        }
                    }
                }
            }
        }
        return created
    }

    fun isTunnelUp(): Boolean = _session.value.isUp

    suspend fun connectServer(server: VpnGateServer, timeoutMs: Long = 18_000L): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                lastEngineError = null
                val handle = ensureHandle()
                    ?: return@withContext Result.failure(IllegalStateException("OpenVPN engine unavailable on this device"))

                // Clear previous OpenVPN session cleanly before switching country servers
                if (_session.value.isUp || _session.value.isBusy) {
                    runCatching { handle.api.disconnect("switch_country") }
                    withTimeoutOrNull(3500) {
                        handle.api.observeState().first { it.status == VpnState.Status.DISCONNECTED }
                    }
                }

                _session.value = ActiveOpenVpnSession(
                    status = VpnState.Status.CONNECTING,
                    countryCode = server.countryCode,
                    countryName = server.countryName,
                    serverIp = server.ip,
                    hostName = server.hostName,
                    speedMbps = server.speedMbps,
                    connectedSinceEpochMs = 0L
                )

                handle.api.connect(VpnConfig(server.ovpnConfig), "user_country_select")

                val startTime = System.currentTimeMillis()
                var sawConnecting = false
                val terminal = withTimeoutOrNull(timeoutMs) {
                    handle.api.observeState().first { st ->
                        when (st.status) {
                            VpnState.Status.CONNECTING_IPC,
                            VpnState.Status.CONNECTING -> {
                                sawConnecting = true
                                false
                            }
                            VpnState.Status.CONNECTED -> true
                            VpnState.Status.DISCONNECTED -> {
                                // Ignore initial stale DISCONNECTED state before handshake starts.
                                (sawConnecting && System.currentTimeMillis() - startTime > 1200L) ||
                                    (System.currentTimeMillis() - startTime > 6000L)
                            }
                            VpnState.Status.DISCONNECTING -> false
                        }
                    }
                }

                if (terminal?.status == VpnState.Status.CONNECTED) {
                    _session.value = _session.value.copy(
                        status = VpnState.Status.CONNECTED,
                        connectedSinceEpochMs = if (terminal.sinceMs > 0L) terminal.sinceMs else System.currentTimeMillis()
                    )
                    val flag = countryCodeToFlag(server.countryCode)
                    val title = if (flag.isNotBlank()) "$flag ${server.countryName}" else server.countryName
                    TunnelKeepAliveService.start(appContext, title, "↓ 0.0 Mbps  ↑ 0.0 Mbps")
                    Result.success(Unit)
                } else {
                    runCatching { handle.api.disconnect("handshake_timeout") }
                    _session.value = ActiveOpenVpnSession()
                    TunnelKeepAliveService.stop(appContext)
                    val detail = lastEngineError?.takeIf { it.isNotBlank() }
                    val reason = when {
                        detail != null -> "Server ${server.ip}: $detail"
                        terminal == null -> "Server ${server.ip} timed out"
                        else -> "Server ${server.ip} refused or closed connection"
                    }
                    Result.failure(IllegalStateException(reason))
                }
            } catch (e: Throwable) {
                Log.e("OpenVpnManager", "OpenVPN connect failed: ${e.message}", e)
                _session.value = ActiveOpenVpnSession()
                TunnelKeepAliveService.stop(appContext)
                Result.failure(e)
            }
        }

    suspend fun disconnect(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val handle = apiHandle ?: run {
                _session.value = ActiveOpenVpnSession()
                TunnelKeepAliveService.stop(appContext)
                return@withContext Result.success(Unit)
            }
            runCatching { handle.api.disconnect("user_disconnect") }
            withTimeoutOrNull(3000) {
                handle.api.observeState().first { it.status == VpnState.Status.DISCONNECTED }
            }
            _session.value = ActiveOpenVpnSession()
            if (!RealWireGuardManager.getInstance(appContext).isTunnelUp()) {
                TunnelKeepAliveService.stop(appContext)
            }
            Result.success(Unit)
        } catch (e: Throwable) {
            _session.value = ActiveOpenVpnSession()
            if (!RealWireGuardManager.getInstance(appContext).isTunnelUp()) {
                TunnelKeepAliveService.stop(appContext)
            }
            Result.failure(e)
        }
    }

    companion object {
        @Volatile
        var lastEngineError: String? = null

        @Volatile
        private var instance: OpenVpnManager? = null

        fun getInstance(context: Context): OpenVpnManager {
            return instance ?: synchronized(this) {
                instance ?: OpenVpnManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
