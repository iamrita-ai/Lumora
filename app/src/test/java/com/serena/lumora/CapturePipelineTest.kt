package com.serena.lumora

import com.serena.lumora.capture.CapturePipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CapturePipelineTest {

    /** Static scene p(x, y); shiftX/shiftY model the sensor being displaced,
     *  i.e. the captured frame samples p(x − shiftX, y − shiftY). */
    private fun checker(w: Int = 64, h: Int = 64, shiftX: Int = 0, shiftY: Int = 0): CapturePipeline.Frame {
        val f = CapturePipeline.Frame(w, h)
        for (y in 0 until h) for (x in 0 until w) {
            val px = x - shiftX
            val py = y - shiftY
            val v = if (((px / 8) + (py / 8)) % 2 == 0) 0.25f else 0.75f
            val i = y * w + x
            f.r[i] = v; f.g[i] = v; f.b[i] = v
        }
        return f
    }

    @Test
    fun `alignment recovers integer shift`() {
        val ref = checker()
        val moved = checker(shiftX = 5, shiftY = -3)
        val s = CapturePipeline.alignShift(ref, moved)
        // alignShift returns the displacement of the moving frame relative to the
        // reference (captured(x) = scene(x − s) ⇒ s = displacement), i.e. (+5, −3) here.
        assertTrue("dx≈5 got ${s.dx}", abs(s.dx - 5f) < 1.2f)
        assertTrue("dy≈-3 got ${s.dy}", abs(s.dy + 3f) < 1.2f)
    }

    @Test
    fun `alignment rejects large motion`() {
        // A 400 px displacement cannot occur in a hand-held burst; the estimator must
        // report negligible motion rather than inventing a 1 px correction.
        val ref = checker()
        val moved = checker(shiftX = 400, shiftY = 400)
        val s = CapturePipeline.alignShift(ref, moved, maxShift = 48)
        assertTrue("|dx| ≤ 1 got ${s.dx}", abs(s.dx) <= 1f)
        assertTrue("|dy| ≤ 1 got ${s.dy}", abs(s.dy) <= 1f)
    }

    @Test
    fun `shiftFrame re-centres content`() {
        val ref = checker()
        val moved = checker(shiftX = 4, shiftY = 2)
        val s = CapturePipeline.alignShift(ref, moved)
        val fixed = CapturePipeline.shiftFrame(moved, s)
        var before = 0f
        var after = 0f
        var n = 0
        for (y in 10 until 54) for (x in 10 until 54) {
            before += abs(moved.luma(y * 64 + x) - ref.luma(y * 64 + x))
            after += abs(fixed.luma(y * 64 + x) - ref.luma(y * 64 + x))
            n++
        }
        assertTrue("warp must strictly reduce the difference (before=${before / n}, after=${after / n})", after < before * 0.8f)
    }

    @Test
    fun `hdr merge preserves detail and clamps highlights`() {
        val w = 32; val h = 32
        val bright = CapturePipeline.Frame(w, h)
        val dark = CapturePipeline.Frame(w, h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val v = if (x < 16) 0.95f else 0.4f
            bright.r[i] = v; bright.g[i] = v; bright.b[i] = v
            dark.r[i] = v * 0.5f; dark.g[i] = v * 0.5f; dark.b[i] = v * 0.5f
        }
        val merged = CapturePipeline.mergeHdrPlus(listOf(bright, dark), floatArrayOf(0f, -1f))
        var outOfRange = 0
        for (y in 0 until h) for (x in 0 until w) {
            val v = merged.luma(y * w + x)
            if (v < 0f || v > 1f) outOfRange++
        }
        assertEquals("merged values must stay in 0..1", 0, outOfRange)
    }

    @Test
    fun `tone pipeline is neutral at defaults`() {
        val f = checker()
        val out = CapturePipeline.applyTone(f, CapturePipeline.ToneParams(exposure = 0f, contrast = 0f, saturation = 0f, sharpen = 0f, denoiseLuma = 0f, denoiseChroma = 0f))
        for (i in 0 until 64 * 64) {
            assertEquals(f.r[i], out.r[i], 1e-4f)
        }
    }

    @Test
    fun `exposure stop doubles luminance`() {
        val w = 8
        val f = CapturePipeline.Frame(w, w)
        for (i in f.r.indices) { f.r[i] = 0.1f; f.g[i] = 0.1f; f.b[i] = 0.1f }
        val out = CapturePipeline.applyTone(f, CapturePipeline.ToneParams(exposure = 1f, sharpen = 0f, denoiseLuma = 0f, denoiseChroma = 0f))
        assertTrue(abs(out.r[0] - 0.2f) < 0.01f)
    }

    @Test
    fun `resample upscales without artefacts`() {
        val f = checker(16, 16)
        val up = CapturePipeline.resample(f, 32, 32)
        assertEquals(32, up.w)
        assertEquals(32, up.h)
        assertTrue(up.r[5] in 0f..1f)
    }

    @Test
    fun `argb round trip is lossless`() {
        val rnd = Random(42)
        val w = 16; val h = 16
        val px = IntArray(w * h) { rnd.nextInt() or (0xFF shl 24) }
        val f = CapturePipeline.fromArgb(px, w, h)
        val back = CapturePipeline.toArgb(f)
        for (i in px.indices) {
            assertEquals(px[i] and 0xFF, back[i] and 0xFF)
            assertEquals((px[i] shr 8) and 0xFF, (back[i] shr 8) and 0xFF)
            assertEquals((px[i] shr 16) and 0xFF, (back[i] shr 16) and 0xFF)
        }
    }
}
