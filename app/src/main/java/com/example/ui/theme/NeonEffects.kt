package com.example.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Hardware-accelerated Gaussian-style LED backlight ("retroilluminazione") built purely from
 * GPU linear/radial gradients and multi-feather expansion shells cached in drawWithCache.
 * Eliminates CPU BlurMaskFilter offscreen rasterization stalls during scrolling and animations.
 */
fun Modifier.neonBacklight(
    primaryColor: Color,
    secondaryColor: Color = primaryColor,
    cornerRadius: Dp = 24.dp,
    blurRadius: Dp = 18.dp,
    spread: Dp = 3.dp,
    intensity: Float = 0.55f,
): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val cornerPx = cornerRadius.toPx()
    val blurPx = blurRadius.toPx().coerceAtLeast(1f)
    val spreadPx = spread.toPx()
    val clamped = intensity.coerceIn(0f, 1f)

    if (w <= 0f || h <= 0f || clamped <= 0.005f) {
        return@drawWithCache onDrawBehind {}
    }

    val coreBrush = Brush.linearGradient(
        colors = listOf(primaryColor, secondaryColor),
        start = Offset.Zero,
        end = Offset(w, h),
    )

    // 4 smooth Gaussian-curve feathered shells from outer halo inward to the card edge
    val outerExtend = spreadPx + blurPx * 0.72f
    val midExtend = spreadPx + blurPx * 0.42f
    val innerExtend = spreadPx * 0.65f + blurPx * 0.18f
    val tightExtend = spreadPx * 0.35f + blurPx * 0.05f

    val alphaOuter = (clamped * 0.11f).coerceIn(0f, 1f)
    val alphaMid = (clamped * 0.19f).coerceIn(0f, 1f)
    val alphaInner = (clamped * 0.28f).coerceIn(0f, 1f)
    val alphaTight = (clamped * 0.38f).coerceIn(0f, 1f)

    // Subtle corner radial blooms for rich dual-tone depth on hardware GPU
    val cornerRadiusHalo = (blurPx * 1.45f + w.coerceAtMost(h) * 0.35f).coerceAtLeast(1f)
    val topLeftBloom = Brush.radialGradient(
        colors = listOf(
            primaryColor.copy(alpha = (clamped * 0.24f).coerceIn(0f, 1f)),
            Color.Transparent,
        ),
        center = Offset(w * 0.14f, h * 0.16f),
        radius = cornerRadiusHalo,
    )
    val bottomRightBloom = Brush.radialGradient(
        colors = listOf(
            secondaryColor.copy(alpha = (clamped * 0.22f).coerceIn(0f, 1f)),
            Color.Transparent,
        ),
        center = Offset(w * 0.86f, h * 0.88f),
        radius = cornerRadiusHalo,
    )

    onDrawBehind {
        fun drawShell(extend: Float, alpha: Float) {
            if (alpha <= 0.002f) return
            val yOffset = extend * 0.16f
            drawRoundRect(
                brush = coreBrush,
                topLeft = Offset(-extend, -extend + yOffset),
                size = Size(w + extend * 2f, h + extend * 2f),
                cornerRadius = CornerRadius(cornerPx + extend, cornerPx + extend),
                alpha = alpha,
            )
        }

        drawShell(outerExtend, alphaOuter)
        drawShell(midExtend, alphaMid)
        drawShell(innerExtend, alphaInner)
        drawShell(tightExtend, alphaTight)

        drawCircle(
            brush = topLeftBloom,
            radius = cornerRadiusHalo,
            center = Offset(w * 0.14f, h * 0.16f),
        )
        drawCircle(
            brush = bottomRightBloom,
            radius = cornerRadiusHalo,
            center = Offset(w * 0.86f, h * 0.88f),
        )
    }
}

/**
 * Hardware-accelerated circular Gaussian-style backlight halo for round buttons and badges.
 * Rendered via multi-stop GPU RadialGradient for 60/120fps scrolling with zero CPU blur overhead.
 */
fun Modifier.neonCircleBacklight(
    color: Color,
    secondaryColor: Color = color,
    blurRadius: Dp = 16.dp,
    spread: Dp = 3.dp,
    intensity: Float = 0.60f,
): Modifier = drawWithCache {
    val clamped = intensity.coerceIn(0f, 1f)
    if (size.minDimension <= 0f || clamped <= 0.005f) {
        return@drawWithCache onDrawBehind {}
    }

    val blurPx = blurRadius.toPx().coerceAtLeast(1f)
    val baseRadius = (size.minDimension / 2f) + spread.toPx()
    val outerRadius = (baseRadius + blurPx * 0.92f).coerceAtLeast(1f)
    val coreStop = (baseRadius / outerRadius).coerceIn(0.15f, 0.72f)
    val midStop = (coreStop + (1f - coreStop) * 0.42f).coerceIn(coreStop + 0.05f, 0.90f)
    val tailStop = (coreStop + (1f - coreStop) * 0.76f).coerceIn(midStop + 0.03f, 0.97f)

    val circleCenter = Offset(size.width / 2f, size.height / 2f)
    val primaryHalo = Brush.radialGradient(
        colorStops = arrayOf(
            0.0f to color.copy(alpha = (clamped * 0.82f).coerceIn(0f, 1f)),
            coreStop to color.copy(alpha = (clamped * 0.64f).coerceIn(0f, 1f)),
            midStop to secondaryColor.copy(alpha = (clamped * 0.28f).coerceIn(0f, 1f)),
            tailStop to secondaryColor.copy(alpha = (clamped * 0.09f).coerceIn(0f, 1f)),
            1.0f to Color.Transparent,
        ),
        center = circleCenter,
        radius = outerRadius,
    )

    onDrawBehind {
        drawCircle(
            brush = primaryHalo,
            radius = outerRadius,
            center = circleCenter,
        )
    }
}

/**
 * Translucent marble-glass surface ("vetro marmo"): frosted semi-transparent body,
 * subtle organic mineral veining, soft specular glass sheen, and beveled light rim.
 * Apply after `.clip(shape)` and `.neonBacklight(...)` so the backlight glows through the glass.
 */
fun Modifier.marbleGlass(
    tintColor: Color,
    accentColor: Color,
    highlightColor: Color = Color.White,
    cornerRadius: Dp = 24.dp,
    glassAlpha: Float = 0.72f,
    veinIntensity: Float = 1f,
    borderWidth: Dp = 1.dp,
): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }

    val cornerPx = cornerRadius.toPx()
    val strokePx = borderWidth.toPx()
    val clampedVein = veinIntensity.coerceIn(0f, 1.5f)

    val baseFill = Brush.linearGradient(
        colors = listOf(
            tintColor.copy(alpha = (glassAlpha + 0.07f).coerceIn(0f, 0.96f)),
            tintColor.copy(alpha = glassAlpha.coerceIn(0f, 0.94f)),
            tintColor.copy(alpha = (glassAlpha + 0.04f).coerceIn(0f, 0.96f)),
        ),
        start = Offset.Zero,
        end = Offset(w, h),
    )

    // Combined diagonal mineral sheen & ambient accent cloud to minimize full-rect overdraw
    val mineralRadius = (w.coerceAtLeast(h) * 0.62f).coerceAtLeast(1f)
    val mineralCloud1 = Brush.radialGradient(
        colors = listOf(
            highlightColor.copy(alpha = (0.10f * clampedVein).coerceIn(0f, 0.4f)),
            Color.Transparent,
        ),
        center = Offset(w * 0.22f, h * 0.24f),
        radius = mineralRadius,
    )

    val mineralCloud2 = Brush.radialGradient(
        colors = listOf(
            accentColor.copy(alpha = (0.12f * clampedVein).coerceIn(0f, 0.4f)),
            Color.Transparent,
        ),
        center = Offset(w * 0.80f, h * 0.78f),
        radius = mineralRadius,
    )

    // Pre-cached organic marble vein(s)
    val veinPathPrimary = Path().apply {
        moveTo(-w * 0.05f, h * 0.78f)
        cubicTo(
            w * 0.24f, h * 0.42f,
            w * 0.54f, h * 0.66f,
            w * 1.05f, h * 0.18f,
        )
    }
    val showSecondaryVein = clampedVein >= 0.85f
    val veinPathSecondary = if (showSecondaryVein) {
        Path().apply {
            moveTo(w * 0.16f, -h * 0.1f)
            cubicTo(
                w * 0.36f, h * 0.36f,
                w * 0.66f, h * 0.22f,
                w * 0.92f, h * 1.08f,
            )
        }
    } else {
        null
    }

    val veinBrushPrimary = Brush.linearGradient(
        colors = listOf(
            Color.Transparent,
            highlightColor.copy(alpha = (0.12f * clampedVein).coerceIn(0f, 0.45f)),
            accentColor.copy(alpha = (0.10f * clampedVein).coerceIn(0f, 0.45f)),
            Color.Transparent,
        ),
        start = Offset(0f, h),
        end = Offset(w, 0f),
    )

    val veinBrushSecondary = if (showSecondaryVein) {
        Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                highlightColor.copy(alpha = (0.07f * clampedVein).coerceIn(0f, 0.3f)),
                Color.Transparent,
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )
    } else {
        null
    }

    val rimBrush = Brush.linearGradient(
        colors = listOf(
            highlightColor.copy(alpha = 0.28f),
            accentColor.copy(alpha = 0.22f),
            accentColor.copy(alpha = 0.42f),
        ),
        start = Offset.Zero,
        end = Offset(w, h),
    )

    onDrawBehind {
        val rr = CornerRadius(cornerPx, cornerPx)
        drawRoundRect(brush = baseFill, cornerRadius = rr)
        drawRoundRect(brush = mineralCloud1, cornerRadius = rr)
        drawRoundRect(brush = mineralCloud2, cornerRadius = rr)
        drawPath(
            path = veinPathPrimary,
            brush = veinBrushPrimary,
            style = Stroke(width = (h * 0.18f).coerceIn(3f, 22f), cap = StrokeCap.Round),
        )
        if (veinPathSecondary != null && veinBrushSecondary != null) {
            drawPath(
                path = veinPathSecondary,
                brush = veinBrushSecondary,
                style = Stroke(width = (h * 0.10f).coerceIn(2f, 12f), cap = StrokeCap.Round),
            )
        }
        drawRoundRect(
            brush = rimBrush,
            cornerRadius = rr,
            style = Stroke(width = strokePx),
        )
    }
}
