package com.example.ui.rsskit

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * RSS Kit — Centralized design tokens for RSS SwiftTunnel.
 * All screens consume these spacing, sizing, and shape primitives for visual consistency.
 */
object RssSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object RssRadius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 18.dp
    val xl = 22.dp
    val hero = 26.dp
    val pill = 999.dp
}

object RssShapes {
    val badge = RoundedCornerShape(RssRadius.xs)
    val tile = RoundedCornerShape(RssRadius.sm)
    val button = RoundedCornerShape(RssRadius.md)
    val card = RoundedCornerShape(RssRadius.lg)
    val heroCard = RoundedCornerShape(RssRadius.xl)
    val sheet = RoundedCornerShape(topStart = RssRadius.hero, topEnd = RssRadius.hero)
    val pill = RoundedCornerShape(RssRadius.pill)
}

object RssSizes {
    val touchMin = 48.dp
    val buttonHeight = 50.dp
    val iconBox = 38.dp
    val iconBoxSm = 34.dp
    val iconSm = 16.dp
    val iconMd = 20.dp
    val borderThin = 1.dp
    val borderActive = 1.5.dp
}
