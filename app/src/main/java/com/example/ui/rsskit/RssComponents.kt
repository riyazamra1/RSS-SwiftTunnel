package com.example.ui.rsskit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SwiftTheme

enum class RssTone {
    PRIMARY,
    SUCCESS,
    WARNING,
    ERROR,
    NEUTRAL
}

@Composable
fun rssToneColor(tone: RssTone): Color = when (tone) {
    RssTone.PRIMARY -> MaterialTheme.colorScheme.primary
    RssTone.SUCCESS -> SwiftTheme.colors.success
    RssTone.WARNING -> SwiftTheme.colors.warning
    RssTone.ERROR -> MaterialTheme.colorScheme.error
    RssTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun rssToneContainer(tone: RssTone): Color = when (tone) {
    RssTone.PRIMARY -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    RssTone.SUCCESS -> SwiftTheme.colors.successContainer.copy(alpha = 0.85f)
    RssTone.WARNING -> SwiftTheme.colors.warningContainer.copy(alpha = 0.85f)
    RssTone.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
    RssTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant
}

/**
 * RSS Kit surface card with crisp hairline border and optional active accent outline.
 */
@Composable
fun RssCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(RssSpacing.md),
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (highlighted) accentColor.copy(alpha = 0.7f) else SwiftTheme.colors.cardBorder,
        animationSpec = tween(220),
        label = "rssCardBorder"
    )
    val container = if (highlighted) {
        accentColor.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            shape = RssShapes.card,
            colors = CardDefaults.cardColors(containerColor = container),
            border = BorderStroke(if (highlighted) RssSizes.borderActive else RssSizes.borderThin, borderColor),
            modifier = modifier
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Card(
            shape = RssShapes.card,
            colors = CardDefaults.cardColors(containerColor = container),
            border = BorderStroke(if (highlighted) RssSizes.borderActive else RssSizes.borderThin, borderColor),
            modifier = modifier
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * RSS Kit glowing status badge with dot indicator + monospace uppercase label.
 */
@Composable
fun RssStatusBadge(
    label: String,
    tone: RssTone,
    showDot: Boolean = true,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val fg = rssToneColor(tone)
    val bg = rssToneContainer(tone)

    Surface(
        shape = RssShapes.pill,
        color = bg,
        border = BorderStroke(RssSizes.borderThin, fg.copy(alpha = 0.42f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(5.dp))
            } else if (showDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(fg)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg,
                maxLines = 1
            )
        }
    }
}

/**
 * RSS Kit section header with JetBrains Mono kicker and optional trailing text/action.
 */
@Composable
fun RssSectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = RssSpacing.xxs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.primary
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * RSS Kit rounded tinted icon badge container.
 */
@Composable
fun RssIconBadge(
    icon: ImageVector,
    tone: RssTone = RssTone.PRIMARY,
    size: androidx.compose.ui.unit.Dp = RssSizes.iconBox,
    modifier: Modifier = Modifier
) {
    val fg = rssToneColor(tone)
    Box(
        modifier = modifier
            .size(size)
            .clip(RssShapes.tile)
            .background(fg.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

/**
 * RSS Kit KPI metric box for dashboards and speed diagnostics.
 */
@Composable
fun RssMetricTile(
    label: String,
    value: String,
    unit: String = "",
    icon: ImageVector? = null,
    tone: RssTone = RssTone.PRIMARY,
    modifier: Modifier = Modifier
) {
    val accent = rssToneColor(tone)
    Surface(
        shape = RssShapes.button,
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.58f),
        border = BorderStroke(RssSizes.borderThin, SwiftTheme.colors.cardBorder.copy(alpha = 0.8f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = RssSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                RssIconBadge(icon = icon, tone = tone, size = 28.dp)
                Spacer(modifier = Modifier.width(6.dp))
            }
            Column(
                horizontalAlignment = if (icon == null) Alignment.CenterHorizontally else Alignment.Start,
                modifier = if (icon == null) Modifier.fillMaxWidth() else Modifier
            ) {
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (unit.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

/**
 * RSS Kit primary CTA button with consistent height, shape, and loading indicator.
 */
@Composable
fun RssPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RssShapes.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        modifier = modifier.height(RssSizes.buttonHeight)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(modifier = Modifier.width(RssSpacing.xs))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(RssSpacing.xs))
        }
        Text(text = text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

/**
 * RSS Kit secondary tonal action button.
 */
@Composable
fun RssTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tone: RssTone = RssTone.PRIMARY
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RssShapes.button,
        contentPadding = PaddingValues(horizontal = RssSpacing.sm, vertical = RssSpacing.sm),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = rssToneContainer(tone),
            contentColor = if (tone == RssTone.NEUTRAL) MaterialTheme.colorScheme.onSurface else rssToneColor(tone)
        ),
        modifier = modifier.height(RssSizes.touchMin)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * RSS Kit gradient progress bar for loads, handshakes, and benchmarks.
 */
@Composable
fun RssGradientBar(
    progress: Float,
    modifier: Modifier = Modifier,
    startColor: Color = MaterialTheme.colorScheme.secondary,
    endColor: Color = MaterialTheme.colorScheme.primary
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(RssShapes.pill)
            .background(MaterialTheme.colorScheme.outlineVariant)
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(6.dp)
                    .clip(RssShapes.pill)
                    .background(Brush.horizontalGradient(listOf(startColor, endColor)))
            )
        }
    }
}

/**
 * RSS Kit navigation/action row card.
 */
@Composable
fun RssActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String? = null,
    tone: RssTone = RssTone.PRIMARY,
    onClick: () -> Unit,
    testTag: String = "",
    modifier: Modifier = Modifier
) {
    RssCard(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                RssIconBadge(icon = icon, tone = tone)
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column(modifier = Modifier.padding(end = RssSpacing.xs)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        if (badge != null) {
                            Spacer(modifier = Modifier.width(RssSpacing.xs))
                            Surface(
                                shape = RssShapes.badge,
                                color = rssToneContainer(tone)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = rssToneColor(tone),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * RSS Kit toggle row card with standardized icon badge and accessible switch.
 */
@Composable
fun RssToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tone: RssTone = RssTone.PRIMARY,
    testTag: String = "",
    modifier: Modifier = Modifier
) {
    RssCard(
        onClick = { onCheckedChange(!checked) },
        highlighted = false,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                RssIconBadge(icon = icon, tone = if (checked) tone else RssTone.NEUTRAL)
                Spacer(modifier = Modifier.width(RssSpacing.sm))
                Column(modifier = Modifier.padding(end = RssSpacing.xs)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier
            )
        }
    }
}

/**
 * RSS Kit empty state placeholder.
 */
@Composable
fun RssEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = RssSpacing.xxl, horizontal = RssSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RssIconBadge(icon = icon, tone = RssTone.NEUTRAL, size = 56.dp)
        Spacer(modifier = Modifier.height(RssSpacing.sm))
        Text(text = title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(RssSpacing.xxs))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
