package com.example.viewmodel

import android.app.Application
import android.net.TrafficStats
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.VpnPreferencesRepository
import com.example.model.ConnectionState
import com.example.model.DnsPreset
import com.example.model.NetworkProbeNode
import com.example.model.SecurityCheckItem
import com.example.model.SecurityCheckStatus
import com.example.model.ServerSort
import com.example.model.SessionLogItem
import com.example.model.SpeedTestRecord
import com.example.model.SplitTunnelApp
import com.example.model.ThemeMode
import com.example.model.VpnProtocol
import com.example.model.WireGuardKeyPair
import com.example.model.WireGuardProfile
import com.example.network.RealNetworkEngine
import com.example.update.GitHubReleaseInfo
import com.example.update.GitHubUpdateManager
import com.example.update.UpdateCheckResult
import com.example.vpn.RealWireGuardManager
import com.example.vpn.WarpAutoProvisioner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

data class SpeedTestUiState(
    val isTesting: Boolean = false,
    val phaseLabel: String = "Tap Run Benchmark for a real Cloudflare speed test",
    val liveGaugeMbps: Double = 0.0,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val pingMs: Int = 0,
    val jitterMs: Int = 0,
    val packetLossPct: Double = 0.0,
    val progress: Float = 0f,
    val gradeLabel: String = "",
    val errorMessage: String? = null,
    val samples: List<Double> = emptyList(),
    val isAuditingSecurity: Boolean = false,
    val securityChecks: List<SecurityCheckItem> = defaultSecurityChecks()
)

private fun defaultSecurityChecks(): List<SecurityCheckItem> = listOf(
    SecurityCheckItem("vpn", "VPN Interface (TUN)", "Checks Android TRANSPORT_VPN active state", SecurityCheckStatus.IDLE),
    SecurityCheckItem("ip", "Public IP Lookup", "Queries real exit IP via api.ipify.org", SecurityCheckStatus.IDLE),
    SecurityCheckItem("dns", "Live DNS Resolution", "Measures real DNS lookup & active servers", SecurityCheckStatus.IDLE),
    SecurityCheckItem("ipv6", "IPv6 Exposure Check", "Inspects LinkProperties for global IPv6", SecurityCheckStatus.IDLE)
)

data class UpdateUiState(
    val repoSlug: String = "",
    val autoCheckEnabled: Boolean = true,
    val skippedTag: String = "",
    val lastCheckedLabel: String = "",
    val isChecking: Boolean = false,
    val statusMessage: String = "Configure a GitHub repository to check releases",
    val availableRelease: GitHubReleaseInfo? = null,
    val showUpdateDialog: Boolean = false
)

data class VpnUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val connectionPhase: String = "Tap Connect for instant WireGuard encryption",
    val connectionError: String? = null,
    val handshakeProgress: Float = 0f,
    val profiles: List<WireGuardProfile> = emptyList(),
    val selectedProfileId: String = "",
    val probeNodes: List<NetworkProbeNode> = defaultProbeNodes(),
    val favoriteProfileIds: Set<String> = emptySet(),
    val isRefreshingPings: Boolean = false,
    val serverSort: ServerSort = ServerSort.LOWEST_PING,
    val protocol: VpnProtocol = VpnProtocol.WIREGUARD,
    val dnsPreset: DnsPreset = DnsPreset.CLOUDFLARE,
    val customDnsIp: String = "",
    val mtuSize: Int = 1380,
    val useProfileDefaults: Boolean = true,
    val killSwitchEnabled: Boolean = true,
    val splitTunnelingEnabled: Boolean = false,
    val adBlockerEnabled: Boolean = true,
    val ipv6LeakGuardEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val downloadSpeedMbps: Double = 0.0,
    val uploadSpeedMbps: Double = 0.0,
    val peakDownloadMbps: Double = 0.0,
    val downloadHistory: List<Double> = List(20) { 0.0 },
    val uploadHistory: List<Double> = List(20) { 0.0 },
    val telemetrySourceLabel: String = "DEVICE NETWORK",
    val pingMs: Int? = null,
    val connectedTimeSeconds: Long = 0,
    val dataTransferredMb: Double = 0.0,
    val excludedApps: Set<String> = emptySet(),
    val searchQuery: String = "",
    val keyPair: WireGuardKeyPair = WireGuardKeyPair("", "", ""),
    val speedTest: SpeedTestUiState = SpeedTestUiState(),
    val speedHistory: List<SpeedTestRecord> = emptyList(),
    val sessionLogs: List<SessionLogItem> = emptyList(),
    val publicIpAddress: String = "Checking...",
    val networkTransportLabel: String = "Checking...",
    val systemDnsServers: List<String> = emptyList(),
    val isVpnTransportActive: Boolean = false,
    val isFetchingIp: Boolean = false,
    val statusBannerMessage: String? = null,
    val update: UpdateUiState = UpdateUiState()
) {
    val selectedProfile: WireGuardProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()

    val activeDnsPrimary: String
        get() = if (dnsPreset == DnsPreset.CUSTOM && customDnsIp.isNotBlank()) customDnsIp else dnsPreset.primaryIp.ifBlank { "1.1.1.1" }
}

private fun defaultProbeNodes(): List<NetworkProbeNode> = listOf(
    NetworkProbeNode("cf", "Cloudflare Edge", "1.1.1.1", 443, "Global Anycast"),
    NetworkProbeNode("gg", "Google DNS Edge", "8.8.8.8", 443, "Global Anycast"),
    NetworkProbeNode("q9", "Quad9 Security", "9.9.9.9", 443, "Global Anycast"),
    NetworkProbeNode("od", "OpenDNS Edge", "208.67.222.222", 443, "Global Anycast")
)

object AppSplitCatalog {
    val commonApps: List<SplitTunnelApp> = listOf(
        SplitTunnelApp("com.android.chrome", "Chrome Browser", "Browser"),
        SplitTunnelApp("com.google.android.apps.maps", "Google Maps", "Travel"),
        SplitTunnelApp("com.google.android.youtube", "YouTube", "Media"),
        SplitTunnelApp("com.spotify.music", "Spotify", "Media"),
        SplitTunnelApp("com.whatsapp", "WhatsApp", "Social"),
        SplitTunnelApp("org.telegram.messenger", "Telegram", "Social"),
        SplitTunnelApp("com.google.android.gm", "Gmail", "Productivity"),
        SplitTunnelApp("com.android.vending", "Google Play Store", "System")
    )
}

class VpnViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = VpnPreferencesRepository(application)
    private val wireGuard = RealWireGuardManager.getInstance(application)
    private val _uiState = MutableStateFlow(VpnUiState())
    val uiState: StateFlow<VpnUiState> = _uiState.asStateFlow()

    val splitTunnelApps: List<SplitTunnelApp> = AppSplitCatalog.commonApps

    private var telemetryJob: Job? = null
    private var timerJob: Job? = null
    private var speedTestJob: Job? = null
    private var auditJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching {
                val saved = repo.settingsFlow.first()
                val keyPair = saved.keyPair ?: repo.getOrCreateKeyPair()
                val selectedId = saved.selectedProfileId.ifBlank { saved.profiles.firstOrNull()?.id.orEmpty() }
                _uiState.update {
                    it.copy(
                        profiles = saved.profiles,
                        selectedProfileId = selectedId,
                        protocol = saved.protocol,
                        dnsPreset = saved.dnsPreset,
                        customDnsIp = saved.customDnsIp,
                        mtuSize = saved.mtuSize,
                        useProfileDefaults = saved.useProfileDnsAndMtu,
                        killSwitchEnabled = saved.killSwitchEnabled,
                        splitTunnelingEnabled = saved.splitTunnelingEnabled,
                        adBlockerEnabled = saved.adBlockerEnabled,
                        ipv6LeakGuardEnabled = saved.ipv6LeakGuardEnabled,
                        themeMode = saved.themeMode,
                        favoriteProfileIds = saved.favoriteProfileIds,
                        excludedApps = saved.excludedApps,
                        keyPair = keyPair,
                        speedHistory = saved.speedHistory,
                        sessionLogs = saved.sessionLogs,
                        connectionPhase = if (saved.profiles.isEmpty()) {
                            "Tap Connect for instant WireGuard encryption"
                        } else {
                            "Ready to connect (${saved.profiles.firstOrNull { it.id == selectedId }?.name ?: "WireGuard"})"
                        },
                        update = UpdateUiState(
                            repoSlug = saved.githubRepo,
                            autoCheckEnabled = saved.autoCheckUpdates,
                            skippedTag = saved.skippedUpdateTag,
                            lastCheckedLabel = saved.lastUpdateCheckLabel,
                            statusMessage = if (saved.githubRepo.isBlank()) {
                                "Set your GitHub owner/repo to enable auto-check"
                            } else {
                                "Watching ${saved.githubRepo}"
                            }
                        )
                    )
                }
            }.onFailure {
                val fallbackKeys = RealWireGuardManager.generateRealKeyPair()
                _uiState.update { it.copy(keyPair = fallbackKeys) }
            }

            // Restore active tunnel immediately if user reopened app while VPN remained connected
            val session = wireGuard.activeSession.value
            if (session.isUp || wireGuard.isTunnelUp()) {
                val elapsed = if (session.connectedSinceEpochMs > 0L) {
                    ((System.currentTimeMillis() - session.connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                } else 0L
                _uiState.update { st ->
                    st.copy(
                        selectedProfileId = session.profileId.ifBlank { st.selectedProfileId },
                        connectionState = ConnectionState.CONNECTED,
                        connectionPhase = "Real WireGuard tunnel active",
                        handshakeProgress = 1f,
                        connectedTimeSeconds = elapsed,
                        telemetrySourceLabel = "WIREGUARD TUNNEL",
                        isVpnTransportActive = true
                    )
                }
                startTimerLoop()
            }

            observeActiveTunnelSession()
            refreshNetworkAndIp()
            refreshPings()
            startLiveTrafficLoop()

            // Automatically check GitHub Releases on launch when configured
            val u = _uiState.value.update
            if (u.autoCheckEnabled && u.repoSlug.isNotBlank()) {
                checkForUpdates(manual = false)
            }
        }
    }

    private fun observeActiveTunnelSession() {
        viewModelScope.launch {
            wireGuard.activeSession.collect { session ->
                val curState = _uiState.value.connectionState
                if (!session.isUp && curState == ConnectionState.CONNECTED) {
                    // Tunnel was disconnected externally (e.g. notification Disconnect action)
                    timerJob?.cancel()
                    recordSessionIfNeeded()
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            connectionPhase = if (it.selectedProfile != null) "Ready: ${it.selectedProfile!!.name}" else "Add a WireGuard .conf tunnel",
                            handshakeProgress = 0f,
                            connectedTimeSeconds = 0,
                            telemetrySourceLabel = "DEVICE NETWORK",
                            downloadHistory = List(20) { 0.0 },
                            uploadHistory = List(20) { 0.0 },
                            statusBannerMessage = "Tunnel disconnected"
                        )
                    }
                    refreshNetworkAndIp()
                } else if (session.isUp && curState == ConnectionState.DISCONNECTED) {
                    val elapsed = if (session.connectedSinceEpochMs > 0L) {
                        ((System.currentTimeMillis() - session.connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                    } else 0L
                    _uiState.update {
                        it.copy(
                            selectedProfileId = session.profileId.ifBlank { it.selectedProfileId },
                            connectionState = ConnectionState.CONNECTED,
                            connectionPhase = "Real WireGuard tunnel active",
                            handshakeProgress = 1f,
                            connectedTimeSeconds = elapsed,
                            telemetrySourceLabel = "WIREGUARD TUNNEL",
                            isVpnTransportActive = true
                        )
                    }
                    startTimerLoop()
                }
            }
        }
    }

    fun refreshNetworkAndIp() {
        val context = getApplication<Application>()
        val snapshot = RealNetworkEngine.getNetworkSnapshot(context)
        val wgUp = wireGuard.isTunnelUp()
        _uiState.update {
            it.copy(
                networkTransportLabel = snapshot.transportLabel,
                systemDnsServers = snapshot.dnsServers,
                isVpnTransportActive = snapshot.isVpnTransportActive || wgUp,
                isFetchingIp = snapshot.isOnline
            )
        }
        if (!snapshot.isOnline) {
            _uiState.update { it.copy(publicIpAddress = "Offline", isFetchingIp = false) }
            return
        }
        viewModelScope.launch {
            val res = RealNetworkEngine.fetchPublicIp()
            _uiState.update {
                it.copy(
                    publicIpAddress = res.getOrElse { "Unavailable" },
                    isFetchingIp = false
                )
            }
        }
    }

    fun refreshPings() {
        if (_uiState.value.isRefreshingPings) return
        _uiState.update { it.copy(isRefreshingPings = true) }
        viewModelScope.launch {
            val currentProbes = _uiState.value.probeNodes
            val updatedProbes = currentProbes.map { node ->
                val ms = RealNetworkEngine.measureTcpPingMs(node.host, node.port)
                node.copy(pingMs = ms)
            }
            val currentProfiles = _uiState.value.profiles
            val updatedProfiles = currentProfiles.map { profile ->
                val ms = RealNetworkEngine.measureEndpointPingMs(profile.endpoint)
                profile.copy(lastPingMs = ms)
            }
            val selectedPing = updatedProfiles.firstOrNull { it.id == _uiState.value.selectedProfileId }?.lastPingMs
                ?: updatedProbes.mapNotNull { it.pingMs }.minOrNull()

            _uiState.update {
                it.copy(
                    probeNodes = updatedProbes,
                    profiles = updatedProfiles,
                    pingMs = selectedPing,
                    isRefreshingPings = false,
                    statusBannerMessage = if (selectedPing != null) {
                        "Real latency measured (${selectedPing} ms)"
                    } else {
                        "Could not reach endpoints (check internet)"
                    }
                )
            }
        }
    }

    fun selectProfile(profile: WireGuardProfile) {
        _uiState.update {
            it.copy(
                selectedProfileId = profile.id,
                pingMs = profile.lastPingMs ?: it.pingMs,
                connectionError = null,
                connectionPhase = if (it.connectionState == ConnectionState.CONNECTED) it.connectionPhase else "Ready: ${profile.name}"
            )
        }
        viewModelScope.launch { repo.setSelectedProfileId(profile.id) }
    }

    fun addProfileFromConf(name: String, rawConf: String): Result<WireGuardProfile> {
        val parsed = RealWireGuardManager.parseProfileFromConf(name, rawConf)
        parsed.onSuccess { profile ->
            val updated = listOf(profile) + _uiState.value.profiles
            _uiState.update {
                it.copy(
                    profiles = updated,
                    selectedProfileId = profile.id,
                    connectionError = null,
                    connectionPhase = "Ready: ${profile.name}",
                    statusBannerMessage = "Imported WireGuard tunnel \"${profile.name}\""
                )
            }
            viewModelScope.launch {
                repo.saveProfiles(updated)
                repo.setSelectedProfileId(profile.id)
                val ms = RealNetworkEngine.measureEndpointPingMs(profile.endpoint)
                if (ms != null) {
                    _uiState.update { st ->
                        st.copy(
                            profiles = st.profiles.map { p -> if (p.id == profile.id) p.copy(lastPingMs = ms) else p },
                            pingMs = if (st.selectedProfileId == profile.id) ms else st.pingMs
                        )
                    }
                }
            }
        }
        return parsed
    }

    fun importConfFromUri(uri: Uri) {
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val content = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Unable to read selected file")
                    val rawName = uri.lastPathSegment
                        ?.substringAfterLast('/')
                        ?.substringBeforeLast('.')
                        ?.ifBlank { "Imported Tunnel" } ?: "Imported Tunnel"
                    Pair(rawName, content)
                }
            }
            readResult.fold(
                onSuccess = { (name, text) ->
                    val parsed = addProfileFromConf(name, text)
                    if (parsed.isFailure) {
                        _uiState.update {
                            it.copy(statusBannerMessage = "Invalid .conf: ${parsed.exceptionOrNull()?.message}")
                        }
                    }
                },
                onFailure = { e ->
                    _uiState.update { it.copy(statusBannerMessage = "Import failed: ${e.message}") }
                }
            )
        }
    }

    fun deleteProfile(profileId: String) {
        val state = _uiState.value
        val wasSelectedConnected = state.selectedProfileId == profileId && state.connectionState == ConnectionState.CONNECTED
        val updated = state.profiles.filterNot { it.id == profileId }
        val nextSelected = if (state.selectedProfileId == profileId) updated.firstOrNull()?.id.orEmpty() else state.selectedProfileId

        _uiState.update {
            it.copy(
                profiles = updated,
                selectedProfileId = nextSelected,
                connectionPhase = if (updated.isEmpty()) "Import a real WireGuard .conf tunnel to connect" else "Ready to connect",
                statusBannerMessage = "Removed tunnel profile"
            )
        }
        viewModelScope.launch {
            if (wasSelectedConnected) disconnect()
            repo.saveProfiles(updated)
            repo.setSelectedProfileId(nextSelected)
        }
    }

    fun toggleFavoriteProfile(profileId: String) {
        val updated = _uiState.value.favoriteProfileIds.toMutableSet().apply {
            if (!add(profileId)) remove(profileId)
        }
        _uiState.update { it.copy(favoriteProfileIds = updated) }
        viewModelScope.launch { repo.setFavoriteProfiles(updated) }
    }

    fun setServerSort(sort: ServerSort) {
        _uiState.update { it.copy(serverSort = sort) }
    }

    fun connect() {
        val state = _uiState.value
        if (state.connectionState == ConnectionState.CONNECTED || state.connectionState == ConnectionState.CONNECTING) return

        val existingProfile = state.selectedProfile
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                connectionError = null,
                connectionPhase = if (existingProfile == null) {
                    "Setting up Cloudflare WARP tunnel..."
                } else {
                    "Starting WireGuard (${existingProfile.name})..."
                },
                handshakeProgress = if (existingProfile == null) 0.25f else 0.5f
            )
        }

        viewModelScope.launch {
            val profile = existingProfile ?: run {
                val provisioned = WarpAutoProvisioner.registerFreeTunnel()
                val created = provisioned.getOrElse { err ->
                    val reason = err.message ?: "Unable to auto-create WARP tunnel"
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            connectionError = reason,
                            connectionPhase = "Tap Connect to retry",
                            handshakeProgress = 0f,
                            statusBannerMessage = reason
                        )
                    }
                    return@launch
                }
                val updatedProfiles = listOf(created) + _uiState.value.profiles
                repo.saveProfiles(updatedProfiles)
                repo.setSelectedProfileId(created.id)
                _uiState.update {
                    it.copy(
                        profiles = updatedProfiles,
                        selectedProfileId = created.id,
                        connectionPhase = "Starting WireGuard (${created.name})...",
                        handshakeProgress = 0.65f
                    )
                }
                created
            }

            val latestState = _uiState.value
            val excluded = if (latestState.splitTunnelingEnabled) latestState.excludedApps else emptySet()
            val overrideDns = if (latestState.useProfileDefaults) null else latestState.activeDnsPrimary
            val overrideMtu = if (latestState.useProfileDefaults) null else latestState.mtuSize

            val result = wireGuard.connect(
                profile = profile,
                excludedApps = excluded,
                overrideDns = overrideDns,
                overrideMtu = overrideMtu
            )

            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.CONNECTED,
                            connectionPhase = "Real WireGuard tunnel active",
                            connectionError = null,
                            handshakeProgress = 1f,
                            connectedTimeSeconds = 0,
                            dataTransferredMb = 0.0,
                            peakDownloadMbps = 0.0,
                            telemetrySourceLabel = "WIREGUARD TUNNEL",
                            downloadHistory = List(20) { 0.0 },
                            uploadHistory = List(20) { 0.0 },
                            statusBannerMessage = "Connected to ${profile.name}"
                        )
                    }
                    startTimerLoop()
                    delay(1200)
                    refreshNetworkAndIp()
                },
                onFailure = { err ->
                    val reason = err.message ?: "WireGuard failed to start"
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            connectionError = reason,
                            connectionPhase = "Connection failed",
                            handshakeProgress = 0f,
                            statusBannerMessage = "VPN error: $reason"
                        )
                    }
                }
            )
        }
    }

    fun disconnect() {
        val state = _uiState.value
        if (state.connectionState == ConnectionState.DISCONNECTED || state.connectionState == ConnectionState.DISCONNECTING) return

        _uiState.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTING,
                connectionPhase = "Stopping WireGuard tunnel...",
                handshakeProgress = 0.3f
            )
        }
        viewModelScope.launch {
            wireGuard.disconnect()
            timerJob?.cancel()
            recordSessionIfNeeded()
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    connectionPhase = if (it.selectedProfile != null) "Ready: ${it.selectedProfile!!.name}" else "Add a WireGuard .conf tunnel",
                    handshakeProgress = 0f,
                    connectedTimeSeconds = 0,
                    telemetrySourceLabel = "DEVICE NETWORK",
                    downloadHistory = List(20) { 0.0 },
                    uploadHistory = List(20) { 0.0 },
                    statusBannerMessage = "Tunnel disconnected"
                )
            }
            delay(600)
            refreshNetworkAndIp()
        }
    }

    /**
     * Genuine live RX/TX bytes per second from GoBackend (when VPN is UP)
     * or Android TrafficStats (when VPN is idle). Zero fake/random numbers.
     */
    private fun startLiveTrafficLoop() {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch {
            var lastRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            var lastTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            var lastWgRx = 0L
            var lastWgTx = 0L
            var lastTimeNs = System.nanoTime()
            var wasWgUp = false

            while (true) {
                delay(1500)
                val nowNs = System.nanoTime()
                val elapsedSec = ((nowNs - lastTimeNs) / 1_000_000_000.0).coerceAtLeast(0.5)
                lastTimeNs = nowNs

                val wgStats = if (wireGuard.isTunnelUp()) wireGuard.getTrafficStats() else null
                val dlMbps: Double
                val ulMbps: Double
                val sourceLabel: String
                var sessionMbOverride: Double? = null

                if (wgStats != null) {
                    if (!wasWgUp) {
                        lastWgRx = wgStats.rxBytes
                        lastWgTx = wgStats.txBytes
                        wasWgUp = true
                    }
                    val dRx = (wgStats.rxBytes - lastWgRx).coerceAtLeast(0L)
                    val dTx = (wgStats.txBytes - lastWgTx).coerceAtLeast(0L)
                    lastWgRx = wgStats.rxBytes
                    lastWgTx = wgStats.txBytes
                    dlMbps = ((dRx * 8.0) / elapsedSec) / 1_000_000.0
                    ulMbps = ((dTx * 8.0) / elapsedSec) / 1_000_000.0
                    sessionMbOverride = (wgStats.rxBytes + wgStats.txBytes) / 1_000_000.0
                    sourceLabel = "WIREGUARD TUNNEL"
                } else {
                    wasWgUp = false
                    val curRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
                    val curTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
                    val dRx = (curRx - lastRx).coerceAtLeast(0L)
                    val dTx = (curTx - lastTx).coerceAtLeast(0L)
                    lastRx = curRx
                    lastTx = curTx
                    dlMbps = ((dRx * 8.0) / elapsedSec) / 1_000_000.0
                    ulMbps = ((dTx * 8.0) / elapsedSec) / 1_000_000.0
                    sourceLabel = "DEVICE NETWORK"
                }

                val roundedDl = (dlMbps * 100.0).roundToInt() / 100.0
                val roundedUl = (ulMbps * 100.0).roundToInt() / 100.0

                _uiState.update { st ->
                    st.copy(
                        downloadSpeedMbps = roundedDl,
                        uploadSpeedMbps = roundedUl,
                        peakDownloadMbps = maxOf(st.peakDownloadMbps, roundedDl),
                        downloadHistory = st.downloadHistory.drop(1) + roundedDl,
                        uploadHistory = st.uploadHistory.drop(1) + roundedUl,
                        telemetrySourceLabel = sourceLabel,
                        dataTransferredMb = sessionMbOverride ?: st.dataTransferredMb
                    )
                }
            }
        }
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                _uiState.update { it.copy(connectedTimeSeconds = it.connectedTimeSeconds + 1) }
            }
        }
    }

    private fun recordSessionIfNeeded() {
        val state = _uiState.value
        val profile = state.selectedProfile ?: return
        if (state.connectedTimeSeconds < 1) return
        val endedAt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
        val log = SessionLogItem(
            id = UUID.randomUUID().toString(),
            serverName = profile.name,
            protocolName = "WireGuard",
            durationLabel = formatSecondsCompact(state.connectedTimeSeconds),
            dataUsedMb = (state.dataTransferredMb * 10.0).roundToInt() / 10.0,
            endedAtLabel = endedAt
        )
        val updated = (listOf(log) + state.sessionLogs).take(12)
        _uiState.update { it.copy(sessionLogs = updated) }
        viewModelScope.launch { repo.saveSessionLogs(updated) }
    }

    fun startRealSpeedTest() {
        if (_uiState.value.speedTest.isTesting) return
        speedTestJob?.cancel()
        speedTestJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    speedTest = it.speedTest.copy(
                        isTesting = true,
                        phaseLabel = "Starting real benchmark...",
                        liveGaugeMbps = 0.0,
                        downloadMbps = 0.0,
                        uploadMbps = 0.0,
                        pingMs = 0,
                        jitterMs = 0,
                        packetLossPct = 0.0,
                        progress = 0.03f,
                        gradeLabel = "",
                        errorMessage = null,
                        samples = emptyList()
                    )
                )
            }

            val result = RealNetworkEngine.runCloudflareSpeedTest { update ->
                _uiState.update { st ->
                    val cur = st.speedTest
                    st.copy(
                        speedTest = cur.copy(
                            phaseLabel = update.phaseLabel,
                            liveGaugeMbps = update.liveMbps,
                            progress = update.progress,
                            pingMs = update.pingStats?.avgPingMs ?: cur.pingMs,
                            jitterMs = update.pingStats?.jitterMs ?: cur.jitterMs,
                            packetLossPct = update.pingStats?.packetLossPct ?: cur.packetLossPct,
                            downloadMbps = update.finalDownloadMbps ?: if (update.sample != null && update.progress < 0.65f) update.sample else cur.downloadMbps,
                            uploadMbps = update.finalUploadMbps ?: if (update.sample != null && update.progress >= 0.65f) update.sample else cur.uploadMbps,
                            samples = if (update.sample != null) (cur.samples + update.sample).takeLast(40) else cur.samples
                        )
                    )
                }
            }

            result.fold(
                onSuccess = {
                    val st = _uiState.value
                    val sp = st.speedTest
                    val grade = when {
                        sp.downloadMbps >= 200 && sp.pingMs < 40 -> "A+ Ultra Fast"
                        sp.downloadMbps >= 80 -> "A Fast"
                        sp.downloadMbps >= 30 -> "B Good"
                        else -> "C Basic"
                    }
                    val ts = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
                    val targetName = if (st.connectionState == ConnectionState.CONNECTED && st.selectedProfile != null) {
                        st.selectedProfile!!.name
                    } else {
                        "Direct (${st.networkTransportLabel})"
                    }
                    val record = SpeedTestRecord(
                        id = UUID.randomUUID().toString(),
                        timestampLabel = ts,
                        serverName = targetName,
                        protocolName = if (st.connectionState == ConnectionState.CONNECTED) "WireGuard" else "Direct",
                        downloadMbps = sp.downloadMbps,
                        uploadMbps = sp.uploadMbps,
                        pingMs = sp.pingMs,
                        jitterMs = sp.jitterMs,
                        packetLossPct = sp.packetLossPct
                    )
                    val history = (listOf(record) + st.speedHistory).take(10)
                    _uiState.update {
                        it.copy(
                            speedHistory = history,
                            speedTest = it.speedTest.copy(isTesting = false, gradeLabel = grade, errorMessage = null)
                        )
                    }
                    repo.saveSpeedHistory(history)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            speedTest = it.speedTest.copy(
                                isTesting = false,
                                phaseLabel = "Speed test failed",
                                errorMessage = err.message ?: "Unable to connect to Cloudflare speed endpoint"
                            )
                        )
                    }
                }
            )
        }
    }

    fun runRealSecurityAudit() {
        if (_uiState.value.speedTest.isAuditingSecurity) return
        auditJob?.cancel()
        auditJob = viewModelScope.launch {
            _uiState.update { it.copy(speedTest = it.speedTest.copy(isAuditingSecurity = true)) }
            val state = _uiState.value
            RealNetworkEngine.runRealSecurityAudit(
                context = getApplication(),
                hasActiveProfile = state.selectedProfile != null,
                isWireGuardUp = wireGuard.isTunnelUp(),
                configuredDns = state.activeDnsPrimary
            ) { updatedChecks ->
                _uiState.update { it.copy(speedTest = it.speedTest.copy(securityChecks = updatedChecks)) }
            }
            _uiState.update { it.copy(speedTest = it.speedTest.copy(isAuditingSecurity = false)) }
        }
    }

    fun setProtocol(protocol: VpnProtocol) {
        _uiState.update { it.copy(protocol = protocol) }
        viewModelScope.launch { repo.setProtocol(protocol) }
    }

    fun setDns(preset: DnsPreset, customIp: String = _uiState.value.customDnsIp) {
        _uiState.update { it.copy(dnsPreset = preset, customDnsIp = customIp.trim()) }
        viewModelScope.launch { repo.setDns(preset, customIp.trim()) }
    }

    fun setMtuSize(mtu: Int) {
        val clamped = mtu.coerceIn(1280, 1420)
        _uiState.update { it.copy(mtuSize = clamped) }
        viewModelScope.launch { repo.setMtuSize(clamped) }
    }

    fun toggleUseProfileDefaults(enabled: Boolean) {
        _uiState.update { it.copy(useProfileDefaults = enabled) }
        viewModelScope.launch { repo.setUseProfileDefaults(enabled) }
    }

    fun toggleKillSwitch(enabled: Boolean) {
        _uiState.update { it.copy(killSwitchEnabled = enabled) }
        viewModelScope.launch { repo.setKillSwitch(enabled) }
    }

    fun toggleSplitTunneling(enabled: Boolean) {
        _uiState.update { it.copy(splitTunnelingEnabled = enabled) }
        viewModelScope.launch { repo.setSplitTunneling(enabled) }
    }

    fun toggleAdBlocker(enabled: Boolean) {
        _uiState.update { it.copy(adBlockerEnabled = enabled) }
        viewModelScope.launch { repo.setAdBlocker(enabled) }
    }

    fun toggleIpv6LeakGuard(enabled: Boolean) {
        _uiState.update { it.copy(ipv6LeakGuardEnabled = enabled) }
        viewModelScope.launch { repo.setIpv6Guard(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch { repo.setThemeMode(mode) }
    }

    fun toggleAppExclusion(packageName: String) {
        val updated = _uiState.value.excludedApps.toMutableSet().apply {
            if (!add(packageName)) remove(packageName)
        }
        _uiState.update { it.copy(excludedApps = updated) }
        viewModelScope.launch { repo.setExcludedApps(updated) }
    }

    fun setAllAppsExcluded(excludeAll: Boolean) {
        val updated = if (excludeAll) splitTunnelApps.map { it.packageName }.toSet() else emptySet()
        _uiState.update { it.copy(excludedApps = updated) }
        viewModelScope.launch { repo.setExcludedApps(updated) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun regenerateKeyPair() {
        val newPair = RealWireGuardManager.generateRealKeyPair()
        _uiState.update {
            it.copy(
                keyPair = newPair,
                statusBannerMessage = "Generated real Curve25519 keypair"
            )
        }
        viewModelScope.launch { repo.saveKeyPair(newPair) }
    }

    fun buildWireGuardConfig(): String {
        val state = _uiState.value
        val profile = state.selectedProfile
        if (profile != null) {
            return RealWireGuardManager.buildEffectiveConfig(
                profile = profile,
                excludedApps = if (state.splitTunnelingEnabled) state.excludedApps else emptySet(),
                overrideDns = if (state.useProfileDefaults) null else state.activeDnsPrimary,
                overrideMtu = if (state.useProfileDefaults) null else state.mtuSize
            )
        }
        return buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = ${state.keyPair.privateKey}")
            appendLine("Address = 10.8.0.2/32")
            appendLine("DNS = ${state.activeDnsPrimary}")
            appendLine("MTU = ${state.mtuSize}")
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = <PASTE_SERVER_PUBLIC_KEY>")
            appendLine("AllowedIPs = 0.0.0.0/0, ::/0")
            appendLine("Endpoint = <YOUR_SERVER_IP>:51820")
            appendLine("PersistentKeepalive = 25")
        }
    }

    fun clearSpeedHistory() {
        _uiState.update { it.copy(speedHistory = emptyList()) }
        viewModelScope.launch { repo.saveSpeedHistory(emptyList()) }
    }

    fun clearSessionLogs() {
        _uiState.update { it.copy(sessionLogs = emptyList()) }
        viewModelScope.launch { repo.saveSessionLogs(emptyList()) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun saveGitHubRepo(rawRepo: String) {
        val normalized = GitHubUpdateManager.normalizeRepoSlug(rawRepo)
        _uiState.update { st ->
            st.copy(
                update = st.update.copy(
                    repoSlug = normalized,
                    skippedTag = "",
                    availableRelease = if (normalized.isBlank()) null else st.update.availableRelease,
                    statusMessage = if (normalized.isBlank()) {
                        "Set your GitHub owner/repo to enable auto-check"
                    } else {
                        "Watching $normalized"
                    }
                )
            )
        }
        viewModelScope.launch {
            repo.setGitHubRepo(normalized)
            repo.setSkippedUpdateTag("")
            if (normalized.isNotBlank()) {
                checkForUpdates(manual = true)
            }
        }
    }

    fun toggleAutoCheckUpdates(enabled: Boolean) {
        _uiState.update { it.copy(update = it.update.copy(autoCheckEnabled = enabled)) }
        viewModelScope.launch { repo.setAutoCheckUpdates(enabled) }
    }

    fun checkForUpdates(manual: Boolean = true) {
        val curUpdate = _uiState.value.update
        if (curUpdate.isChecking) return
        if (curUpdate.repoSlug.isBlank()) {
            if (manual) {
                _uiState.update {
                    it.copy(
                        statusBannerMessage = "Set your GitHub repository first",
                        update = it.update.copy(statusMessage = "Set your GitHub owner/repo to enable auto-check")
                    )
                }
            }
            return
        }

        _uiState.update {
            it.copy(update = it.update.copy(isChecking = true, statusMessage = "Checking GitHub Releases..."))
        }

        viewModelScope.launch {
            val checkedAt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
            val res = GitHubUpdateManager.checkLatestRelease(curUpdate.repoSlug)
            repo.setLastUpdateCheckLabel(checkedAt)

            when (res) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val skipped = _uiState.value.update.skippedTag == res.release.tagName
                    val shouldShowDialog = manual || !skipped
                    _uiState.update { st ->
                        st.copy(
                            statusBannerMessage = if (manual) "Update ${res.release.tagName} available!" else st.statusBannerMessage,
                            update = st.update.copy(
                                isChecking = false,
                                lastCheckedLabel = checkedAt,
                                availableRelease = res.release,
                                statusMessage = "Update ${res.release.tagName} available",
                                showUpdateDialog = shouldShowDialog
                            )
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update { st ->
                        st.copy(
                            statusBannerMessage = if (manual) "You're up to date (${res.latestTag})" else st.statusBannerMessage,
                            update = st.update.copy(
                                isChecking = false,
                                lastCheckedLabel = checkedAt,
                                availableRelease = null,
                                statusMessage = "Up to date (${res.latestTag})",
                                showUpdateDialog = false
                            )
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update { st ->
                        st.copy(
                            statusBannerMessage = if (manual) res.message else st.statusBannerMessage,
                            update = st.update.copy(
                                isChecking = false,
                                lastCheckedLabel = checkedAt,
                                statusMessage = res.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun openUpdateDialog() {
        if (_uiState.value.update.availableRelease != null) {
            _uiState.update { it.copy(update = it.update.copy(showUpdateDialog = true)) }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(update = it.update.copy(showUpdateDialog = false)) }
    }

    fun skipUpdateVersion(tag: String) {
        _uiState.update {
            it.copy(
                update = it.update.copy(skippedTag = tag, showUpdateDialog = false),
                statusBannerMessage = "Skipped version $tag"
            )
        }
        viewModelScope.launch { repo.setSkippedUpdateTag(tag) }
    }

    private fun formatSecondsCompact(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%dh %02dm %02ds", h, m, s)
        else String.format(Locale.US, "%02dm %02ds", m, s)
    }
}
