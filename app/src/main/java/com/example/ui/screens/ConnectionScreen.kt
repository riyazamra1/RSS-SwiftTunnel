package com.example.ui.screens

import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionState
import com.example.model.ThemeMode
import com.example.model.countryCodeToFlag
import com.example.model.detectCountryFromName
import com.example.ui.components.SignalBars
import com.example.ui.components.ThroughputSparkline
import com.example.ui.rsskit.RssBrandMark
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssMetricTile
import com.example.ui.rsskit.RssSectionHeader
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSizes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssStatusBadge
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme
import com.example.viewmodel.VpnUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(
    uiState: VpnUiState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onCancelConnection: () -> Unit,
    onQuickSelectCountry: (String) -> Unit,
    onRefreshCountries: () -> Unit = {},
    onServerClick: () -> Unit,
    onRefreshIpClick: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onOpenDownloadDetails: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val isDarkActive = when (uiState.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val isConnected = uiState.connectionState == ConnectionState.CONNECTED
    val isConnecting = uiState.connectionState == ConnectionState.CONNECTING
    val isDisconnecting = uiState.connectionState == ConnectionState.DISCONNECTING
    val profile = uiState.selectedProfile
    val clipboard = LocalClipboardManager.current

    val accentColor by animateColorAsState(
        targetValue = when {
            isConnected -> SwiftTheme.colors.success
            isConnecting -> MaterialTheme.colorScheme.primary
            isDisconnecting -> SwiftTheme.colors.warning
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(350),
        label = "accentColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "connectPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulseScale"
    )
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "spinAngle"
    )

    val activeCountryGroup = uiState.selectedCountryGroup
    val isCountryMode = uiState.selectedCountryCode.isNotBlank()
    val inferredProfileCountry = profile?.let {
        if (it.countryLabel.isNotBlank() || it.countryCode.isNotBlank()) {
            it.countryLabel to it.countryCode
        } else {
            detectCountryFromName(it.name)
        }
    }

    val exitMatchesLocal = uiState.localCountryCode.isNotBlank() &&
        uiState.publicCountryCode.equals(uiState.localCountryCode, ignoreCase = true)

    val topCardFlag: String
    val topCardTitle: String
    val topCardSubtitle: String
    when {
        isConnected && isCountryMode -> {
            val confirmedOtherCountry = uiState.publicCountryCode.isNotBlank() &&
                uiState.publicCountryCode.equals(uiState.selectedCountryCode, ignoreCase = true)
            topCardFlag = countryCodeToFlag(uiState.selectedCountryCode)
            topCardTitle = if (confirmedOtherCountry && uiState.publicCity.isNotBlank()) {
                "${uiState.publicCity}, ${uiState.publicCountry.ifBlank { uiState.activeLocationDisplayName }}"
            } else {
                uiState.activeLocationDisplayName
            }
            topCardSubtitle = uiState.publicIsp.ifBlank { "OpenVPN • Encrypted Tunnel" }
        }
        isConnected && !isCountryMode -> {
            val profileNonLocalCode = inferredProfileCountry?.second
                ?.takeIf { it.isNotBlank() && !it.equals(uiState.localCountryCode, ignoreCase = true) }
            val profileNonLocalLabel = inferredProfileCountry?.first
                ?.takeIf { it.isNotBlank() && !it.contains("Anycast", ignoreCase = true) && !it.equals(uiState.localCountryName, ignoreCase = true) }
            when {
                uiState.publicCountryCode.isNotBlank() && !exitMatchesLocal -> {
                    topCardFlag = countryCodeToFlag(uiState.publicCountryCode)
                    topCardTitle = buildString {
                        if (uiState.publicCity.isNotBlank()) append(uiState.publicCity)
                        if (uiState.publicCity.isNotBlank() && uiState.publicCountry.isNotBlank()) append(", ")
                        append(uiState.publicCountry.ifBlank { uiState.publicCountryCode })
                    }
                    topCardSubtitle = uiState.publicIsp.ifBlank { "WireGuard • Encrypted Tunnel" }
                }
                profileNonLocalCode != null && profileNonLocalLabel != null -> {
                    topCardFlag = countryCodeToFlag(profileNonLocalCode)
                    topCardTitle = profileNonLocalLabel
                    topCardSubtitle = uiState.publicIsp.ifBlank { "WireGuard • Connected" }
                }
                else -> {
                    // Never show the user's local country when VPN is connected
                    topCardFlag = "⚡"
                    topCardTitle = "Protected Edge (Private IP)"
                    topCardSubtitle = uiState.publicIsp.ifBlank { "Encrypted Tunnel" } + " • Tap Location to switch country"
                }
            }
        }
        else -> {
            topCardFlag = countryCodeToFlag(uiState.publicCountryCode)
            topCardTitle = buildString {
                if (uiState.publicCity.isNotBlank()) append(uiState.publicCity)
                if (uiState.publicCity.isNotBlank() && uiState.publicCountry.isNotBlank()) append(", ")
                if (uiState.publicCountry.isNotBlank()) append(uiState.publicCountry)
            }.ifBlank {
                when {
                    uiState.publicIpAddress == "Offline" -> "No internet connection"
                    uiState.isFetchingIp -> "Detecting location..."
                    else -> "Location unavailable"
                }
            }
            topCardSubtitle = uiState.publicIsp
        }
    }

    val locationFlag = if (isCountryMode) {
        countryCodeToFlag(uiState.selectedCountryCode)
    } else {
        val code = inferredProfileCountry?.second.orEmpty()
        if (code.isBlank()) "⚡" else countryCodeToFlag(code)
    }
    val locationTitle = uiState.activeLocationDisplayName
    val locationSubtitle = when {
        isCountryMode && activeCountryGroup != null ->
            "Change Country • ${activeCountryGroup.bestSpeedMbps} Mbps (${activeCountryGroup.serverCount} relays)"
        isCountryMode ->
            "Country VPN • Always Max Speed"
        uiState.countryGroups.isNotEmpty() ->
            "Hides IP • ${uiState.countryGroups.size} countries ready (tap to switch)"
        profile == null -> "Hides IP • Tap to choose a country"
        inferredProfileCountry?.first?.isNotBlank() == true -> {
            if (inferredProfileCountry.first.contains("Anycast", ignoreCase = true)) {
                "Hides IP • Tap to choose a country"
            } else {
                "${inferredProfileCountry.first} • ${profile.endpoint}"
            }
        }
        else -> "${profile.endpoint} • Tap to switch"
    }

    var countrySheetOpen by remember { mutableStateOf(false) }
    var sheetSearchQuery by remember { mutableStateOf("") }
    val sortedCountries = remember(uiState.countryGroups, uiState.favoriteCountryCodes, uiState.selectedCountryCode, sheetSearchQuery) {
        val q = sheetSearchQuery.trim()
        uiState.countryGroups
            .filter { g ->
                q.isEmpty() ||
                    g.countryName.contains(q, ignoreCase = true) ||
                    g.countryCode.contains(q, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<com.example.model.CountryLocationGroup> { uiState.favoriteCountryCodes.contains(it.countryCode) }
                    .thenByDescending { it.bestSpeedMbps }
                    .thenBy { it.bestPingMs ?: Int.MAX_VALUE }
            )
    }

    LaunchedEffect(countrySheetOpen) {
        if (countrySheetOpen && uiState.countryGroups.isEmpty() && !uiState.isLoadingCountries) {
            onRefreshCountries()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        accentColor.copy(alpha = if (isConnected) 0.08f else 0.04f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RssSpacing.md, vertical = RssSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Brand Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RssBrandMark(isProtected = isConnected, size = 40.dp)
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column {
                    Text(
                        text = "RSS SwiftTunnel",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${if (isCountryMode) "OpenVPN" else "WireGuard"} • ${uiState.networkTransportLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (uiState.update.isDownloading) {
                    Surface(
                        onClick = onOpenDownloadDetails,
                        shape = RssShapes.pill,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("download_progress_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                progress = { uiState.update.downloadProgress },
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${(uiState.update.downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                } else if (uiState.update.availableRelease != null) {
                    Surface(
                        onClick = onOpenUpdateDialog,
                        shape = RssShapes.pill,
                        color = SwiftTheme.colors.successContainer,
                        border = BorderStroke(1.dp, SwiftTheme.colors.success),
                        modifier = Modifier.testTag("update_available_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(SwiftTheme.colors.success)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (uiState.update.isUpdateDownloaded) "Install" else "Update",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = SwiftTheme.colors.success
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.testTag("appearance_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isDarkActive) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = if (isDarkActive) "Switch to light theme" else "Switch to dark theme",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                RssStatusBadge(
                    label = when (uiState.connectionState) {
                        ConnectionState.CONNECTED -> "Protected"
                        ConnectionState.CONNECTING -> "Handshake"
                        ConnectionState.DISCONNECTING -> "Closing"
                        ConnectionState.DISCONNECTED -> if (uiState.isVpnTransportActive) "External VPN" else "Direct"
                    },
                    tone = when (uiState.connectionState) {
                        ConnectionState.CONNECTED -> RssTone.SUCCESS
                        ConnectionState.CONNECTING -> RssTone.PRIMARY
                        ConnectionState.DISCONNECTING -> RssTone.WARNING
                        ConnectionState.DISCONNECTED -> if (uiState.isVpnTransportActive) RssTone.SUCCESS else RssTone.NEUTRAL
                    },
                    modifier = Modifier.testTag("status_badge")
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))

        // Live Exit IP & Country Card
        RssCard(
            highlighted = isConnected,
            contentPadding = PaddingValues(RssSpacing.md),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RssShapes.tile,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = topCardFlag,
                                fontSize = 24.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(RssSpacing.sm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isConnected) "CONNECTED LOCATION" else "CURRENT LOCATION (DIRECT)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConnected) SwiftTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = topCardTitle,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (topCardSubtitle.isNotBlank()) {
                            Text(
                                text = topCardSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (uiState.publicIpAddress.isNotBlank() && uiState.publicIpAddress != "Checking...") {
                                clipboard.setText(AnnotatedString(uiState.publicIpAddress))
                                onShowMessage("Copied IP ${uiState.publicIpAddress}")
                            }
                        },
                        modifier = Modifier.testTag("copy_ip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy IP address",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(RssSizes.iconSm)
                        )
                    }
                    IconButton(
                        onClick = onRefreshIpClick,
                        modifier = Modifier.testTag("refresh_ip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh public IP and country",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(RssSizes.iconSm)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(RssSpacing.sm))
            HorizontalDivider(thickness = 1.dp, color = SwiftTheme.colors.cardBorder.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(RssSpacing.sm))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = uiState.publicIpAddress,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (uiState.isFetchingIp) {
                        Spacer(modifier = Modifier.width(8.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 1.8.dp
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalBars(pingMs = uiState.pingMs, modifier = Modifier.size(18.dp, 12.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.pingMs != null) "${uiState.pingMs} ms" else "-- ms",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))

        // Main One-Click Connect Power Shield
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(196.dp)
        ) {
            if (isConnected || isConnecting) {
                Box(
                    modifier = Modifier
                        .size(178.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f))
                )
            }

            val progressAnim by animateFloatAsState(
                targetValue = if (isConnected) 1f else if (isConnecting) uiState.handshakeProgress else 0f,
                animationSpec = tween(350),
                label = "ringProgress"
            )
            val outlineColor = SwiftTheme.colors.cardBorder
            Canvas(modifier = Modifier.size(170.dp)) {
                val strokeW = 4.dp.toPx()
                drawCircle(color = outlineColor, style = Stroke(width = strokeW))
                if (isConnecting) {
                    drawArc(
                        color = accentColor,
                        startAngle = spinAngle,
                        sweepAngle = 110f,
                        useCenter = false,
                        style = Stroke(width = strokeW + 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                } else if (progressAnim > 0.01f) {
                    drawArc(
                        color = accentColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progressAnim,
                        useCenter = false,
                        style = Stroke(width = strokeW + 1.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            Surface(
                onClick = {
                    when {
                        isConnected -> onDisconnectClick()
                        isConnecting -> onCancelConnection()
                        else -> onConnectClick()
                    }
                },
                shape = CircleShape,
                color = when {
                    isConnected -> SwiftTheme.colors.successContainer
                    isConnecting -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    2.dp,
                    when {
                        isConnected -> SwiftTheme.colors.success
                        isConnecting -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                    }
                ),
                shadowElevation = if (isConnected) 10.dp else 4.dp,
                modifier = Modifier
                    .size(142.dp)
                    .testTag("connect_button")
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Filled.Lock else Icons.Filled.PowerSettingsNew,
                        contentDescription = if (isConnected) "Disconnect VPN" else if (isConnecting) "Cancel Connection" else "Connect VPN",
                        tint = if (isConnecting) MaterialTheme.colorScheme.error else accentColor,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when (uiState.connectionState) {
                            ConnectionState.CONNECTED -> "SECURED"
                            ConnectionState.CONNECTING -> "CANCEL"
                            ConnectionState.DISCONNECTING -> "CLOSING"
                            ConnectionState.DISCONNECTED -> "CONNECT"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isConnecting) MaterialTheme.colorScheme.error else accentColor
                    )
                }
            }
        }

        AnimatedContent(
            targetState = Pair(uiState.connectionState, uiState.connectionPhase),
            label = "phaseText"
        ) { (state, phase) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (state == ConnectionState.CONNECTED) {
                        formatDuration(uiState.connectedTimeSeconds)
                    } else if (uiState.connectedTimeSeconds > 0) {
                        "Last Session: ${formatDuration(uiState.connectedTimeSeconds)} • ${(uiState.dataTransferredMb * 10.0).roundToInt() / 10.0} MB"
                    } else {
                        phase
                    },
                    style = if (state == ConnectionState.CONNECTED) {
                        MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily)
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = if (state == ConnectionState.CONNECTED) SwiftTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state == ConnectionState.CONNECTED) {
                    Text(
                        text = "Stays connected when app closes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        AnimatedVisibility(visible = !uiState.connectionError.isNullOrBlank()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(RssSpacing.sm))
                Surface(
                    shape = RssShapes.card,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    border = BorderStroke(RssSizes.borderThin, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(RssSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(RssSpacing.xs))
                        Text(
                            text = uiState.connectionError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))

        // Direct Country Picker Trigger Card (opens full scrollable bottom sheet)
        RssCard(
            onClick = { countrySheetOpen = true },
            contentPadding = PaddingValues(horizontal = RssSpacing.md, vertical = 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("server_select_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RssShapes.tile,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = locationFlag, fontSize = 22.sp)
                        }
                    }
                    Spacer(modifier = Modifier.width(RssSpacing.sm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.countryGroups.isNotEmpty()) {
                                "COUNTRY / LOCATION (${uiState.countryGroups.size} AVAILABLE)"
                            } else {
                                "COUNTRY / LOCATION (TAP TO CHANGE)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = locationTitle,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (uiState.isLoadingCountries && uiState.countryGroups.isEmpty()) {
                                "Loading live countries..."
                            } else {
                                locationSubtitle
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "Open country list",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        if (countrySheetOpen) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { countrySheetOpen = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.testTag("country_picker_sheet")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.76f)
                        .padding(horizontal = RssSpacing.md)
                        .padding(bottom = RssSpacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Choose Location",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Select a country to change your IP country",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefreshCountries,
                            enabled = !uiState.isLoadingCountries,
                            modifier = Modifier.testTag("sheet_refresh_countries_button")
                        ) {
                            if (uiState.isLoadingCountries) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh countries",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(RssSpacing.sm))

                    OutlinedTextField(
                        value = sheetSearchQuery,
                        onValueChange = { sheetSearchQuery = it },
                        placeholder = { Text("Search country (e.g. Japan, Singapore, UK)") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (sheetSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { sheetSearchQuery = "" }) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RssShapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("country_sheet_search_input")
                    )

                    Spacer(modifier = Modifier.height(RssSpacing.sm))

                    // Auto Fastest (Privacy / Same Country) option
                    Surface(
                        onClick = {
                            countrySheetOpen = false
                            sheetSearchQuery = ""
                            onQuickSelectCountry("")
                        },
                        shape = RssShapes.card,
                        color = if (!isCountryMode) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                        border = BorderStroke(
                            RssSizes.borderThin,
                            if (!isCountryMode) MaterialTheme.colorScheme.primary else SwiftTheme.colors.cardBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = RssSpacing.sm, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Text(text = "⚡", fontSize = 20.sp)
                                Spacer(modifier = Modifier.width(RssSpacing.sm))
                                Column {
                                    Text(
                                        text = "Auto Fastest (Privacy • Same Country)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Hides your IP • Keeps nearest country for max speed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (!isCountryMode) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = SwiftTheme.colors.success,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(RssSpacing.sm))

                    Text(
                        text = "CHANGE COUNTRY (OPENVPN • ${uiState.countryGroups.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    when {
                        uiState.countryGroups.isEmpty() && uiState.isLoadingCountries -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(modifier = Modifier.size(30.dp))
                                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                                    Text(
                                        text = "Loading live country servers...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        uiState.countryGroups.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = uiState.countryLoadError ?: "Could not load country list",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(modifier = Modifier.height(RssSpacing.sm))
                                    Button(onClick = onRefreshCountries) {
                                        Text("Retry Loading Countries")
                                    }
                                }
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(sortedCountries, key = { it.countryCode }) { group ->
                                    val flag = countryCodeToFlag(group.countryCode)
                                    val selected = uiState.selectedCountryCode == group.countryCode
                                    Surface(
                                        onClick = {
                                            countrySheetOpen = false
                                            sheetSearchQuery = ""
                                            onQuickSelectCountry(group.countryCode)
                                        },
                                        shape = RssShapes.tile,
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
                                        border = BorderStroke(
                                            RssSizes.borderThin,
                                            if (selected) MaterialTheme.colorScheme.primary else SwiftTheme.colors.cardBorder.copy(alpha = 0.7f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = RssSpacing.sm, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(text = flag, fontSize = 20.sp)
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column {
                                                    Text(
                                                        text = group.countryName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "Max ${group.bestSpeedMbps} Mbps • ${group.serverCount} relays",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            if (selected) {
                                                Icon(
                                                    Icons.Filled.CheckCircle,
                                                    contentDescription = "Active",
                                                    tint = SwiftTheme.colors.success,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            } else if (group.bestPingMs != null) {
                                                Text(
                                                    text = "${group.bestPingMs} ms",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                                item {
                                    TextButton(
                                        onClick = {
                                            countrySheetOpen = false
                                            sheetSearchQuery = ""
                                            onServerClick()
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Open Full Locations Tab →")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Compact Live Throughput Card
        RssCard(modifier = Modifier.fillMaxWidth()) {
            RssSectionHeader(
                title = "Live Throughput",
                trailing = uiState.telemetrySourceLabel
            )
            Spacer(modifier = Modifier.height(RssSpacing.xs))
            ThroughputSparkline(
                downloadHistory = uiState.downloadHistory,
                uploadHistory = uiState.uploadHistory,
                isConnected = isConnected || uiState.downloadSpeedMbps > 0.0 || uiState.uploadSpeedMbps > 0.0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            )
            Spacer(modifier = Modifier.height(RssSpacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                RssMetricTile(
                    label = "Down",
                    value = String.format(Locale.US, "%.1f", uiState.downloadSpeedMbps),
                    unit = "Mbps",
                    icon = Icons.Outlined.ArrowDownward,
                    tone = RssTone.PRIMARY,
                    modifier = Modifier.weight(1f)
                )
                RssMetricTile(
                    label = "Up",
                    value = String.format(Locale.US, "%.1f", uiState.uploadSpeedMbps),
                    unit = "Mbps",
                    icon = Icons.Outlined.ArrowUpward,
                    tone = RssTone.NEUTRAL,
                    modifier = Modifier.weight(1f)
                )
                RssMetricTile(
                    label = "Data",
                    value = formatDataSize(uiState.dataTransferredMb),
                    icon = Icons.Outlined.DataUsage,
                    tone = RssTone.SUCCESS,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))
    }
}

fun formatDuration(seconds: Long): String {
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hrs > 0) String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    else String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatDataSize(mb: Double): String {
    return if (mb >= 1000.0) String.format(Locale.US, "%.2f GB", mb / 1000.0)
    else String.format(Locale.US, "%.1f MB", mb)
}
