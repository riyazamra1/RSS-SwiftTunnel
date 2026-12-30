package com.example.ui.screens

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.model.ConnectionState
import com.example.ui.components.SignalBars
import com.example.ui.components.ThroughputSparkline
import com.example.ui.components.WorldRouteMapCanvas
import com.example.ui.rsskit.RssBrandMark
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssIconBadge
import com.example.ui.rsskit.RssMetricTile
import com.example.ui.rsskit.RssSectionHeader
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSizes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssStatusBadge
import com.example.ui.rsskit.RssTonalButton
import com.example.ui.rsskit.RssTone
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.model.ThemeMode
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme
import com.example.viewmodel.VpnUiState
import java.util.Locale

@Composable
fun ConnectionScreen(
    uiState: VpnUiState,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onAddProfileClick: () -> Unit,
    onServerClick: () -> Unit,
    onSpeedTestClick: () -> Unit,
    onRefreshIpClick: () -> Unit,
    onToggleTheme: () -> Unit,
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
        // RSS Kit Brand Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RssBrandMark(isProtected = isConnected, size = 42.dp)
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column {
                    Text(
                        text = "RSS SwiftTunnel",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "WireGuard GoBackend • ${uiState.networkTransportLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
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

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Real Network & Tunnel Hero Card
        Card(
            shape = RssShapes.heroCard,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .testTag("world_map_card")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                WorldRouteMapCanvas(
                    isConnected = isConnected,
                    isConnecting = isConnecting,
                    hasProfile = profile != null,
                    probeCount = uiState.probeNodes.size,
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                    border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(RssSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (isConnected) "TUNNEL EXIT IP" else "PUBLIC IP (LIVE)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isConnected) SwiftTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = uiState.publicIpAddress,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                                if (uiState.isFetchingIp) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.5.dp
                                    )
                                }
                            }
                        }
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
                                contentDescription = "Refresh public IP",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(RssSizes.iconSm)
                            )
                        }
                    }
                }

                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                    border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(RssSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SignalBars(pingMs = uiState.pingMs, modifier = Modifier.size(18.dp, 12.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (uiState.pingMs != null) "${uiState.pingMs} ms" else "-- ms",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                    border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(RssSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Router,
                            contentDescription = null,
                            tint = if (isConnected) SwiftTheme.colors.success else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = profile?.endpoint?.take(22) ?: "Auto WARP Edge",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Main Connect Power Shield
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(186.dp)
        ) {
            if (isConnected || isConnecting) {
                Box(
                    modifier = Modifier
                        .size(170.dp)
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
            Canvas(modifier = Modifier.size(162.dp)) {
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
                        !isConnecting && !isDisconnecting -> onConnectClick()
                    }
                },
                shape = CircleShape,
                color = when {
                    isConnected -> SwiftTheme.colors.successContainer
                    isConnecting -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    2.dp,
                    if (isConnected) SwiftTheme.colors.success else MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                ),
                shadowElevation = if (isConnected) 10.dp else 4.dp,
                modifier = Modifier
                    .size(134.dp)
                    .testTag("connect_button")
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Filled.Lock else Icons.Filled.PowerSettingsNew,
                        contentDescription = if (isConnected) "Disconnect VPN" else "Connect VPN",
                        tint = accentColor,
                        modifier = Modifier.size(42.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when (uiState.connectionState) {
                            ConnectionState.CONNECTED -> "SECURED"
                            ConnectionState.CONNECTING -> "STARTING"
                            ConnectionState.DISCONNECTING -> "CLOSING"
                            ConnectionState.DISCONNECTED -> "CONNECT"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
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
                    text = if (state == ConnectionState.CONNECTED) formatDuration(uiState.connectedTimeSeconds) else phase,
                    style = if (state == ConnectionState.CONNECTED) {
                        MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily)
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = if (state == ConnectionState.CONNECTED) SwiftTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state == ConnectionState.CONNECTED) {
                    Text(
                        text = "Stays connected when app closes • Tap shield to disconnect",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        AnimatedVisibility(visible = !uiState.connectionError.isNullOrBlank()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(RssSpacing.xs))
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

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // RSS Kit Quick Action Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
        ) {
            RssTonalButton(
                text = "Tunnels",
                icon = Icons.Outlined.VpnKey,
                tone = RssTone.PRIMARY,
                onClick = onServerClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("add_or_tunnels_button")
            )
            RssTonalButton(
                text = "Speed Test",
                icon = Icons.Filled.Speed,
                tone = RssTone.NEUTRAL,
                onClick = onSpeedTestClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_speed_test_button")
            )
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Live Protection Pills
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
        ) {
            item {
                val dnsLabel = if (uiState.useProfileDefaults && profile != null) {
                    "DNS ${profile.dns.substringBefore(',').trim()}"
                } else {
                    "DNS ${uiState.activeDnsPrimary}"
                }
                RssStatusBadge(
                    label = dnsLabel,
                    tone = if (isConnected) RssTone.SUCCESS else RssTone.PRIMARY,
                    icon = Icons.Outlined.Dns
                )
            }
            item {
                RssStatusBadge(
                    label = "Keep-Alive ON",
                    tone = RssTone.SUCCESS,
                    icon = Icons.Filled.Shield
                )
            }
            item {
                RssStatusBadge(
                    label = if (uiState.useProfileDefaults) "Profile MTU" else "MTU ${uiState.mtuSize}",
                    tone = RssTone.NEUTRAL,
                    icon = Icons.Outlined.Public
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Selected Tunnel Profile RSS Card
        RssCard(
            onClick = onServerClick,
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
                    RssIconBadge(
                        icon = Icons.Outlined.VpnKey,
                        tone = if (isConnected) RssTone.SUCCESS else RssTone.PRIMARY
                    )
                    Spacer(modifier = Modifier.width(RssSpacing.sm))
                    Column {
                        Text(
                            text = if (profile == null) "DEFAULT AUTO TUNNEL" else "ACTIVE WIREGUARD PROFILE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = profile?.name ?: "Cloudflare WARP (Auto)",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = profile?.endpoint ?: "Tap Connect for instant setup • Or manage custom .conf",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Manage tunnels",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Real Live Throughput Card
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
                    .height(74.dp)
            )
            Spacer(modifier = Modifier.height(RssSpacing.sm))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RssSpacing.sm)) {
                RssMetricTile(
                    label = "Download",
                    value = String.format(Locale.US, "%.2f", uiState.downloadSpeedMbps),
                    unit = "Mbps",
                    icon = Icons.Outlined.ArrowDownward,
                    tone = RssTone.PRIMARY,
                    modifier = Modifier.weight(1f)
                )
                RssMetricTile(
                    label = "Upload",
                    value = String.format(Locale.US, "%.2f", uiState.uploadSpeedMbps),
                    unit = "Mbps",
                    icon = Icons.Outlined.ArrowUpward,
                    tone = RssTone.NEUTRAL,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(RssSpacing.xs))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RssSpacing.sm)) {
                RssMetricTile(
                    label = "Tunnel Data",
                    value = formatDataSize(uiState.dataTransferredMb),
                    icon = Icons.Outlined.DataUsage,
                    tone = RssTone.SUCCESS,
                    modifier = Modifier.weight(1f)
                )
                RssMetricTile(
                    label = "Uptime",
                    value = formatDuration(uiState.connectedTimeSeconds),
                    icon = Icons.Outlined.Timer,
                    tone = RssTone.PRIMARY,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Recent Sessions
        AnimatedVisibility(visible = uiState.sessionLogs.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(RssSpacing.sm))
                RssCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(RssSpacing.xs))
                        Text(
                            text = "RECENT SESSIONS",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                    uiState.sessionLogs.take(3).forEachIndexed { index, log ->
                        if (index > 0) Spacer(modifier = Modifier.height(RssSpacing.xs))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${log.serverName} • ${log.protocolName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = log.endedAtLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = log.durationLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = formatDataSize(log.dataUsedMb),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))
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
