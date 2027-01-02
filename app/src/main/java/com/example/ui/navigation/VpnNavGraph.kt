package com.example.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.model.AppColorPalette
import com.example.model.DnsPreset
import com.example.model.SplitTunnelApp
import com.example.model.ThemeMode
import com.example.model.VpnProtocol
import com.example.model.WireGuardProfile
import com.example.ui.screens.AddWireGuardProfileDialog
import com.example.ui.screens.ConnectionScreen
import com.example.ui.screens.DisconnectConfirmDialog
import com.example.ui.screens.RssKitScreen
import com.example.ui.screens.ServerListScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SpeedTestScreen
import com.example.ui.screens.UpdateAvailableDialog
import com.example.ui.screens.DownloadDetailsDialog
import com.example.ui.screens.formatDataSize
import com.example.ui.screens.formatDuration
import com.example.ui.theme.SwiftTheme
import com.example.update.GitHubReleaseInfo
import com.example.update.GitHubUpdateManager
import com.example.viewmodel.VpnUiState
import kotlinx.coroutines.launch

sealed class Screen(
    val route: String,
    val title: String,
    val iconSelected: ImageVector,
    val iconUnselected: ImageVector
) {
    data object Connect : Screen("connect", "Connect", Icons.Filled.Shield, Icons.Outlined.Shield)
    data object Servers : Screen("servers", "Locations", Icons.Filled.Public, Icons.Outlined.Public)
    data object SpeedTest : Screen("speedtest", "Speed", Icons.Filled.Speed, Icons.Outlined.Speed)
    data object Settings : Screen("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    data object RssKit : Screen("rsskit", "RSS Kit", Icons.Filled.Settings, Icons.Outlined.Settings)
}

@Composable
fun VpnNavGraph(
    uiState: VpnUiState,
    splitTunnelApps: List<SplitTunnelApp>,
    buildWireGuardConfig: () -> String,
    onConnectClick: () -> Unit,
    onCancelConnection: () -> Unit,
    onDisconnectConfirmed: () -> Unit,
    onCountrySelected: (String) -> Unit,
    onAutoWarpSelected: () -> Unit,
    onToggleFavoriteCountry: (String) -> Unit,
    onRefreshCountries: () -> Unit,
    onProfileSelected: (WireGuardProfile) -> Unit,
    onAddProfileFromConf: (String, String, String) -> Result<*>,
    onImportConfUri: (Uri) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleFavoriteProfile: (String) -> Unit,
    onRefreshPings: () -> Unit,
    onRefreshIp: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onStartSpeedTest: () -> Unit,
    onRunSecurityAudit: () -> Unit,
    onClearSpeedHistory: () -> Unit,
    onProtocolSelected: (VpnProtocol) -> Unit,
    onDnsSelected: (DnsPreset, String) -> Unit,
    onMtuChanged: (Int) -> Unit,
    onUseProfileDefaultsChanged: (Boolean) -> Unit,
    onKillSwitchChanged: (Boolean) -> Unit,
    onSplitTunnelingChanged: (Boolean) -> Unit,
    onToggleAppExclusion: (String) -> Unit,
    onSetAllAppsExcluded: (Boolean) -> Unit,
    onIpv6GuardChanged: (Boolean) -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onColorPaletteChanged: (AppColorPalette) -> Unit,
    onRegenerateKeyPair: () -> Unit,
    onClearSessionLogs: () -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onDismissUpdateDialog: () -> Unit,
    onSkipUpdateVersion: (String) -> Unit,
    onStartDownload: (GitHubReleaseInfo) -> Unit,
    onInstallDownload: () -> Unit,
    onOpenDownloads: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenDownloadDetails: () -> Unit,
    onDismissDownloadDetails: () -> Unit,
    onBannerConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val bottomScreens = remember { listOf(Screen.Connect, Screen.Servers, Screen.SpeedTest, Screen.Settings) }

    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showAddProfileDialog by remember { mutableStateOf(false) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val confPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onImportConfUri(uri)
        }
    }

    fun launchConfFilePicker() {
        runCatching {
            confPickerLauncher.launch(arrayOf("*/*", "application/octet-stream", "text/plain"))
        }.onFailure {
            showMessage("Unable to open file picker on this device")
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingAction
        pendingAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            action?.invoke()
        } else {
            showMessage("VPN permission is required to start the WireGuard tunnel")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val action = pendingAction ?: return@rememberLauncherForActivityResult
        val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepareIntent != null) {
            runCatching { vpnPermissionLauncher.launch(prepareIntent) }
                .onFailure {
                    pendingAction = null
                    action()
                }
        } else {
            pendingAction = null
            action()
        }
    }

    fun requestVpnPermissionsAndRun(action: () -> Unit) {
        val needsNotification = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotification) {
            pendingAction = action
            runCatching { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                .onFailure {
                    pendingAction = null
                    action()
                }
            return
        }
        val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepareIntent != null) {
            pendingAction = action
            runCatching { vpnPermissionLauncher.launch(prepareIntent) }
                .onFailure {
                    pendingAction = null
                    action()
                }
        } else {
            action()
        }
    }

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
            onBannerConsumed()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute != Screen.RssKit.route

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = SwiftTheme.colors.cardBorder.copy(alpha = 0.7f))
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        modifier = Modifier.testTag("bottom_navigation")
                    ) {
                        bottomScreens.forEach { screen ->
                            val selected = currentRoute == screen.route
                            NavigationBarItem(
                                icon = {
                                    Icon(
                                        imageVector = if (selected) screen.iconSelected else screen.iconUnselected,
                                        contentDescription = screen.title
                                    )
                                },
                                label = { Text(screen.title) },
                                selected = selected,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                onClick = {
                                    if (currentRoute != screen.route) {
                                        navController.navigate(screen.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("nav_item_${screen.route}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Connect.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(Screen.Connect.route) {
                val systemDark = isSystemInDarkTheme()
                ConnectionScreen(
                    uiState = uiState,
                    onConnectClick = { requestVpnPermissionsAndRun(onConnectClick) },
                    onDisconnectClick = { showDisconnectConfirm = true },
                    onCancelConnection = onCancelConnection,
                    onQuickSelectCountry = { code ->
                        requestVpnPermissionsAndRun {
                            if (code.isBlank()) onAutoWarpSelected() else onCountrySelected(code)
                        }
                    },
                    onRefreshCountries = onRefreshCountries,
                    onServerClick = {
                        navController.navigate(Screen.Servers.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onRefreshIpClick = onRefreshIp,
                    onToggleTheme = {
                        val currentlyDark = when (uiState.themeMode) {
                            ThemeMode.DARK -> true
                            ThemeMode.LIGHT -> false
                            ThemeMode.SYSTEM -> systemDark
                        }
                        onThemeModeChanged(if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
                    },
                    onOpenUpdateDialog = onOpenUpdateDialog,
                    onOpenDownloadDetails = onOpenDownloadDetails,
                    onShowMessage = ::showMessage
                )
            }

            composable(Screen.Servers.route) {
                ServerListScreen(
                    uiState = uiState,
                    onCountrySelected = { code ->
                        requestVpnPermissionsAndRun {
                            onCountrySelected(code)
                            navController.navigate(Screen.Connect.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onAutoWarpSelected = {
                        requestVpnPermissionsAndRun {
                            onAutoWarpSelected()
                            navController.navigate(Screen.Connect.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onToggleFavoriteCountry = onToggleFavoriteCountry,
                    onRefreshCountries = onRefreshCountries,
                    onProfileSelected = { profile ->
                        onProfileSelected(profile)
                        navController.navigate(Screen.Connect.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onAddProfileClick = { showAddProfileDialog = true },
                    onImportFileClick = ::launchConfFilePicker,
                    onDeleteProfile = onDeleteProfile,
                    onToggleFavorite = onToggleFavoriteProfile,
                    onRefreshPings = onRefreshPings,
                    onSearchQueryChanged = onSearchQueryChanged
                )
            }

            composable(Screen.SpeedTest.route) {
                SpeedTestScreen(
                    uiState = uiState,
                    onStartSpeedTest = onStartSpeedTest,
                    onRunSecurityAudit = onRunSecurityAudit,
                    onClearHistory = onClearSpeedHistory
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    uiState = uiState,
                    splitTunnelApps = splitTunnelApps,
                    buildWireGuardConfig = buildWireGuardConfig,
                    onProtocolSelected = onProtocolSelected,
                    onDnsSelected = onDnsSelected,
                    onMtuChanged = onMtuChanged,
                    onUseProfileDefaultsChanged = onUseProfileDefaultsChanged,
                    onKillSwitchChanged = onKillSwitchChanged,
                    onSplitTunnelingChanged = onSplitTunnelingChanged,
                    onToggleAppExclusion = onToggleAppExclusion,
                    onSetAllAppsExcluded = onSetAllAppsExcluded,
                    onIpv6GuardChanged = onIpv6GuardChanged,
                    onThemeModeChanged = onThemeModeChanged,
                    onColorPaletteChanged = onColorPaletteChanged,
                    onRegenerateKeyPair = onRegenerateKeyPair,
                    onClearSessionLogs = onClearSessionLogs,
                    onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
                    onCheckForUpdates = onCheckForUpdates,
                    onOpenUpdateDialog = onOpenUpdateDialog,
                    onOpenRssKit = {
                        navController.navigate(Screen.RssKit.route) {
                            launchSingleTop = true
                        }
                    },
                    onShowMessage = ::showMessage
                )
            }

            composable(Screen.RssKit.route) {
                RssKitScreen(
                    themeMode = uiState.themeMode,
                    colorPalette = uiState.colorPalette,
                    onThemeModeChanged = onThemeModeChanged,
                    onColorPaletteChanged = onColorPaletteChanged,
                    onBack = { navController.popBackStack() },
                    onShowMessage = ::showMessage
                )
            }
        }
    }

    if (showAddProfileDialog) {
        AddWireGuardProfileDialog(
            defaultKeyPair = uiState.keyPair,
            onAddFromConf = onAddProfileFromConf,
            onPickFile = ::launchConfFilePicker,
            onDismiss = { showAddProfileDialog = false }
        )
    }

    if (showDisconnectConfirm) {
        DisconnectConfirmDialog(
            tunnelName = uiState.activeLocationDisplayName,
            uptimeLabel = formatDuration(uiState.connectedTimeSeconds),
            dataUsedLabel = formatDataSize(uiState.dataTransferredMb),
            onConfirmDisconnect = onDisconnectConfirmed,
            onDismiss = { showDisconnectConfirm = false }
        )
    }

    val pendingRelease = uiState.update.availableRelease
    if (uiState.update.showUpdateDialog && pendingRelease != null) {
        UpdateAvailableDialog(
            release = pendingRelease,
            isAlreadyDownloaded = uiState.update.isUpdateDownloaded,
            onStartDownload = onStartDownload,
            onInstallUpdate = {
                onDismissUpdateDialog()
                onInstallDownload()
            },
            onOpenUrl = { url ->
                val ok = GitHubUpdateManager.openExternalUrl(context, url)
                if (!ok) showMessage("Unable to open GitHub link on this device")
            },
            onSkipVersion = onSkipUpdateVersion,
            onDismiss = onDismissUpdateDialog
        )
    }

    if (uiState.update.showDownloadDetailsDialog) {
        DownloadDetailsDialog(
            release = uiState.update.availableRelease,
            isDownloading = uiState.update.isDownloading,
            progress = uiState.update.downloadProgress,
            downloadedBytes = uiState.update.downloadedBytes,
            totalBytes = uiState.update.totalBytes,
            speedBytesPerSec = uiState.update.downloadSpeedBytesPerSec,
            etaSeconds = uiState.update.downloadEtaSeconds,
            downloadFilePath = uiState.update.downloadFilePath,
            downloadErrorMessage = uiState.update.downloadErrorMessage,
            onInstallUpdate = onInstallDownload,
            onOpenDownloads = onOpenDownloads,
            onRetryDownload = {
                uiState.update.availableRelease?.let(onStartDownload)
            },
            onCancelDownload = onCancelDownload,
            onDismiss = onDismissDownloadDetails
        )
    }
}
