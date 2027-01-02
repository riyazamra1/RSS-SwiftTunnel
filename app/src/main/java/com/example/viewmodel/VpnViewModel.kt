package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.VpnPreferencesRepository
import com.example.model.AppColorPalette
import com.example.model.ConnectionState
import com.example.model.CountryLocationGroup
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
import com.example.network.VpnGateRepository
import com.example.update.GitHubReleaseInfo
import com.example.update.GitHubUpdateManager
import com.example.update.UpdateCheckResult
import com.example.vpn.OpenVpnManager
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
    val phaseLabel: String = "Tap Run Benchmark for a real speed test",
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
    SecurityCheckItem("ip", "Public IP Lookup", "Queries real exit IP", SecurityCheckStatus.IDLE),
    SecurityCheckItem("dns", "Live DNS Resolution", "Measures real DNS lookup & active servers", SecurityCheckStatus.IDLE),
    SecurityCheckItem("ipv6", "IPv6 Exposure Check", "Inspects LinkProperties for global IPv6", SecurityCheckStatus.IDLE)
)

data class UpdateUiState(
    val repoSlug: String = BuildConfig.GITHUB_REPO_SLUG,
    val autoCheckEnabled: Boolean = true,
    val skippedTag: String = "",
    val lastCheckedLabel: String = "",
    val isChecking: Boolean = false,
    val statusMessage: String = "Ready to check for updates",
    val availableRelease: GitHubReleaseInfo? = null,
    val showUpdateDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val isUpdateDownloaded: Boolean = false,
    val downloadId: Long = -1L,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadSpeedBytesPerSec: Long = 0L,
    val downloadEtaSeconds: Long = 0L,
    val downloadFilePath: String? = null,
    val downloadErrorMessage: String? = null,
    val showDownloadDetailsDialog: Boolean = false
)

data class VpnUiState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val connectionPhase: String = "Select a country or tap Connect",
    val connectionError: String? = null,
    val handshakeProgress: Float = 0f,
    val profiles: List<WireGuardProfile> = emptyList(),
    val selectedProfileId: String = "",
    val countryGroups: List<CountryLocationGroup> = emptyList(),
    val selectedCountryCode: String = "",
    val favoriteCountryCodes: Set<String> = emptySet(),
    val isLoadingCountries: Boolean = false,
    val countryLoadError: String? = null,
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
    val colorPalette: AppColorPalette = AppColorPalette.CYAN,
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
    val publicCountry: String = "",
    val publicCountryCode: String = "",
    val publicCity: String = "",
    val publicIsp: String = "",
    val localCountryCode: String = "",
    val localCountryName: String = "",
    val networkTransportLabel: String = "Checking...",
    val systemDnsServers: List<String> = emptyList(),
    val isVpnTransportActive: Boolean = false,
    val isFetchingIp: Boolean = false,
    val statusBannerMessage: String? = null,
    val update: UpdateUiState = UpdateUiState()
) {
    val selectedProfile: WireGuardProfile?
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.firstOrNull()

    val selectedCountryGroup: CountryLocationGroup?
        get() = countryGroups.firstOrNull { it.countryCode == selectedCountryCode }

    val activeLocationDisplayName: String
        get() = if (selectedCountryCode.isNotBlank()) {
            selectedCountryGroup?.countryName ?: selectedCountryCode
        } else {
            selectedProfile?.name?.replace("Cloudflare WARP (Auto)", "Auto Fastest (Smart Edge)")
                ?: "Auto Fastest (Smart Edge)"
        }

    val activeDnsPrimary: String
        get() = if (dnsPreset == DnsPreset.CUSTOM && customDnsIp.isNotBlank()) customDnsIp else dnsPreset.primaryIp.ifBlank { "1.1.1.1" }
}

private fun defaultProbeNodes(): List<NetworkProbeNode> = listOf(
    NetworkProbeNode("cf", "Anycast Edge (1.1.1.1)", "1.1.1.1", 443, "Global Anycast"),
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
    private val openVpn = OpenVpnManager.getInstance(application)
    private val _uiState = MutableStateFlow(VpnUiState())
    val uiState: StateFlow<VpnUiState> = _uiState.asStateFlow()

    val splitTunnelApps: List<SplitTunnelApp> = AppSplitCatalog.commonApps

    private var telemetryJob: Job? = null
    private var timerJob: Job? = null
    private var speedTestJob: Job? = null
    private var auditJob: Job? = null
    private var connectJob: Job? = null
    private var ipRefreshJob: Job? = null

    @Volatile
    private var isTransitioningTunnel: Boolean = false
    @Volatile
    private var preConnectIp: String = ""
    @Volatile
    private var preConnectCountryCode: String = ""
    @Volatile
    private var preConnectCountry: String = ""

    init {
        // Load cached + bundled real countries immediately so the Country picker opens in 0ms
        viewModelScope.launch(Dispatchers.IO) {
            val instantGroups = runCatching {
                VpnGateRepository.loadCachedGroupsFromDisk(getApplication())
            }.getOrDefault(emptyList())
            if (instantGroups.isNotEmpty()) {
                _uiState.update { st ->
                    if (st.countryGroups.isEmpty()) st.copy(countryGroups = instantGroups) else st
                }
            }
        }

        viewModelScope.launch {
            runCatching {
                val saved = repo.settingsFlow.first()
                val keyPair = saved.keyPair ?: repo.getOrCreateKeyPair()
                val selectedId = saved.selectedProfileId.ifBlank { saved.profiles.firstOrNull()?.id.orEmpty() }
                val readyPhase = when {
                    saved.selectedCountryCode.isNotBlank() ->
                        "Ready: ${saved.selectedCountryCode} (Max Speed)"
                    saved.profiles.isNotEmpty() -> {
                        val pName = saved.profiles.firstOrNull { it.id == selectedId }?.name
                            ?.replace("Cloudflare WARP (Auto)", "Auto Fastest (Smart Edge)")
                            ?: "Auto Fastest"
                        "Ready to connect ($pName)"
                    }
                    else -> "Select a country or tap Connect"
                }
                val autoRepoSlug = BuildConfig.GITHUB_REPO_SLUG.trim()
                _uiState.update {
                    it.copy(
                        profiles = saved.profiles,
                        selectedProfileId = selectedId,
                        selectedCountryCode = saved.selectedCountryCode,
                        favoriteCountryCodes = saved.favoriteCountryCodes,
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
                        colorPalette = saved.colorPalette,
                        favoriteProfileIds = saved.favoriteProfileIds,
                        excludedApps = saved.excludedApps,
                        keyPair = keyPair,
                        speedHistory = saved.speedHistory,
                        sessionLogs = saved.sessionLogs,
                        connectionPhase = readyPhase,
                        update = UpdateUiState(
                            repoSlug = autoRepoSlug,
                            autoCheckEnabled = saved.autoCheckUpdates,
                            skippedTag = saved.skippedUpdateTag,
                            lastCheckedLabel = saved.lastUpdateCheckLabel,
                            statusMessage = "Ready to check for updates"
                        )
                    )
                }
            }.onFailure {
                val fallbackKeys = RealWireGuardManager.generateRealKeyPair()
                _uiState.update { it.copy(keyPair = fallbackKeys) }
            }

            // Restore active tunnel immediately if user reopened app while VPN remained connected
            val wgSession = wireGuard.activeSession.value
            val ovpnSession = openVpn.session.value
            when {
                ovpnSession.isUp || openVpn.isTunnelUp() -> {
                    val elapsed = if (ovpnSession.connectedSinceEpochMs > 0L) {
                        ((System.currentTimeMillis() - ovpnSession.connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                    } else 0L
                    val restoredCode = ovpnSession.countryCode.ifBlank { _uiState.value.selectedCountryCode }
                    val restoredName = ovpnSession.countryName.ifBlank {
                        _uiState.value.countryGroups.firstOrNull { it.countryCode == restoredCode }?.countryName
                            ?: restoredCode.ifBlank { "Country VPN" }
                    }
                    _uiState.update { st ->
                        st.copy(
                            selectedCountryCode = restoredCode,
                            publicCountryCode = restoredCode,
                            publicCountry = restoredName,
                            publicCity = "",
                            publicIsp = if (ovpnSession.hostName.isNotBlank()) "OpenVPN • ${ovpnSession.hostName}" else st.publicIsp,
                            publicIpAddress = ovpnSession.serverIp.ifBlank { st.publicIpAddress },
                            connectionState = ConnectionState.CONNECTED,
                            connectionPhase = "$restoredName • Max Speed",
                            handshakeProgress = 1f,
                            connectedTimeSeconds = elapsed,
                            telemetrySourceLabel = "OPENVPN (${restoredCode.ifBlank { "VPN" }})",
                            isVpnTransportActive = true
                        )
                    }
                    startTimerLoop()
                }
                wgSession.isUp || wireGuard.isTunnelUp() -> {
                    val elapsed = if (wgSession.connectedSinceEpochMs > 0L) {
                        ((System.currentTimeMillis() - wgSession.connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                    } else 0L
                    _uiState.update { st ->
                        st.copy(
                            selectedProfileId = wgSession.profileId.ifBlank { st.selectedProfileId },
                            selectedCountryCode = "",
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
                else -> {
                    // Clean up any stale VPN notification left from a previous non-connected session
                    com.example.vpn.TunnelKeepAliveService.stop(getApplication())
                }
            }

            observeActiveTunnelSession()
            if (Build.FINGERPRINT != "robolectric") {
                refreshCountries(manual = false)
                refreshNetworkAndIp()
                refreshPings()
            }
            startLiveTrafficLoop()

            // Automatically check GitHub Releases on launch when configured
            val u = _uiState.value.update
            if (u.autoCheckEnabled && u.repoSlug.isNotBlank() && Build.FINGERPRINT != "robolectric") {
                checkForUpdates(manual = false)
            }
        }
    }

    private fun observeActiveTunnelSession() {
        viewModelScope.launch {
            wireGuard.activeSession.collect { session ->
                if (isTransitioningTunnel) return@collect
                val curState = _uiState.value.connectionState
                val isWgTracked = _uiState.value.selectedCountryCode.isBlank() &&
                    !_uiState.value.telemetrySourceLabel.startsWith("OPENVPN") &&
                    !openVpn.isTunnelUp() &&
                    !openVpn.session.value.isBusy
                if (!session.isUp && curState == ConnectionState.CONNECTED && isWgTracked) {
                    timerJob?.cancel()
                    recordSessionIfNeeded()
                    RealNetworkEngine.evictPooledConnections()
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            connectionPhase = if (it.selectedProfile != null) "Ready: ${it.selectedProfile!!.name}" else "Tap Connect for instant WireGuard",
                            handshakeProgress = 0f,
                            connectedTimeSeconds = 0,
                            telemetrySourceLabel = "DEVICE NETWORK",
                            downloadHistory = List(20) { 0.0 },
                            uploadHistory = List(20) { 0.0 },
                            isVpnTransportActive = false,
                            statusBannerMessage = "Tunnel disconnected"
                        )
                    }
                    refreshNetworkAndIp(forceFresh = true)
                } else if (session.isUp && curState == ConnectionState.DISCONNECTED && _uiState.value.selectedCountryCode.isBlank()) {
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

        viewModelScope.launch {
            openVpn.session.collect { session ->
                if (isTransitioningTunnel) return@collect
                val isOvpnTracked = _uiState.value.selectedCountryCode.isNotBlank() ||
                    _uiState.value.telemetrySourceLabel.startsWith("OPENVPN")
                if (!isOvpnTracked) return@collect
                val curState = _uiState.value.connectionState
                if (!session.isUp && !session.isBusy && curState == ConnectionState.CONNECTED && !wireGuard.isTunnelUp()) {
                    timerJob?.cancel()
                    recordSessionIfNeeded()
                    RealNetworkEngine.evictPooledConnections()
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            connectionPhase = "Ready: ${it.activeLocationDisplayName}",
                            handshakeProgress = 0f,
                            connectedTimeSeconds = 0,
                            telemetrySourceLabel = "DEVICE NETWORK",
                            downloadHistory = List(20) { 0.0 },
                            uploadHistory = List(20) { 0.0 },
                            isVpnTransportActive = false,
                            statusBannerMessage = "VPN disconnected"
                        )
                    }
                    refreshNetworkAndIp(forceFresh = true)
                }
            }
        }
    }

    fun refreshNetworkAndIp(forceFresh: Boolean = false) {
        val context = getApplication<Application>()
        val snapshot = RealNetworkEngine.getNetworkSnapshot(context)
        val vpnUp = wireGuard.isTunnelUp() || openVpn.isTunnelUp()
        _uiState.update {
            it.copy(
                networkTransportLabel = snapshot.transportLabel,
                systemDnsServers = snapshot.dnsServers,
                isVpnTransportActive = snapshot.isVpnTransportActive || vpnUp,
                isFetchingIp = true
            )
        }
        viewModelScope.launch {
            val res = RealNetworkEngine.fetchPublicIpGeo(context, forceFresh = forceFresh || vpnUp)
            _uiState.update { st ->
                res.fold(
                    onSuccess = { geo ->
                        val isStaleLocalWhileVpn = vpnUp &&
                            preConnectIp.isNotBlank() &&
                            geo.ip == preConnectIp
                        if (isStaleLocalWhileVpn && !forceFresh) {
                            st.copy(isFetchingIp = false)
                        } else if (vpnUp && st.selectedCountryCode.isNotBlank() &&
                            preConnectCountryCode.isNotBlank() &&
                            geo.countryCode.equals(preConnectCountryCode, ignoreCase = true) &&
                            !geo.countryCode.equals(st.selectedCountryCode, ignoreCase = true)
                        ) {
                            // Do not overwrite active OpenVPN connected country with local ISP country
                            st.copy(isFetchingIp = false)
                        } else {
                            st.copy(
                                publicIpAddress = geo.ip,
                                publicCountry = geo.country,
                                publicCountryCode = geo.countryCode,
                                publicCity = geo.city,
                                publicIsp = geo.isp,
                                localCountryCode = if (!vpnUp && geo.countryCode.isNotBlank()) geo.countryCode else st.localCountryCode,
                                localCountryName = if (!vpnUp && geo.country.isNotBlank()) geo.country else st.localCountryName,
                                isFetchingIp = false
                            )
                        }
                    },
                    onFailure = {
                        if (vpnUp && st.selectedCountryCode.isNotBlank()) {
                            // Keep displaying the connected OpenVPN country even if GeoIP probe fails
                            st.copy(isFetchingIp = false)
                        } else {
                            st.copy(
                                publicIpAddress = if (!snapshot.isOnline && !vpnUp) "Offline" else "Unavailable",
                                publicCountry = if (vpnUp) st.publicCountry else "",
                                publicCountryCode = if (vpnUp) st.publicCountryCode else "",
                                publicCity = if (vpnUp) st.publicCity else "",
                                publicIsp = if (vpnUp) st.publicIsp else "",
                                isFetchingIp = false
                            )
                        }
                    }
                )
            }
        }
    }

    private fun schedulePostConnectIpRefresh(previousIp: String) {
        ipRefreshJob?.cancel()
        ipRefreshJob = viewModelScope.launch {
            val context = getApplication<Application>()
            val retryDelays = listOf(1200L, 2500L, 3500L, 5000L)
            for (waitMs in retryDelays) {
                delay(waitMs)
                val ovpnUp = openVpn.isTunnelUp()
                val wgUp = wireGuard.isTunnelUp()
                if (!wgUp && !ovpnUp) break
                val snapshot = RealNetworkEngine.getNetworkSnapshot(context)
                val res = RealNetworkEngine.fetchPublicIpGeo(context, forceFresh = true)
                val geo = res.getOrNull()
                if (geo != null) {
                    val isStillOldIp = previousIp.isNotBlank() && geo.ip == previousIp
                    val isLocalLeakOnOpenVpn = ovpnUp &&
                        _uiState.value.selectedCountryCode.isNotBlank() &&
                        preConnectCountryCode.isNotBlank() &&
                        geo.countryCode.equals(preConnectCountryCode, ignoreCase = true) &&
                        !geo.countryCode.equals(_uiState.value.selectedCountryCode, ignoreCase = true)

                    if (!isStillOldIp && !isLocalLeakOnOpenVpn) {
                        _uiState.update { st ->
                            st.copy(
                                networkTransportLabel = snapshot.transportLabel,
                                systemDnsServers = snapshot.dnsServers,
                                isVpnTransportActive = true,
                                publicIpAddress = geo.ip,
                                publicCountry = geo.country.ifBlank { st.publicCountry },
                                publicCountryCode = geo.countryCode.ifBlank { st.publicCountryCode },
                                publicCity = geo.city,
                                publicIsp = geo.isp.ifBlank { st.publicIsp },
                                isFetchingIp = false
                            )
                        }
                        break
                    }
                }
            }
            _uiState.update { st -> st.copy(isFetchingIp = false) }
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

    fun refreshCountries(manual: Boolean = true) {
        if (_uiState.value.isLoadingCountries) return
        _uiState.update { it.copy(isLoadingCountries = true, countryLoadError = null) }
        viewModelScope.launch {
            val res = VpnGateRepository.fetchCountryGroups(getApplication())
            res.fold(
                onSuccess = { groups ->
                    var replacedOfflineCountry: String? = null
                    _uiState.update { st ->
                        val nextSelected = if (
                            st.connectionState == ConnectionState.DISCONNECTED &&
                            st.selectedCountryCode.isNotBlank() &&
                            groups.isNotEmpty() &&
                            groups.none { it.countryCode == st.selectedCountryCode }
                        ) {
                            groups.first().countryCode.also { replacedOfflineCountry = it }
                        } else {
                            st.selectedCountryCode
                        }
                        st.copy(
                            countryGroups = groups,
                            selectedCountryCode = nextSelected,
                            isLoadingCountries = false,
                            countryLoadError = null,
                            statusBannerMessage = if (manual) "Loaded ${groups.size} countries (max-speed ranked)" else st.statusBannerMessage
                        )
                    }
                    replacedOfflineCountry?.let { newCode ->
                        viewModelScope.launch { repo.setSelectedCountryCode(newCode) }
                    }
                },
                onFailure = { err ->
                    _uiState.update { st ->
                        st.copy(
                            isLoadingCountries = false,
                            countryLoadError = err.message ?: "Unable to fetch country list",
                            statusBannerMessage = if (manual) "Country list refresh failed: ${err.message}" else st.statusBannerMessage
                        )
                    }
                }
            )
        }
    }

    fun selectCountryAndConnect(countryCode: String) {
        val cleanCode = countryCode.trim().uppercase()
        if (cleanCode.isBlank()) {
            selectAutoWarpAndConnect()
            return
        }
        val groupName = _uiState.value.countryGroups.firstOrNull { it.countryCode == cleanCode }?.countryName ?: cleanCode
        _uiState.update {
            it.copy(
                selectedCountryCode = cleanCode,
                connectionError = null,
                connectionPhase = "Switching to $groupName (Max Speed)..."
            )
        }
        viewModelScope.launch { repo.setSelectedCountryCode(cleanCode) }
        startFreshConnect(forceSwitch = true)
    }

    fun selectAutoWarpAndConnect() {
        val warpProfile = _uiState.value.profiles.firstOrNull {
            it.name.contains("warp", ignoreCase = true) || it.endpoint.contains("cloudflareclient.com", ignoreCase = true)
        }
        _uiState.update {
            it.copy(
                selectedCountryCode = "",
                selectedProfileId = warpProfile?.id ?: it.selectedProfileId,
                connectionError = null,
                connectionPhase = "Switching to Auto Fastest (WARP)..."
            )
        }
        viewModelScope.launch {
            repo.setSelectedCountryCode("")
            if (warpProfile != null) repo.setSelectedProfileId(warpProfile.id)
        }
        startFreshConnect(forceSwitch = true)
    }

    fun toggleFavoriteCountry(countryCode: String) {
        val clean = countryCode.trim().uppercase()
        val updated = _uiState.value.favoriteCountryCodes.toMutableSet().apply {
            if (!add(clean)) remove(clean)
        }
        _uiState.update { it.copy(favoriteCountryCodes = updated) }
        viewModelScope.launch { repo.setFavoriteCountries(updated) }
    }

    fun selectProfile(profile: WireGuardProfile) {
        val wasConnected = _uiState.value.connectionState == ConnectionState.CONNECTED
        _uiState.update {
            it.copy(
                selectedProfileId = profile.id,
                selectedCountryCode = "",
                pingMs = profile.lastPingMs ?: it.pingMs,
                connectionError = null,
                connectionPhase = if (wasConnected) "Switching to ${profile.name}..." else "Ready: ${profile.name}"
            )
        }
        viewModelScope.launch {
            repo.setSelectedProfileId(profile.id)
            repo.setSelectedCountryCode("")
        }
        if (wasConnected) {
            startFreshConnect(forceSwitch = true)
        }
    }

    fun addProfileFromConf(name: String, rawConf: String): Result<WireGuardProfile> =
        addProfileFromConfWithCountry(name, rawConf, "")

    fun addProfileFromConfWithCountry(name: String, rawConf: String, countryHint: String): Result<WireGuardProfile> {
        val parsed = RealWireGuardManager.parseProfileFromConf(name, rawConf, countryHint)
        parsed.onSuccess { profile ->
            val updated = listOf(profile) + _uiState.value.profiles
            _uiState.update {
                it.copy(
                    profiles = updated,
                    selectedProfileId = profile.id,
                    selectedCountryCode = "",
                    connectionError = null,
                    connectionPhase = "Ready: ${profile.name}",
                    statusBannerMessage = "Imported WireGuard tunnel \"${profile.name}\""
                )
            }
            viewModelScope.launch {
                repo.saveProfiles(updated)
                repo.setSelectedProfileId(profile.id)
                repo.setSelectedCountryCode("")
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
        startFreshConnect(forceSwitch = false)
    }

    private fun startFreshConnect(forceSwitch: Boolean) {
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            isTransitioningTunnel = true
            try {
                if (forceSwitch && (wireGuard.isTunnelUp() || openVpn.isTunnelUp())) {
                    timerJob?.cancel()
                    recordSessionIfNeeded()
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.CONNECTING,
                            connectionError = null,
                            connectionPhase = "Switching location...",
                            handshakeProgress = 0.15f
                        )
                    }
                    runCatching { wireGuard.disconnect() }
                    runCatching { openVpn.disconnect() }
                }

                val targetCountry = _uiState.value.selectedCountryCode
                if (targetCountry.isNotBlank()) {
                    connectOpenVpnCountry(targetCountry)
                } else {
                    connectWireGuardProfile()
                }
            } finally {
                isTransitioningTunnel = false
            }
        }
    }

    private suspend fun connectOpenVpnCountry(countryCode: String) {
        // Remember pre-VPN ISP IP & local country so connected UI never displays stale local country
        val stBefore = _uiState.value
        val currentIp = stBefore.publicIpAddress
        if (!wireGuard.isTunnelUp() && !openVpn.isTunnelUp()) {
            if (currentIp.isNotBlank() && currentIp != "Unavailable" && currentIp != "Offline") {
                preConnectIp = currentIp
            }
            if (stBefore.publicCountryCode.isNotBlank()) {
                preConnectCountryCode = stBefore.publicCountryCode
                preConnectCountry = stBefore.publicCountry
            }
        }
        // Ensure WireGuard is lowered so Android routes cleanly through OpenVPN
        runCatching { wireGuard.disconnect() }

        var group = _uiState.value.countryGroups.firstOrNull { it.countryCode == countryCode }
        if (group == null) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.CONNECTING,
                    connectionError = null,
                    connectionPhase = "Fetching fastest servers for $countryCode...",
                    handshakeProgress = 0.2f
                )
            }
            val fetched = VpnGateRepository.fetchCountryGroups(getApplication())
            fetched.onSuccess { list ->
                _uiState.update { it.copy(countryGroups = list) }
                group = list.firstOrNull { it.countryCode == countryCode }
            }
        }

        val resolvedGroup = group
        if (resolvedGroup == null || resolvedGroup.servers.isEmpty()) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    connectionError = "No active relays found for $countryCode right now. Refresh or pick another country.",
                    connectionPhase = "Country unavailable",
                    handshakeProgress = 0f
                )
            }
            return
        }

        // Probe TCP reachability in parallel so dead/refused relays are skipped immediately
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                connectionError = null,
                connectionPhase = "Finding fastest reachable ${resolvedGroup.countryName} relay...",
                handshakeProgress = 0.2f
            )
        }
        val candidates = VpnGateRepository.pickFastestReachableServers(resolvedGroup.servers, maxCandidates = 5)
        if (candidates.isEmpty()) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    connectionError = "${resolvedGroup.countryName} relays are offline right now. Refreshing live countries — please pick another country.",
                    connectionPhase = "Country offline",
                    handshakeProgress = 0f
                )
            }
            refreshCountries(manual = false)
            return
        }
        var lastError = "Connection failed"
        var connectedServer: com.example.model.VpnGateServer? = null

        for ((idx, server) in candidates.withIndex()) {
            val stepProgress = 0.25f + (idx * 0.14f)
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.CONNECTING,
                    connectionError = null,
                    connectionPhase = if (idx == 0) {
                        "Connecting ${resolvedGroup.countryName} (${server.speedMbps} Mbps)..."
                    } else {
                        "Trying next reachable ${resolvedGroup.countryName} relay #${idx + 1} (${server.speedMbps} Mbps)..."
                    },
                    handshakeProgress = stepProgress.coerceAtMost(0.88f)
                )
            }

            val latestState = _uiState.value
            val ovpnDns = if (latestState.useProfileDefaults) null else latestState.activeDnsPrimary
            val ovpnMtu = if (latestState.useProfileDefaults) null else latestState.mtuSize
            val res = openVpn.connectServer(
                server = server,
                timeoutMs = 18_000L,
                overrideDns = ovpnDns,
                overrideMtu = ovpnMtu
            )
            if (res.isSuccess) {
                connectedServer = server
                break
            } else {
                lastError = res.exceptionOrNull()?.message ?: "Relay ${server.ip} unreachable"
            }
        }

        if (connectedServer != null) {
            RealNetworkEngine.evictPooledConnections()
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.CONNECTED,
                    connectionPhase = "${resolvedGroup.countryName} • Max Speed",
                    connectionError = null,
                    handshakeProgress = 1f,
                    pingMs = connectedServer.pingMs ?: it.pingMs,
                    connectedTimeSeconds = 0,
                    dataTransferredMb = 0.0,
                    peakDownloadMbps = 0.0,
                    telemetrySourceLabel = "OPENVPN (${resolvedGroup.countryCode})",
                    downloadHistory = List(20) { 0.0 },
                    uploadHistory = List(20) { 0.0 },
                    publicCountryCode = resolvedGroup.countryCode,
                    publicCountry = resolvedGroup.countryName,
                    publicCity = "",
                    publicIsp = "OpenVPN • ${connectedServer.hostName}",
                    publicIpAddress = connectedServer.ip,
                    localCountryCode = preConnectCountryCode.ifBlank { it.localCountryCode },
                    localCountryName = preConnectCountry.ifBlank { it.localCountryName },
                    isFetchingIp = true,
                    isVpnTransportActive = true,
                    statusBannerMessage = "Connected to ${resolvedGroup.countryName} (${connectedServer.speedMbps} Mbps)"
                )
            }
            startTimerLoop()
            schedulePostConnectIpRefresh(preConnectIp)
        } else {
            com.example.vpn.TunnelKeepAliveService.stop(getApplication())
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    connectionError = "${resolvedGroup.countryName} relays did not respond ($lastError). Please select another country or refresh list.",
                    connectionPhase = "Connection failed",
                    handshakeProgress = 0f
                )
            }
        }
    }

    private suspend fun connectWireGuardProfile() {
        val stBefore = _uiState.value
        val currentIp = stBefore.publicIpAddress
        if (!wireGuard.isTunnelUp() && !openVpn.isTunnelUp()) {
            if (currentIp.isNotBlank() && currentIp != "Unavailable" && currentIp != "Offline") {
                preConnectIp = currentIp
            }
            if (stBefore.publicCountryCode.isNotBlank()) {
                preConnectCountryCode = stBefore.publicCountryCode
                preConnectCountry = stBefore.publicCountry
            }
        }
        runCatching { openVpn.disconnect() }

        val state = _uiState.value
        val existingProfile = state.selectedProfile
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                connectionError = null,
                connectionPhase = if (existingProfile == null) {
                    "Connecting to fastest edge..."
                } else {
                    "Starting WireGuard (${existingProfile.name.replace("Cloudflare WARP (Auto)", "Auto Fastest")})..."
                },
                handshakeProgress = if (existingProfile == null) 0.25f else 0.45f
            )
        }

        val profile = existingProfile ?: run {
            val provisioned = WarpAutoProvisioner.registerFreeTunnel()
            val created = provisioned.getOrElse { err ->
                // If Cloudflare registration API is blocked on mobile carrier, automatically connect via verified TCP-443 OpenVPN relay
                val regError = err.message ?: "Auto-edge registration unavailable"
                tryAutoOpenVpnFallback(
                    initialPhase = "Auto edge unavailable — connecting encrypted TCP relay...",
                    primaryFailureReason = regError
                )
                return
            }
            val updatedProfiles = listOf(created) + _uiState.value.profiles
            repo.saveProfiles(updatedProfiles)
            repo.setSelectedProfileId(created.id)
            _uiState.update {
                it.copy(
                    profiles = updatedProfiles,
                    selectedProfileId = created.id,
                    connectionPhase = "Starting WireGuard (${created.name})...",
                    handshakeProgress = 0.6f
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
            overrideMtu = overrideMtu,
            onAttemptStatus = { msg ->
                _uiState.update { it.copy(connectionPhase = msg) }
            }
        )

        result.fold(
            onSuccess = { workingEndpoint ->
                RealNetworkEngine.evictPooledConnections()
                if (workingEndpoint.isNotBlank() && workingEndpoint != profile.endpoint) {
                    val updatedList = _uiState.value.profiles.map { p ->
                        if (p.id == profile.id) p.copy(endpoint = workingEndpoint) else p
                    }
                    _uiState.update { it.copy(profiles = updatedList) }
                    repo.saveProfiles(updatedList)
                }
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        connectionPhase = "Protected Edge • $workingEndpoint",
                        connectionError = null,
                        handshakeProgress = 1f,
                        connectedTimeSeconds = 0,
                        dataTransferredMb = 0.0,
                        peakDownloadMbps = 0.0,
                        telemetrySourceLabel = "WIREGUARD TUNNEL",
                        downloadHistory = List(20) { 0.0 },
                        uploadHistory = List(20) { 0.0 },
                        localCountryCode = preConnectCountryCode.ifBlank { it.localCountryCode },
                        localCountryName = preConnectCountry.ifBlank { it.localCountryName },
                        isFetchingIp = true,
                        isVpnTransportActive = true,
                        statusBannerMessage = "IP hidden via Protected Edge ($workingEndpoint)"
                    )
                }
                startTimerLoop()
                schedulePostConnectIpRefresh(preConnectIp)
            },
            onFailure = { err ->
                val reason = err.message ?: "WireGuard failed to start"
                if (RealWireGuardManager.isAutoWarpProfile(profile)) {
                    tryAutoOpenVpnFallback(
                        initialPhase = "Network blocks WireGuard UDP — switching to encrypted TCP relay...",
                        primaryFailureReason = reason
                    )
                } else {
                    com.example.vpn.TunnelKeepAliveService.stop(getApplication())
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
            }
        )
    }

    private suspend fun tryAutoOpenVpnFallback(
        initialPhase: String,
        primaryFailureReason: String
    ) {
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CONNECTING,
                connectionError = null,
                connectionPhase = initialPhase,
                handshakeProgress = 0.68f
            )
        }
        val app = getApplication<Application>()
        var groups = _uiState.value.countryGroups
        if (groups.isEmpty()) {
            groups = VpnGateRepository.loadCachedGroupsFromDisk(app)
        }
        var candidates = if (groups.isNotEmpty()) {
            VpnGateRepository.pickBestGlobalOpenVpnCandidates(groups, maxCandidates = 6)
        } else {
            emptyList()
        }
        if (candidates.isEmpty()) {
            val fetched = VpnGateRepository.fetchCountryGroups(app).getOrNull().orEmpty()
            if (fetched.isNotEmpty()) {
                _uiState.update { it.copy(countryGroups = fetched) }
                candidates = VpnGateRepository.pickBestGlobalOpenVpnCandidates(fetched, maxCandidates = 6)
            }
        }
        if (candidates.isEmpty()) {
            com.example.vpn.TunnelKeepAliveService.stop(app)
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    connectionError = "$primaryFailureReason. No reachable fallback relays found right now — check mobile data or select a country.",
                    connectionPhase = "Connection failed",
                    handshakeProgress = 0f
                )
            }
            return
        }

        val latestState = _uiState.value
        val ovpnDns = if (latestState.useProfileDefaults) null else latestState.activeDnsPrimary
        val ovpnMtu = if (latestState.useProfileDefaults) null else latestState.mtuSize
        var connectedServer: com.example.model.VpnGateServer? = null
        var lastOvpnErr = primaryFailureReason

        for ((idx, server) in candidates.withIndex()) {
            _uiState.update {
                it.copy(
                    connectionPhase = "Connecting ${server.countryName} encrypted TCP relay #${idx + 1}...",
                    handshakeProgress = (0.72f + idx * 0.05f).coerceAtMost(0.92f)
                )
            }
            val res = openVpn.connectServer(
                server = server,
                timeoutMs = 16_000L,
                overrideDns = ovpnDns,
                overrideMtu = ovpnMtu
            )
            if (res.isSuccess) {
                connectedServer = server
                break
            } else {
                lastOvpnErr = res.exceptionOrNull()?.message ?: "Relay ${server.ip} unreachable"
            }
        }

        if (connectedServer != null) {
            RealNetworkEngine.evictPooledConnections()
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.CONNECTED,
                    connectionPhase = "${connectedServer.countryName} • TCP Fallback",
                    connectionError = null,
                    handshakeProgress = 1f,
                    pingMs = connectedServer.pingMs ?: it.pingMs,
                    connectedTimeSeconds = 0,
                    dataTransferredMb = 0.0,
                    peakDownloadMbps = 0.0,
                    telemetrySourceLabel = "OPENVPN (${connectedServer.countryCode})",
                    downloadHistory = List(20) { 0.0 },
                    uploadHistory = List(20) { 0.0 },
                    publicCountryCode = connectedServer.countryCode,
                    publicCountry = connectedServer.countryName,
                    publicCity = "",
                    publicIsp = "OpenVPN • ${connectedServer.hostName}",
                    publicIpAddress = connectedServer.ip,
                    localCountryCode = preConnectCountryCode.ifBlank { it.localCountryCode },
                    localCountryName = preConnectCountry.ifBlank { it.localCountryName },
                    isFetchingIp = true,
                    isVpnTransportActive = true,
                    statusBannerMessage = "Connected via ${connectedServer.countryName} (carrier-friendly TCP mode)"
                )
            }
            startTimerLoop()
            schedulePostConnectIpRefresh(preConnectIp)
        } else {
            com.example.vpn.TunnelKeepAliveService.stop(app)
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    connectionError = "Unable to establish VPN ($primaryFailureReason; fallback: $lastOvpnErr). Please check mobile data or select another country.",
                    connectionPhase = "Connection failed",
                    handshakeProgress = 0f
                )
            }
        }
    }

    fun disconnect() {
        val state = _uiState.value
        if (state.connectionState == ConnectionState.DISCONNECTED || state.connectionState == ConnectionState.DISCONNECTING) return

        connectJob?.cancel()
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTING,
                connectionPhase = "Stopping VPN tunnel...",
                handshakeProgress = 0.3f
            )
        }
        viewModelScope.launch {
            isTransitioningTunnel = true
            try {
                ipRefreshJob?.cancel()
                runCatching { wireGuard.disconnect() }
                runCatching { openVpn.disconnect() }
                RealNetworkEngine.evictPooledConnections()
                com.example.vpn.TunnelKeepAliveService.stop(getApplication())
                timerJob?.cancel()
                recordSessionIfNeeded()
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.DISCONNECTED,
                        connectionPhase = if (it.selectedCountryCode.isNotBlank()) {
                            "Ready: ${it.activeLocationDisplayName}"
                        } else if (it.selectedProfile != null) {
                            "Ready: ${it.selectedProfile!!.name}"
                        } else {
                            "Tap Connect for instant WireGuard encryption"
                        },
                        handshakeProgress = 0f,
                        connectedTimeSeconds = 0,
                        telemetrySourceLabel = "DEVICE NETWORK",
                        downloadHistory = List(20) { 0.0 },
                        uploadHistory = List(20) { 0.0 },
                        isVpnTransportActive = false,
                        statusBannerMessage = "Tunnel disconnected"
                    )
                }
                delay(800)
                refreshNetworkAndIp(forceFresh = true)
            } finally {
                isTransitioningTunnel = false
            }
        }
    }

    /**
     * Genuine live RX/TX bytes per second from GoBackend (when WireGuard is UP)
     * or Android TrafficStats (when OpenVPN or direct network is active). Zero fake/random numbers.
     */
    private fun startLiveTrafficLoop() {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch {
            var lastRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
            var lastTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
            var lastWgRx = 0L
            var lastWgTx = 0L
            var ovpnSessionBytes = 0L
            var lastTimeNs = System.nanoTime()
            var wasWgUp = false
            var wasOvpnUp = false

            while (true) {
                delay(1500)
                val nowNs = System.nanoTime()
                val elapsedSec = ((nowNs - lastTimeNs) / 1_000_000_000.0).coerceAtLeast(0.5)
                lastTimeNs = nowNs

                val wgStats = if (wireGuard.isTunnelUp()) wireGuard.getTrafficStats() else null
                val ovpnUp = wgStats == null && openVpn.isTunnelUp()
                val ovpnStats = if (ovpnUp) openVpn.getTrafficStats() else null
                val dlMbps: Double
                val ulMbps: Double
                val sourceLabel: String
                var sessionMbOverride: Double? = null

                if (wgStats != null) {
                    wasOvpnUp = false
                    ovpnSessionBytes = 0L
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
                } else if (ovpnUp && ovpnStats != null) {
                    wasWgUp = false
                    if (!wasOvpnUp) {
                        lastWgRx = ovpnStats.rxBytes
                        lastWgTx = ovpnStats.txBytes
                        wasOvpnUp = true
                    }
                    val dRx = (ovpnStats.rxBytes - lastWgRx).coerceAtLeast(0L)
                    val dTx = (ovpnStats.txBytes - lastWgTx).coerceAtLeast(0L)
                    lastWgRx = ovpnStats.rxBytes
                    lastWgTx = ovpnStats.txBytes
                    dlMbps = ((dRx * 8.0) / elapsedSec) / 1_000_000.0
                    ulMbps = ((dTx * 8.0) / elapsedSec) / 1_000_000.0
                    sessionMbOverride = (ovpnStats.rxBytes + ovpnStats.txBytes) / 1_000_000.0
                    val activeOvpn = openVpn.session.value
                    val code = _uiState.value.selectedCountryCode.ifBlank { activeOvpn.countryCode.ifBlank { "VPN" } }
                    sourceLabel = "OPENVPN ($code)"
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
                    if (ovpnUp) {
                        if (!wasOvpnUp) {
                            ovpnSessionBytes = 0L
                            wasOvpnUp = true
                        }
                        ovpnSessionBytes += (dRx + dTx)
                        sessionMbOverride = ovpnSessionBytes / 1_000_000.0
                        val activeOvpn = openVpn.session.value
                        val code = _uiState.value.selectedCountryCode.ifBlank { activeOvpn.countryCode.ifBlank { "VPN" } }
                        sourceLabel = "OPENVPN ($code)"
                    } else {
                        wasOvpnUp = false
                        ovpnSessionBytes = 0L
                        sourceLabel = "DEVICE NETWORK"
                    }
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

                // Update persistent notification strictly ONLY while a VPN tunnel is actively connected
                if (wgStats != null || ovpnUp) {
                    val cur = _uiState.value
                    val activeOvpn = openVpn.session.value
                    val code = cur.selectedCountryCode.ifBlank {
                        if (ovpnUp) activeOvpn.countryCode else ""
                    }
                    val displayName = if (cur.selectedCountryCode.isBlank() && ovpnUp && activeOvpn.countryName.isNotBlank()) {
                        activeOvpn.countryName
                    } else {
                        cur.activeLocationDisplayName
                    }
                    val flag = if (code.isNotBlank()) com.example.model.countryCodeToFlag(code) else "⚡"
                    val locTitle = if (flag.isNotBlank()) "$flag $displayName" else displayName
                    val speedText = String.format(Locale.US, "↓ %.1f Mbps  ↑ %.1f Mbps", roundedDl, roundedUl)
                    val uptimeText = formatSecondsCompact(cur.connectedTimeSeconds)
                    com.example.vpn.TunnelKeepAliveService.updateNotification(
                        context = getApplication(),
                        locationTitle = locTitle,
                        speedText = speedText,
                        uptimeText = uptimeText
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
        if (state.connectedTimeSeconds < 1) return
        val isOvpnSession = state.selectedCountryCode.isNotBlank() ||
            state.telemetrySourceLabel.startsWith("OPENVPN") ||
            openVpn.isTunnelUp()
        val sessionName = if (state.selectedCountryCode.isNotBlank()) {
            state.activeLocationDisplayName
        } else if (isOvpnSession) {
            state.publicCountry.ifBlank { openVpn.session.value.countryName }.ifBlank { "OpenVPN TCP Relay" }
        } else {
            state.selectedProfile?.name?.replace("Cloudflare WARP (Auto)", "Auto Fastest") ?: "Auto Fastest"
        }
        val proto = if (isOvpnSession) "OpenVPN" else "WireGuard"
        val endedAt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
        val log = SessionLogItem(
            id = UUID.randomUUID().toString(),
            serverName = sessionName,
            protocolName = proto,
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

            val result = RealNetworkEngine.runCloudflareSpeedTest(getApplication()) { update ->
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
                    val targetName = if (st.connectionState == ConnectionState.CONNECTED) {
                        st.activeLocationDisplayName
                    } else {
                        "Direct (${st.networkTransportLabel})"
                    }
                    val protoLabel = when {
                        st.connectionState != ConnectionState.CONNECTED -> "Direct"
                        st.selectedCountryCode.isNotBlank() -> "OpenVPN"
                        else -> "WireGuard"
                    }
                    val record = SpeedTestRecord(
                        id = UUID.randomUUID().toString(),
                        timestampLabel = ts,
                        serverName = targetName,
                        protocolName = protoLabel,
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
                                errorMessage = err.message ?: "Unable to reach speed test server"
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
                hasActiveProfile = state.selectedProfile != null || state.selectedCountryCode.isNotBlank(),
                isWireGuardUp = wireGuard.isTunnelUp() || openVpn.isTunnelUp(),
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

    fun setColorPalette(palette: AppColorPalette) {
        _uiState.update { it.copy(colorPalette = palette) }
        viewModelScope.launch { repo.setColorPalette(palette) }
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

    fun toggleAutoCheckUpdates(enabled: Boolean) {
        _uiState.update { it.copy(update = it.update.copy(autoCheckEnabled = enabled)) }
        viewModelScope.launch { repo.setAutoCheckUpdates(enabled) }
    }

    fun checkForUpdates(manual: Boolean = true) {
        val curUpdate = _uiState.value.update
        if (curUpdate.isChecking) return
        val slug = curUpdate.repoSlug.ifBlank { BuildConfig.GITHUB_REPO_SLUG }
        if (slug.isBlank()) {
            if (manual) {
                _uiState.update {
                    it.copy(
                        statusBannerMessage = "Automatic updates are enabled on official release builds",
                        update = it.update.copy(
                            statusMessage = "Ready on official release builds"
                        )
                    )
                }
            }
            return
        }

        _uiState.update {
            it.copy(update = it.update.copy(isChecking = true, statusMessage = "Checking for updates..."))
        }

        viewModelScope.launch {
            val checkedAt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())
            val res = GitHubUpdateManager.checkLatestRelease(slug)
            repo.setLastUpdateCheckLabel(checkedAt)

            when (res) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val context = getApplication<Application>()
                    val cachedApk = withContext(Dispatchers.IO) {
                        GitHubUpdateManager.findCachedValidApk(context, res.release)
                    }
                    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
                    val activeDownloadId = if (cachedApk == null && dm != null && !_uiState.value.update.isDownloading) {
                        withContext(Dispatchers.IO) { findActiveDownloadId(dm, res.release) }
                    } else null

                    val skipped = _uiState.value.update.skippedTag == res.release.tagName
                    val shouldShowDialog = manual || !skipped
                    if (cachedApk != null) {
                        val fileLen = cachedApk.length()
                        _uiState.update { st ->
                            st.copy(
                                statusBannerMessage = if (manual) {
                                    "Update ${res.release.tagName} already downloaded — tap Install Update"
                                } else st.statusBannerMessage,
                                update = st.update.copy(
                                    isChecking = false,
                                    lastCheckedLabel = checkedAt,
                                    availableRelease = res.release,
                                    isDownloading = false,
                                    isUpdateDownloaded = true,
                                    downloadProgress = 1f,
                                    downloadedBytes = fileLen,
                                    totalBytes = fileLen,
                                    downloadFilePath = cachedApk.absolutePath,
                                    downloadErrorMessage = null,
                                    statusMessage = "Downloaded — ready to install (${res.release.tagName})",
                                    showUpdateDialog = false,
                                    showDownloadDetailsDialog = shouldShowDialog
                                )
                            )
                        }
                    } else if (activeDownloadId != null && dm != null) {
                        val fileName = GitHubUpdateManager.safeApkFileName(res.release.tagName)
                        val targetPath = java.io.File(
                            GitHubUpdateManager.getAppUpdateDownloadsDir(context)
                                ?: context.filesDir,
                            fileName
                        ).absolutePath
                        _uiState.update { st ->
                            st.copy(
                                update = st.update.copy(
                                    isChecking = false,
                                    lastCheckedLabel = checkedAt,
                                    availableRelease = res.release,
                                    isDownloading = true,
                                    isUpdateDownloaded = false,
                                    downloadId = activeDownloadId,
                                    downloadFilePath = targetPath,
                                    downloadErrorMessage = null,
                                    statusMessage = "Downloading update ${res.release.tagName}...",
                                    showUpdateDialog = false,
                                    showDownloadDetailsDialog = manual
                                )
                            )
                        }
                        startDownloadPollLoop(dm, activeDownloadId, targetPath)
                    } else {
                        _uiState.update { st ->
                            st.copy(
                                statusBannerMessage = if (manual) "Update ${res.release.tagName} available!" else st.statusBannerMessage,
                                update = st.update.copy(
                                    isChecking = false,
                                    lastCheckedLabel = checkedAt,
                                    availableRelease = res.release,
                                    isUpdateDownloaded = false,
                                    statusMessage = "Update ${res.release.tagName} available",
                                    showUpdateDialog = shouldShowDialog
                                )
                            )
                        }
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
                                isUpdateDownloaded = false,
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
        val cur = _uiState.value.update
        val release = cur.availableRelease ?: return
        if (cur.isDownloading) {
            _uiState.update {
                it.copy(update = it.update.copy(showUpdateDialog = false, showDownloadDetailsDialog = true))
            }
            return
        }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val cached = withContext(Dispatchers.IO) {
                GitHubUpdateManager.findCachedValidApk(context, release)
            }
            if (cached != null) {
                val fileLen = cached.length()
                _uiState.update { st ->
                    st.copy(
                        update = st.update.copy(
                            isUpdateDownloaded = true,
                            downloadProgress = 1f,
                            downloadedBytes = fileLen,
                            totalBytes = fileLen,
                            downloadFilePath = cached.absolutePath,
                            downloadErrorMessage = null,
                            statusMessage = "Downloaded — ready to install",
                            showUpdateDialog = false,
                            showDownloadDetailsDialog = true
                        )
                    )
                }
            } else {
                _uiState.update { st ->
                    st.copy(
                        update = st.update.copy(
                            isUpdateDownloaded = false,
                            showUpdateDialog = true
                        )
                    )
                }
            }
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

    fun cancelConnection() {
        if (_uiState.value.connectionState != ConnectionState.CONNECTING) return
        connectJob?.cancel()
        disconnect()
    }

    private fun findActiveDownloadId(
        downloadManager: android.app.DownloadManager,
        release: GitHubReleaseInfo
    ): Long? {
        val url = release.apkDownloadUrl ?: return null
        val expectedTitle = "SwiftTunnel ${release.tagName}"
        val query = android.app.DownloadManager.Query().setFilterByStatus(
            android.app.DownloadManager.STATUS_PENDING or
                android.app.DownloadManager.STATUS_RUNNING or
                android.app.DownloadManager.STATUS_PAUSED
        )
        return runCatching {
            downloadManager.query(query)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_ID)
                val uriIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_URI)
                val titleIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE)
                while (cursor.moveToNext()) {
                    val uriMatch = uriIdx >= 0 && cursor.getString(uriIdx) == url
                    val titleMatch = titleIdx >= 0 && cursor.getString(titleIdx) == expectedTitle
                    if ((uriMatch || titleMatch) && idIdx >= 0) {
                        return@use cursor.getLong(idIdx)
                    }
                }
                null
            }
        }.getOrNull()
    }

    fun startDownloadUpdate(release: GitHubReleaseInfo) {
        val current = _uiState.value.update
        if (current.isDownloading) {
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        showUpdateDialog = false,
                        showDownloadDetailsDialog = true
                    ),
                    statusBannerMessage = "Update download already in progress"
                )
            }
            return
        }

        val url = release.apkDownloadUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        isDownloading = false,
                        downloadErrorMessage = "Update package is not available yet for this version. Please try again later.",
                        statusMessage = "Update package unavailable"
                    ),
                    statusBannerMessage = "Update package unavailable for ${release.tagName}"
                )
            }
            return
        }

        val context = getApplication<Application>()
        viewModelScope.launch {
            // Never download the same update twice if a verified APK already exists on disk
            val existingValid = withContext(Dispatchers.IO) {
                GitHubUpdateManager.findCachedValidApk(context, release)
            }
            if (existingValid != null) {
                val len = existingValid.length()
                _uiState.update { st ->
                    st.copy(
                        update = st.update.copy(
                            isDownloading = false,
                            isUpdateDownloaded = true,
                            downloadId = -1L,
                            downloadProgress = 1f,
                            downloadedBytes = len,
                            totalBytes = len,
                            downloadSpeedBytesPerSec = 0L,
                            downloadEtaSeconds = 0L,
                            downloadFilePath = existingValid.absolutePath,
                            downloadErrorMessage = null,
                            showUpdateDialog = false,
                            showDownloadDetailsDialog = true,
                            statusMessage = "Already downloaded — ready to install"
                        ),
                        statusBannerMessage = "Update ${release.tagName} already downloaded — tap Install Update"
                    )
                }
                return@launch
            }

            val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
            if (downloadManager == null) {
                GitHubUpdateManager.openExternalUrl(context, url)
                return@launch
            }

            // Also prevent starting a second DownloadManager task if one is already pending/running
            val existingJobId = withContext(Dispatchers.IO) {
                findActiveDownloadId(downloadManager, release)
            }
            val fileName = GitHubUpdateManager.safeApkFileName(release.tagName)
            val appDownloadsDir = GitHubUpdateManager.getAppUpdateDownloadsDir(context)
                ?: java.io.File(context.filesDir, "Download").apply { mkdirs() }
            val privateFile = java.io.File(appDownloadsDir, fileName)

            if (existingJobId != null) {
                _uiState.update { st ->
                    st.copy(
                        update = st.update.copy(
                            isDownloading = true,
                            isUpdateDownloaded = false,
                            downloadId = existingJobId,
                            downloadFilePath = privateFile.absolutePath,
                            downloadErrorMessage = null,
                            showUpdateDialog = false,
                            showDownloadDetailsDialog = true,
                            statusMessage = "Downloading update ${release.tagName}..."
                        ),
                        statusBannerMessage = "Update ${release.tagName} is already downloading"
                    )
                }
                startDownloadPollLoop(downloadManager, existingJobId, privateFile.absolutePath)
                return@launch
            }

            withContext(Dispatchers.IO) {
                GitHubUpdateManager.pruneOtherUpdateApks(context, fileName)
                // Remove only invalid/partial leftover of this same version before downloading
                runCatching { if (privateFile.exists()) privateFile.delete() }
            }

            val request = android.app.DownloadManager.Request(Uri.parse(url))
                .setTitle("SwiftTunnel ${release.tagName}")
                .setDescription("Downloading app update ($fileName)")
                .setMimeType("application/vnd.android.package-archive")
                .addRequestHeader("Accept", "application/octet-stream")
                .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val destConfigured = runCatching {
                request.setDestinationInExternalFilesDir(
                    context,
                    android.os.Environment.DIRECTORY_DOWNLOADS,
                    fileName
                )
            }.isSuccess

            if (!destConfigured) {
                _uiState.update { st ->
                    st.copy(
                        update = st.update.copy(
                            isDownloading = false,
                            downloadErrorMessage = "Storage directory unavailable for update download.",
                            statusMessage = "Download failed",
                            showUpdateDialog = false,
                            showDownloadDetailsDialog = true
                        )
                    )
                }
                return@launch
            }

            val targetPath = privateFile.absolutePath
            val id = runCatching { downloadManager.enqueue(request) }.getOrNull() ?: -1L
            if (id == -1L) {
                _uiState.update { st ->
                    st.copy(
                        update = st.update.copy(
                            isDownloading = false,
                            downloadErrorMessage = "Could not start system download manager. Check network and retry.",
                            statusMessage = "Download could not start",
                            showUpdateDialog = false,
                            showDownloadDetailsDialog = true
                        )
                    )
                }
                return@launch
            }

            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        isDownloading = true,
                        isUpdateDownloaded = false,
                        downloadId = id,
                        downloadProgress = 0.01f,
                        downloadedBytes = 0L,
                        totalBytes = release.apkSizeBytes,
                        downloadSpeedBytesPerSec = 0L,
                        downloadEtaSeconds = 0L,
                        downloadFilePath = targetPath,
                        downloadErrorMessage = null,
                        showUpdateDialog = false,
                        showDownloadDetailsDialog = true,
                        statusMessage = "Downloading update ${release.tagName}..."
                    ),
                    statusBannerMessage = "Downloading update ${release.tagName} in background"
                )
            }

            startDownloadPollLoop(downloadManager, id, targetPath)
        }
    }

    private var downloadPollJob: Job? = null

    private fun startDownloadPollLoop(downloadManager: android.app.DownloadManager, downloadId: Long, filePath: String) {
        downloadPollJob?.cancel()
        downloadPollJob = viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            var lastBytes = 0L
            var lastTime = System.currentTimeMillis()
            while (true) {
                delay(1000)
                val query = android.app.DownloadManager.Query().setFilterById(downloadId)
                val cursor = runCatching { downloadManager.query(query) }.getOrNull()
                if (cursor == null || !cursor.moveToFirst()) {
                    cursor?.close()
                    continue
                }

                val bytesDownloadedIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val bytesTotalIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val statusIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS)
                val reasonIdx = cursor.getColumnIndex(android.app.DownloadManager.COLUMN_REASON)

                val downloaded = if (bytesDownloadedIdx >= 0) cursor.getLong(bytesDownloadedIdx) else 0L
                val total = if (bytesTotalIdx >= 0) cursor.getLong(bytesTotalIdx) else 0L
                val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else android.app.DownloadManager.STATUS_RUNNING
                val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
                cursor.close()

                val now = System.currentTimeMillis()
                val dt = ((now - lastTime) / 1000.0).coerceAtLeast(0.5)
                val dBytes = (downloaded - lastBytes).coerceAtLeast(0L)
                lastBytes = downloaded
                lastTime = now

                val speedBps = (dBytes / dt).toLong()
                val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.1f
                val remainingBytes = if (total > 0L) (total - downloaded).coerceAtLeast(0L) else 0L
                val etaSeconds = if (speedBps > 0L) remainingBytes / speedBps else 0L

                when (status) {
                    android.app.DownloadManager.STATUS_SUCCESSFUL -> {
                        val validApk = isValidApkDownload(
                            context = context,
                            downloadManager = downloadManager,
                            downloadId = downloadId,
                            filePath = filePath,
                            downloadedBytes = downloaded,
                            totalBytes = total
                        )
                        if (validApk) {
                            val finalBytes = total.takeIf { it > 0L } ?: downloaded
                            _uiState.update { st ->
                                st.copy(
                                    update = st.update.copy(
                                        isDownloading = false,
                                        isUpdateDownloaded = true,
                                        downloadProgress = 1f,
                                        downloadedBytes = finalBytes,
                                        totalBytes = finalBytes,
                                        downloadSpeedBytesPerSec = 0L,
                                        downloadEtaSeconds = 0L,
                                        downloadFilePath = filePath,
                                        downloadErrorMessage = null,
                                        statusMessage = "Downloaded — ready to install"
                                    ),
                                    statusBannerMessage = "Update downloaded! Tap Install Update."
                                )
                            }
                        } else {
                            runCatching { downloadManager.remove(downloadId) }
                            runCatching { java.io.File(filePath).delete() }
                            _uiState.update { st ->
                                st.copy(
                                    update = st.update.copy(
                                        isDownloading = false,
                                        isUpdateDownloaded = false,
                                        downloadId = -1L,
                                        downloadProgress = 0f,
                                        downloadSpeedBytesPerSec = 0L,
                                        downloadEtaSeconds = 0L,
                                        downloadErrorMessage = "Downloaded file is corrupted or incomplete. Please retry.",
                                        statusMessage = "Update file verification failed"
                                    ),
                                    statusBannerMessage = "Update file could not be verified — please retry"
                                )
                            }
                        }
                        break
                    }
                    android.app.DownloadManager.STATUS_FAILED -> {
                        val errMsg = when (reason) {
                            android.app.DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage space to download update."
                            android.app.DownloadManager.ERROR_CANNOT_RESUME -> "Download interrupted and could not resume. Please retry."
                            android.app.DownloadManager.ERROR_FILE_ERROR -> "Could not save update file to Downloads."
                            else -> "Update download failed (code $reason). Please check connection and retry."
                        }
                        _uiState.update { st ->
                            st.copy(
                                update = st.update.copy(
                                    isDownloading = false,
                                    downloadSpeedBytesPerSec = 0L,
                                    downloadEtaSeconds = 0L,
                                    downloadErrorMessage = errMsg,
                                    statusMessage = "Download failed"
                                ),
                                statusBannerMessage = errMsg
                            )
                        }
                        break
                    }
                    else -> {
                        _uiState.update { st ->
                            st.copy(
                                update = st.update.copy(
                                    isDownloading = true,
                                    downloadProgress = progress,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    downloadSpeedBytesPerSec = speedBps,
                                    downloadEtaSeconds = etaSeconds
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun isValidApkDownload(
        context: Context,
        downloadManager: android.app.DownloadManager,
        downloadId: Long,
        filePath: String,
        downloadedBytes: Long,
        totalBytes: Long
    ): Boolean {
        return runCatching {
            if (totalBytes > 0L && downloadedBytes < totalBytes) {
                return@runCatching false
            }

            // First check the full ZIP central directory & Android package info when readable
            val file = java.io.File(filePath)
            if (file.exists() && file.canRead() && file.length() >= 100_000L) {
                val zipOk = runCatching {
                    java.util.zip.ZipFile(file).use { zip ->
                        zip.getEntry("AndroidManifest.xml") != null &&
                            zip.getEntry("resources.arsc") != null &&
                            zip.getEntry("classes.dex") != null
                    }
                }.getOrDefault(false)
                if (!zipOk) return@runCatching false

                val archiveInfo = runCatching {
                    context.packageManager.getPackageArchiveInfo(filePath, 0)
                }.getOrNull()
                if (archiveInfo != null && archiveInfo.packageName != context.packageName) {
                    return@runCatching false
                }
                return@runCatching true
            }

            // Fallback when scoped storage restricts direct File path access: verify ZIP magic header & size
            val dmUri = downloadManager.getUriForDownloadedFile(downloadId)
            val pfd = if (dmUri != null) {
                runCatching { context.contentResolver.openAssetFileDescriptor(dmUri, "r") }.getOrNull()
            } else null
            if (pfd != null) {
                pfd.use { afd ->
                    val len = afd.length
                    if (len in 0L until 100_000L) return@runCatching false
                    if (totalBytes > 0L && len > 0L && len < totalBytes) return@runCatching false
                    afd.createInputStream().use { input ->
                        val header = ByteArray(4)
                        val read = input.read(header)
                        read == 4 &&
                            header[0] == 0x50.toByte() &&
                            header[1] == 0x4B.toByte() &&
                            header[2] == 0x03.toByte() &&
                            header[3] == 0x04.toByte()
                    }
                }
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun verifyApkSignatureMatchesInstalled(context: Context, filePath: String?): Boolean {
        if (filePath.isNullOrBlank()) return true
        val file = java.io.File(filePath)
        if (!file.exists() || !file.canRead()) return true

        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flags = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                val installedInfo = pm.getPackageInfo(context.packageName, flags)
                val archiveInfo = pm.getPackageArchiveInfo(filePath, flags) ?: return@runCatching true
                val installedSigs = installedInfo.signingInfo?.apkContentsSigners
                    ?.map { it.toCharsString() }?.toSet().orEmpty()
                val archiveSigs = archiveInfo.signingInfo?.apkContentsSigners
                    ?.map { it.toCharsString() }?.toSet().orEmpty()
                if (installedSigs.isEmpty() || archiveSigs.isEmpty()) true
                else installedSigs.intersect(archiveSigs).isNotEmpty()
            } else {
                @Suppress("DEPRECATION")
                val flags = android.content.pm.PackageManager.GET_SIGNATURES
                @Suppress("DEPRECATION")
                val installedInfo = pm.getPackageInfo(context.packageName, flags)
                @Suppress("DEPRECATION")
                val archiveInfo = pm.getPackageArchiveInfo(filePath, flags) ?: return@runCatching true
                @Suppress("DEPRECATION")
                val installedSigs = installedInfo.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
                @Suppress("DEPRECATION")
                val archiveSigs = archiveInfo.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
                if (installedSigs.isEmpty() || archiveSigs.isEmpty()) true
                else installedSigs.intersect(archiveSigs).isNotEmpty()
            }
        }.getOrDefault(true)
    }

    fun installDownloadedUpdate() {
        val context = getApplication<Application>()
        val u = _uiState.value.update
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager

        val resolvedFile = u.downloadFilePath
            ?.let { java.io.File(it) }
            ?.takeIf { it.exists() && it.canRead() }
            ?: u.availableRelease?.let { GitHubUpdateManager.findCachedValidApk(context, it) }

        if (resolvedFile == null || !GitHubUpdateManager.isValidApkFile(context, resolvedFile, 0L)) {
            runCatching { resolvedFile?.delete() }
            val msg = "Update file is missing or corrupted. Tap Retry to download it once."
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        isUpdateDownloaded = false,
                        downloadFilePath = null,
                        downloadErrorMessage = msg,
                        statusMessage = "Update file unavailable"
                    ),
                    statusBannerMessage = msg
                )
            }
            return
        }

        // Catch signing key mismatches upfront so existing profiles & settings are never risked
        if (!verifyApkSignatureMatchesInstalled(context, resolvedFile.absolutePath)) {
            val msg = "Signing key mismatch with installed build. Ensure this release was built with the same signing key so it updates in place."
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        downloadErrorMessage = msg,
                        statusMessage = "Signing key mismatch"
                    ),
                    statusBannerMessage = msg
                )
            }
            return
        }

        // Android 8+ requires user permission to install APKs from this app
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = android.content.Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openedSettings = runCatching { context.startActivity(permIntent) }.isSuccess
            val msg = if (openedSettings) {
                "Allow 'Install unknown apps' for RSS SwiftTunnel once, then tap Install Update."
            } else {
                "Enable 'Install unknown apps' for RSS SwiftTunnel in Settings to install updates."
            }
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        downloadErrorMessage = null,
                        statusMessage = "Grant 'Install unknown apps' permission"
                    ),
                    statusBannerMessage = msg
                )
            }
            return
        }

        val contentUri: Uri? = runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                resolvedFile
            )
        }.getOrNull() ?: runCatching {
            if (u.downloadId != -1L && dm != null) dm.getUriForDownloadedFile(u.downloadId) else null
        }.getOrNull()

        if (contentUri == null) {
            val msg = "Unable to create installer URI for ${resolvedFile.name}."
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(downloadErrorMessage = msg),
                    statusBannerMessage = msg
                )
            }
            return
        }

        val launchResult = runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(android.content.Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            }
            context.startActivity(intent)
        }

        launchResult.onFailure { err ->
            val msg = "Package installer could not start: ${err.message ?: "unknown error"}"
            _uiState.update { st ->
                st.copy(
                    update = st.update.copy(
                        downloadErrorMessage = msg,
                        statusMessage = "Install failed to start"
                    ),
                    statusBannerMessage = msg
                )
            }
        }.onSuccess {
            _uiState.update { st ->
                st.copy(
                    statusBannerMessage = "Installing update in place — your profiles and settings will be preserved."
                )
            }
        }
    }

    fun openDownloadsFolder() {
        val context = getApplication<Application>()
        val opened = runCatching {
            val intent = android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (!opened) {
            _uiState.update { it.copy(statusBannerMessage = "Tap Install Update in the app to install the downloaded APK") }
        }
    }

    fun cancelDownload() {
        val id = _uiState.value.update.downloadId
        if (id != -1L) {
            val context = getApplication<Application>()
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
            dm?.remove(id)
        }
        downloadPollJob?.cancel()
        _uiState.update { st ->
            st.copy(
                update = st.update.copy(
                    isDownloading = false,
                    isUpdateDownloaded = false,
                    downloadId = -1L,
                    downloadErrorMessage = null,
                    showDownloadDetailsDialog = false,
                    statusMessage = "Download canceled"
                ),
                statusBannerMessage = "Download canceled"
            )
        }
    }

    fun setShowDownloadDetailsDialog(show: Boolean) {
        _uiState.update { st -> st.copy(update = st.update.copy(showDownloadDetailsDialog = show)) }
    }

    private fun formatSecondsCompact(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%dh %02dm %02ds", h, m, s)
        else String.format(Locale.US, "%02dm %02ds", m, s)
    }
}

