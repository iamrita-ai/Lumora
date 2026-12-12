package com.serena.lumora.ui.camera

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.config.CaptureSettings
import com.serena.lumora.data.config.DeviceInfo
import com.serena.lumora.data.config.FilmSettings
import com.serena.lumora.data.config.LumoraConfig
import com.serena.lumora.data.config.LumoraJson
import com.serena.lumora.data.db.CaptureEntity
import com.serena.lumora.data.db.ProfileEntity
import com.serena.lumora.data.exif.ExifReader
import com.serena.lumora.data.film.FilmEngine
import com.serena.lumora.data.media.Media
import com.serena.lumora.data.vision.CompositionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class CameraCaps(
    val cameraId: String = "",
    val lensLabel: String = "",
    val hardwareLevel: String = "—",
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val flashAvailable: Boolean = false,
    val manualSensor: Boolean = false,
    val rawSupported: Boolean = false,
    val sensorPixels: String = "—"
)

data class ApplyReport(val applied: List<String>, val unsupported: List<String>)

data class CaptureSnapshot(val id: Long, val uri: Uri, val previewUri: Uri?, val fileName: String)

class CameraVm(private val app: LumoraApplication) : ViewModel() {

    val settings = app.settings

    // ── Camera state ────────────────────────────────────────────────────────
    var facingFront by mutableStateOf(false)
    var requestedZoom by mutableFloatStateOf(1f)
    var appliedZoom by mutableFloatStateOf(1f)
    var minZoom by mutableFloatStateOf(1f)
    var maxZoom by mutableFloatStateOf(10f)
    var caps by mutableStateOf(CameraCaps())
    var flash by mutableStateOf("off")     // off | auto | on
    var timer by mutableIntStateOf(0)
    var aspect by mutableStateOf(settings.aspect)
    var grid by mutableStateOf(settings.grid)
    var hdrMode by mutableStateOf("enhanced")
    var evComp by mutableFloatStateOf(0f)  // −2..+2 stops, applied via Camera2 AE compensation
    var wbKelvin by mutableIntStateOf(5200)
    var isoMode by mutableStateOf("auto")
    var manualIso by mutableIntStateOf(400)
    var shutterMode by mutableStateOf("auto")
    var manualShutterMs by mutableIntStateOf(125)

    // ── Look / preset ───────────────────────────────────────────────────────
    var presetId by mutableStateOf("none")
    var presetName by mutableStateOf("Original")
    var film by mutableStateOf(FilmSettings())
    var activeProfileName by mutableStateOf("")

    // ── Coach ───────────────────────────────────────────────────────────────
    var coachEnabled by mutableStateOf(true)
    var selectedStyle by mutableStateOf<CompositionEngine.Style?>(null)
    var analysis by mutableStateOf(CompositionEngine.Analysis())
    var lastInstruction by mutableStateOf("Point the camera at your scene to begin coaching.")

    // ── Capture ─────────────────────────────────────────────────────────────
    var lastCapture by mutableStateOf<CaptureSnapshot?>(null)
    var busy by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var showResult by mutableStateOf(false)

    fun applyInitialSettings() {
        aspect = settings.aspect
        grid = settings.grid
        timer = settings.timerSec
    }

    fun updateCaps(c: CameraCaps) {
        caps = c
        minZoom = c.minZoom.coerceAtLeast(0.5f)
        maxZoom = c.maxZoom.coerceAtLeast(1f)
    }

    fun setZoom(v: Float) {
        requestedZoom = v.coerceIn(minZoom.coerceAtMost(1f), 100f)
    }

    fun effectiveZoom(): Float = requestedZoom.coerceIn(1f, maxZoom)

    /** Honest zoom classification — never claims optical past 1× native crop. */
    fun zoomQuality(): Pair<String, String> {
        val z = effectiveZoom()
        return when {
            requestedZoom > maxZoom + 0.05f -> "CAPPED" to "Device limit ${trim(maxZoom)}×"
            z <= 1.02f -> "NATIVE" to "Primary sensor · full quality"
            z <= 2.1f -> "HYBRID" to "Sensor crop + multi-frame detail"
            z <= 10.05f -> "DIGITAL" to "Digital crop — detail loss begins"
            else -> "ENHANCED DIGITAL" to "Heavy magnification · stabilise"
        }
    }

    private fun trim(f: Float): String =
        if (f == f.toInt().toFloat()) f.toInt().toString() else String.format("%.1f", f)

    fun zoomLabel(z: Float = requestedZoom): String =
        if (z == z.toInt().toFloat()) "${z.toInt()}×" else String.format("%.1f×", z)

    /** Quick zoom chips meaningful for this device. */
    fun zoomChips(): List<Float> {
        val list = mutableListOf<Float>()
        if (minZoom <= 0.9f) list += 0.5f
        list += 1f
        listOf(2f, 3f, 5f, 10f, 30f, 50f, 100f).forEach { if (it <= maxZoom + 0.05f) list.add(it) }
        if (maxZoom > 1.1f && list.none { it > maxZoom - 0.1f && it < maxZoom + 0.1f }) list.add(maxZoom)
        return list.distinct().sorted()
    }

    fun applyPreset(p: FilmEngine.Preset) {
        presetId = p.id
        presetName = p.name
        film = p.settings
    }

    fun updateFilm(update: FilmSettings) {
        film = update
        presetId = "custom"
        if (presetName != "Custom") presetName = "Custom · $presetName"
    }

    /** Builds the complete Lumora recipe for the current camera state. */
    fun currentConfig(name: String = presetName, description: String = ""): LumoraConfig = LumoraConfig(
        name = name,
        description = description,
        author = "Lumora user",
        device = DeviceInfo(
            model = android.os.Build.MODEL ?: "",
            manufacturer = android.os.Build.MANUFACTURER ?: "",
            cameraId = caps.cameraId,
            lens = caps.lensLabel
        ),
        capture = CaptureSettings(
            isoMode = isoMode,
            iso = if (isoMode == "manual") manualIso else 0,
            shutterMode = shutterMode,
            shutterNs = if (shutterMode == "manual") manualShutterMs * 1_000_000L else 0L,
            ev = (evComp * 6).toInt(),
            wbKelvin = wbKelvin,
            zoom = requestedZoom,
            aspect = aspect,
            flash = flash,
            hdr = hdrMode,
            timerSec = timer
        ),
        film = film
    )

    /**
     * One-tap apply with honest capability checking. Returns what could and
     * could not be applied on this device/camera.
     */
    fun applyProfile(p: ProfileEntity): ApplyReport {
        val applied = mutableListOf<String>()
        val unsupported = mutableListOf<String>()
        val cfg = when (val r = LumoraJson.parse(p.json)) {
            is LumoraJson.Parse.Ok -> r.config
            is LumoraJson.Parse.Err -> return ApplyReport(emptyList(), listOf("Profile is invalid: ${r.reason}"))
        }
        val issues = LumoraJson.validate(cfg)
        issues.forEach { unsupported += it }

        val c = cfg.capture
        evComp = (c.ev / 6f).coerceIn(-2f, 2f)
        applied += "Exposure compensation ${String.format("%+.1f", evComp)} EV"
        wbKelvin = c.wbKelvin.coerceIn(2000, 8000)
        applied += "White balance $wbKelvin K (look approximation)"

        if (c.isoMode == "manual") {
            if (caps.manualSensor) {
                isoMode = "manual"; manualIso = c.iso.coerceIn(50, 6400)
                applied += "Manual ISO $manualIso"
            } else {
                isoMode = "auto"
                unsupported += "Manual ISO — camera does not expose manual sensor control; using auto ISO."
            }
        } else { isoMode = "auto"; applied += "ISO auto" }

        if (c.shutterMode == "manual") {
            if (caps.manualSensor) {
                shutterMode = "manual"; manualShutterMs = (c.shutterNs / 1_000_000L).toInt().coerceIn(1, 500)
                applied += "Manual shutter 1/$manualShutterMs s"
            } else {
                shutterMode = "auto"
                unsupported += "Manual shutter — unsupported; using auto exposure."
            }
        } else { shutterMode = "auto"; applied += "Shutter auto" }

        if (c.zoom <= maxZoom + 0.05f) {
            requestedZoom = c.zoom.coerceAtLeast(1f)
            applied += "Zoom ${zoomLabel()}"
        } else {
            setZoom(maxZoom)
            unsupported += "Requested ${c.zoom}× exceeds this camera's ${trim(maxZoom)}× limit — applied ${zoomLabel()}."
        }

        if (c.aspect in listOf("4:3", "16:9", "1:1", "3:4")) {
            aspect = c.aspect; settings.aspect = c.aspect
            applied += "Aspect ${c.aspect}"
        } else unsupported += "Unknown aspect ratio '${c.aspect}'."

        flash = c.flash.takeIf { it in listOf("off", "auto", "on") } ?: run {
            unsupported += "Flash mode '${c.flash}' unsupported; kept off."; "off"
        }
        if (flash != "off" && !caps.flashAvailable) {
            unsupported += "Flash unavailable on this camera."
            flash = "off"
        } else if (c.flash != "off") applied += "Flash ${c.flash}"

        hdrMode = c.hdr
        applied += "HDR ${c.hdr}"
        timer = c.timerSec.coerceIn(0, 10); settings.timerSec = timer

        film = cfg.film
        presetId = cfg.film.filter
        presetName = cfg.name
        activeProfileName = cfg.name
        applied += "Film look '${cfg.film.filter}' with ${listOfNotNull(
            cfg.film.exposure.takeIf { it != 0f }?.let { "exposure" },
            cfg.film.contrast.takeIf { it != 0f }?.let { "contrast" },
            cfg.film.grain.takeIf { it != 0f }?.let { "grain" },
            cfg.film.bloom.takeIf { it != 0f }?.let { "bloom" }
        ).joinToString(", ").ifBlank { "base tone" }}"

        // Camera-capability checks that are recorded but not applicable
        if (c.isoMode == "manual" && manualIso > 3200) unsupported += "ISO above 3200 may be unavailable at capture time."
        if (cameraHintUnavailable(c, cfg)) unsupported += "RAW capture requested by profile — raw support: ${if (caps.rawSupported) "available" else "unavailable"}."

        return ApplyReport(applied.distinct(), unsupported.distinct())
    }

    private fun cameraHintUnavailable(c: CaptureSettings, cfg: LumoraConfig): Boolean =
        cfg.compatibilityNotes.contains("RAW", ignoreCase = true) || cfg.name.contains("RAW", ignoreCase = true)

    // ── Capture ─────────────────────────────────────────────────────────────

    /**
     * Persists a captured JPEG: reads real EXIF, records the full Lumora recipe
     * and stores relative references. The original file is never modified.
     */
    suspend fun finalizeCapture(ctx: Context, file: File, cameraId: String, lensLabel: String): Long = withContext(Dispatchers.IO) {
        val uri = Uri.fromFile(file)
        val exif = ExifReader.readFile(file.absolutePath)
        val iso = exif?.iso?.toIntOrNull() ?: if (isoMode == "manual") manualIso else 0
        val exposureNs = exif?.shutter?.let { s ->
            when {
                s.contains("/") -> {
                    val (n, d) = s.removeSuffix(" s").split("/")
                    (n.toDoubleOrNull()?.div(d.toDoubleOrNull() ?: 1.0) ?: 0.0).times(1_000_000_000.0).toLong()
                }
                else -> (s.removeSuffix(" s").toDoubleOrNull() ?: 0.0).times(1_000_000_000.0).toLong()
            }
        } ?: 0L

        val recipe = currentConfig(name = presetName).copy(
            device = DeviceInfo(
                model = android.os.Build.MODEL ?: "",
                manufacturer = android.os.Build.MANUFACTURER ?: "",
                cameraId = cameraId,
                lens = lensLabel
            )
        )
        val recipeJson = LumoraJson.encode(recipe)

        val id = app.db.captures().insert(
            CaptureEntity(
                uri = uri.toString(),
                fileName = file.name,
                iso = iso,
                exposureMs = exposureNs / 1_000_000L,
                focalMm = exif?.focalLength?.replace(" mm", "")?.toFloatOrNull() ?: 0f,
                zoomRatio = requestedZoom,
                cameraId = cameraId,
                lensLabel = lensLabel,
                presetId = -1,
                presetName = presetName,
                recipeJson = recipeJson
            )
        )

        // Rendered quick-look preview so the result card shows the actual look
        val bmp = Media.decodeFile(file.absolutePath, 1400)
        var previewUri: Uri? = null
        if (bmp != null) {
            val rendered = FilmEngine.render(bmp, film)
            val previewFile = File(Media.cacheDir(ctx), "preview_$id.jpg")
            runCatching { previewFile.outputStream().use { rendered.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
            previewUri = Uri.fromFile(previewFile)
            rendered.recycle(); bmp.recycle()
        }

        if (settings.saveMediaStore) Media.publishToGallery(ctx, file, file.name)

        withContext(Dispatchers.Main) {
            lastCapture = CaptureSnapshot(id, uri, previewUri, file.name)
            showResult = true
        }
        id
    }

    fun dismissResult() { showResult = false }

    fun consumeNotice(): String? = notice.also { notice = null }
}
