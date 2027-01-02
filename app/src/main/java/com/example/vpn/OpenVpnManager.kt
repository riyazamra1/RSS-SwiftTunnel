package com.example.vpn

import android.content.Context
import android.util.Log
import com.example.model.VpnGateServer
import com.example.model.countryCodeToFlag
import com.tim.basevpn.vpn.api.VpnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
 * Process-scoped real OpenVPN manager backed directly by SwiftOpenVpnService (OpenVPN 3 C++ libovpn3.so).
 * Runs in the main process with stopWithTask="false" so country tunnels stay connected even when
 * the app is closed, with full legacy algorithm / SHA-1 cert support for VPNGate relays.
 */
class OpenVpnManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _session = MutableStateFlow(ActiveOpenVpnSession())
    val session: StateFlow<ActiveOpenVpnSession> = _session.asStateFlow()

    init {
        scope.launch {
            SwiftOpenVpnService.engineState.collect { st ->
                val cur = _session.value
                val since = when {
                    st.status == VpnState.Status.CONNECTED && st.sinceMs > 0L -> st.sinceMs
                    st.status == VpnState.Status.CONNECTED && cur.connectedSinceEpochMs > 0L -> cur.connectedSinceEpochMs
                    st.status == VpnState.Status.CONNECTED -> System.currentTimeMillis()
                    st.status == VpnState.Status.DISCONNECTED -> 0L
                    else -> cur.connectedSinceEpochMs
                }
                _session.value = cur.copy(
                    status = st.status,
                    connectedSinceEpochMs = since
                )
                if (!st.lastError.isNullOrBlank()) {
                    lastEngineError = st.lastError
                }
                if (st.status == VpnState.Status.DISCONNECTED &&
                    !RealWireGuardManager.getInstance(appContext).isTunnelUp()
                ) {
                    TunnelKeepAliveService.cancelAllVpnNotifications(appContext)
                }
            }
        }
    }

    fun isTunnelUp(): Boolean = _session.value.isUp

    fun getTrafficStats(): TunnelTrafficStats? =
        if (isTunnelUp()) SwiftOpenVpnService.getTrafficStats() else null

    suspend fun connectServer(server: VpnGateServer, timeoutMs: Long = 20_000L): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                lastEngineError = null

                // Lower previous OpenVPN tunnel cleanly before switching servers
                if (_session.value.isUp || _session.value.isBusy) {
                    SwiftOpenVpnService.stop(appContext)
                    withTimeoutOrNull(3500L) {
                        SwiftOpenVpnService.engineState.first { it.status == VpnState.Status.DISCONNECTED }
                    }
                    delay(200L)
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

                SwiftOpenVpnService.startConnect(appContext, server)

                val startTime = System.currentTimeMillis()
                val terminal = withTimeoutOrNull(timeoutMs) {
                    SwiftOpenVpnService.engineState.first { st ->
                        when (st.status) {
                            VpnState.Status.CONNECTED -> true
                            VpnState.Status.DISCONNECTED ->
                                // Wait briefly after start so previous DISCONNECTED never aborts a new handshake
                                (System.currentTimeMillis() - startTime > 400L) || !st.lastError.isNullOrBlank()
                            VpnState.Status.CONNECTING,
                            VpnState.Status.CONNECTING_IPC,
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
                    TunnelKeepAliveService.lastLocationTitle = title
                    Result.success(Unit)
                } else {
                    val detail = (terminal?.lastError ?: lastEngineError)?.takeIf { it.isNotBlank() }
                    SwiftOpenVpnService.stop(appContext)
                    _session.value = ActiveOpenVpnSession()
                    TunnelKeepAliveService.cancelAllVpnNotifications(appContext)
                    val reason = when {
                        detail != null -> "${server.ip}: $detail"
                        terminal == null -> "Server ${server.ip} timed out"
                        else -> "Server ${server.ip} closed connection"
                    }
                    Result.failure(IllegalStateException(reason))
                }
            } catch (e: Throwable) {
                Log.e("OpenVpnManager", "OpenVPN connect failed: ${e.message}", e)
                SwiftOpenVpnService.stop(appContext)
                _session.value = ActiveOpenVpnSession()
                TunnelKeepAliveService.cancelAllVpnNotifications(appContext)
                Result.failure(e)
            }
        }

    suspend fun disconnect(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            SwiftOpenVpnService.stop(appContext)
            withTimeoutOrNull(3000L) {
                SwiftOpenVpnService.engineState.first { it.status == VpnState.Status.DISCONNECTED }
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
