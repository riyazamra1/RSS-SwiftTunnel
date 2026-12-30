package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.NetworkProbeNode
import com.example.model.WireGuardProfile
import com.example.ui.components.SignalBars
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssIconBadge
import com.example.ui.rsskit.RssPrimaryButton
import com.example.ui.rsskit.RssSectionHeader
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssTonalButton
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme
import com.example.viewmodel.VpnUiState

@Composable
fun ServerListScreen(
    uiState: VpnUiState,
    onProfileSelected: (WireGuardProfile) -> Unit,
    onAddProfileClick: () -> Unit,
    onImportFileClick: () -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRefreshPings: () -> Unit,
    onSearchQueryChanged: (String) -> Unit
) {
    val filteredProfiles = remember(uiState.profiles, uiState.searchQuery, uiState.favoriteProfileIds) {
        val q = uiState.searchQuery.trim()
        uiState.profiles
            .filter { p ->
                q.isEmpty() ||
                    p.name.contains(q, ignoreCase = true) ||
                    p.endpoint.contains(q, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<WireGuardProfile> { uiState.favoriteProfileIds.contains(it.id) }
                    .thenBy { it.lastPingMs ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
    }

    val spin = rememberInfiniteTransition(label = "refreshSpin")
    val refreshAngle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "angle"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = RssSpacing.sm)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RssSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "WireGuard Tunnels",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${uiState.profiles.size} real tunnel profiles • Live TCP probes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onRefreshPings,
                modifier = Modifier.testTag("refresh_pings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh real TCP latency probes",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(if (uiState.isRefreshingPings) refreshAngle else 0f)
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        // Import & Add Action Buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RssSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
        ) {
            RssPrimaryButton(
                text = "Add Tunnel",
                icon = Icons.Filled.Add,
                onClick = onAddProfileClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("add_tunnel_button")
            )
            RssTonalButton(
                text = "Import .conf",
                icon = Icons.Filled.FileOpen,
                tone = RssTone.PRIMARY,
                onClick = onImportFileClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("import_conf_button")
            )
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChanged,
            placeholder = { Text("Filter tunnels by name or endpoint...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChanged("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            shape = RssShapes.card,
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedBorderColor = SwiftTheme.colors.cardBorder,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RssSpacing.md)
                .testTag("server_search_input")
        )

        Spacer(modifier = Modifier.height(RssSpacing.xs))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = RssSpacing.md, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "section_tunnels") {
                RssSectionHeader(
                    title = "My WireGuard Tunnels",
                    trailing = "${filteredProfiles.size} saved"
                )
            }

            if (uiState.profiles.isEmpty()) {
                item(key = "empty_tunnels") {
                    RssCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RssIconBadge(Icons.Outlined.VpnKey, tone = RssTone.PRIMARY)
                                Spacer(modifier = Modifier.width(RssSpacing.sm))
                                Column {
                                    Text("No WireGuard .conf imported yet", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Real VPN encryption requires a real WireGuard server peer.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = "Import a .conf file or paste your config from your own VPS (Hetzner, Oracle, DigitalOcean, home router) or provider (Mullvad, Proton, IVPN). All traffic is encrypted natively via WireGuard GoBackend.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (filteredProfiles.isEmpty()) {
                item(key = "no_match") {
                    Text(
                        text = "No saved tunnel matches \"${uiState.searchQuery}\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = RssSpacing.sm)
                    )
                }
            } else {
                items(filteredProfiles, key = { it.id }) { profile ->
                    val isSelected = uiState.selectedProfile?.id == profile.id
                    val isFav = uiState.favoriteProfileIds.contains(profile.id)
                    TunnelProfileCard(
                        profile = profile,
                        isSelected = isSelected,
                        isFavorite = isFav,
                        onSelect = { onProfileSelected(profile) },
                        onToggleFavorite = { onToggleFavorite(profile.id) },
                        onDelete = { onDeleteProfile(profile.id) }
                    )
                }
            }

            item(key = "section_probes") {
                Spacer(modifier = Modifier.height(RssSpacing.xs))
                RssSectionHeader(
                    title = "Real Latency Probes",
                    trailing = "TCP/443 RTT"
                )
            }

            items(uiState.probeNodes, key = { it.id }) { node ->
                ProbeNodeCard(node = node)
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(RssSpacing.sm))
            }
        }
    }
}

@Composable
private fun TunnelProfileCard(
    profile: WireGuardProfile,
    isSelected: Boolean,
    isFavorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit
) {
    RssCard(
        highlighted = isSelected,
        onClick = onSelect,
        contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = RssSpacing.sm, bottom = RssSpacing.sm),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_item_${profile.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                RssIconBadge(
                    icon = Icons.Outlined.VpnKey,
                    tone = if (isSelected) RssTone.SUCCESS else RssTone.PRIMARY
                )
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = "Selected tunnel",
                                tint = SwiftTheme.colors.success,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = profile.endpoint,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "DNS ${profile.dns} • MTU ${profile.mtu} • ${if (profile.lastPingMs != null) "${profile.lastPingMs} ms" else "Ping --"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isFavorite) "Remove favorite" else "Pin tunnel",
                        tint = if (isFavorite) SwiftTheme.colors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete tunnel profile",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbeNodeCard(node: NetworkProbeNode) {
    val pingColor = when {
        node.pingMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
        node.pingMs < 40 -> SwiftTheme.colors.success
        node.pingMs < 90 -> SwiftTheme.colors.warning
        else -> MaterialTheme.colorScheme.error
    }

    RssCard(
        contentPadding = PaddingValues(horizontal = RssSpacing.md, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                RssIconBadge(icon = Icons.Outlined.Router, tone = RssTone.NEUTRAL)
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column {
                    Text(node.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${node.host}:${node.port} • ${node.regionLabel}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalBars(pingMs = node.pingMs, modifier = Modifier.size(16.dp, 11.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (node.pingMs != null) "${node.pingMs} ms" else "N/A",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = pingColor
                )
            }
        }
    }
}
