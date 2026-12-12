package com.serena.lumora.data.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Lumora native configuration format — schema `lumora.config` v1.
 *
 * A Lumora configuration is the complete, documented, portable description of a
 * capture + processing recipe. It is intentionally separate from LMC/GCam XML:
 * an LMC export only ever contains the small subset of parameters whose mapping
 * is validated (see Lmc.kt).
 */
@Serializable
data class LumoraConfig(
    val schema: String = SCHEMA,
    val version: Int = VERSION,
    val name: String,
    val description: String = "",
    val author: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val device: DeviceInfo = DeviceInfo(),
    val capture: CaptureSettings = CaptureSettings(),
    val film: FilmSettings = FilmSettings(),
    val compatibilityNotes: String = ""
) {
    companion object {
        const val SCHEMA = "lumora.config"
        const val VERSION = 1
    }
}

@Serializable
data class DeviceInfo(
    val model: String = "",
    val manufacturer: String = "",
    val cameraId: String = "",
    val lens: String = ""
)

@Serializable
data class CaptureSettings(
    val isoMode: String = "auto",        // auto | manual
    val iso: Int = 0,                    // 0 = auto
    val shutterMode: String = "auto",    // auto | manual
    val shutterNs: Long = 0,             // 0 = auto
    val ev: Int = 0,                     // exposure compensation in [-12..12] (sixths of a stop * 2)
    val wbKelvin: Int = 5200,            // 2000..8000
    val zoom: Float = 1f,                // 1..100 digital/hybrid target
    val aspect: String = "4:3",          // 4:3 | 16:9 | 1:1 | 3:4
    val flash: String = "off",           // off | on | auto | torch
    val hdr: String = "standard",        // standard | enhanced | off
    val focusMode: String = "auto",      // auto | manual | locked
    val timerSec: Int = 0                // 0 | 3 | 10
)

@Serializable
data class FilmSettings(
    val filter: String = "none",         // none | warmFade | cinemaTeal | monoNoir | goldenHour | softBloom | portra | kodachrome
    val exposure: Float = 0f,            // -1..1
    val contrast: Float = 0f,            // -1..1
    val saturation: Float = 0f,          // -1..1
    val warmth: Float = 0f,              // -1..1 (blue .. amber)
    val fade: Float = 0f,                // 0..1 raised blacks
    val vignette: Float = 0f,            // 0..1
    val grain: Float = 0f,               // 0..1
    val bloom: Float = 0f,               // 0..1 halation/glow
    val sharpen: Float = 0f              // 0..1
)

object LumoraJson {
    val pretty = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }
    val compact = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encode(c: LumoraConfig): String = pretty.encodeToString(LumoraConfig.serializer(), c)

    sealed interface Parse {
        data class Ok(val config: LumoraConfig) : Parse
        data class Err(val reason: String) : Parse
    }

    fun parse(text: String): Parse = try {
        val c = compact.decodeFromString(LumoraConfig.serializer(), text.trim())
        when {
            c.schema != LumoraConfig.SCHEMA -> Parse.Err("Unknown schema '${c.schema}' — expected '${LumoraConfig.SCHEMA}'.")
            c.version > LumoraConfig.VERSION -> Parse.Err("Config version ${c.version} is newer than this app supports (v${LumoraConfig.VERSION}).")
            c.name.isBlank() -> Parse.Err("Config has no name.")
            else -> Parse.Ok(c)
        }
    } catch (t: Throwable) {
        Parse.Err("Not a valid Lumora configuration: ${t.message?.take(120) ?: "parse error"}")
    }

    fun validate(c: LumoraConfig): List<String> {
        val issues = mutableListOf<String>()
        if (c.capture.ev !in -24..24) issues += "Exposure compensation out of range."
        if (c.capture.wbKelvin !in 1500..10000) issues += "White balance out of range."
        if (c.capture.zoom !in 1f..100f) issues += "Zoom out of range."
        if (c.capture.aspect !in listOf("4:3", "16:9", "1:1", "3:4")) issues += "Unknown aspect ratio."
        if (c.film.exposure !in -1f..1f || c.film.contrast !in -1f..1f || c.film.saturation !in -1f..1f)
            issues += "Film adjustments out of range."
        return issues
    }
}
