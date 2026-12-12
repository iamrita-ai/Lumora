package com.serena.lumora.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

object FrameUtils {

    /** Converts a YUV_420_888 ImageProxy to an upright, downscaled Bitmap for analysis. */
    fun ImageProxy.toAnalysisBitmap(targetWidth: Int = 180): Bitmap? {
        return try {
            val nv21 = yuv420ToNv21()
            val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
            val bos = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, width, height), 55, bos)
            val bytes = bos.toByteArray()
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val rot = imageInfo.rotationDegrees
            val rotated = if (rot != 0) {
                val m = Matrix().apply { postRotate(rot.toFloat()) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it != raw) raw.recycle() }
            } else raw
            val scale = targetWidth.toFloat() / rotated.width
            val out = Bitmap.createScaledBitmap(
                rotated,
                targetWidth,
                (rotated.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (out != rotated) rotated.recycle()
            out
        } catch (t: Throwable) {
            null
        }
    }

    private fun ImageProxy.yuv420ToNv21(): ByteArray {
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val ySize = yBuf.remaining()
        val uSize = uBuf.remaining()
        val vSize = vBuf.remaining()
        val nv21 = ByteArray(ySize + uSize + vSize)

        yBuf.get(nv21, 0, ySize)

        val chromaRowStride = uPlane.rowStride
        val chromaPixelStride = uPlane.pixelStride
        val chromaHeight = height / 2
        val chromaWidth = width / 2

        val uBytes = ByteArray(uSize)
        val vBytes = ByteArray(vSize)
        uBuf.get(uBytes)
        vBuf.get(vBytes)

        var offset = ySize
        for (row in 0 until chromaHeight) {
            for (col in 0 until chromaWidth) {
                val uIndex = row * chromaRowStride + col * chromaPixelStride
                val vIndex = row * vPlane.rowStride + col * vPlane.pixelStride
                nv21[offset++] = vBytes[vIndex]
                nv21[offset++] = uBytes[uIndex]
            }
        }
        return nv21
    }
}
