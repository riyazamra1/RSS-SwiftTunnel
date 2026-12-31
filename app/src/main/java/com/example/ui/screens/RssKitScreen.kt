package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppColorPalette
import com.example.model.ThemeMode
import com.example.ui.components.ColorPaletteSelector
import com.example.ui.rsskit.RssBrandMark
import com.example.ui.rsskit.RssCard
import com.example.ui.rsskit.RssGradientBar
import com.example.ui.rsskit.RssMetricTile
import com.example.ui.rsskit.RssPrimaryButton
import com.example.ui.rsskit.RssSectionHeader
import com.example.ui.rsskit.RssShapes
import com.example.ui.rsskit.RssSpacing
import com.example.ui.rsskit.RssStatusBadge
import com.example.ui.rsskit.RssToggleRow
import com.example.ui.rsskit.RssTonalButton
import com.example.ui.rsskit.RssTone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme

@Composable
fun RssKitScreen(
    themeMode: ThemeMode,
    colorPalette: AppColorPalette,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onColorPaletteChanged: (AppColorPalette) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    var previewProtected by remember { mutableStateOf(true) }
    var previewToggle by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = RssSpacing.sm)
    ) {
        // Header with Back button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RssSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("rss_kit_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Settings"
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "RSS Kit",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Design system & UI tokens for RSS SwiftTunnel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(RssSpacing.xs))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = RssSpacing.md, vertical = RssSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(RssSpacing.sm)
        ) {
            // Brand Mark Hero
            item {
                RssCard(
                    highlighted = previewProtected,
                    accentColor = if (previewProtected) SwiftTheme.colors.success else MaterialTheme.colorScheme.primary
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RssBrandMark(isProtected = previewProtected, size = 58.dp)
                            Spacer(modifier = Modifier.width(RssSpacing.sm))
                            Column {
                                Text("RSS SwiftTunnel", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = "com.riyaz.rssswifttunnel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        RssStatusBadge(
                            label = if (previewProtected) "Protected" else "Standby",
                            tone = if (previewProtected) RssTone.SUCCESS else RssTone.PRIMARY
                        )
                    }
                    Spacer(modifier = Modifier.height(RssSpacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onThemeModeChanged(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }

            // Palette Swatches
            item { RssSectionHeader("Color Palette", "Tap to apply live") }
            item {
                RssCard {
                    ColorPaletteSelector(
                        selectedPalette = colorPalette,
                        onPaletteSelected = { selected ->
                            onColorPaletteChanged(selected)
                            onShowMessage("Palette set to ${selected.label}")
                        }
                    )
                    Spacer(modifier = Modifier.height(RssSpacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
                    ) {
                        ColorSwatch("Primary", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        ColorSwatch("Secondary", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        ColorSwatch("Success", SwiftTheme.colors.success, Modifier.weight(1f))
                        ColorSwatch("Warning", SwiftTheme.colors.warning, Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
                    ) {
                        ColorSwatch("Surface", MaterialTheme.colorScheme.surface, Modifier.weight(1f))
                        ColorSwatch("Card", MaterialTheme.colorScheme.surfaceVariant, Modifier.weight(1f))
                        ColorSwatch("Tertiary", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                        ColorSwatch("Error", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                    }
                }
            }

            // Typography Scale
            item { RssSectionHeader("Typography", "3 bundled families") }
            item {
                RssCard(verticalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                    Text("Space Grotesk • Display Headline", style = MaterialTheme.typography.titleLarge)
                    Text("Plus Jakarta Sans • Clean body interface text for high readability.", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "JetBrains Mono • 104.28.14.91  •  14 ms  •  412.8 Mbps",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Status Badges
            item { RssSectionHeader("Status Badges") }
            item {
                RssCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
                    ) {
                        RssStatusBadge("Protected", RssTone.SUCCESS, icon = Icons.Filled.Lock)
                        RssStatusBadge("Fast", RssTone.PRIMARY, icon = Icons.Filled.Bolt)
                        RssStatusBadge("Warn", RssTone.WARNING)
                    }
                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)
                    ) {
                        RssStatusBadge("Exposed", RssTone.ERROR)
                        RssStatusBadge("Idle", RssTone.NEUTRAL)
                        RssStatusBadge("Stealth", RssTone.PRIMARY, icon = Icons.Filled.Shield)
                    }
                }
            }

            // Metric Tiles & Progress Bars
            item { RssSectionHeader("Metrics & Bars") }
            item {
                RssCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RssSpacing.sm)
                    ) {
                        RssMetricTile(
                            label = "Download",
                            value = "384.2",
                            unit = "Mbps",
                            icon = Icons.Outlined.ArrowDownward,
                            tone = RssTone.PRIMARY,
                            modifier = Modifier.weight(1f)
                        )
                        RssMetricTile(
                            label = "Upload",
                            value = "162.8",
                            unit = "Mbps",
                            icon = Icons.Outlined.ArrowUpward,
                            tone = RssTone.SUCCESS,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(RssSpacing.sm))
                    RssGradientBar(progress = 0.78f, modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                    RssGradientBar(
                        progress = 0.46f,
                        startColor = MaterialTheme.colorScheme.primary,
                        endColor = SwiftTheme.colors.success,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Buttons & Interactive Toggle
            item { RssSectionHeader("Controls") }
            item {
                RssCard {
                    RssPrimaryButton(
                        text = if (previewProtected) "Toggle to Standby" else "Toggle to Protected",
                        icon = Icons.Filled.Bolt,
                        onClick = {
                            previewProtected = !previewProtected
                            onShowMessage("RSS Kit state: ${if (previewProtected) "Protected" else "Standby"}")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(RssSpacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(RssSpacing.xs)) {
                        RssTonalButton(
                            text = "Speed",
                            icon = Icons.Filled.Speed,
                            onClick = { onShowMessage("RSS Kit tonal button tapped") },
                            modifier = Modifier.weight(1f)
                        )
                        RssTonalButton(
                            text = "Palette",
                            icon = Icons.Outlined.Palette,
                            tone = RssTone.SUCCESS,
                            onClick = {
                                val entries = AppColorPalette.entries
                                val next = entries[(entries.indexOf(colorPalette) + 1) % entries.size]
                                onColorPaletteChanged(next)
                                onShowMessage("Palette set to ${next.label}")
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                RssToggleRow(
                    icon = Icons.Outlined.Security,
                    title = "Sample RSS Toggle Row",
                    subtitle = "Reusable switch row with consistent 48dp touch area",
                    checked = previewToggle,
                    onCheckedChange = { previewToggle = it },
                    tone = RssTone.SUCCESS
                )
            }

            item { Spacer(modifier = Modifier.height(RssSpacing.md)) }
        }
    }
}

@Composable
private fun RssCard(
    verticalArrangement: Arrangement.Vertical,
    content: @Composable () -> Unit
) {
    RssCard {
        Column(verticalArrangement = verticalArrangement) {
            content()
        }
    }
}

@Composable
private fun ColorSwatch(name: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RssShapes.tile)
                .background(color)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
