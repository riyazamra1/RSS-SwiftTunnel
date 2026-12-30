package com.example.ui.rsskit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.SwiftTheme

/**
 * Signature RSS Kit geometric shield emblem featuring dual tunnel arcs.
 */
@Composable
fun RssBrandMark(
    isProtected: Boolean = false,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val activeAccent = if (isProtected) SwiftTheme.colors.success else primary
    val bgTop = activeAccent.copy(alpha = 0.24f)
    val bgBottom = secondary.copy(alpha = 0.16f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RssShapes.button)
            .background(Brush.linearGradient(listOf(bgTop, bgBottom)))
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height

            // Shield outline path
            val shield = Path().apply {
                moveTo(w * 0.50f, h * 0.10f)
                lineTo(w * 0.84f, h * 0.24f)
                lineTo(w * 0.80f, h * 0.60f)
                quadraticTo(w * 0.72f, h * 0.82f, w * 0.50f, h * 0.91f)
                quadraticTo(w * 0.28f, h * 0.82f, w * 0.20f, h * 0.60f)
                lineTo(w * 0.16f, h * 0.24f)
                close()
            }

            drawPath(
                path = shield,
                brush = Brush.verticalGradient(
                    colors = listOf(activeAccent.copy(alpha = 0.95f), secondary.copy(alpha = 0.85f))
                ),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )

            // Inner glowing tunnel chevron signal arcs
            drawArc(
                color = activeAccent.copy(alpha = 0.45f),
                startAngle = -55f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.22f),
                size = androidx.compose.ui.geometry.Size(w * 0.64f, h * 0.64f),
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = activeAccent.copy(alpha = 0.45f),
                startAngle = 125f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.22f),
                size = androidx.compose.ui.geometry.Size(w * 0.64f, h * 0.64f),
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Text(
            text = "RSS",
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.22f).sp,
            color = if (isProtected) SwiftTheme.colors.success else Color.White,
            letterSpacing = 0.5.sp
        )
    }
}
