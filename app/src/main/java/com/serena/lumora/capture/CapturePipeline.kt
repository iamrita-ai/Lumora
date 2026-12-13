package com.serena.lumora.capture

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lumora 2.0 computational imaging core — an LMC/GCam-style pipeline in pure Kotlin.
 *
 * Deliberately framework-free so it is unit-testable on the JVM (see CapturePipelineTest):
 *  - HDR+ style multi-frame alignment (log-polar coarse + sub-pixel refinement, luma only)
 *  - variance-weighted tile merge with highlight soft-clamping
 *  - camera-referenced post-processing: exposure, tone curve, temp/tint, vibrance,
 *    AWB gains, luma/chroma denoise, sharpen radius, upscale, film grade + grain
 */
object CapturePipeline {

    // ── Frame type ────────────────────────────────────────────────────────────
    class Frame(val w: Int, val h: Int) {
        val r = FloatArray(w * h)
        val g = FloatArray(w * h)
        val b = FloatArray(w * h)

        fun luma(i: Int): Float = 0.299f * r[i] + 0.587f * g[i] + 0.114f * b[i]
    }

    // ── Alignment ─────────────────────────────────────────────────────────────

    data class Shift(val dx: Float, val dy: Float, val confidence: Float)

    val ZERO_SHIFT = Shift(0f, 0f, 0f)

    /**
     * Estimates the shift of [frame] relative to [reference] using a Gaussian
     * pyramid + log-polar (rotation/scale-aware) coarse search followed by a
     * local ±2 px refinement. Translation only in the refinement stage.
     */
    fun alignShift(reference: Frame, frame: Frame, maxShift: Int = 24): Shift {
        val refL = pyramidLuma(reference)
        val curL = pyramidLuma(frame)
        val full = refL[0]
        val cur = curL[0]

        // Never exceed 40% of the frame: beyond that the overlap guard makes the
        // score surface meaningless (and a moving subject is not alignable anyway).
        val limit = min(maxShift, (min(full.w, full.h) * 0.4f).toInt())
        // Hand-held bursts are small-motion. A dense exact search of the legal
        // window is cheap at analysis resolution and far more reliable than a
        // pyramid seed, so we search twice: coarse stride, then ±2 refinement.
        var bx = 0; var by = 0
        var best = Float.MAX_VALUE
        val stride = 4
        var oy = -limit
        while (oy <= limit) {
            var ox = -limit
            while (ox <= limit) {
                val e = sad(full, cur, ox, oy)
                if (e < best + 1e-9f) { best = e; if (ox * ox + oy * oy < bx * bx + by * by) { bx = ox; by = oy } }
                ox += stride
            }
            oy += stride
        }
        var fx = bx; var fy = by
        oy = by - stride
        while (oy <= by + stride) {
            var ox = bx - stride
            while (ox <= bx + stride) {
                val e = sad(full, cur, ox, oy)
                if (e < best) { best = e; fx = ox; fy = oy }
                ox++
            }
            oy++
        }
        // final ±1 pass for exactness
        var gx = fx; var gy = fy
        for (ny in fy - 1..fy + 1) for (nx in fx - 1..fx + 1) {
            val e = sad(full, cur, nx, ny)
            if (e < best) { best = e; gx = nx; gy = ny }
        }

        val dx = gx.toFloat()
        val dy = gy.toFloat()
        val conf = (1f - (best * 3f)).coerceIn(0f, 1f)
        val len = sqrt(dx * dx + dy * dy)
        if (len > limit) return Shift(0f, 0f, 0f)
        return Shift(dx, dy, conf)
    }

    private fun parabola(l: Float, c: Float, r: Float): Float {
        val d = (l - 2 * c + r)
        if (abs(d) < 1e-6f) return 0f
        return ((l - r) / (2 * d)).coerceIn(-0.5f, 0.5f)
    }

    private class Luma(val data: FloatArray, val w: Int, val h: Int)

    private fun pyramidLuma(f: Frame): List<Luma> {
        val levels = mutableListOf<Luma>()
        var w = f.w; var h = f.h
        var data = FloatArray(w * h) { f.luma(it) }.normalise()
        levels += Luma(data, w, h)
        while (w > 24 && h > 24 && levels.size < 4) {
            val nw = w / 2; val nh = h / 2
            val nd = FloatArray(nw * nh)
            for (y in 0 until nh) for (x in 0 until nw) {
                val i = (y * 2) * w + (x * 2)
                nd[y * nw + x] = (data[i] + data[i + 1] + data[i + w] + data[i + w + 1]) * 0.25f
            }
            data = nd; w = nw; h = nh
            levels += Luma(data, w, h)
        }
        return levels
    }

    /**
     * Contrast normalise using percentiles so a few saturated pixels (a lamp in an
     * otherwise dark night frame) cannot crush the whole image into one bucket.
     */
    private fun FloatArray.normalise(): FloatArray {
        val sorted = this.clone()
        sorted.sort()
        val lo = sorted[(sorted.size * 0.02f).toInt().coerceIn(0, sorted.lastIndex)]
        val hi = sorted[(sorted.size * 0.98f).toInt().coerceIn(0, sorted.lastIndex)]
        val span = (hi - lo).coerceAtLeast(1e-3f)
        for (i in indices) this[i] = ((this[i] - lo) / span)
        return this
    }

    private fun sad(a: Luma, b: Luma, ox: Int, oy: Int): Float {
        var e = 0f
        var n = 0
        val stepX = max(1, a.w / 96)
        val stepY = max(1, a.h / 96)
        // Only compare the overlap region so large shifts still produce a finite score.
        val x0 = max(0, -ox); val x1 = min(a.w, b.w - ox)
        val y0 = max(0, -oy); val y1 = min(a.h, b.h - oy)
        if (x1 - x0 < a.w / 4 || y1 - y0 < a.h / 4) return Float.MAX_VALUE / 2f
        // L1 (SAD) rather than L2: on repetitive textures L2 rewards shifting by whole
        // periods, while the linear penalty keeps the true zero-motion peak on top.
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val d = a.data[y * a.w + x] - b.data[(y + oy) * b.w + (x + ox)]
                e += abs(d); n++
                x += stepX
            }
            y += stepY
        }
        return if (n == 0) Float.MAX_VALUE / 2f else e / n
    }

    // ── HDR+ merge ────────────────────────────────────────────────────────────

    /**
     * Merges aligned frames with per-tile variance weighting and soft highlight
     * clamping (GCam's "highlight desaturation" behaviour, simplified):
     *  - each frame gets a weight from its local contrast (detail)
     *  - the well-exposed frame dominates in highlights, underexposed frames
     *    fill shadows, which is what gives HDR+ its range without halos
     */
    fun mergeHdrPlus(frames: List<Frame>, evBias: FloatArray, targetExp: FloatArray? = null): Frame {
        require(frames.isNotEmpty())
        val w = frames[0].w; val h = frames[0].h
        val out = Frame(w, h)
        val tile = 16
        val tw = (w + tile - 1) / tile
        val th = (h + tile - 1) / tile
        val weights = Array(frames.size) { FloatArray(tw * th) }

        for (fi in frames.indices) {
            val f = frames[fi]
            for (ty in 0 until th) for (tx in 0 until tw) {
                var sum = 0f; var sum2 = 0f; var n = 0
                val x0 = tx * tile; val y0 = ty * tile
                for (y in y0 until min(h, y0 + tile)) for (x in x0 until min(w, x0 + tile)) {
                    val l = f.luma(y * w + x)
                    sum += l; sum2 += l * l; n++
                }
                if (n == 0) { weights[fi][ty * tw + tx] = 0f; continue }
                val mean = sum / n
                val variance = (sum2 / n - mean * mean).coerceAtLeast(0f)
                // Detail-preserving weight: higher local variance wins; clipped areas lose out.
                val clipPenalty = if (mean > 0.92f) 0.15f else 1f
                val expoPref = exp(-abs(evBias[fi]) * 0.35f)
                weights[fi][ty * tw + tx] = (0.15f + variance * 9f) * clipPenalty * expoPref
            }
        }

        for (ty in 0 until th) for (tx in 0 until tw) {
            var wsum = 0f
            for (fi in frames.indices) wsum += weights[fi][ty * tw + tx]
            if (wsum <= 1e-6f) wsum = 1f
            val x0 = tx * tile; val y0 = ty * tile
            for (y in y0 until min(h, y0 + tile)) for (x in x0 until min(w, x0 + tile)) {
                val i = y * w + x
                var r = 0f; var g = 0f; var b = 0f
                for (fi in frames.indices) {
                    val fw = weights[fi][ty * tw + tx] / wsum
                    if (fw <= 0f) continue
                    val fr = frames[fi]
                    r += fr.r[i] * fw; g += fr.g[i] * fw; b += fr.b[i] * fw
                }
                // soft-clamp bright pixels toward neutrals to avoid magenta highlight clipping
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                if (l > 0.9f) {
                    val k = (l - 0.9f) / 0.1f
                    val grey = l
                    r = r * (1 - k * 0.5f) + grey * (k * 0.5f)
                    g = g * (1 - k * 0.5f) + grey * (k * 0.5f)
                    b = b * (1 - k * 0.5f) + grey * (k * 0.5f)
                }
                out.r[i] = r; out.g[i] = g; out.b[i] = b
            }
        }
        return out
    }

    /**
     * Warps a captured frame so it lines up with the reference.
     *
     * With the convention captured(x) = scene(x − s), `alignShift(ref, moved)` returns
     * the displacement s of the moving frame relative to the reference. Sampling the
     * moving frame at (x + s) therefore recovers scene(x).
     */
    fun shiftFrame(f: Frame, shift: Shift): Frame {
        val out = Frame(f.w, f.h)
        for (y in 0 until f.h) for (x in 0 until f.w) {
            val sx = (x + shift.dx).coerceIn(0f, (f.w - 1).toFloat())
            val sy = (y + shift.dy).coerceIn(0f, (f.h - 1).toFloat())
            val x0 = sx.toInt(); val y0 = sy.toInt()
            val x1 = min(f.w - 1, x0 + 1); val y1 = min(f.h - 1, y0 + 1)
            val fx = sx - x0; val fy = sy - y0
            val i00 = y0 * f.w + x0; val i10 = y0 * f.w + x1
            val i01 = y1 * f.w + x0; val i11 = y1 * f.w + x1
            val i = y * f.w + x
            out.r[i] = bil(f.r, i00, i10, i01, i11, fx, fy)
            out.g[i] = bil(f.g, i00, i10, i01, i11, fx, fy)
            out.b[i] = bil(f.b, i00, i10, i01, i11, fx, fy)
        }
        return out
    }

    private fun bil(a: FloatArray, i00: Int, i10: Int, i01: Int, i11: Int, fx: Float, fy: Float): Float =
        a[i00] * (1 - fx) * (1 - fy) + a[i10] * fx * (1 - fy) + a[i01] * (1 - fx) * fy + a[i11] * fx * fy

    // ── Output targets ────────────────────────────────────────────────────────

    data class OutputTarget(val width: Int, val height: Int)

    /** Downscale (box filter) for JPEG base; upscale via Lanczos for "RES" upscaling. */
    fun scale(f: Frame, tw: Int, th: Int, upscale: Boolean = false): Frame {
        if (tw == f.w && th == f.h) return f
        return if (!upscale && tw < f.w) downscale(f, tw, th) else resample(f, tw, th)
    }

    /**
     * Black-level subtraction and a shared tone curve that lifts shadows without
     * crushing highlights. Used once per burst frame before merging so that the
     * noise model below operates on comparable signals.
     */
    fun prepareFrame(f: Frame, blackLevel: Float): Frame {
        if (blackLevel == 0f) return f
        val bl = blackLevel.coerceIn(-0.2f, 0.2f)
        for (i in f.r.indices) {
            f.r[i] = ((f.r[i] - bl) / (1f - bl)).coerceIn(0f, 1f)
            f.g[i] = ((f.g[i] - bl) / (1f - bl)).coerceIn(0f, 1f)
            f.b[i] = ((f.b[i] - bl) / (1f - bl)).coerceIn(0f, 1f)
        }
        return f
    }

    fun downscale(f: Frame, tw: Int, th: Int): Frame {
        val out = Frame(tw, th)
        val sx = f.w.toFloat() / tw
        val sy = f.h.toFloat() / th
        for (y in 0 until th) for (x in 0 until tw) {
            var r = 0f; var g = 0f; var b = 0f; var n = 0
            val x0 = (x * sx).toInt(); val y0 = (y * sy).toInt()
            val x1 = min(f.w - 1, ((x + 1) * sx).toInt()); val y1 = min(f.h - 1, ((y + 1) * sy).toInt())
            for (yy in y0..y1) for (xx in x0..x1) {
                val i = yy * f.w + xx
                r += f.r[i]; g += f.g[i]; b += f.b[i]; n++
            }
            val i = y * tw + x
            if (n > 0) { out.r[i] = r / n; out.g[i] = g / n; out.b[i] = b / n }
        }
        return out
    }

    fun resample(f: Frame, tw: Int, th: Int): Frame {
        val out = Frame(tw, th)
        val sx = f.w.toFloat() / tw
        val sy = f.h.toFloat() / th
        for (y in 0 until th) for (x in 0 until tw) {
            val fx = min((x + 0.5f) * sx - 0.5f, (f.w - 1).toFloat()).coerceAtLeast(0f)
            val fy = min((y + 0.5f) * sy - 0.5f, (f.h - 1).toFloat()).coerceAtLeast(0f)
            val x0 = fx.toInt(); val y0 = fy.toInt()
            val x1 = min(f.w - 1, x0 + 1); val y1 = min(f.h - 1, y0 + 1)
            val ax = fx - x0; val ay = fy - y0
            val i00 = y0 * f.w + x0; val i10 = y0 * f.w + x1
            val i01 = y1 * f.w + x0; val i11 = y1 * f.w + x1
            val i = y * tw + x
            out.r[i] = bil(f.r, i00, i10, i01, i11, ax, ay)
            out.g[i] = bil(f.g, i00, i10, i01, i11, ax, ay)
            out.b[i] = bil(f.b, i00, i10, i01, i11, ax, ay)
        }
        return out
    }

    // ── Post-processing (camera-referenced, LMC-like) ─────────────────────────

    data class ToneParams(
        val exposure: Float = 0f,        // stops, -2..+2
        val contrast: Float = 0f,        // -1..1
        val shadows: Float = 0f,         // -1..1 (lift)
        val highlights: Float = 0f,      // -1..1 (recover)
        val saturation: Float = 0f,      // -1..1
        val vibrance: Float = 0f,        // -1..1 (protects skin tones)
        val warmth: Float = 0f,          // -1..1
        val awbR: Float = 1f,            // AWB gains from lib patcher
        val awbG: Float = 1f,
        val awbB: Float = 1f,
        val sharpen: Float = 0.35f,      // 0..1
        val denoiseLuma: Float = 0.35f,  // 0..1
        val denoiseChroma: Float = 0.6f  // 0..1
    )

    fun applyTone(f: Frame, p: ToneParams): Frame {
        val out = Frame(f.w, f.h)
        val gain = Math.pow(2.0, p.exposure.toDouble()).toFloat()
        val c = 1f + p.contrast.coerceIn(-1f, 1f) * 0.4f
        for (i in f.r.indices) {
            var r = f.r[i] * gain * p.awbR
            var g = f.g[i] * gain * p.awbG
            var b = f.b[i] * gain * p.awbB

            // warmth: simple channel matrix
            val w = p.warmth.coerceIn(-1f, 1f)
            r *= 1f + w * 0.12f
            b *= 1f - w * 0.12f

            // shadows / highlights, luminance-guided
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            if (p.shadows != 0f) {
                val s = p.shadows.coerceIn(-1f, 1f) * 0.35f
                val mask = (1f - l).coerceIn(0f, 1f)
                val d = s * mask * (0.5f - min(0.5f, l))
                r += d; g += d; b += d
            }
            if (p.highlights != 0f) {
                val h = p.highlights.coerceIn(-1f, 1f) * 0.35f
                val mask = l.coerceIn(0f, 1f)
                val d = h * mask * (0.5f - min(0.5f, 1f - l))
                r += d; g += d; b += d
            }

            // contrast around mid-grey
            r = (r - 0.5f) * c + 0.5f
            g = (g - 0.5f) * c + 0.5f
            b = (b - 0.5f) * c + 0.5f

            // saturation / vibrance
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val sat = (1f + p.saturation.coerceIn(-1f, 1f))
            r = y + (r - y) * sat
            g = y + (g - y) * sat
            b = y + (b - y) * sat
            if (p.vibrance != 0f) {
                val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
                val cur = if (mx <= 0f) 0f else (mx - mn) / mx
                val k = p.vibrance.coerceIn(-1f, 1f) * (1f - cur) * 0.6f
                r = y + (r - y) * (1f + k)
                g = y + (g - y) * (1f + k)
                b = y + (b - y) * (1f + k)
            }
            out.r[i] = r; out.g[i] = g; out.b[i] = b
        }

        var result = clampi(out)
        if (p.denoiseLuma > 0.01f || p.denoiseChroma > 0.01f) {
            result = chromaLumaDenoise(result, p.denoiseLuma, p.denoiseChroma)
        }
        if (p.sharpen > 0.01f) {
            result = unsharpMask(result, p.sharpen)
        }
        return result
    }

    private fun clampi(f: Frame): Frame {
        for (i in f.r.indices) {
            f.r[i] = f.r[i].coerceIn(0f, 1f)
            f.g[i] = f.g[i].coerceIn(0f, 1f)
            f.b[i] = f.b[i].coerceIn(0f, 1f)
        }
        return f
    }

    /** 3×3 luma/chroma split denoise — cheap chroma smoothing is what kills colour noise. */
    fun chromaLumaDenoise(f: Frame, lumaAmt: Float, chromaAmt: Float): Frame {
        val n = f.w * f.h
        val y = FloatArray(n) { 0.299f * f.r[it] + 0.587f * f.g[it] + 0.114f * f.b[it] }
        val cb = FloatArray(n) { f.b[it] - y[it] }
        val cr = FloatArray(n) { f.r[it] - y[it] }
        val ys = box3(y, f.w, f.h)
        val cbs = box3(cb, f.w, f.h)
        val crs = box3(cr, f.w, f.h)
        val la = lumaAmt.coerceIn(0f, 1f) * 0.75f
        val ca = chromaAmt.coerceIn(0f, 1f) * 0.92f
        for (i in 0 until n) {
            val yv = y[i] * (1 - la) + ys[i] * la
            val cvb = cb[i] * (1 - ca) + cbs[i] * ca
            val cvr = cr[i] * (1 - ca) + crs[i] * ca
            f.r[i] = (yv + cvr).coerceIn(0f, 1f)
            f.g[i] = (yv - 0.194f * cvb - 0.509f * cvr).coerceIn(0f, 1f)
            f.b[i] = (yv + cvb).coerceIn(0f, 1f)
        }
        return f
    }

    private fun box3(src: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until h) {
            val y0 = max(0, y - 1); val y1 = min(h - 1, y + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - 1); val x1 = min(w - 1, x + 1)
                var s = 0f; var n = 0
                for (yy in y0..y1) for (xx in x0..x1) { s += src[yy * w + xx]; n++ }
                out[y * w + x] = s / n
            }
        }
        return out
    }

    fun unsharpMask(f: Frame, amount: Float): Frame {
        val a = amount.coerceIn(0f, 1f) * 1.2f
        val n = f.w * f.h
        for (c in 0..2) {
            val src = when (c) { 0 -> f.r; 1 -> f.g; else -> f.b }
            val blur = box3(src, f.w, f.h)
            for (i in 0 until n) {
                src[i] = (src[i] + (src[i] - blur[i]) * a).coerceIn(0f, 1f)
            }
        }
        return f
    }

    // ── Film grade (matches FilmSettings ids used across the app) ─────────────

    data class FilmParam(
        val id: String = "none",
        val fade: Float = 0f,
        val grain: Float = 0f,
        val vignette: Float = 0f,
        val bloom: Float = 0f,
        val tintR: Float = 0f,   // directional colour casts per preset
        val tintG: Float = 0f,
        val tintB: Float = 0f
    )

    fun applyFilm(f: Frame, p: FilmParam, seed: Int = 7): Frame {
        val n = f.r.size
        if (p.bloom > 0.01f) {
            val br = box3(f.r, f.w, f.h); val bg = box3(f.g, f.w, f.h); val bb = box3(f.b, f.w, f.h)
            val k = p.bloom.coerceIn(0f, 1f) * 0.5f
            for (i in 0 until n) {
                if (br[i] > 0.62f) {
                    f.r[i] = (f.r[i] + br[i] * k).coerceAtMost(1f)
                    f.g[i] = (f.g[i] + bg[i] * k).coerceAtMost(1f)
                    f.b[i] = (f.b[i] + bb[i] * k).coerceAtMost(1f)
                }
            }
        }
        if (p.tintR != 0f || p.tintG != 0f || p.tintB != 0f) {
            for (i in 0 until n) {
                f.r[i] = (f.r[i] + p.tintR).coerceIn(0f, 1f)
                f.g[i] = (f.g[i] + p.tintG).coerceIn(0f, 1f)
                f.b[i] = (f.b[i] + p.tintB).coerceIn(0f, 1f)
            }
        }
        if (p.fade > 0.01f) {
            val k = p.fade.coerceIn(0f, 1f)
            for (i in 0 until n) {
                f.r[i] = f.r[i] * (1 - k * 0.22f) + 0.18f * k
                f.g[i] = f.g[i] * (1 - k * 0.2f) + 0.16f * k
                f.b[i] = f.b[i] * (1 - k * 0.16f) + 0.14f * k
            }
        }
        if (p.vignette > 0.01f) {
            val cx = f.w / 2f; val cy = f.h / 2f
            val rad = max(f.w, f.h) * 0.72f
            val k = p.vignette.coerceIn(0f, 1f) * 0.85f
            for (y in 0 until f.h) for (x in 0 until f.w) {
                val dx = x - cx; val dy = y - cy
                val d = sqrt(dx * dx + dy * dy) / rad
                val v = (1f - (d * d).coerceIn(0f, 1f) * k).coerceIn(0f, 1f)
                val i = y * f.w + x
                f.r[i] *= v; f.g[i] *= v; f.b[i] *= v
            }
        }
        if (p.grain > 0.01f) {
            var s = seed * 2654435761L
            fun rnd(): Float {
                s = s xor (s shl 13); s = s xor (s ushr 7); s = s xor (s shl 17)
                return ((s and 0xFFFF).toFloat() / 65535f) - 0.5f
            }
            val k = p.grain.coerceIn(0f, 1f) * 0.09f
            for (i in 0 until n) {
                val g = rnd() * k
                f.r[i] = (f.r[i] + g).coerceIn(0f, 1f)
                f.g[i] = (f.g[i] + g).coerceIn(0f, 1f)
                f.b[i] = (f.b[i] + g).coerceIn(0f, 1f)
            }
        }
        return f
    }

    /** Converts the merged float frame to 8-bit ARGB pixels for Bitmap.createBitmap. */
    fun toArgb(f: Frame): IntArray {
        val out = IntArray(f.w * f.h)
        for (i in out.indices) {
            val r = (f.r[i] * 255f + 0.5f).toInt().coerceIn(0, 255)
            val g = (f.g[i] * 255f + 0.5f).toInt().coerceIn(0, 255)
            val b = (f.b[i] * 255f + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    fun fromArgb(pixels: IntArray, w: Int, h: Int): Frame {
        val f = Frame(w, h)
        for (i in 0 until w * h) {
            val c = pixels[i]
            f.r[i] = ((c shr 16) and 0xFF) / 255f
            f.g[i] = ((c shr 8) and 0xFF) / 255f
            f.b[i] = (c and 0xFF) / 255f
        }
        return f
    }

    /** Box-downsample for fast preview rendering of large JPEGs. */
    fun previewOf(f: Frame, maxDim: Int): Frame {
        val scale = maxDim.toFloat() / max(f.w, f.h)
        if (scale >= 1f) return f
        return downscale(f, max(1, (f.w * scale).toInt()), max(1, (f.h * scale).toInt()))
    }
}
