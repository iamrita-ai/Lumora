package com.serena.lumora.data.exif

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

/**
 * Reads only the metadata that actually exists in the file.
 * Missing values are reported as null — Lumora never invents EXIF data.
 */
data class ExifReport(
    val make: String? = null,
    val model: String? = null,
    val lens: String? = null,
    val focalLength: String? = null,
    val focalLength35: String? = null,
    val aperture: String? = null,
    val iso: String? = null,
    val shutter: String? = null,
    val exposureBias: String? = null,
    val whiteBalance: String? = null,
    val datetime: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val orientation: String? = null,
    val flash: String? = null,
    val software: String? = null
) {
    val found: Int get() = listOfNotNull(make, model, lens, focalLength, focalLength35, aperture, iso, shutter, exposureBias, whiteBalance, datetime, orientation, flash).size
    val total: Int get() = 13
}

object ExifReader {

    fun read(ctx: Context, uri: Uri): ExifReport? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val exif = ExifInterface(input)
            ExifReport(
                make = exif.getAttribute(ExifInterface.TAG_MAKE),
                model = exif.getAttribute(ExifInterface.TAG_MODEL),
                lens = exif.getAttribute(ExifInterface.TAG_LENS_MODEL),
                focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { formatRational(it, "mm") },
                focalLength35 = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)?.let { "$it mm" },
                aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
                shutter = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { formatShutter(it) },
                exposureBias = exif.getAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)?.let { "$it EV" },
                whiteBalance = exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE)?.let {
                    if (it == "0") "Auto" else "Manual"
                },
                datetime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                width = exif.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, 0).takeIf { it > 0 },
                height = exif.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, 0).takeIf { it > 0 },
                orientation = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    1 -> "Normal"; 3 -> "180°"; 6 -> "90° CW"; 8 -> "90° CCW"; else -> "Other"
                },
                flash = when (exif.getAttributeInt(ExifInterface.TAG_FLASH, -1)) {
                    -1 -> null; 0 -> "Did not fire"; 1 -> "Fired"; else -> "Fired"
                },
                software = exif.getAttribute(ExifInterface.TAG_SOFTWARE)
            )
        }
    }.getOrNull()

    fun readFile(path: String): ExifReport? = runCatching {
        val exif = ExifInterface(path)
        ExifReport(
            make = exif.getAttribute(ExifInterface.TAG_MAKE),
            model = exif.getAttribute(ExifInterface.TAG_MODEL),
            lens = exif.getAttribute(ExifInterface.TAG_LENS_MODEL),
            focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { formatRational(it, "mm") },
            iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
            shutter = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { formatShutter(it) },
            aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
            datetime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        )
    }.getOrNull()

    /** Rewrites a human summary of photography-relevant settings. */
    fun summarize(r: ExifReport): String {
        val parts = mutableListOf<String>()
        r.shutter?.let { parts += it }
        r.aperture?.let { parts += it }
        r.iso?.let { parts += "ISO $it" }
        r.focalLength?.let { parts += it }
        return if (parts.isEmpty()) "No exposure data recorded" else parts.joinToString(" · ")
    }

    private fun formatRational(value: String, unit: String): String {
        val parts = value.split("/")
        return if (parts.size == 2) {
            val num = parts[0].toDoubleOrNull() ?: return value
            val den = parts[1].toDoubleOrNull() ?: return value
            if (den == 0.0) value else String.format("%.1f %s", num / den, unit)
        } else "$value $unit"
    }

    private fun formatShutter(value: String): String {
        val parts = value.split("/")
        return if (parts.size == 2) {
            val num = parts[0].toDoubleOrNull() ?: return "$value s"
            val den = parts[1].toDoubleOrNull() ?: return "$value s"
            if (den == 0.0) "$value s" else if (num / den >= 1.0) String.format("%.1f s", num / den) else "1/${(den / num).toInt()} s"
        } else "$value s"
    }
}
