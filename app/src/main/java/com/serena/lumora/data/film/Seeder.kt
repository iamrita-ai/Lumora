package com.serena.lumora.data.film

import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.config.CaptureSettings
import com.serena.lumora.data.config.DeviceInfo
import com.serena.lumora.data.config.FilmSettings
import com.serena.lumora.data.config.LumoraConfig
import com.serena.lumora.data.config.LumoraJson
import com.serena.lumora.data.db.ProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Seeds Lumora with a curated starter set of configurations built from the
 * same primitives users create themselves — every built-in profile is editable,
 * exportable and inspectable in JSON form.
 */
object Seeder {

    private data class Seed(
        val name: String,
        val description: String,
        val author: String,
        val capture: CaptureSettings,
        val film: FilmSettings,
        val notes: String
    )

    private val seeds = listOf(
        Seed(
            name = "Serena Natural",
            description = "True-to-life colour with gentle contrast. The everyday Lumora base.",
            author = "Lumora Studio",
            capture = CaptureSettings(ev = 0, wbKelvin = 5400, hdr = "enhanced", zoom = 1f),
            film = FilmSettings(contrast = 0.04f, saturation = 0.02f, warmth = 0.04f, grain = 0.04f),
            notes = "Works on every Android camera. Safe default for travel and documentary work."
        ),
        Seed(
            name = "Cinematic Portrait",
            description = "Filmic teal shadows, lifted blacks and soft halation for people photography.",
            author = "Lumora Studio",
            capture = CaptureSettings(ev = -2, wbKelvin = 5000, zoom = 2f, aspect = "3:4", hdr = "standard"),
            film = FilmSettings(filter = "cinemaTeal", exposure = 0.02f, contrast = 0.12f, saturation = -0.1f, warmth = -0.16f, fade = 0.14f, vignette = 0.2f, grain = 0.12f, bloom = 0.08f, sharpen = 0.06f),
            notes = "Best with 2× or 3× cameras. Halation and grain are Lumora-only parameters with no LMC mapping."
        ),
        Seed(
            name = "Golden Hour",
            description = "Amber grade, bloomed highlights — made for the last hour of daylight.",
            author = "Lumora Studio",
            capture = CaptureSettings(ev = 2, wbKelvin = 6200, hdr = "standard", zoom = 1f),
            film = FilmSettings(filter = "goldenHour", exposure = 0.05f, contrast = 0.06f, saturation = 0.12f, warmth = 0.4f, bloom = 0.32f, grain = 0.08f),
            notes = "Exposure +2/6 EV compensates for backlit subjects at sunset. Fully within the LMC-mapped subset."
        ),
        Seed(
            name = "Warm Film",
            description = "Faded warm negative with visible grain. Think 35mm point-and-shoot.",
            author = "Lumora Studio",
            capture = CaptureSettings(ev = 0, wbKelvin = 5600, hdr = "standard", zoom = 1f, aspect = "4:3"),
            film = FilmSettings(filter = "warmFade", exposure = 0.03f, contrast = -0.1f, saturation = -0.06f, warmth = 0.3f, fade = 0.26f, vignette = 0.12f, grain = 0.24f),
            notes = "Fade and grain render in Lumora's film pipeline. Tone and colour values map cleanly to XML."
        ),
        Seed(
            name = "Mono Noire",
            description = "High-contrast black and white with deep vignette.",
            author = "Lumora Studio",
            capture = CaptureSettings(ev = 0, wbKelvin = 5200, zoom = 1f, hdr = "standard"),
            film = FilmSettings(filter = "monoNoir", contrast = 0.32f, saturation = -1f, vignette = 0.3f, grain = 0.28f, sharpen = 0.16f),
            notes = "Saturation −1 is applied at capture preview so the final JPEG matches what you framed."
        ),
        Seed(
            name = "Street 35",
            description = "Wide, crisp, slightly cool. Built for candid urban frames.",
            author = "Lumora Studio",
            capture = CaptureSettings(ev = -1, wbKelvin = 5200, zoom = 1f, hdr = "enhanced", aspect = "4:3"),
            film = FilmSettings(contrast = 0.14f, saturation = -0.08f, warmth = -0.08f, sharpen = 0.2f, grain = 0.06f),
            notes = "Great with the 0.5× ultrawide lens on devices that expose it through CameraX."
        ),
        Seed(
            name = "Night Lantern",
            description = "Low-light recipe: manual ISO hint, soft noise floor, warm city glow.",
            author = "Lumora Studio",
            capture = CaptureSettings(isoMode = "manual", iso = 800, shutterMode = "manual", shutterNs = 33_000_000, ev = 0, wbKelvin = 4800, hdr = "enhanced"),
            film = FilmSettings(contrast = 0.1f, saturation = 0.04f, warmth = 0.18f, fade = 0.08f, bloom = 0.24f, grain = 0.22f, vignette = 0.18f),
            notes = "Manual ISO/shutter values are hints applied only when the device supports them via Camera2 interop."
        )
    )

    suspend fun seedIfEmpty(app: LumoraApplication) = withContext(Dispatchers.IO) {
        if (app.settings.seoSeeded) return@withContext
        if (app.db.profiles().count() == 0) {
            seeds.forEach { s ->
                val cfg = LumoraConfig(
                    name = s.name,
                    description = s.description,
                    author = s.author,
                    device = DeviceInfo(model = "Lumora starter", manufacturer = "Lumora"),
                    capture = s.capture,
                    film = s.film,
                    compatibilityNotes = s.notes
                )
                app.db.profiles().insert(
                    ProfileEntity(
                        name = s.name,
                        description = s.description,
                        author = s.author,
                        json = LumoraJson.encode(cfg),
                        builtIn = true,
                        source = "lumora",
                        deviceModel = "Lumora starter"
                    )
                )
            }
        }
        app.settings.seoSeeded = true
    }
}
