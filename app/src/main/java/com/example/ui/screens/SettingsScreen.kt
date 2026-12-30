package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VpnKey
import com.example.BuildConfig
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DnsPreset
import com.example.model.SplitTunnelApp
import com.example.model.ThemeMode
import com.example.model.VpnProtocol
import com.example.ui.rsskit.RssActionRow
import com.example.ui.rsskit.RssBrandMark
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssIconBadge
import com.example.ui.rsskit.RssSectionHeader
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssToggleRow
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.VpnUiState
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: VpnUiState,
    splitTunnelApps: List<SplitTunnelApp>,
    buildWireGuardConfig: () -> String,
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
    onRegenerateKeyPair: () -> Unit,
    onClearSessionLogs: () -> Unit,
    onSaveGitHubRepo: (String) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onOpenRssKit: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var showProtocolDialog by remember { mutableStateOf(false) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showSplitTunnelDialog by remember { mutableStateOf(false) }
    var showKeysDialog by remember { mutableStateOf(false) }
    var showRepoDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = RssSpacing.sm)
    ) {
        Column(modifier = Modifier.padding(horizontal = RssSpacing.md)) {
            Text(
                text = "Settings & Security",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "WireGuard engine, DNS, MTU, Curve25519 keys & RSS Kit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = RssSpacing.md, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { RssSectionHeader("Appearance") }

            item {
                val isDarkActive = when (uiState.themeMode) {
                    ThemeMode.DARK -> true
                    ThemeMode.LIGHT -> false
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                }
                RssCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            RssIconBadge(
                                icon = if (isDarkActive) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                                tone = RssTone.PRIMARY
                            )
                            Spacer(modifier = Modifier.width(RssSpacing.sm))
                            Column {
                                Text("Dark Mode", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Current: ${uiState.themeMode.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isDarkActive,
                            onCheckedChange = { checked ->
                                onThemeModeChanged(if (checked) ThemeMode.DARK else ThemeMode.LIGHT)
                            },
                            modifier = Modifier.testTag("appearance_switch")
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = uiState.themeMode == mode,
                                onClick = { onThemeModeChanged(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_chip_${mode.name}")
                            )
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(RssSpacing.xxs))
                RssSectionHeader("Tunnel Engine")
            }

            item {
                RssActionRow(
                    icon = Icons.Outlined.VpnKey,
                    title = "VPN Protocol",
                    subtitle = "${uiState.protocol.displayName} • ${uiState.protocol.cipher}",
                    badge = "ACTIVE",
                    onClick = { showProtocolDialog = true },
                    testTag = "protocol_selector_card"
                )
            }

            item {
                RssToggleRow(
                    icon = Icons.Outlined.SettingsBackupRestore,
                    title = "Use Profile DNS & MTU",
                    subtitle = "Prefer values from each imported .conf file over overrides below",
                    checked = uiState.useProfileDefaults,
                    onCheckedChange = onUseProfileDefaultsChanged,
                    tone = RssTone.PRIMARY,
                    testTag = "use_profile_defaults_toggle"
                )
            }

            item {
                RssActionRow(
                    icon = Icons.Outlined.Dns,
                    title = "Override DNS Resolver",
                    subtitle = "${uiState.dnsPreset.displayName} (${uiState.activeDnsPrimary})",
                    onClick = { showDnsDialog = true },
                    testTag = "dns_selector_card"
                )
            }

            item {
                RssCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            RssIconBadge(Icons.Outlined.Tune)
                            Spacer(modifier = Modifier.width(RssSpacing.sm))
                            Column {
                                Text("Override MTU Size", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = when {
                                        uiState.mtuSize <= 1300 -> "Best for 4G/5G cellular roaming"
                                        uiState.mtuSize <= 1390 -> "Balanced mobile & Wi-Fi"
                                        else -> "Best for gigabit Wi-Fi & fiber"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(shape = RssShapes.badge, color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                text = "${uiState.mtuSize}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Slider(
                        value = uiState.mtuSize.toFloat(),
                        onValueChange = { onMtuChanged((it / 10f).roundToInt() * 10) },
                        valueRange = 1280f..1420f,
                        steps = 13,
                        modifier = Modifier.testTag("mtu_slider")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                        listOf(1280 to "5G", 1380 to "Auto", 1420 to "Fiber").forEach { (valMtu, label) ->
                            FilterChip(
                                selected = uiState.mtuSize == valMtu,
                                onClick = { onMtuChanged(valMtu) },
                                label = { Text("$valMtu $label", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            item {
                RssActionRow(
                    icon = Icons.Outlined.Key,
                    title = "WireGuard Keys & .conf",
                    subtitle = "Real Curve25519 keypair • Export or rotate keys",
                    onClick = { showKeysDialog = true },
                    testTag = "wg_keys_card"
                )
            }

            item {
                Spacer(modifier = Modifier.height(RssSpacing.xxs))
                RssSectionHeader("Privacy & Background Protection")
            }

            item {
                RssCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RssIconBadge(Icons.Outlined.Security, tone = RssTone.SUCCESS)
                        Spacer(modifier = Modifier.width(RssSpacing.sm))
                        Column {
                            Text("Always-On Background Tunnel", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Enabled automatically. Closing or swiping the app away keeps your VPN connected until you confirm Disconnect.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                RssToggleRow(
                    icon = Icons.Outlined.Security,
                    title = "Kill Switch Reminder",
                    subtitle = "For strict OS-level blocking, enable Always-on VPN & Block connections without VPN in Android Settings",
                    checked = uiState.killSwitchEnabled,
                    onCheckedChange = onKillSwitchChanged,
                    tone = RssTone.SUCCESS,
                    testTag = "kill_switch_toggle"
                )
            }

            item {
                RssToggleRow(
                    icon = Icons.Outlined.Public,
                    title = "IPv6 Leak Audit Focus",
                    subtitle = "Check global IPv6 exposure during live security audits",
                    checked = uiState.ipv6LeakGuardEnabled,
                    onCheckedChange = onIpv6GuardChanged,
                    tone = RssTone.SUCCESS,
                    testTag = "ipv6_guard_toggle"
                )
            }

            item {
                RssCard(
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(RssSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            RssIconBadge(Icons.Outlined.CallSplit)
                            Spacer(modifier = Modifier.width(RssSpacing.sm))
                            Column {
                                Text("Split Tunneling", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${uiState.excludedApps.size} apps bypassed (real ExcludedApplications)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = uiState.splitTunnelingEnabled,
                            onCheckedChange = onSplitTunnelingChanged,
                            modifier = Modifier.testTag("split_tunnel_toggle")
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSplitTunnelDialog = true }
                            .padding(horizontal = RssSpacing.md, vertical = RssSpacing.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Manage bypassed apps",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "Open split tunneling manager",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(RssSpacing.xxs))
                RssSectionHeader("App Updates (GitHub Releases)")
            }

            if (uiState.update.availableRelease != null) {
                item {
                    val rel = uiState.update.availableRelease
                    RssActionRow(
                        icon = Icons.Outlined.CloudDownload,
                        title = "Update Available: ${rel.tagName}",
                        subtitle = "${rel.title} • Tap to view changelog & open release",
                        badge = "NEW",
                        tone = RssTone.SUCCESS,
                        onClick = onOpenUpdateDialog,
                        testTag = "update_available_card"
                    )
                }
            }

            item {
                val repoSubtitle = if (uiState.update.repoSlug.isBlank()) {
                    "Not configured • Tap to set owner/repo"
                } else {
                    "${uiState.update.repoSlug} • v${BuildConfig.VERSION_NAME}"
                }
                RssActionRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "GitHub Release Source",
                    subtitle = repoSubtitle,
                    badge = if (uiState.update.repoSlug.isNotBlank()) "LINKED" else "SETUP",
                    onClick = { showRepoDialog = true },
                    testTag = "github_repo_card"
                )
            }

            item {
                RssToggleRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "Auto-Check on Launch",
                    subtitle = "Automatically check GitHub Releases when the app opens",
                    checked = uiState.update.autoCheckEnabled,
                    onCheckedChange = onToggleAutoCheckUpdates,
                    tone = RssTone.PRIMARY,
                    testTag = "auto_check_updates_toggle"
                )
            }

            item {
                RssCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = RssSpacing.xs)) {
                            Text(
                                text = uiState.update.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (uiState.update.lastCheckedLabel.isNotBlank()) {
                                Text(
                                    text = "Last checked: ${uiState.update.lastCheckedLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                if (uiState.update.repoSlug.isBlank()) showRepoDialog = true
                                else onCheckForUpdates()
                            },
                            enabled = !uiState.update.isChecking,
                            modifier = Modifier.testTag("check_updates_button")
                        ) {
                            Text(if (uiState.update.isChecking) "Checking..." else "Check Now")
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(RssSpacing.xxs))
                RssSectionHeader("RSS Kit & Appearance")
            }

            item {
                RssActionRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "RSS Kit Design System",
                    subtitle = "Explore brand mark, colors, fonts & live UI components",
                    badge = "KIT",
                    onClick = onOpenRssKit,
                    testTag = "open_rss_kit_card"
                )
            }

            item {
                RssCard(
                    contentPadding = PaddingValues(horizontal = RssSpacing.md, vertical = RssSpacing.sm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            RssIconBadge(Icons.Outlined.DeleteOutline, tone = RssTone.NEUTRAL)
                            Spacer(modifier = Modifier.width(RssSpacing.sm))
                            Column {
                                Text("Session Logs", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${uiState.sessionLogs.size} local records stored on device",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                onClearSessionLogs()
                                onShowMessage("Cleared local session logs")
                            },
                            enabled = uiState.sessionLogs.isNotEmpty()
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            item {
                RssCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RssBrandMark(isProtected = false, size = 44.dp)
                        Spacer(modifier = Modifier.width(RssSpacing.sm))
                        Column {
                            Text("RSS SwiftTunnel v2.0", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Real WireGuard GoBackend • com.riyaz.rssswifttunnel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(RssSpacing.sm)) }
        }
    }

    if (showProtocolDialog) {
        ProtocolPickerDialog(
            selectedProtocol = uiState.protocol,
            onSelect = onProtocolSelected,
            onDismiss = { showProtocolDialog = false }
        )
    }

    if (showDnsDialog) {
        DnsPickerDialog(
            currentPreset = uiState.dnsPreset,
            currentCustomIp = uiState.customDnsIp,
            onSave = onDnsSelected,
            onDismiss = { showDnsDialog = false }
        )
    }

    if (showSplitTunnelDialog) {
        SplitTunnelDialog(
            apps = splitTunnelApps,
            excludedApps = uiState.excludedApps,
            onToggleApp = onToggleAppExclusion,
            onSetAll = onSetAllAppsExcluded,
            onDismiss = { showSplitTunnelDialog = false }
        )
    }

    if (showKeysDialog) {
        KeyAndConfigDialog(
            keyPair = uiState.keyPair,
            configText = buildWireGuardConfig(),
            onRegenerate = onRegenerateKeyPair,
            onCopied = onShowMessage,
            onDismiss = { showKeysDialog = false }
        )
    }

    if (showRepoDialog) {
        GitHubRepoConfigDialog(
            currentRepo = uiState.update.repoSlug,
            onSave = onSaveGitHubRepo,
            onDismiss = { showRepoDialog = false }
        )
    }
}
