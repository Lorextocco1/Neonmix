package com.example.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils

data class WidgetPalette(
    val isDark: Boolean,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val secondary: Int,
    val tertiary: Int,
    val surfaceBase: Int,
    val surfaceHigh: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val highlight: Int,
) {
    val signatureKey: String
        get() = "$isDark:$primary:$secondary:$tertiary:$surfaceBase:$onSurface"
}

object WidgetThemeRenderer {

    fun resolveSystemPalette(context: Context): WidgetPalette {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isDark = uiMode == Configuration.UI_MODE_NIGHT_YES

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            fun sysColor(@ColorRes resId: Int, fallback: Int): Int {
                return runCatching { ContextCompat.getColor(context, resId) }.getOrDefault(fallback)
            }

            if (isDark) {
                val rawBg = sysColor(android.R.color.system_neutral1_900, 0xFF0D0F1D.toInt())
                val rawHigh = sysColor(android.R.color.system_neutral1_800, 0xFF171A2E.toInt())
                val shadedBase = ColorUtils.blendARGB(rawBg, 0xFF04050A.toInt(), 0.34f)
                val shadedHigh = ColorUtils.blendARGB(rawHigh, 0xFF04050A.toInt(), 0.24f)
                return WidgetPalette(
                    isDark = true,
                    primary = sysColor(android.R.color.system_accent1_200, 0xFF00F5D4.toInt()),
                    onPrimary = sysColor(android.R.color.system_accent1_800, 0xFF00201A.toInt()),
                    primaryContainer = sysColor(android.R.color.system_accent1_700, 0xFF004D40.toInt()),
                    secondary = sysColor(android.R.color.system_accent2_200, 0xFF9D4EDD.toInt()),
                    tertiary = sysColor(android.R.color.system_accent3_200, 0xFFFF2E93.toInt()),
                    surfaceBase = shadedBase,
                    surfaceHigh = shadedHigh,
                    onSurface = sysColor(android.R.color.system_neutral1_100, 0xFFF2F5FF.toInt()),
                    onSurfaceVariant = sysColor(android.R.color.system_neutral2_200, 0xFFA2ABCE.toInt()),
                    highlight = Color.WHITE,
                )
            } else {
                val rawBg = sysColor(android.R.color.system_neutral1_10, 0xFFF6F7FC.toInt())
                val rawHigh = sysColor(android.R.color.system_neutral1_100, 0xFFECEFF8.toInt())
                val tintedBase = ColorUtils.blendARGB(rawBg, 0xFF141622.toInt(), 0.04f)
                val tintedHigh = ColorUtils.blendARGB(rawHigh, 0xFF141622.toInt(), 0.04f)
                return WidgetPalette(
                    isDark = false,
                    primary = sysColor(android.R.color.system_accent1_600, 0xFF008F7A.toInt()),
                    onPrimary = Color.WHITE,
                    primaryContainer = sysColor(android.R.color.system_accent1_100, 0xFFD2FAF2.toInt()),
                    secondary = sysColor(android.R.color.system_accent2_600, 0xFF6F2DBD.toInt()),
                    tertiary = sysColor(android.R.color.system_accent3_600, 0xFFD6006B.toInt()),
                    surfaceBase = tintedBase,
                    surfaceHigh = tintedHigh,
                    onSurface = sysColor(android.R.color.system_neutral1_900, 0xFF161826.toInt()),
                    onSurfaceVariant = sysColor(android.R.color.system_neutral2_700, 0xFF4B506B.toInt()),
                    highlight = Color.WHITE,
                )
            }
        }

        return if (isDark) {
            WidgetPalette(
                isDark = true,
                primary = 0xFF00F5D4.toInt(),
                onPrimary = 0xFF00201A.toInt(),
                primaryContainer = 0xFF004D40.toInt(),
                secondary = 0xFF9D4EDD.toInt(),
                tertiary = 0xFFFF2E93.toInt(),
                surfaceBase = 0xFF0A0C18.toInt(),
                surfaceHigh = 0xFF15182C.toInt(),
                onSurface = 0xFFF2F5FF.toInt(),
                onSurfaceVariant = 0xFFA2ABCE.toInt(),
                highlight = Color.WHITE,
            )
        } else {
            WidgetPalette(
                isDark = false,
                primary = 0xFF008F7A.toInt(),
                onPrimary = Color.WHITE,
                primaryContainer = 0xFFD4FAF2.toInt(),
                secondary = 0xFF6F2DBD.toInt(),
                tertiary = 0xFFD6006B.toInt(),
                surfaceBase = 0xFFF2F4FB.toInt(),
                surfaceHigh = 0xFFE5E9F6.toInt(),
                onSurface = 0xFF161826.toInt(),
                onSurfaceVariant = 0xFF4B506B.toInt(),
                highlight = Color.WHITE,
            )
        }
    }

    /**
     * Renders NeonMix's signature marble-glass surface + dynamic neon LED backlight halo
     * directly with GPU-style radial/linear gradients matching the active system theme.
     */
    fun drawMarbleNeonPanelBitmap(
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        palette: WidgetPalette,
        isPlaying: Boolean,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(32)
        val h = heightPx.coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val wf = w.toFloat()
        val hf = h.toFloat()

        val glowIntensity = if (isPlaying) 0.78f else 0.36f
        val inset = (minOf(wf, hf) * 0.020f).coerceIn(2.0f, 3.5f)
        val cardRect = RectF(inset, inset, wf - inset, hf - inset)
        val cardRadius = (cornerRadiusPx - inset * 0.35f).coerceAtLeast(8f)

        // 1. Tight Gaussian LED Backlight Halo around the glass card so card bounds stay roomy for inner content
        val blurRadius = (inset * 0.65f).coerceAtLeast(1.5f)
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (glowIntensity * 185f).toInt().coerceIn(0, 255)
            maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.OUTER)
            shader = LinearGradient(
                0f,
                0f,
                wf,
                hf,
                palette.primary,
                palette.tertiary,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, haloPaint)

        // 2. Clip inside rounded marble-glass body
        val saveCount = canvas.save()
        val clipPath = Path().apply {
            addRoundRect(cardRect, cardRadius, cardRadius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        // Base frosted translucent glass gradient
        val glassAlpha = if (palette.isDark) 240 else 244
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cardRect.left,
                cardRect.top,
                cardRect.right,
                cardRect.bottom,
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.surfaceHigh, glassAlpha),
                    ColorUtils.setAlphaComponent(palette.surfaceBase, glassAlpha),
                    ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(palette.surfaceBase, palette.primaryContainer, if (isPlaying) 0.24f else 0.10f),
                        glassAlpha,
                    ),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(cardRect, surfacePaint)

        // Dynamic radial neon blooms bleeding through the marble glass
        val bloomRadius = maxOf(wf, hf) * 0.70f
        val primaryBloomAlpha = ((if (isPlaying) 0.28f else 0.13f) * 255f).toInt()
        val tertiaryBloomAlpha = ((if (isPlaying) 0.24f else 0.11f) * 255f).toInt()

        val primaryBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                wf * 0.16f,
                hf * 0.18f,
                bloomRadius,
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.primary, primaryBloomAlpha),
                    Color.TRANSPARENT,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(cardRect, primaryBloomPaint)

        val tertiaryBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                wf * 0.85f,
                hf * 0.84f,
                bloomRadius,
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.tertiary, tertiaryBloomAlpha),
                    Color.TRANSPARENT,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(cardRect, tertiaryBloomPaint)

        // Organic marble mineral vein
        val veinAlphaHighlight = if (palette.isDark) 34 else 90
        val veinAlphaAccent = if (isPlaying) 48 else 26
        val veinPath = Path().apply {
            moveTo(-wf * 0.05f, hf * 0.78f)
            cubicTo(
                wf * 0.26f, hf * 0.42f,
                wf * 0.56f, hf * 0.66f,
                wf * 1.05f, hf * 0.18f,
            )
        }
        val veinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = (hf * 0.14f).coerceIn(4f, 16f)
            shader = LinearGradient(
                0f,
                hf,
                wf,
                0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(palette.highlight, veinAlphaHighlight),
                    ColorUtils.setAlphaComponent(palette.primary, veinAlphaAccent),
                    Color.TRANSPARENT,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(veinPath, veinPaint)
        canvas.restoreToCount(saveCount)

        // 3. Beveled neon-tinted glass rim stroke
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            shader = LinearGradient(
                cardRect.left,
                cardRect.top,
                cardRect.right,
                cardRect.bottom,
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.primary, if (isPlaying) 190 else 110),
                    ColorUtils.setAlphaComponent(palette.highlight, if (palette.isDark) 75 else 150),
                    ColorUtils.setAlphaComponent(palette.tertiary, if (isPlaying) 185 else 105),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, rimPaint)

        return bmp
    }

    /**
     * Renders the dynamic neon Play/Pause pill backdrop with responsive LED glow halo.
     */
    fun drawNeonPlayButtonBitmap(
        sizePx: Int,
        palette: WidgetPalette,
        isPlaying: Boolean,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val c = s / 2f
        val haloRadius = c * 0.96f
        val pillRadius = s * 0.40f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                c,
                c,
                haloRadius,
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.primary, if (isPlaying) 205 else 110),
                    ColorUtils.setAlphaComponent(palette.tertiary, if (isPlaying) 125 else 55),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0.55f, 0.80f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(c, c, haloRadius, haloPaint)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                c - pillRadius,
                c - pillRadius,
                c + pillRadius,
                c + pillRadius,
                palette.primary,
                if (isPlaying) palette.tertiary else ColorUtils.blendARGB(palette.primary, palette.secondary, 0.55f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(c, c, pillRadius, pillPaint)

        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = ColorUtils.setAlphaComponent(palette.highlight, 135)
        }
        canvas.drawCircle(c, c, pillRadius - 0.7f, rimPaint)
        return bmp
    }

    /**
     * Renders a frosted translucent glass button circle matching the system palette.
     */
    fun drawGlassCircleButtonBitmap(
        sizePx: Int,
        palette: WidgetPalette,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(28)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val c = s / 2f
        val r = (s / 2f) - 1.5f

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(
                palette.surfaceHigh,
                if (palette.isDark) 195 else 215,
            )
        }
        canvas.drawCircle(c, c, r, fillPaint)

        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.3f
            shader = LinearGradient(
                0f,
                0f,
                s.toFloat(),
                s.toFloat(),
                ColorUtils.setAlphaComponent(palette.primary, 115),
                ColorUtils.setAlphaComponent(palette.tertiary, 95),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(c, c, r, rimPaint)
        return bmp
    }

    /**
     * Wraps artwork (or fallback note) in a rounded neon-halo frame whose backlight intensifies during playback.
     */
    fun drawArtworkWithNeonFrame(
        artworkBitmap: Bitmap?,
        sizePx: Int,
        cornerRadiusPx: Float,
        palette: WidgetPalette,
        isPlaying: Boolean,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(40)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val sf = s.toFloat()
        val pad = (sf * 0.068f).coerceIn(3f, 8f)
        val rect = RectF(pad, pad, sf - pad, sf - pad)
        val radius = cornerRadiusPx.coerceIn(6f, sf * 0.25f)

        // Contoured rounded-square neon aura radiating from cover edge with no seam clip
        val haloAlpha = if (isPlaying) 205 else 90
        val blurRadius = (pad * 0.68f).coerceAtLeast(2f)
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = haloAlpha
            maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.OUTER)
            shader = LinearGradient(
                0f,
                0f,
                sf,
                sf,
                palette.primary,
                palette.tertiary,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, haloPaint)

        val save = canvas.save()
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clip)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                ColorUtils.blendARGB(palette.surfaceHigh, palette.primaryContainer, 0.35f),
                palette.surfaceBase,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, bgPaint)

        if (artworkBitmap != null && !artworkBitmap.isRecycled) {
            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(artworkBitmap, null, rect, drawPaint)
        } else {
            // Draw crisp geometric music note inside fallback frame
            val noteColor = palette.primary
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = noteColor
                style = Paint.Style.FILL
            }
            val cx = sf * 0.45f
            val cy = sf * 0.63f
            val headR = sf * 0.11f
            canvas.drawCircle(cx, cy, headR, notePaint)
            val stemW = (sf * 0.06f).coerceAtLeast(2.5f)
            canvas.drawRect(
                cx + headR - stemW,
                sf * 0.27f,
                cx + headR,
                cy,
                notePaint,
            )
            canvas.drawRoundRect(
                RectF(cx + headR - stemW, sf * 0.25f, sf * 0.68f, sf * 0.35f),
                stemW,
                stemW,
                notePaint,
            )
        }
        canvas.restoreToCount(save)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (isPlaying) 2.0f else 1.2f
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                ColorUtils.setAlphaComponent(palette.primary, if (isPlaying) 225 else 120),
                ColorUtils.setAlphaComponent(palette.tertiary, if (isPlaying) 215 else 110),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)
        return bmp
    }

    /**
     * Renders a crisp square track/context cover thumbnail with rounded corners and subtle accent rim when active.
     */
    fun drawRowThumbnailBitmap(
        artworkBitmap: Bitmap?,
        sizePx: Int,
        cornerRadiusPx: Float,
        palette: WidgetPalette,
        isCurrent: Boolean,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(36)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val sf = s.toFloat()
        val pad = if (isCurrent) 2.5f else 1.5f
        val rect = RectF(pad, pad, sf - pad, sf - pad)
        val radius = cornerRadiusPx.coerceIn(4f, sf * 0.25f)

        val save = canvas.save()
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clip)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                ColorUtils.blendARGB(palette.surfaceHigh, palette.primaryContainer, 0.35f),
                palette.surfaceBase,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, bgPaint)

        if (artworkBitmap != null && !artworkBitmap.isRecycled) {
            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(artworkBitmap, null, rect, drawPaint)
        } else {
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.primary
                style = Paint.Style.FILL
            }
            val cx = sf * 0.44f
            val cy = sf * 0.64f
            val headR = sf * 0.12f
            canvas.drawCircle(cx, cy, headR, notePaint)
            val stemW = (sf * 0.065f).coerceAtLeast(2f)
            canvas.drawRect(cx + headR - stemW, sf * 0.26f, cx + headR, cy, notePaint)
            canvas.drawRoundRect(
                RectF(cx + headR - stemW, sf * 0.24f, sf * 0.69f, sf * 0.34f),
                stemW,
                stemW,
                notePaint,
            )
        }
        canvas.restoreToCount(save)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (isCurrent) 2.0f else 1.0f
            color = if (isCurrent) {
                palette.primary
            } else {
                ColorUtils.setAlphaComponent(palette.onSurface, if (palette.isDark) 55 else 45)
            }
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)
        return bmp
    }

    /**
     * Helper to clip an arbitrary bitmap with PorterDuff SRC_IN into rounded square if needed.
     */
    fun tintMaskClean(source: Bitmap, tintColor: Int): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(source, 0f, 0f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawColor(tintColor)
        return out
    }
}
