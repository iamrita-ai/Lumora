package com.serena.lumora.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.lifecycle.LifecycleOwner
import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.config.TuningSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * LMC-style capture engine on CameraX + Camera2 interop.
 *
 * A single shutter press performs an HDR+ style burst:
 *  1. N exposures are captured with negative EV brackets (GCam-style underexposure)
 *  2. every frame is aligned to the reference (tripod frames are detected and skipped)
 *  3. aligned frames are variance-weighted and merged (highlight recovery + shadow lift)
 *  4. the merged frame is toned, denoised, sharpened and film-graded
 *  5. the finished image is written — the JPEG on disk is the compressed look, not a
 *     raw camera frame, so what the viewfinder promised is exactly what is saved.
 */
class BurstCapturer(
    private val ctx: Context,
    private val app: LumoraApplication
) {

    data class FrameData(val file: File, val evStops: Float)

    private data class Decoded(val frame: CapturePipeline.Frame, val w: Int, val h: Int, val ev: Float)

    private data class FrameData2(val frame: CapturePipeline.Frame, val ev: Float)

    data class Result(
        val outputFile: File,
        val frameCount: Int,
        val alignedFrames: Int,
        val mergeMs: Long,
        val width: Int,
        val height: Int,
        val settings: TuningSettings
    )

    /** Per-shot overrides from the LMC-style quick toggles. */
    data class ShotOptions(
        val frames: Int = 5,
        val hdr: String = "hdr2",          // hdr1 | hdr2 | off
        val awb: String = "auto",          // auto | incandescent | daylight | cloudy | custom
        val res: String = "native",        // native | up1 | up2
        val colorTransform: Boolean = true,
        val isoHint: Int = 0,
        val shutterHintNs: Long = 0,
        val exposureComp: Float = 0f,
        val tuning: TuningSettings = TuningSettings()
    )

    suspend fun captureBurst(
        camera: Camera,
        imageCapture: ImageCapture,
        lifecycle: LifecycleOwner,
        opts: ShotOptions
    ): Result = withContext(Dispatchers.Default) {
        val frames = readBurst(camera, imageCapture, lifecycle, opts)
        if (frames.isEmpty()) throw IllegalStateException("No frames captured")

        val t0 = System.currentTimeMillis()
        val decoded = frames.mapNotNull { fd ->
            BitmapFactory.decodeFile(fd.file.absolutePath)?.let { bmp ->
                val bw = bmp.width; val bh = bmp.height
                val f = CapturePipeline.fromArgb(
                    IntArray(bw * bh).also { bmp.getPixels(it, 0, bw, 0, 0, bw, bh) },
                    bw, bh
                )
                bmp.recycle()
                Decoded(f, bw, bh, fd.evStops)
            }
        }
        if (decoded.isEmpty()) throw IllegalStateException("Frames could not be decoded")

        // Work at a merge resolution that keeps quality but stays fast on phones:
        // cap the long edge at 4000 px (native sensor JPEGs are typically 4032).
        val maxDim = min(4000, decoded.maxOf { max(it.w, it.h) })
        val timed = decoded.map { d ->
            val scale = maxDim.toFloat() / max(d.w, d.h)
            val sf = if (scale < 1f) CapturePipeline.downscale(d.frame, (d.w * scale).toInt(), (d.h * scale).toInt()) else d.frame
            FrameData2(sf, d.ev)
        }

        val prepared = timed.map { FrameData2(CapturePipeline.prepareFrame(it.frame, opts.tuning.blackLevel), it.ev) }
        val noiseFloor = (opts.tuning.noiseRead + opts.tuning.noiseShot)
        val minConfidence = (0.12f + noiseFloor * 2f).coerceIn(0.1f, 0.4f)

        val reference = prepared.first().frame
        val aligned = arrayListOf<CapturePipeline.Frame>()
        val evs = arrayListOf<Float>()
        var alignedCount = 0
        for (d in prepared) {
            if (d.frame === reference) {
                aligned += d.frame; evs += d.ev
                continue
            }
            val shift = CapturePipeline.alignShift(reference, d.frame)
            if (shift.confidence >= minConfidence) {
                aligned += CapturePipeline.shiftFrame(d.frame, shift)
                evs += d.ev
                alignedCount++
            }
        }

        val merged = if (opts.hdr == "off" || aligned.size == 1) aligned.first()
        else CapturePipeline.mergeHdrPlus(aligned, evs.toFloatArray())

        val tuning = opts.tuning
        val film = app.cameraVm.film
        val toned = CapturePipeline.applyTone(
            merged,
            CapturePipeline.ToneParams(
                exposure = tuning.exposure + film.exposure,
                contrast = tuning.contrast + film.contrast,
                shadows = tuning.shadows,
                highlights = tuning.highlights,
                saturation = tuning.saturation + film.saturation,
                vibrance = tuning.vibrance,
                warmth = tuning.warmth + film.warmth,
                awbR = tuning.awbR, awbG = tuning.awbG, awbB = tuning.awbB,
                sharpen = (tuning.sharpen + film.sharpen).coerceIn(0f, 1f),
                denoiseLuma = tuning.denoiseLuma,
                denoiseChroma = tuning.denoiseChroma
            )
        )
        val graded = CapturePipeline.applyFilm(
            toned,
            CapturePipeline.FilmParam(
                id = film.filter,
                fade = film.fade,
                grain = film.grain,
                vignette = film.vignette,
                bloom = film.bloom
            )
        )
        val upscale = opts.res != "native"
        val targetScale = if (upscale) 2f else 1f
        val finalFrame = if (upscale) {
            CapturePipeline.resample(graded, (graded.w * targetScale).toInt(), (graded.h * targetScale).toInt())
        } else graded

        val bitmap = Bitmap.createBitmap(
            CapturePipeline.toArgb(finalFrame), finalFrame.w, finalFrame.h, Bitmap.Config.ARGB_8888
        )

        val outFile = File(com.serena.lumora.data.media.Media.capturesDir(ctx), "LUM_${System.currentTimeMillis()}.jpg")
        outFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it) }
        bitmap.recycle()

        // burst frames are scratch files
        frames.forEach { runCatching { it.file.delete() } }

        Result(
            outputFile = outFile,
            frameCount = frames.size,
            alignedFrames = alignedCount,
            mergeMs = System.currentTimeMillis() - t0,
            width = finalFrame.w,
            height = finalFrame.h,
            settings = tuning
        )
    }

    /**
     * Fires the bracket. CameraX ImageCapture serialises requests, so each frame is
     * requested with an interop EV override and awaited before the next.
     */
    private fun readBurst(
        camera: Camera,
        imageCapture: ImageCapture,
        lifecycle: LifecycleOwner,
        opts: ShotOptions
    ): List<FrameData> {
        val n = opts.frames.coerceIn(1, 9)
        val dir = File(ctx.cacheDir, "burst").apply { mkdirs() }
        val out = mutableListOf<FrameData>()

        // GCam-style brackets relative to the metered exposure
        val bracket = when (opts.hdr) {
            "off" -> floatArrayOf(0f)
            "hdr1" -> FloatArray(n.coerceAtMost(3)) { if (it == 0) 0f else -0.7f }
            else -> FloatArray(n) { i ->
                when {
                    n == 1 -> 0f
                    i == 0 -> -1.1f
                    i == 1 -> -0.55f
                    i == 2 -> 0f
                    else -> -0.15f
                }
            }
        }

        val c2 = Camera2CameraControl.from(camera.cameraControl)
        for ((i, ev) in bracket.withIndex()) {
            val file = File(dir, "burst_${System.currentTimeMillis()}_$i.jpg")
            val request = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                    aeIndexForEv(camera, ev + opts.exposureComp)
                )
                .build()
            c2.captureRequestOptions = request

            val latch = CountDownLatch(1)
            val options = ImageCapture.OutputFileOptions.Builder(file).build()
            imageCapture.takePicture(
                options,
                ctx.mainExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        latch.countDown()
                    }
                    override fun onError(exception: ImageCaptureException) {
                        Log.w("LumoraBurst", "frame $i failed: ${exception.message}")
                        latch.countDown()
                    }
                }
            )
            latch.await(2500, TimeUnit.MILLISECONDS)
            if (file.exists() && file.length() > 0) out += FrameData(file, ev)
        }
        c2.captureRequestOptions = CaptureRequestOptions.Builder().build()
        return out
    }

    /**
     * Converts an EV offset into the device's AE compensation index using the real
     * EV-per-index step from CameraCharacteristics, so a −1.1 EV bracket really is
     * −1.1 EV on every device instead of "half the compensation range".
     */
    private fun aeIndexForEv(camera: Camera, ev: Float): Int {
        val range = camera.cameraInfo.exposureState.exposureCompensationRange
        val stepEv = runCatching {
            val info = Camera2CameraInfo.from(camera.cameraInfo)
            val r = info.getCameraCharacteristic(
                CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP
            )
            if (r != null && r.denominator != 0) r.numerator.toFloat() / r.denominator else 1f / 3f
        }.getOrElse { 1f / 3f }
        if (stepEv <= 0f) return 0
        val maxEv = maxOf(kotlin.math.abs(range.lower), kotlin.math.abs(range.upper)) * stepEv
        val clampedEv = ev.coerceIn(-maxEv, maxEv)
        return (clampedEv / stepEv).toInt().coerceIn(range.lower, range.upper)
    }
}
