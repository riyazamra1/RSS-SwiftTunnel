package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.sp
import com.example.model.CountryLocationGroup
import com.example.model.NetworkProbeNode
import com.example.model.WireGuardProfile
import com.example.model.countryCodeToFlag
import com.example.model.detectCountryFromName
import com.example.ui.components.SignalBars
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssIconBadge
import com.example.ui.rsskit.RssPrimaryButton
import com.example.ui.rsskit.RssSectionHeader
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSizes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssTonalButton
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme
import com.example.viewmodel.VpnUiState

@Composable
fun ServerListScreen(
    uiState: VpnUiState,
    onCountrySelected: (String) -> Unit,
    onAutoWarpSelected: () -> Unit,
    onToggleFavoriteCountry: (String) -> Unit,
    onRefreshCountries: () -> Unit,
    onProfileSelected: (WireGuardProfile) -> Unit,
    onAddProfileClick: () -> Unit,
    onImportFileClick: () -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRefreshPings: () -> Unit,
    onSearchQueryChanged: (String) -> Unit
) {
    val filteredCountries = remember(uiState.countryGroups, uiState.searchQuery, uiState.favoriteCountryCodes) {
        val q = uiState.searchQuery.trim()
        uiState.countryGroups
            .filter { grp ->
                q.isEmpty() ||
                    grp.countryName.contains(q, ignoreCase = true) ||
                    grp.countryCode.contains(q, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<CountryLocationGroup> { uiState.favoriteCountryCodes.contains(it.countryCode) }
                    .thenByDescending { it.bestSpeedMbps }
                    .thenBy { it.bestPingMs ?: Int.MAX_VALUE }
            )
    }

    val filteredProfiles = remember(uiState.profiles, uiState.searchQuery, uiState.favoriteProfileIds) {
        val q = uiState.searchQuery.trim()
        uiState.profiles
            .filter { p ->
                val (detectedLabel, _) = if (p.countryLabel.isNotBlank()) p.countryLabel to p.countryCode else detectCountryFromName(p.name)
                q.isEmpty() ||
                    p.name.contains(q, ignoreCase = true) ||
                    p.endpoint.contains(q, ignoreCase = true) ||
                    detectedLabel.contains(q, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<WireGuardProfile> { uiState.favoriteProfileIds.contains(it.id) }
                    .thenBy { it.lastPingMs ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
    }

    val isRefreshingAny = uiState.isLoadingCountries || uiState.isRefreshingPings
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
                    text = "Countries",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (uiState.isLoadingCountries) {
                        "Loading live max-speed country relays..."
                    } else {
                        "${uiState.countryGroups.size} countries • Always connects to max speed"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = {
                    onRefreshCountries()
                    onRefreshPings()
                },
                modifier = Modifier.testTag("refresh_pings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh live country speeds and latency",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(if (isRefreshingAny) refreshAngle else 0f)
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.sm))

        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChanged,
            placeholder = { Text("Search countries (Japan, US, Singapore...) or profiles") },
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
            item(key = "auto_warp_pinned") {
                val isAutoSelected = uiState.selectedCountryCode.isBlank() &&
                    (uiState.selectedProfile == null || uiState.selectedProfile!!.name.contains("warp", ignoreCase = true))
                RssCard(
                    highlighted = isAutoSelected,
                    onClick = onAutoWarpSelected,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auto_fastest_warp_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            RssIconBadge(
                                icon = Icons.Filled.Bolt,
                                tone = if (isAutoSelected) RssTone.SUCCESS else RssTone.PRIMARY
                            )
                            Spacer(modifier = Modifier.width(RssSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Auto Fastest (Smart Edge)",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isAutoSelected) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = SwiftTheme.colors.success,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Fastest local route • Keeps your local region",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item(key = "section_countries") {
                Spacer(modifier = Modifier.height(2.dp))
                RssSectionHeader(
                    title = "Country List (Always Max Speed)",
                    trailing = "${filteredCountries.size} countries"
                )
            }

            if (uiState.isLoadingCountries && uiState.countryGroups.isEmpty()) {
                item(key = "loading_countries") {
                    RssCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RssSpacing.sm)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.4.dp)
                            Column {
                                Text("Fetching live country servers...", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Ranking relays in each country by highest bandwidth",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (uiState.countryGroups.isEmpty()) {
                item(key = "countries_error") {
                    RssCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                            Text("Country directory unavailable", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = uiState.countryLoadError ?: "Check your internet connection and retry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            RssTonalButton(
                                text = "Retry Fetch",
                                icon = Icons.Filled.Refresh,
                                tone = RssTone.PRIMARY,
                                onClick = onRefreshCountries
                            )
                        }
                    }
                }
            } else if (filteredCountries.isEmpty()) {
                item(key = "no_country_match") {
                    RssCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                            Text(
                                text = "No country matches \"${uiState.searchQuery}\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            RssTonalButton(
                                text = "Show All ${uiState.countryGroups.size} Countries",
                                icon = Icons.Filled.Clear,
                                tone = RssTone.PRIMARY,
                                onClick = { onSearchQueryChanged("") }
                            )
                        }
                    }
                }
            } else {
                items(filteredCountries, key = { "country_${it.countryCode}" }) { group ->
                    val isSelected = uiState.selectedCountryCode == group.countryCode
                    val isFav = uiState.favoriteCountryCodes.contains(group.countryCode)
                    CountryLocationCard(
                        group = group,
                        isSelected = isSelected,
                        isFavorite = isFav,
                        onSelect = { onCountrySelected(group.countryCode) },
                        onToggleFavorite = { onToggleFavoriteCountry(group.countryCode) }
                    )
                }
            }

            item(key = "section_custom_tunnels") {
                Spacer(modifier = Modifier.height(RssSpacing.xs))
                RssSectionHeader(
                    title = "Custom WireGuard (.conf)",
                    trailing = "${filteredProfiles.size} saved"
                )
                Spacer(modifier = Modifier.height(RssSpacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
                ) {
                    RssPrimaryButton(
                        text = "Add .conf",
                        icon = Icons.Filled.Add,
                        onClick = onAddProfileClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_tunnel_button")
                    )
                    RssTonalButton(
                        text = "Import File",
                        icon = Icons.Filled.FileOpen,
                        tone = RssTone.PRIMARY,
                        onClick = onImportFileClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_conf_button")
                    )
                }
            }

            if (filteredProfiles.isNotEmpty()) {
                items(filteredProfiles, key = { it.id }) { profile ->
                    val isSelected = uiState.selectedCountryCode.isBlank() && uiState.selectedProfile?.id == profile.id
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
private fun CountryLocationCard(
    group: CountryLocationGroup,
    isSelected: Boolean,
    isFavorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val flag = countryCodeToFlag(group.countryCode)
    val speedColor = when {
        group.bestSpeedMbps >= 80.0 -> SwiftTheme.colors.success
        group.bestSpeedMbps >= 20.0 -> MaterialTheme.colorScheme.primary
        else -> SwiftTheme.colors.warning
    }

    RssCard(
        highlighted = isSelected,
        onClick = onSelect,
        contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = RssSpacing.sm, bottom = RssSpacing.sm),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("country_item_${group.countryCode}")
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
                    border = BorderStroke(
                        RssSizes.borderThin,
                        if (isSelected) SwiftTheme.colors.success.copy(alpha = 0.6f) else SwiftTheme.colors.cardBorder
                    ),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = flag, fontSize = 22.sp)
                    }
                }
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = group.countryName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = "Selected country",
                                tint = SwiftTheme.colors.success,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Max ${group.bestSpeedMbps} Mbps",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = speedColor
                        )
                        Text(
                            text = " • ${group.serverCount} ${if (group.serverCount == 1) "relay" else "relays"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalBars(pingMs = group.bestPingMs, modifier = Modifier.size(16.dp, 11.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (group.bestPingMs != null) "${group.bestPingMs}ms" else "--",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isFavorite) "Remove favorite country" else "Pin country",
                        tint = if (isFavorite) SwiftTheme.colors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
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
    val (countryLabel, countryCode) = if (profile.countryLabel.isNotBlank() || profile.countryCode.isNotBlank()) {
        profile.countryLabel to profile.countryCode
    } else {
        detectCountryFromName(profile.name)
    }
    val flag = countryCodeToFlag(countryCode)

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
                Surface(
                    shape = RssShapes.tile,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        RssSizes.borderThin,
                        if (isSelected) SwiftTheme.colors.success.copy(alpha = 0.6f) else SwiftTheme.colors.cardBorder
                    ),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = flag, fontSize = 22.sp)
                    }
                }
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
                                contentDescription = "Selected location",
                                tint = SwiftTheme.colors.success,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            if (countryLabel.isNotBlank()) {
                                append(countryLabel)
                                append(" • ")
                            }
                            append(if (profile.lastPingMs != null) "${profile.lastPingMs} ms" else "Ping --")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = profile.endpoint,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isFavorite) "Remove favorite" else "Pin location",
                        tint = if (isFavorite) SwiftTheme.colors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete location profile",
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
