package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.navigation.VpnNavGraph
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.VpnViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: VpnViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            MyApplicationTheme(
                themeMode = uiState.themeMode,
                colorPalette = uiState.colorPalette
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    VpnNavGraph(
                        uiState = uiState,
                        splitTunnelApps = viewModel.splitTunnelApps,
                        buildWireGuardConfig = viewModel::buildWireGuardConfig,
                        onConnectClick = viewModel::connect,
                        onCancelConnection = viewModel::cancelConnection,
                        onDisconnectConfirmed = viewModel::disconnect,
                        onCountrySelected = viewModel::selectCountryAndConnect,
                        onAutoWarpSelected = viewModel::selectAutoWarpAndConnect,
                        onToggleFavoriteCountry = viewModel::toggleFavoriteCountry,
                        onRefreshCountries = { viewModel.refreshCountries(manual = true) },
                        onProfileSelected = viewModel::selectProfile,
                        onAddProfileFromConf = viewModel::addProfileFromConfWithCountry,
                        onImportConfUri = viewModel::importConfFromUri,
                        onDeleteProfile = viewModel::deleteProfile,
                        onToggleFavoriteProfile = viewModel::toggleFavoriteProfile,
                        onRefreshPings = viewModel::refreshPings,
                        onRefreshIp = { viewModel.refreshNetworkAndIp(forceFresh = true) },
                        onSearchQueryChanged = viewModel::setSearchQuery,
                        onStartSpeedTest = viewModel::startRealSpeedTest,
                        onRunSecurityAudit = viewModel::runRealSecurityAudit,
                        onClearSpeedHistory = viewModel::clearSpeedHistory,
                        onProtocolSelected = viewModel::setProtocol,
                        onDnsSelected = viewModel::setDns,
                        onMtuChanged = viewModel::setMtuSize,
                        onUseProfileDefaultsChanged = viewModel::toggleUseProfileDefaults,
                        onKillSwitchChanged = viewModel::toggleKillSwitch,
                        onSplitTunnelingChanged = viewModel::toggleSplitTunneling,
                        onToggleAppExclusion = viewModel::toggleAppExclusion,
                        onSetAllAppsExcluded = viewModel::setAllAppsExcluded,
                        onIpv6GuardChanged = viewModel::toggleIpv6LeakGuard,
                        onThemeModeChanged = viewModel::setThemeMode,
                        onColorPaletteChanged = viewModel::setColorPalette,
                        onRegenerateKeyPair = viewModel::regenerateKeyPair,
                        onClearSessionLogs = viewModel::clearSessionLogs,
                        onToggleAutoCheckUpdates = viewModel::toggleAutoCheckUpdates,
                        onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                        onOpenUpdateDialog = viewModel::openUpdateDialog,
                        onDismissUpdateDialog = viewModel::dismissUpdateDialog,
                        onSkipUpdateVersion = viewModel::skipUpdateVersion,
                        onStartDownload = viewModel::startDownloadUpdate,
                        onInstallDownload = viewModel::installDownloadedUpdate,
                        onOpenDownloads = viewModel::openDownloadsFolder,
                        onCancelDownload = viewModel::cancelDownload,
                        onOpenDownloadDetails = { viewModel.setShowDownloadDetailsDialog(true) },
                        onDismissDownloadDetails = { viewModel.setShowDownloadDetailsDialog(false) },
                        onBannerConsumed = viewModel::clearStatusBanner
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        cleanupNotificationIfDisconnected()
    }

    override fun onDestroy() {
        cleanupNotificationIfDisconnected()
        super.onDestroy()
    }

    private fun cleanupNotificationIfDisconnected() {
        val wgUp = runCatching {
            com.example.vpn.RealWireGuardManager.getInstance(applicationContext).isTunnelUp()
        }.getOrDefault(false)
        val ovpnUp = runCatching {
            com.example.vpn.OpenVpnManager.getInstance(applicationContext).isTunnelUp()
        }.getOrDefault(false)
        if (!wgUp && !ovpnUp) {
            com.example.vpn.TunnelKeepAliveService.stop(applicationContext)
        }
    }
}
