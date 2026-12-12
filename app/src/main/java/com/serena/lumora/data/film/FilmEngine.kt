package com.serena.lumora.data.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.serena.lumora.data.config.FilmSettings
import kotlin.math.min
import kotlin.random.Random

/**
 * GPU-composited film pipeline. Every adjustment is a ColorMatrix / gradient
 * layer applied through Canvas, so slider moves stay interactive even on
 * full-resolution previews. The same function renders both the interactive
 * preview (scaled) and the final full-resolution export.
 */
object FilmEngine {

    data class Preset(
        val id: String,
        val name: String,
        val tagline: String,
        val settings: FilmSettings,
        val swatch: Pair<Long, Long> // gradient colors for preset card
    )

    val presets: List<Preset> = listOf(
        Preset("none", "Original", "Neutral · as captured", FilmSettings(), 0xFFF4F1EA to 0xFF0E0E0C),
        Preset("warmFade", "Warm Fade", "Analog · soft · nostalgic", FilmSettings(filter = "warmFade", exposure = 0.04f, contrast = -0.12f, saturation = -0.08f, warmth = 0.32f, fade = 0.28f, vignette = 0.12f, grain = 0.22f, bloom = 0.1f), 0xFFE8C49A to 0xFF7A5137),
        Preset("cinemaTeal", "Cinema Teal", "Filmic · cool shadows", FilmSettings(filter = "cinemaTeal", contrast = 0.12f, saturation = -0.1f, warmth = -0.18f, fade = 0.12f, vignette = 0.22f, grain = 0.12f, bloom = 0.06f, sharpen = 0.08f), 0xFF7FA7A3 to 0xFF1E2E31),
        Preset("monoNoir", "Mono Noir", "Black & white · contrast", FilmSettings(filter = "monoNoir", contrast = 0.35f, saturation = -1f, fade = 0.05f, vignette = 0.32f, grain = 0.3f, sharpen = 0.18f), 0xFFC9C6BE to 0xFF171614),
        Preset("goldenHour", "Golden Hour", "Warm light · glow", FilmSettings(filter = "goldenHour", exposure = 0.06f, contrast = 0.08f, saturation = 0.1f, warmth = 0.45f, fade = 0.04f, vignette = 0.1f, grain = 0.1f, bloom = 0.35f), 0xFFF3C063 to 0xFF8A4A2A),
        Preset("softBloom", "Soft Bloom", "Airy · low contrast", FilmSettings(filter = "softBloom", exposure = 0.1f, contrast = -0.15f, saturation = -0.05f, warmth = 0.1f, fade = 0.2f, vignette = 0f, grain = 0.14f, bloom = 0.5f), 0xFFF6E7DD to 0xFFB78E9B),
        Preset("portra", "Portra Skin", "Pastel · true skin tones", FilmSettings(filter = "portra", exposure = 0.05f, contrast = -0.05f, saturation = 0.06f, warmth = 0.18f, fade = 0.1f, vignette = 0.06f, grain = 0.16f, bloom = 0.12f), 0xFFEBCEB5 to 0xFF9C8276),
        Preset("kodachrome", "Kodachrome", "Rich · saturated reds", FilmSettings(filter = "kodachrome", contrast = 0.2f, saturation = 0.25f, warmth = 0.05f, vignette = 0.18f, grain = 0.1f, sharpen = 0.1f), 0xFFD2553B to 0xFF5E2A1F)
    )

    fun presetById(id: String?): Preset = presets.firstOrNull { it.id == id } ?: presets[0]

    /**
     * Renders the film recipe onto a bitmap copy.
     *
     * Steps (cheap → expensive, all GPU thanks to Canvas hardware layers):
     * 1. Colour matrix: exposure, contrast, saturation, warmth, fade veil.
     * 2. Filter-specific grade.
     * 3. Bloom / halation via a downscaled additive pass.
     * 4. Vignette gradient.
     * 5. Grain using a cached tile.
     */
    fun render(src: Bitmap, s: FilmSettings, grainSeed: Int = 7): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        paint.colorFilter = ColorMatrixColorFilter(buildMatrix(s))
        canvas.drawBitmap(src, 0f, 0f, paint)

        // Filter-specific stylistic grade
        when (s.filter) {
            "warmFade" -> {
                paint.colorFilter = ColorMatrixColorFilter(warmFadeGrade())
                canvas.drawBitmap(out, 0f, 0f, paint)
            }
            "cinemaTeal" -> {
                paint.colorFilter = ColorMatrixColorFilter(cinemaGrade())
                canvas.drawBitmap(out, 0f, 0f, paint)
            }
            "goldenHour" -> {
                paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                    setScale(1.06f, 1.0f, 0.86f, 1f)
                })
                canvas.drawBitmap(out, 0f, 0f, paint)
            }
            "portra" -> {
                paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                    // gentle red lift, blue hold — classic negative film skin
                    setScale(1.05f, 1.01f, 0.96f, 1f)
                })
                canvas.drawBitmap(out, 0f, 0f, paint)
            }
            "kodachrome" -> {
                paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                    val sat = 1.12f
                    val inv = 1f - sat
                    postConcat(ColorMatrix(floatArrayOf(
                        0.213f * inv + sat, 0.715f * inv, 0.072f * inv, 0f, 4f,
                        0.213f * inv, 0.715f * inv + sat, 0.072f * inv, 0f, 2f,
                        0.213f * inv, 0.715f * inv, 0.072f * inv + sat, 0f, -2f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                })
                canvas.drawBitmap(out, 0f, 0f, paint)
            }
        }

        // Bloom / halation — one decimated additive pass
        if (s.bloom > 0.01f) {
            val smallW = maxOf(1, w / 8)
            val smallH = maxOf(1, h / 8)
            val small = Bitmap.createScaledBitmap(out, smallW, smallH, true)
            val bloomPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (s.bloom.coerceIn(0f, 1f) * 110).toInt()
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.6f) })
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
            }
            canvas.drawBitmap(small, null, android.graphics.Rect(0, 0, w, h), bloomPaint)
            small.recycle()
        }

        // Vignette
        if (s.vignette > 0.01f) {
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, maxOf(w, h) * 0.72f,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((s.vignette.coerceIn(0f, 1f) * 230).toInt(), 6, 5, 4)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vigPaint)
        }

        // Grain — deterministic noise blob stretched over the frame
        if (s.grain > 0.01f) {
            val g = grainBitmap(s.grain, grainSeed)
            val grainPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (s.grain.coerceIn(0f, 1f) * 120).toInt()
                blendMode = android.graphics.BlendMode.OVERLAY
            }
            canvas.drawBitmap(g, null, android.graphics.Rect(0, 0, w, h), grainPaint)
            g.recycle()
        }

        if (s.sharpen > 0.01f) {
            paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                // light crispness via micro-contrast
                val k = 1f + s.sharpen * 0.06f
                setScale(k, k, k, 1f)
            })
            canvas.drawBitmap(out, 0f, 0f, paint)
        }
        return out
    }

    private fun buildMatrix(s: FilmSettings): ColorMatrix {
        val m = ColorMatrix()
        // exposure (−1..1 → 0.55..1.45 gain)
        val exposureGain = 1f + s.exposure.coerceIn(-1f, 1f) * 0.45f
        m.postConcat(ColorMatrix(floatArrayOf(
            exposureGain, 0f, 0f, 0f, 0f,
            0f, exposureGain, 0f, 0f, 0f,
            0f, 0f, exposureGain, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )))
        // contrast around mid-grey
        val c = 1f + s.contrast.coerceIn(-1f, 1f) * 0.55f
        val t = (1f - c) * 127.5f
        m.postConcat(ColorMatrix(floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )))
        // saturation
        val sat = 1f + s.saturation.coerceIn(-1f, 1f)
        m.postConcat(ColorMatrix().apply { setSaturation(sat.coerceIn(0f, 2f)) })
        // warmth: +red/−blue or inverse
        val w = s.warmth.coerceIn(-1f, 1f)
        m.postConcat(ColorMatrix(floatArrayOf(
            1f + w * 0.12f, 0f, 0f, 0f, w * 8f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f - w * 0.12f, 0f, -w * 8f,
            0f, 0f, 0f, 1f, 0f
        )))
        // fade: lift blacks toward a warm veil
        if (s.fade > 0.01f) {
            val f = s.fade.coerceIn(0f, 1f)
            m.postConcat(ColorMatrix(floatArrayOf(
                1f - f * 0.18f, 0f, 0f, 0f, f * 46f,
                0f, 1f - f * 0.16f, 0f, 0f, f * 40f,
                0f, 0f, 1f - f * 0.12f, 0f, f * 34f,
                0f, 0f, 0f, 1f, 0f
            )))
        }
        return m
    }

    private fun warmFadeGrade(): ColorMatrix = ColorMatrix(floatArrayOf(
        1.0f, 0.06f, 0.02f, 0f, 6f,
        0.02f, 0.98f, 0.02f, 0f, 3f,
        0.02f, 0.04f, 0.9f, 0f, 4f,
        0f, 0f, 0f, 1f, 0f
    ))

    private fun cinemaGrade(): ColorMatrix = ColorMatrix(floatArrayOf(
        0.96f, 0.02f, 0f, 0f, -2f,
        0f, 1.0f, 0.03f, 0f, 2f,
        0f, 0.04f, 1.05f, 0f, 8f,
        0f, 0f, 0f, 1f, 0f
    ))

    private var cachedGrain: Bitmap? = null
    private var cachedGrainLevel = -1f

    private fun grainBitmap(level: Float, seed: Int): Bitmap {
        val l = (level * 4).toInt().coerceIn(1, 4).toFloat() / 4f
        cachedGrain?.let { if (cachedGrainLevel == l && !it.isRecycled) return it }
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val rnd = Random(seed)
        val pixels = IntArray(size * size)
        val amp = (min(1f, l) * 90).toInt() + 18
        for (i in pixels.indices) {
            val v = 128 + rnd.nextInt(-amp, amp + 1)
            pixels[i] = Color.argb(255, v, v, v)
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        cachedGrain = bmp
        cachedGrainLevel = l
        return bmp
    }
}
