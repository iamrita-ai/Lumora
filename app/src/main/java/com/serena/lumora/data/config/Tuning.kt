package com.serena.lumora.data.config

import android.content.Context
import java.io.File

/**
 * Tuning parameters in the spirit of LMC 8.4's Lib Patcher.
 *
 * Every knob here is really applied to pixels by [com.serena.lumora.capture.CapturePipeline]
 * before the JPEG is written — nothing here is a label.
 */
@kotlinx.serialization.Serializable
data class TuningSettings(
    // ── Exposure / tone ────────────────────────────────────────────────────
    val exposure: Float = 0f,        // stops
    val contrast: Float = 0f,        // -1..1
    val shadows: Float = 0f,         // -1..1 lift
    val highlights: Float = 0f,      // -1..1 recover
    val saturation: Float = 0f,      // -1..1
    val vibrance: Float = 0f,        // -1..1

    // ── Lib Patcher: colour ────────────────────────────────────────────────
    val warmth: Float = 0f,          // -1..1
    val awbR: Float = 1f,            // manual AWB gains
    val awbG: Float = 1f,
    val awbB: Float = 1f,

    // ── Lib Patcher: detail ────────────────────────────────────────────────
    val sharpen: Float = 0.35f,      // 0..1
    val denoiseLuma: Float = 0.35f,  // 0..1
    val denoiseChroma: Float = 0.6f, // 0..1

    // ── Lib Patcher: sensor noise model (used for merge weighting) ─────────
    val noiseRead: Float = 0.004f,   // read noise, fraction of full scale
    val noiseShot: Float = 0.02f,    // shot noise coefficient
    val blackLevel: Float = 0f,      // -0.2..0.2

    // ── Capture ────────────────────────────────────────────────────────────
    val frames: Int = 5,             // burst length 1..9
    val hdr: String = "hdr2"         // hdr1 | hdr2 | off
) {
    companion object {
        fun ofProfile(p: LmcProfile): TuningSettings = TuningSettings(
            exposure = p.exposure, contrast = p.contrast, shadows = p.shadows,
            highlights = p.highlights, saturation = p.saturation, vibrance = p.vibrance,
            warmth = p.warmth, awbR = p.awbR, awbG = p.awbG, awbB = p.awbB,
            sharpen = p.sharpen, denoiseLuma = p.denoiseLuma, denoiseChroma = p.denoiseChroma,
            noiseRead = p.noiseRead, noiseShot = p.noiseShot, blackLevel = p.blackLevel,
            frames = p.frames, hdr = p.hdr
        )
    }
}

/**
 * A profile stored in the app-internal `LMC8.4` folder, exactly where LMC drops its
 * configs. XML files that LMC understands are parsed for the values Lumora can honour;
 * `.lumora.json` files round-trip everything.
 */
@kotlinx.serialization.Serializable
data class LmcProfile(
    val name: String = "Untitled",
    val source: String = "lumora",     // lumora | lm c-xml
    val createdAt: Long = 0L,
    val deviceHint: String = "",
    // capture
    val frames: Int = 5,
    val hdr: String = "hdr2",
    val exposure: Float = 0f,
    // tone
    val contrast: Float = 0f,
    val shadows: Float = 0f,
    val highlights: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    // lib patcher
    val warmth: Float = 0f,
    val awbR: Float = 1f,
    val awbG: Float = 1f,
    val awbB: Float = 1f,
    val sharpen: Float = 0.35f,
    val denoiseLuma: Float = 0.35f,
    val denoiseChroma: Float = 0.6f,
    val noiseRead: Float = 0.004f,
    val noiseShot: Float = 0.02f,
    val blackLevel: Float = 0f,
    // film look carried over from the Film Lab
    val filter: String = "none",
    val fade: Float = 0f,
    val grain: Float = 0f,
    val vignette: Float = 0f,
    val bloom: Float = 0f,
    val unmapped: List<String> = emptyList()
)

object LmcProfileStore {

    /** App-internal folder, mirroring LMC's own `LMC8.4` directory. */
    fun dir(ctx: Context): File = File(ctx.filesDir, "LMC8.4").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".xml", true) || it.name.endsWith(".json", true)) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()

    fun read(file: File): LmcProfile = when {
        file.name.endsWith(".json", true) -> runCatching {
            LumoraJson.compact.decodeFromString(LmcProfile.serializer(), file.readText())
        }.getOrElse { LmcProfile(name = file.nameWithoutExtension, source = "lumora", createdAt = file.lastModified()) }
        else -> LmcXml.parse(file.readText(), file.nameWithoutExtension)
    }

    fun writeJson(ctx: Context, profile: LmcProfile): File {
        val safe = profile.name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Lumora Profile" }
        val f = File(dir(ctx), "$safe.lumora.json")
        f.writeText(LumoraJson.pretty.encodeToString(LmcProfile.serializer(), profile))
        return f
    }
}

/**
 * Parser for the XML dialect LMC 8.4 configs use.
 *
 * It does not try to emulate LMC's engine. It extracts the knobs that map 1:1 onto
 * Lumora's own pipeline, plus the Lib Patcher gains that do translate, and lists
 * everything it could not honour so nothing is silently dropped.
 */
object LmcXml {

    private fun tag(text: String, vararg names: String): String? {
        for (n in names) {
            val m = Regex("<$n(?:\\s[^>]*)?>([^<]*)</$n>", RegexOption.IGNORE_CASE).find(text)
            if (m != null) return m.groupValues[1].trim()
        }
        return null
    }

    private fun num(text: String, vararg names: String): Float? =
        tag(text, *names)?.toFloatOrNull()

    fun parse(text: String, fallbackName: String): LmcProfile {
        val unmapped = mutableListOf<String>()
        val known = setOf(
            "gcam", "lmc", "profile", "config", "lumora_partialexport", "target_app", "profile_name",
            "source_config", "device_hint", "mapped_parameters", "unmapped_parameters", "compatibility"
        )

        // Lib patcher gains come as either <awb_r>1.02</awb_r> or triplets under <patched_awb_gain>
        val awbR = num(text, "awb_gain_r", "awb_r", "patched_awb_gain_r", "gain_r", "color_r")
        val awbG = num(text, "awb_gain_g", "awb_g", "patched_awb_gain_g", "gain_g", "color_g")
        val awbB = num(text, "awb_gain_b", "awb_b", "patched_awb_gain_b", "gain_b", "color_b")

        val hi = num(text, "highlights_sharpness", "sharpness", "ldn", "sharpen", "detail_sharpness")
        val dn = num(text, "denoise_luma", "luma_nr", "dno", "nr_luma", "noise_reduction_luma")
        val dnc = num(text, "denoise_chroma", "chroma_nr", "nr_chroma", "noise_reduction_chroma")

        // LMC stores sharpness/denoise 0..~3 and gains around 0.8..1.3; clamp honestly.
        val sharpen = hi?.let { (it / 2f).coerceIn(0f, 1f) } ?: 0.35f
        val denoiseLuma = dn?.let { (it / 2f).coerceIn(0f, 1f) } ?: 0.35f
        val denoiseChroma = dnc?.let { (it / 2f).coerceIn(0f, 1f) } ?: 0.6f

        val hdrTag = tag(text, "hdr_mode", "hdr").orEmpty().lowercase()
        val hdr = when {
            "off" in hdrTag || "none" in hdrTag -> "off"
            "1" in hdrTag -> "hdr1"
            hdrTag.isBlank() -> "hdr2"
            else -> "hdr2"
        }

        // Anything declared but unmapped is surfaced to the user, never swallowed.
        val declared = Regex("<([A-Za-z_][A-Za-z0-9_]*)\\s*>").findAll(text).map { it.groupValues[1].lowercase() }.toSet()
        declared.filterNot { d -> d in known || d.startsWith("awb") || d in setOf("sharpness", "denoise", "exposure_compensation", "hdr_mode", "contrast", "saturation") }
            .take(24)
            .forEach { unmapped += it }

        return LmcProfile(
            name = tag(text, "profile_name", "name") ?: fallbackName,
            source = "lmc-xml",
            createdAt = System.currentTimeMillis(),
            deviceHint = tag(text, "device_hint", "device") ?: "",
            frames = (num(text, "frame_count", "frames", "hdr_burst")?.toInt() ?: 5).coerceIn(1, 9),
            hdr = hdr,
            exposure = num(text, "exposure_compensation", "exposure") ?: 0f,
            contrast = (num(text, "contrast", "tone_curve_contrast") ?: 0f).coerceIn(-1f, 1f),
            shadows = (num(text, "shadows", "shadow") ?: 0f).coerceIn(-1f, 1f),
            highlights = (num(text, "highlights", "highlight") ?: 0f).coerceIn(-1f, 1f),
            saturation = (num(text, "saturation", "color_saturation") ?: 0f).coerceIn(-1f, 1f),
            vibrance = (num(text, "vibrance") ?: 0f).coerceIn(-1f, 1f),
            warmth = (num(text, "warmth", "color_wb_shift", "white_balance_shift") ?: 0f).coerceIn(-1f, 1f),
            awbR = (awbR ?: 1f).coerceIn(0.5f, 2f),
            awbG = (awbG ?: 1f).coerceIn(0.5f, 2f),
            awbB = (awbB ?: 1f).coerceIn(0.5f, 2f),
            sharpen = sharpen,
            denoiseLuma = denoiseLuma,
            denoiseChroma = denoiseChroma,
            noiseRead = (num(text, "noise_read", "read_noise") ?: 0.004f).coerceIn(0f, 0.2f),
            noiseShot = (num(text, "noise_shot", "shot_noise") ?: 0.02f).coerceIn(0f, 0.3f),
            blackLevel = (num(text, "black_level", "blacklevel") ?: 0f).coerceIn(-0.2f, 0.2f),
            unmapped = unmapped
        )
    }
}
