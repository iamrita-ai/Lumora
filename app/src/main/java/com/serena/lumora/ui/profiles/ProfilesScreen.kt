package com.serena.lumora.ui.profiles

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.config.FilmSettings
import com.serena.lumora.data.config.LumoraConfig
import com.serena.lumora.data.config.LumoraJson
import com.serena.lumora.data.db.ProfileEntity
import com.serena.lumora.data.film.FilmEngine
import com.serena.lumora.data.media.Media
import com.serena.lumora.ui.components.EditorialHeader
import com.serena.lumora.ui.components.EmptyState
import com.serena.lumora.ui.components.Hairline
import com.serena.lumora.ui.components.LumoraLabel
import com.serena.lumora.ui.components.Pill
import com.serena.lumora.ui.theme.Bone
import com.serena.lumora.ui.theme.BoneDim
import com.serena.lumora.ui.theme.Gold
import com.serena.lumora.ui.theme.Ink
import com.serena.lumora.ui.theme.InkSoft
import com.serena.lumora.ui.theme.Line
import com.serena.lumora.ui.theme.LumoraType
import com.serena.lumora.ui.theme.Rust
import com.serena.lumora.ui.theme.Sage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ImportPreview {
    data class Lumora(val config: LumoraConfig, val raw: String) : ImportPreview
    data class Lmc(val raw: String, val report: com.serena.lumora.data.config.Lmc.ImportPreview, val validation: Pair<Boolean, String>) : ImportPreview
}

@Composable
fun ProfilesScreen(initialProfileId: Long, onConsumedInitial: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as LumoraApplication
    val scope = rememberCoroutineScope()

    var profiles by remember { mutableStateOf<List<ProfileEntity>>(emptyList()) }
    var open by remember { mutableStateOf<ProfileEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<ImportPreview?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { app.db.profiles().all().collectLatest { profiles = it } }

    LaunchedEffect(initialProfileId) {
        if (initialProfileId > 0) {
            profiles.firstOrNull { it.id == initialProfileId }?.let { open = it }
            onConsumedInitial()
        }
    }

    val lumoraImporter = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
                } ?: run {
                    notice = "Unable to read the selected file."
                    return@launch
                }
                when (val r = LumoraJson.parse(text)) {
                    is LumoraJson.Parse.Ok -> importPreview = ImportPreview.Lumora(r.config, text)
                    is LumoraJson.Parse.Err -> {
                        // try LMC XML detection
                        if (com.serena.lumora.data.config.Lmc.looksLikeLmcXml(text)) {
                            val (ok, msg) = com.serena.lumora.data.config.Lmc.validateXml(text)
                            importPreview = ImportPreview.Lmc(text, com.serena.lumora.data.config.Lmc.previewImport(text), ok to msg)
                        } else {
                            notice = r.reason
                        }
                    }
                }
            }
        }
    }

    val xmlImporter = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
                }
                if (text != null) {
                    val (ok, msg) = com.serena.lumora.data.config.Lmc.validateXml(text)
                    importPreview = ImportPreview.Lmc(text, com.serena.lumora.data.config.Lmc.previewImport(text), ok to msg)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
            EditorialHeader(
                kicker = "CAMERA CONFIGURATIONS",
                title = "Profiles",
                subtitle = "Your camera recipes — exportable, shareable, and yours.",
                trailing = { Pill("+ NEW", color = Gold, onClick = { creating = true }) }
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Pill("IMPORT .json / .xml", color = Gold, onClick = { lumoraImporter.launch("*/*") })
        }

        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
            if (profiles.isEmpty()) {
                item {
                    EmptyState(
                        "No configurations yet",
                        "Create your first camera recipe from the camera's settings or from any photograph's EXIF.",
                        "+ NEW CONFIGURATION", { creating = true }
                    )
                }
            }
            items(profiles, key = { it.id }) { p ->
                ProfileCard(
                    profile = p,
                    onOpen = { open = p },
                    onFav = {
                        scope.launch { app.db.profiles().setFavorite(p.id, !p.favorite) }
                    }
                )
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    open?.let { p ->
        ProfileDetail(
            profile = p,
            onClose = { open = null },
            onApply = { report ->
                notice = buildString {
                    append("APPLIED to camera.\n\n✓ ")
                    append(report.applied.joinToString("\n✓ ").ifBlank { "Base settings" })
                    if (report.unsupported.isNotEmpty()) {
                        append("\n\nNOT APPLIED on this device:\n— ")
                        append(report.unsupported.joinToString("\n— "))
                    }
                }
            },
            onDelete = {
                scope.launch {
                    withContext(Dispatchers.IO) { app.db.profiles().delete(p) }
                    open = null
                }
            },
            onDuplicate = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        app.db.profiles().insert(
                            p.copy(
                                id = 0, name = "${p.name} copy", builtIn = false,
                                createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                    open = null
                }
            }
        )
    }

    if (creating) {
        CreateProfileSheet(
            onClose = { creating = false },
            onSave = { name, desc, film, ev, wb, zoom ->
                scope.launch {
                    val cfg = LumoraConfig(
                        name = name,
                        description = desc,
                        author = "Lumora user",
                        device = com.serena.lumora.data.config.DeviceInfo(
                            model = android.os.Build.MODEL ?: "",
                            manufacturer = android.os.Build.MANUFACTURER ?: ""
                        ),
                        capture = com.serena.lumora.data.config.CaptureSettings(
                            ev = (ev * 6).toInt(), wbKelvin = wb, zoom = zoom
                        ),
                        film = film
                    )
                    withContext(Dispatchers.IO) {
                        app.db.profiles().insert(
                            ProfileEntity(
                                name = name,
                                description = desc,
                                json = LumoraJson.encode(cfg),
                                builtIn = false,
                                source = "lumora",
                                deviceModel = android.os.Build.MODEL ?: ""
                            )
                        )
                    }
                    creating = false
                }
            }
        )
    }

    importPreview?.let { preview ->
        ImportSheet(
            preview = preview,
            existingNames = profiles.map { it.name },
            onClose = { importPreview = null },
            onImport = { preview2 ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        when (preview2) {
                            is ImportPreview.Lumora -> {
                                val cfg = preview2.config
                                val baseName = cfg.name
                                var name = baseName
                                var i = 2
                                while (profiles.any { it.name == name }) name = "$baseName (${i++})"
                                app.db.profiles().insert(
                                    ProfileEntity(
                                        name = name,
                                        description = cfg.description,
                                        author = cfg.author,
                                        json = LumoraJson.encode(cfg.copy(name = name)),
                                        builtIn = false,
                                        source = "lumora",
                                        deviceModel = cfg.device.model
                                    )
                                )
                            }
                            is ImportPreview.Lmc -> {
                                // Store the original XML reference-only profile — never pretend it is a Lumora config
                                val suggested = preview2.report.suggestedName
                                var name = "$suggested (LMC import)"
                                var i = 2
                                while (profiles.any { it.name == name }) name = "$suggested (LMC import ${i++})"
                                val cfg = LumoraConfig(
                                    name = name,
                                    description = "Imported LMC XML — reference only. Lumora extracts only validated values; the XML itself must be applied in LMC.",
                                    author = "LMC import",
                                    compatibilityNotes = preview2.report.warnings.joinToString(" "),
                                    film = FilmSettings()
                                )
                                app.db.profiles().insert(
                                    ProfileEntity(
                                        name = name,
                                        description = cfg.description,
                                        json = LumoraJson.encode(cfg),
                                        builtIn = false,
                                        source = "lmc-import",
                                        deviceModel = "LMC-targeted"
                                    )
                                )
                            }
                        }
                    }
                    importPreview = null
                }
            }
        )
    }

    notice?.let { n ->
        Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .padding(22.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF17170F))
                    .border(1.dp, Line, RoundedCornerShape(18.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                LumoraLabel("RESULT")
                Spacer(Modifier.height(8.dp))
                Text(n, style = LumoraType.body.copy(color = Bone))
                Spacer(Modifier.height(14.dp))
                Pill("CLOSE", color = Gold, filled = true, onClick = { notice = null })
            }
        }
    }
}

@Composable
private fun ProfileCard(profile: ProfileEntity, onOpen: () -> Unit, onFav: () -> Unit) {
    val preset = FilmEngine.presetById(
        (LumoraJson.parse(profile.json) as? LumoraJson.Parse.Ok)?.config?.film?.filter
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(InkSoft)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .clickable { onOpen() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(52.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Color(preset.swatch.first), Color(preset.swatch.second))))
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(profile.name, style = LumoraType.heading, maxLines = 1)
                if (profile.builtIn) {
                    Spacer(Modifier.width(6.dp))
                    Pill("STARTER", color = Gold, small = true)
                }
                if (profile.source == "lmc-import") {
                    Spacer(Modifier.width(6.dp))
                    Pill("LMC XML", color = Rust, small = true)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                profile.description.ifBlank { "Custom configuration" },
                style = LumoraType.micro, color = BoneDim, maxLines = 2
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "${profile.deviceModel.ifBlank { "Any Android" }} · ${profile.author}",
                style = LumoraType.micro.copy(fontSize = 7.5.sp), color = BoneDim
            )
        }
        IconButton(onClick = onFav) {
            Icon(
                if (profile.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                "Favourite", tint = if (profile.favorite) Gold else Line
            )
        }
    }
}

@Composable
private fun ProfileDetail(
    profile: ProfileEntity,
    onClose: () -> Unit,
    onApply: (com.serena.lumora.ui.camera.ApplyReport) -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit
) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as LumoraApplication
    val scope = rememberCoroutineScope()
    val parsed = LumoraJson.parse(profile.json)
    val cfg = (parsed as? LumoraJson.Parse.Ok)?.config
    var showJson by remember { mutableStateOf(false) }
    var showLmc by remember { mutableStateOf(false) }
    var lmcReport by remember { mutableStateOf<List<com.serena.lumora.data.config.Lmc.MappedRow>?>(null) }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(
                Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "Back", tint = Bone) }
                Column(Modifier.weight(1f)) {
                    LumoraLabel("CONFIGURATION")
                    Text(profile.name, style = LumoraType.heading)
                }
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete", tint = Rust) }
            }
            Column(Modifier.padding(horizontal = 18.dp)) {
                if (cfg == null) {
                    Text(
                        (parsed as? LumoraJson.Parse.Err)?.reason ?: "Unreadable configuration.",
                        style = LumoraType.body, color = Rust
                    )
                    return@Column
                }
                Text(cfg.description.ifBlank { "No description" }, style = LumoraType.body)
                Spacer(Modifier.height(8.dp))
                KeyValues(
                    listOf(
                        "Author" to cfg.author,
                        "Device" to cfg.device.model.ifBlank { "any Android" },
                        "Lens" to cfg.device.lens.ifBlank { "—" },
                        "Schema" to "${cfg.schema} v${cfg.version}",
                        "Created" to java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(java.util.Date(cfg.createdAt))
                    )
                )
                Spacer(Modifier.height(12.dp))
                LumoraLabel("CAPTURE")
                Spacer(Modifier.height(4.dp))
                KeyValues(
                    listOf(
                        "ISO" to if (cfg.capture.isoMode == "manual") "${cfg.capture.iso}" else "auto",
                        "Shutter" to if (cfg.capture.shutterMode == "manual") "1/${cfg.capture.shutterNs / 1_000_000} s" else "auto",
                        "EV" to String.format("%+.2f", cfg.capture.ev / 6f),
                        "White balance" to "${cfg.capture.wbKelvin} K",
                        "Zoom" to "${cfg.capture.zoom}×",
                        "Aspect" to cfg.capture.aspect,
                        "HDR" to cfg.capture.hdr
                    )
                )
                Spacer(Modifier.height(12.dp))
                LumoraLabel("FILM")
                Spacer(Modifier.height(4.dp))
                KeyValues(
                    listOf(
                        "Filter" to cfg.film.filter,
                        "Exposure" to String.format("%+.2f", cfg.film.exposure),
                        "Contrast" to String.format("%+.2f", cfg.film.contrast),
                        "Saturation" to String.format("%+.2f", cfg.film.saturation),
                        "Warmth" to String.format("%+.2f", cfg.film.warmth),
                        "Fade" to String.format("%.2f", cfg.film.fade),
                        "Grain" to String.format("%.2f", cfg.film.grain),
                        "Bloom" to String.format("%.2f", cfg.film.bloom)
                    )
                )
                if (cfg.compatibilityNotes.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    LumoraLabel("NOTES")
                    Spacer(Modifier.height(4.dp))
                    Text(cfg.compatibilityNotes, style = LumoraType.body)
                }

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("APPLY TO CAMERA", color = Gold, filled = true, onClick = {
                        onApply(app.cameraVm.applyProfile(profile))
                    })
                    Pill("DUPLICATE", color = Bone, onClick = onDuplicate)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("EXPORT .lumora.json", color = Sage, onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                val file = File(Media.cacheDir(ctx), exportName(profile.name, "lumora.json"))
                                file.writeText(LumoraJson.encode(cfg))
                                Media.shareFile(ctx, file, "application/json", "Share Lumora configuration")
                            }
                        }
                    })
                    Pill("EXPORT LMC XML", color = Bone, onClick = {
                        lmcReport = com.serena.lumora.data.config.Lmc.mappingReport(cfg)
                        showLmc = true
                    })
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (showJson) "HIDE JSON" else "VIEW JSON", color = BoneDim, onClick = { showJson = !showJson })
                }
                if (showJson) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        LumoraJson.encode(cfg),
                        style = LumoraType.micro.copy(fontSize = 8.5.sp, color = BoneDim),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF12120E))
                            .padding(12.dp)
                    )
                }
                Spacer(Modifier.height(100.dp))
            }
        }
    }

    if (showLmc && lmcReport != null) {
        LmcExportSheet(
            cfg = cfg!!,
            report = lmcReport!!,
            onClose = { showLmc = false }
        )
    }
}

private fun exportName(name: String, ext: String): String {
    val safe = name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '_').ifBlank { "Lumora_Profile" }
    return "Serena_${safe}.$ext"
}

@Composable
private fun LmcExportSheet(cfg: LumoraConfig, report: List<com.serena.lumora.data.config.Lmc.MappedRow>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val xml = remember { com.serena.lumora.data.config.Lmc.exportXml(cfg, android.os.Build.MODEL ?: "") }
    val validation = remember { com.serena.lumora.data.config.Lmc.validateXml(xml) }
    var confirm by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.97f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .padding(18.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF17170F))
                .border(1.dp, Line, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            LumoraLabel("LMC 8.4 XML EXPORT")
            Spacer(Modifier.height(6.dp))
            Text("Partial, validated export", style = LumoraType.title.copy(fontSize = 22.sp))
            Spacer(Modifier.height(6.dp))
            Text(
                "Lumora maps only the parameters below whose meaning is verified. Everything else stays Lumora-native. " +
                    "A Lumora configuration is NOT renamed into an XML — this is a generated, documented partial export.",
                style = LumoraType.body
            )
            Spacer(Modifier.height(10.dp))
            report.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (row.mapped) "✓" else "—", style = LumoraType.heading, color = if (row.mapped) Sage else Rust)
                    Spacer(Modifier.width(8.dp))
                    Text(row.lumora, style = LumoraType.body.copy(fontSize = 12.sp), color = Bone, modifier = Modifier.weight(1f))
                    Text(if (row.mapped) row.value else "not mapped", style = LumoraType.micro, color = if (row.mapped) Gold else BoneDim)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "XML validation: ${if (validation.first) "✓ ${validation.second}" else "✗ ${validation.second}"}",
                style = LumoraType.micro, color = if (validation.first) Sage else Rust
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("CANCEL", color = Bone, onClick = onClose)
                Pill("EXPORT XML FILE", color = Gold, filled = true, onClick = {
                    if (!confirm) confirm = true else scope.launch {
                        withContext(Dispatchers.IO) {
                            val file = File(Media.cacheDir(ctx), exportName(cfg.name, "lmc.xml"))
                            file.writeText(xml)
                            Media.shareFile(ctx, file, "text/xml", "Share partial LMC XML")
                        }
                        onClose()
                    }
                })
            }
            if (confirm) {
                Spacer(Modifier.height(8.dp))
                Text("Tap again to confirm: this XML contains only the mapped subset and is tagged as partial.", style = LumoraType.micro, color = Rust)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Tip: import the file manually into LMC 8.4 → Settings → Configs. Lumora cannot guarantee LMC behaviour with this partial file.",
                style = LumoraType.micro, color = BoneDim
            )
        }
    }
}

@Composable
private fun CreateProfileSheet(
    onClose: () -> Unit,
    onSave: (String, String, FilmSettings, Float, Int, Float) -> Unit
) {
    var name by remember { mutableStateOf("My configuration") }
    var desc by remember { mutableStateOf("") }
    var presetId by remember { mutableStateOf("none") }
    var ev by remember { mutableStateOf(0f) }
    var wb by remember { mutableStateOf(5200f) }
    var zoom by remember { mutableStateOf(1f) }

    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.97f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF17170F))
                .border(1.dp, Line, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            LumoraLabel("NEW CONFIGURATION")
            Spacer(Modifier.height(6.dp))
            Text("Build a camera recipe", style = LumoraType.title.copy(fontSize = 22.sp))
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Name", color = BoneDim) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = desc, onValueChange = { desc = it },
                label = { Text("Description", color = BoneDim) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors()
            )
            Spacer(Modifier.height(12.dp))
            LumoraLabel("START FROM A FILM LOOK")
            Spacer(Modifier.height(6.dp))
            FilmEngine.presets.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { p ->
                        val sel = presetId == p.id
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) Gold.copy(alpha = 0.14f) else Color.Transparent)
                                .border(1.dp, if (sel) Gold else Line, RoundedCornerShape(10.dp))
                                .clickable { presetId = p.id }
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.width(18.dp).height(18.dp).clip(RoundedCornerShape(5.dp))
                                        .background(Brush.linearGradient(listOf(Color(p.swatch.first), Color(p.swatch.second))))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(p.name, style = LumoraType.micro, color = if (sel) Gold else Bone, maxLines = 1)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            SliderRow("Exposure compensation", String.format("%+.1f EV", ev), ev, -2f, 2f) { ev = it }
            SliderRow("White balance", "${wb.toInt()} K", wb, 2000f, 8000f) { wb = it }
            SliderRow("Preferred zoom", "${zoom.toInt()}×", zoom, 1f, 10f) { zoom = it }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("CANCEL", color = Bone, onClick = onClose)
                Pill("SAVE CONFIGURATION", color = Gold, filled = true, onClick = {
                    onSave(name.ifBlank { "My configuration" }, desc, FilmEngine.presetById(presetId).settings, ev, wb.toInt(), zoom)
                })
            }
        }
    }
}

@Composable
private fun SliderRow(label: String, valueLabel: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = LumoraType.body.copy(fontSize = 12.sp), color = BoneDim)
            Spacer(Modifier.weight(1f))
            Text(valueLabel, style = LumoraType.micro, color = Gold)
        }
        androidx.compose.material3.Slider(
            value = value, onValueChange = onChange, valueRange = min..max,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = com.serena.lumora.ui.theme.LineStrong
            ),
            modifier = Modifier.height(24.dp)
        )
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Gold,
    unfocusedBorderColor = com.serena.lumora.ui.theme.LineStrong,
    focusedTextColor = Bone,
    unfocusedTextColor = Bone
)

@Composable
private fun KeyValues(rows: List<Pair<String, String>>) {
    rows.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 1.5.dp)) {
            Text(k, style = LumoraType.body.copy(fontSize = 12.sp), color = BoneDim, modifier = Modifier.width(110.dp))
            Text(v, style = LumoraType.body.copy(fontSize = 12.sp), color = Bone)
        }
    }
}

@Composable
private fun ImportSheet(
    preview: ImportPreview,
    existingNames: List<String>,
    onClose: () -> Unit,
    onImport: (ImportPreview) -> Unit
) {
    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.97f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF17170F))
                .border(1.dp, Line, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            when (preview) {
                is ImportPreview.Lumora -> {
                    val cfg = preview.config
                    LumoraLabel("VALID LUMORA CONFIGURATION")
                    Spacer(Modifier.height(6.dp))
                    Text(cfg.name, style = LumoraType.title.copy(fontSize = 22.sp))
                    Spacer(Modifier.height(6.dp))
                    Text(cfg.description.ifBlank { "No description" }, style = LumoraType.body)
                    Spacer(Modifier.height(10.dp))
                    KeyValues(
                        listOf(
                            "Schema" to "${cfg.schema} v${cfg.version}",
                            "Device" to cfg.device.model.ifBlank { "any" },
                            "Film" to cfg.film.filter,
                            "Zoom" to "${cfg.capture.zoom}×"
                        )
                    )
                    val dup = existingNames.contains(cfg.name)
                    if (dup) {
                        Spacer(Modifier.height(8.dp))
                        Text("A profile with this name already exists — it will be imported with a numbered suffix.", style = LumoraType.micro, color = Gold)
                    }
                    val issues = LumoraJson.validate(cfg)
                    if (issues.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Validation warnings: ${issues.joinToString(" ")}", style = LumoraType.micro, color = Rust)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("CANCEL", color = Bone, onClick = onClose)
                        Pill("IMPORT PROFILE", color = Gold, filled = true, onClick = { onImport(preview) })
                    }
                }
                is ImportPreview.Lmc -> {
                    LumoraLabel("LMC / GCAM XML")
                    Spacer(Modifier.height(6.dp))
                    Text("Reference import only", style = LumoraType.title.copy(fontSize = 22.sp))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Detected: ${preview.report.suggestedName}. XML validation ${if (preview.validation.first) "passed" else "failed"} — ${preview.validation.second}",
                        style = LumoraType.body
                    )
                    Spacer(Modifier.height(10.dp))
                    if (preview.report.mapped.isEmpty()) {
                        Text("No validated Lumora mappings found in this XML.", style = LumoraType.body, color = Rust)
                    } else {
                        preview.report.mapped.forEach { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text("✓", style = LumoraType.heading, color = Sage)
                                Spacer(Modifier.width(8.dp))
                                Text(m.lumora, style = LumoraType.body.copy(fontSize = 12.sp), color = Bone, modifier = Modifier.weight(1f))
                                Text(m.value, style = LumoraType.micro, color = Gold)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    preview.report.warnings.forEach {
                        Text("— $it", style = LumoraType.micro, color = BoneDim)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("CANCEL", color = Bone, onClick = onClose)
                        Pill("STORE AS REFERENCE", color = Gold, filled = true, onClick = { onImport(preview) })
                    }
                }
            }
        }
    }
}
