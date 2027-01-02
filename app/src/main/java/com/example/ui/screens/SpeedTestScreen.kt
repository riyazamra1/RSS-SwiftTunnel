package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.ConnectionState
import com.example.model.SecurityCheckStatus
import com.example.ui.components.RadialSpeedGauge
import com.example.ui.components.ThroughputSparkline
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssGradientBar
import com.example.ui.rsskit.RssMetricTile
import com.example.ui.rsskit.RssPrimaryButton
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSizes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssStatusBadge
import com.example.ui.rsskit.RssTonalButton
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme
import com.example.viewmodel.VpnUiState
import java.util.Locale

@Composable
fun SpeedTestScreen(
    uiState: VpnUiState,
    onStartSpeedTest: () -> Unit,
    onRunSecurityAudit: () -> Unit,
    onClearHistory: () -> Unit
) {
    val speed = uiState.speedTest
    val routeLabel = when {
        uiState.connectionState == ConnectionState.CONNECTED && uiState.selectedCountryCode.isNotBlank() ->
            "${uiState.activeLocationDisplayName} • OpenVPN"
        uiState.connectionState == ConnectionState.CONNECTED ->
            "${uiState.selectedProfile?.name ?: "WARP"} • WireGuard"
        else -> "Direct (${uiState.networkTransportLabel})"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RssSpacing.md, vertical = RssSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Real Speed Test",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Live CDN throughput with automatic mirror fallback",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Radial Speedometer Hero Card
        RssCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Router,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = routeLabel,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                if (speed.gradeLabel.isNotBlank()) {
                    RssStatusBadge(label = speed.gradeLabel, tone = RssTone.SUCCESS, showDot = false)
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .padding(top = RssSpacing.xs)
            ) {
                RadialSpeedGauge(
                    speedMbps = speed.liveGaugeMbps,
                    maxMbps = 500.0,
                    isTesting = speed.isTesting,
                    modifier = Modifier.size(236.dp)
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", speed.liveGaugeMbps),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Mbps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = speed.phaseLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(visible = !speed.errorMessage.isNullOrBlank()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                    Surface(
                        shape = RssShapes.tile,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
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
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = speed.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (speed.isTesting) {
                Spacer(modifier = Modifier.height(RssSpacing.xs))
                RssGradientBar(progress = speed.progress, modifier = Modifier.fillMaxWidth())
            }

            AnimatedVisibility(visible = speed.samples.size >= 2) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(RssSpacing.sm))
                    ThroughputSparkline(
                        downloadHistory = speed.samples,
                        uploadHistory = List(speed.samples.size) { 0.0 },
                        isConnected = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(RssSpacing.sm))

            RssPrimaryButton(
                text = if (speed.isTesting) "Measuring..." else "Run Real Speed Test",
                icon = Icons.Filled.PlayArrow,
                loading = speed.isTesting,
                onClick = onStartSpeedTest,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("start_speed_test_button")
            )
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // KPI Metrics using RSS Kit
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
            RssMetricTile(
                label = "Download",
                value = String.format(Locale.US, "%.1f", speed.downloadMbps),
                unit = "Mbps",
                tone = RssTone.PRIMARY,
                modifier = Modifier.weight(1f)
            )
            RssMetricTile(
                label = "Upload",
                value = String.format(Locale.US, "%.1f", speed.uploadMbps),
                unit = "Mbps",
                tone = RssTone.NEUTRAL,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(RssSpacing.xs))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
            RssMetricTile(
                label = "Ping",
                value = if (speed.pingMs > 0) "${speed.pingMs}" else "--",
                unit = "ms",
                tone = RssTone.SUCCESS,
                modifier = Modifier.weight(1f)
            )
            RssMetricTile(
                label = "Jitter",
                value = if (speed.jitterMs > 0) "${speed.jitterMs}" else "--",
                unit = "ms",
                tone = RssTone.WARNING,
                modifier = Modifier.weight(1f)
            )
            RssMetricTile(
                label = "Loss",
                value = if (speed.pingMs > 0) String.format(Locale.US, "%.1f", speed.packetLossPct) else "--",
                unit = "%",
                tone = RssTone.PRIMARY,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))

        // Real Tunnel Security Audit Card
        RssCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Filled.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(RssSpacing.xs))
                    Text(
                        text = "LIVE SECURITY AUDIT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                RssTonalButton(
                    text = if (speed.isAuditingSecurity) "Scanning..." else "Run Audit",
                    tone = RssTone.PRIMARY,
                    onClick = onRunSecurityAudit,
                    modifier = Modifier.testTag("run_security_audit_button")
                )
            }

            Spacer(modifier = Modifier.height(RssSpacing.sm))

            speed.securityChecks.forEachIndexed { idx, item ->
                if (idx > 0) Spacer(modifier = Modifier.height(RssSpacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (item.status) {
                        SecurityCheckStatus.IDLE -> Icon(
                            Icons.Outlined.RadioButtonUnchecked,
                            contentDescription = "Pending",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        SecurityCheckStatus.CHECKING -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        SecurityCheckStatus.PASSED -> Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Passed",
                            tint = SwiftTheme.colors.success,
                            modifier = Modifier.size(20.dp)
                        )
                        SecurityCheckStatus.WARNING -> Icon(
                            Icons.Filled.Warning,
                            contentDescription = "Warning",
                            tint = SwiftTheme.colors.warning,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(RssSpacing.sm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))

        // History Card
        RssCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(RssSpacing.xs))
                    Text("Speed History", style = MaterialTheme.typography.titleSmall)
                }
                if (uiState.speedHistory.isNotEmpty()) {
                    IconButton(onClick = onClearHistory) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Clear speed history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (uiState.speedHistory.isEmpty()) {
                Spacer(modifier = Modifier.height(RssSpacing.xs))
                Text(
                    text = "No speed tests recorded yet. Run a real benchmark above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(modifier = Modifier.height(RssSpacing.xs))
                uiState.speedHistory.forEachIndexed { idx, rec ->
                    if (idx > 0) Spacer(modifier = Modifier.height(RssSpacing.xs))
                    Surface(
                        shape = RssShapes.tile,
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = RssSpacing.sm, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${rec.serverName} • ${rec.protocolName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = rec.timestampLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "↓ ${String.format(Locale.US, "%.1f", rec.downloadMbps)}  ↑ ${String.format(Locale.US, "%.1f", rec.uploadMbps)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${rec.pingMs} ms • ±${rec.jitterMs} ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.md))
    }
}
