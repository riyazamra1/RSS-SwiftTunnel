package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SwiftTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WorldRouteMapCanvas(
    isConnected: Boolean,
    isConnecting: Boolean,
    hasProfile: Boolean,
    probeCount: Int = 4,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
    val landColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val activeColor = if (isConnected) SwiftTheme.colors.success else primaryColor
    val secondaryNodeColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    val transition = rememberInfiniteTransition(label = "mapPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )
    val dashPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dash"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        fun toPoint(lat: Float, lon: Float): Offset {
            val x = ((lon + 180f) / 360f) * w
            val y = ((82f - lat) / 145f) * h
            return Offset(x.coerceIn(10f, w - 10f), y.coerceIn(10f, h - 10f))
        }

        // Subtle latitude/longitude grid lines
        val hLines = 5
        for (i in 1 until hLines) {
            val y = h * i / hLines
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }
        val vLines = 8
        for (i in 1 until vLines) {
            val x = w * i / vLines
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        }

        // Stylized dot-matrix backdrop
        val clusters = listOf(
            listOf(
                Pair(60f, -140f), Pair(56f, -125f), Pair(56f, -110f), Pair(56f, -95f), Pair(56f, -80f),
                Pair(46f, -125f), Pair(46f, -110f), Pair(46f, -95f), Pair(46f, -80f), Pair(46f, -68f),
                Pair(36f, -120f), Pair(36f, -105f), Pair(36f, -90f), Pair(36f, -78f),
                Pair(26f, -100f), Pair(26f, -85f), Pair(18f, -92f)
            ),
            listOf(
                Pair(6f, -74f), Pair(2f, -62f), Pair(-6f, -72f), Pair(-6f, -56f), Pair(-6f, -42f),
                Pair(-16f, -66f), Pair(-16f, -50f), Pair(-16f, -40f),
                Pair(-26f, -62f), Pair(-26f, -50f), Pair(-36f, -66f), Pair(-46f, -68f)
            ),
            listOf(
                Pair(62f, 10f), Pair(62f, 24f), Pair(54f, 0f), Pair(54f, 14f), Pair(54f, 28f),
                Pair(46f, 2f), Pair(46f, 16f), Pair(46f, 30f), Pair(39f, -4f), Pair(40f, 14f), Pair(40f, 26f)
            ),
            listOf(
                Pair(28f, -6f), Pair(28f, 8f), Pair(28f, 22f), Pair(18f, -12f), Pair(18f, 4f), Pair(18f, 18f), Pair(18f, 32f),
                Pair(6f, 4f), Pair(6f, 18f), Pair(6f, 34f), Pair(-6f, 18f), Pair(-6f, 32f),
                Pair(-18f, 20f), Pair(-18f, 30f), Pair(-28f, 24f)
            ),
            listOf(
                Pair(62f, 48f), Pair(62f, 70f), Pair(62f, 96f), Pair(62f, 120f), Pair(62f, 142f),
                Pair(50f, 48f), Pair(50f, 72f), Pair(50f, 96f), Pair(50f, 118f), Pair(50f, 134f),
                Pair(38f, 48f), Pair(38f, 72f), Pair(38f, 94f), Pair(38f, 116f), Pair(38f, 138f),
                Pair(24f, 52f), Pair(24f, 76f), Pair(24f, 96f), Pair(24f, 114f),
                Pair(12f, 78f), Pair(12f, 104f), Pair(4f, 108f), Pair(-2f, 120f)
            ),
            listOf(
                Pair(-20f, 122f), Pair(-20f, 136f), Pair(-20f, 146f),
                Pair(-28f, 120f), Pair(-28f, 134f), Pair(-28f, 148f),
                Pair(-34f, 142f), Pair(-36f, 150f)
            )
        )

        clusters.flatten().forEach { (lat, lon) ->
            drawCircle(
                color = landColor,
                radius = 2.4.dp.toPx(),
                center = toPoint(lat, lon)
            )
        }

        // Anycast probe anchor dots (purely decorative reference dots)
        val anchors = listOf(
            Offset(w * 0.24f, h * 0.36f),
            Offset(w * 0.50f, h * 0.28f),
            Offset(w * 0.65f, h * 0.50f),
            Offset(w * 0.78f, h * 0.44f)
        ).take(probeCount.coerceIn(1, 4))

        val originPt = Offset(w * 0.26f, h * 0.56f)
        val targetPt = Offset(w * 0.72f, h * 0.34f)

        anchors.forEach { pt ->
            drawCircle(color = secondaryNodeColor, radius = 2.8.dp.toPx(), center = pt)
        }

        if (hasProfile || isConnected || isConnecting) {
            val midX = (originPt.x + targetPt.x) / 2f
            val arcLift = (h * 0.26f).coerceAtLeast(24.dp.toPx())
            val midY = (minOf(originPt.y, targetPt.y) - arcLift).coerceAtLeast(8.dp.toPx())

            val routePath = Path().apply {
                moveTo(originPt.x, originPt.y)
                quadraticTo(midX, midY, targetPt.x, targetPt.y)
            }

            drawPath(
                path = routePath,
                color = activeColor.copy(alpha = if (isConnected) 0.28f else 0.14f),
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            )

            drawPath(
                path = routePath,
                color = activeColor,
                style = Stroke(
                    width = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = if (isConnected || isConnecting) {
                        PathEffect.dashPathEffect(floatArrayOf(12f, 8f), -dashPhase)
                    } else {
                        PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                    }
                )
            )
        }

        // Device node
        drawCircle(color = primaryColor.copy(alpha = 0.22f), radius = 8.dp.toPx(), center = originPt)
        drawCircle(color = primaryColor, radius = 3.5.dp.toPx(), center = originPt)

        // Pulsing tunnel endpoint node
        val pulseRadius = (8f + pulse * 16f).dp.toPx()
        if (isConnected || isConnecting) {
            drawCircle(
                color = activeColor.copy(alpha = (1f - pulse) * 0.55f),
                radius = pulseRadius,
                center = targetPt
            )
        }
        drawCircle(
            color = activeColor.copy(alpha = if (hasProfile || isConnected) 0.28f else 0.12f),
            radius = 9.dp.toPx(),
            center = targetPt
        )
        drawCircle(
            color = if (hasProfile || isConnected) activeColor else secondaryNodeColor,
            radius = 4.5.dp.toPx(),
            center = targetPt
        )
        drawCircle(
            color = Color.White,
            radius = 1.8.dp.toPx(),
            center = targetPt
        )
    }
}

@Composable
fun ThroughputSparkline(
    downloadHistory: List<Double>,
    uploadHistory: List<Double>,
    isConnected: Boolean,
    modifier: Modifier = Modifier
) {
    val dlColor = MaterialTheme.colorScheme.primary
    val ulColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val topPad = 6.dp.toPx()
        val bottomPad = 6.dp.toPx()
        val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

        // Subtle horizontal baseline guides
        for (i in 0..2) {
            val y = topPad + usableH * (i / 2f)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        val maxVal = maxOf(
            downloadHistory.maxOrNull() ?: 0.0,
            uploadHistory.maxOrNull() ?: 0.0,
            100.0
        ).toFloat()

        fun drawSeries(values: List<Double>, lineColor: Color, fillTopAlpha: Float) {
            if (values.size < 2) return
            val stepX = w / (values.size - 1).coerceAtLeast(1)
            val points = values.mapIndexed { idx, v ->
                val ratio = (v.toFloat() / maxVal).coerceIn(0f, 1f)
                Offset(idx * stepX, topPad + usableH * (1f - ratio))
            }

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 0 until points.lastIndex) {
                    val p0 = points[i]
                    val p1 = points[i + 1]
                    val ctrlX = (p0.x + p1.x) / 2f
                    cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, h)
                lineTo(points.first().x, h)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = fillTopAlpha), Color.Transparent),
                    startY = topPad,
                    endY = h
                )
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )
            if (isConnected) {
                drawCircle(
                    color = lineColor,
                    radius = 3.5.dp.toPx(),
                    center = points.last()
                )
            }
        }

        drawSeries(uploadHistory, ulColor.copy(alpha = if (isConnected) 0.9f else 0.4f), if (isConnected) 0.14f else 0.03f)
        drawSeries(downloadHistory, dlColor.copy(alpha = if (isConnected) 1f else 0.4f), if (isConnected) 0.28f else 0.05f)
    }
}

private val GAUGE_SCALE_STOPS = listOf(0.0, 1.0, 5.0, 10.0, 25.0, 50.0, 100.0, 500.0)

internal fun speedMbpsToGaugeFraction(speedMbps: Double): Float {
    if (speedMbps <= 0.0) return 0f
    val maxStop = GAUGE_SCALE_STOPS.last()
    if (speedMbps >= maxStop) return 1f
    val segmentCount = (GAUGE_SCALE_STOPS.size - 1).toFloat()
    for (i in 0 until GAUGE_SCALE_STOPS.lastIndex) {
        val low = GAUGE_SCALE_STOPS[i]
        val high = GAUGE_SCALE_STOPS[i + 1]
        if (speedMbps <= high) {
            val localT = ((speedMbps - low) / (high - low)).toFloat().coerceIn(0f, 1f)
            return ((i + localT) / segmentCount).coerceIn(0f, 1f)
        }
    }
    return 1f
}

@Composable
fun RadialSpeedGauge(
    speedMbps: Double,
    maxMbps: Double = 500.0,
    isTesting: Boolean,
    modifier: Modifier = Modifier
) {
    val targetFraction = if (maxMbps == 500.0) {
        speedMbpsToGaugeFraction(speedMbps)
    } else {
        (speedMbps / maxMbps.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 120f),
        label = "gaugeFraction"
    )

    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val successColor = SwiftTheme.colors.success
    val surfaceColor = MaterialTheme.colorScheme.surface
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val labelInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    val needleAccent = if (isTesting) primaryColor else successColor

    Canvas(modifier = modifier.fillMaxSize()) {
        val strokeW = 14.dp.toPx()
        val diameter = minOf(size.width, size.height) - strokeW - 22.dp.toPx()
        if (diameter <= 0f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f + 2.dp.toPx())
        val radius = diameter / 2f
        val topLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(diameter, diameter)

        val startAngle = 145f
        val totalSweep = 250f

        // Tick marks across the 7 scale segments (35 intervals)
        val segments = GAUGE_SCALE_STOPS.size - 1
        val subTicks = 5
        val totalTicks = segments * subTicks
        for (i in 0..totalTicks) {
            val frac = i / totalTicks.toFloat()
            val angleRad = ((startAngle + totalSweep * frac) * PI / 180.0)
            val isMajor = i % subTicks == 0
            val outerR = radius + strokeW * 0.65f
            val innerR = if (isMajor) radius + strokeW * 0.16f else radius + strokeW * 0.38f
            val startPt = Offset(
                center.x + (cos(angleRad) * innerR).toFloat(),
                center.y + (sin(angleRad) * innerR).toFloat()
            )
            val endPt = Offset(
                center.x + (cos(angleRad) * outerR).toFloat(),
                center.y + (sin(angleRad) * outerR).toFloat()
            )
            drawLine(
                color = if (frac <= animatedFraction && animatedFraction > 0.005f) primaryColor else tickColor,
                start = startPt,
                end = endPt,
                strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.1.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Numeric scale labels inside the dial so sub-100 Mbps speeds are clearly readable
        val labelRadius = radius - strokeW * 1.45f
        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 10.5.dp.toPx()
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        GAUGE_SCALE_STOPS.forEachIndexed { idx, stopVal ->
            val frac = idx / segments.toFloat()
            val angleRad = ((startAngle + totalSweep * frac) * PI / 180.0)
            val lx = center.x + (cos(angleRad) * labelRadius).toFloat()
            val ly = center.y + (sin(angleRad) * labelRadius).toFloat() + (textPaint.textSize * 0.36f)
            val labelText = stopVal.toInt().toString()
            textPaint.color = if (frac <= animatedFraction + 0.005f && animatedFraction > 0.005f) {
                primaryColor.toArgb()
            } else {
                labelInactiveColor.toArgb()
            }
            drawContext.canvas.nativeCanvas.drawText(labelText, lx, ly, textPaint)
        }

        // Background track
        drawArc(
            color = trackColor,
            startAngle = startAngle,
            sweepAngle = totalSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )

        // Active sweep arc
        val activeSweep = totalSweep * animatedFraction
        if (activeSweep > 1f) {
            val sweepBrush = Brush.sweepGradient(
                colorStops = arrayOf(
                    0.0f to secondaryColor,
                    0.45f to primaryColor,
                    0.85f to successColor,
                    1.0f to successColor
                ),
                center = center
            )
            // Soft outer glow
            drawArc(
                color = needleAccent.copy(alpha = 0.22f),
                startAngle = startAngle,
                sweepAngle = activeSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW + 9.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                brush = sweepBrush,
                startAngle = startAngle,
                sweepAngle = activeSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
        }

        // Real animated tapered speedometer needle + center pivot hub
        val needleRad = ((startAngle + activeSweep) * PI / 180.0)
        val perpRad = needleRad + PI / 2.0
        val tipR = radius - strokeW * 0.55f
        val tailR = 11.dp.toPx()
        val halfBase = 3.6.dp.toPx()

        val tipPt = Offset(
            center.x + (cos(needleRad) * tipR).toFloat(),
            center.y + (sin(needleRad) * tipR).toFloat()
        )
        val leftPt = Offset(
            center.x - (cos(needleRad) * tailR).toFloat() + (cos(perpRad) * halfBase).toFloat(),
            center.y - (sin(needleRad) * tailR).toFloat() + (sin(perpRad) * halfBase).toFloat()
        )
        val rightPt = Offset(
            center.x - (cos(needleRad) * tailR).toFloat() - (cos(perpRad) * halfBase).toFloat(),
            center.y - (sin(needleRad) * tailR).toFloat() - (sin(perpRad) * halfBase).toFloat()
        )

        val needlePath = Path().apply {
            moveTo(tipPt.x, tipPt.y)
            lineTo(leftPt.x, leftPt.y)
            lineTo(rightPt.x, rightPt.y)
            close()
        }

        drawLine(
            color = needleAccent.copy(alpha = 0.35f),
            start = center,
            end = tipPt,
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawPath(
            path = needlePath,
            brush = Brush.linearGradient(
                colors = listOf(Color.White, needleAccent),
                start = tipPt,
                end = center
            )
        )

        // Pivot hub
        drawCircle(color = surfaceColor, radius = 9.dp.toPx(), center = center)
        drawCircle(color = needleAccent, radius = 6.5.dp.toPx(), center = center)
        drawCircle(color = Color.White, radius = 2.8.dp.toPx(), center = center)
    }
}

@Composable
fun SignalBars(
    pingMs: Int?,
    modifier: Modifier = Modifier
) {
    val activeColor = when {
        pingMs == null -> MaterialTheme.colorScheme.outlineVariant
        pingMs < 40 -> SwiftTheme.colors.success
        pingMs < 90 -> SwiftTheme.colors.warning
        else -> MaterialTheme.colorScheme.error
    }
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    val filledBars = when {
        pingMs == null -> 0
        pingMs < 35 -> 4
        pingMs < 65 -> 3
        pingMs < 110 -> 2
        else -> 1
    }

    Canvas(modifier = modifier) {
        val barCount = 4
        val gap = 2.dp.toPx()
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        for (i in 0 until barCount) {
            val barH = size.height * ((i + 1) / barCount.toFloat())
            drawRoundRect(
                color = if (i < filledBars) activeColor else inactiveColor,
                topLeft = Offset(i * (barWidth + gap), size.height - barH),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
        }
    }
}
