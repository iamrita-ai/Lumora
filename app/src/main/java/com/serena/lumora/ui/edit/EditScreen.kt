package com.serena.lumora.ui.edit

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.config.FilmSettings
import com.serena.lumora.data.config.LumoraJson
import com.serena.lumora.data.film.FilmEngine
import com.serena.lumora.data.media.Media
import com.serena.lumora.ui.components.LumoraLabel
import com.serena.lumora.ui.components.Pill
import com.serena.lumora.ui.theme.Bone
import com.serena.lumora.ui.theme.BoneDim
import com.serena.lumora.ui.theme.Gold
import com.serena.lumora.ui.theme.Ink
import com.serena.lumora.ui.theme.Line
import com.serena.lumora.ui.theme.LineStrong
import com.serena.lumora.ui.theme.LumoraType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun EditRoute(uri: Uri, captureId: Long, onClose: () -> Unit) {
    EditScreen(uri = uri, captureId = captureId, onClose = onClose, onSaved = onClose)
}

private data class EditStep(val settings: FilmSettings, val label: String)

@Composable
private fun EditScreen(uri: Uri, captureId: Long, onClose: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as LumoraApplication
    val scope = rememberCoroutineScope()

    var base by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var settings by remember { mutableStateOf(FilmSettings()) }
    var showOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var frameLabel by remember { mutableStateOf("Original capture") }

    val undoStack = remember { mutableStateListOf<EditStep>() }
    val redoStack = remember { mutableStateListOf<EditStep>() }

    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) { Media.decodeScaled(ctx, uri, 1080) }
        base = b
        val cap = captureId.takeIf { it > 0 }?.let { withContext(Dispatchers.IO) { app.db.captures().byId(it) } }
        cap?.recipeJson?.takeIf { it.isNotBlank() }?.let { json ->
            when (val r = LumoraJson.parse(json)) {
                is LumoraJson.Parse.Ok -> {
                    settings = r.config.film
                    frameLabel = r.config.name
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(base, settings) {
        val b = base ?: return@LaunchedEffect
        delay(55)
        preview = withContext(Dispatchers.Default) { runCatching { FilmEngine.render(b, settings) }.getOrNull() }
    }

    fun push(next: FilmSettings) {
        if (undoStack.size > 40) undoStack.removeAt(0)
        undoStack.add(EditStep(settings, "adjust"))
        redoStack.clear()
        settings = next
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.ArrowBack, "Back", tint = Bone) }
                Column(Modifier.weight(1f)) {
                    Text("FILM LAB", style = LumoraType.label)
                    Text(frameLabel, style = LumoraType.micro, color = BoneDim)
                }
                IconButton(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            redoStack.add(EditStep(settings, "redo"))
                            settings = undoStack.removeAt(undoStack.lastIndex).settings
                        }
                    },
                    enabled = undoStack.isNotEmpty()
                ) { Icon(Icons.Filled.Refresh, "Undo", tint = if (undoStack.isNotEmpty()) Bone else LineStrong) }
                IconButton(
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            undoStack.add(EditStep(settings, "undo"))
                            settings = redoStack.removeAt(redoStack.lastIndex).settings
                        }
                    },
                    enabled = redoStack.isNotEmpty()
                ) { Icon(Icons.Filled.Refresh, "Redo", tint = if (redoStack.isNotEmpty()) Bone else LineStrong) }
                IconButton(onClick = { saving = true }) {
                    Icon(Icons.Filled.Check, "Export", tint = Gold)
                }
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val shown = if (showOriginal) base else (preview ?: base)
                shown?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "Editing canvas",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onPress = {
                                    showOriginal = true
                                    tryAwaitRelease()
                                    showOriginal = false
                                })
                            }
                    )
                }
                if (base == null) {
                    Text("Developing preview…", style = LumoraType.body, color = BoneDim)
                }
                Box(
                    Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(8.dp))
                        .background(Ink.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(if (showOriginal) "ORIGINAL" else "LOOK · ${settings.filter}", style = LumoraType.micro, color = Gold)
                }
                Text(
                    "HOLD TO COMPARE",
                    style = LumoraType.micro, color = BoneDim,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                )
            }

            LumoraLabel("FILM PRESETS", Modifier.padding(start = 16.dp, top = 6.dp))
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(FilmEngine.presets) { p ->
                    val sel = settings.filter == p.id
                    Column(
                        Modifier
                            .width(92.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, if (sel) Gold else Line, RoundedCornerShape(12.dp))
                            .clickable { push(p.settings) }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Brush.linearGradient(listOf(Color(p.swatch.first), Color(p.swatch.second))))
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            p.name,
                            style = LumoraType.micro,
                            color = if (sel) Gold else Bone,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(Color(0xFF14140F))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                AdjustSlider("Exposure", settings.exposure, -1f, 1f) { settings = settings.copy(exposure = it) }
                AdjustSlider("Contrast", settings.contrast, -1f, 1f) { settings = settings.copy(contrast = it) }
                AdjustSlider("Saturation", settings.saturation, -1f, 1f) { settings = settings.copy(saturation = it) }
                AdjustSlider("Warmth", settings.warmth, -1f, 1f) { settings = settings.copy(warmth = it) }
                AdjustSlider("Fade", settings.fade, 0f, 1f) { settings = settings.copy(fade = it) }
                AdjustSlider("Vignette", settings.vignette, 0f, 1f) { settings = settings.copy(vignette = it) }
                AdjustSlider("Grain", settings.grain, 0f, 1f) { settings = settings.copy(grain = it) }
                AdjustSlider("Bloom / halation", settings.bloom, 0f, 1f) { settings = settings.copy(bloom = it) }
                AdjustSlider("Clarity", settings.sharpen, 0f, 1f) { settings = settings.copy(sharpen = it) }
                Spacer(Modifier.height(20.dp))
            }
        }

        if (saving) {
            ExportOverlay(settings = settings, baseBmp = base, onDismiss = { saving = false }, onDone = onSaved)
        }
    }
}

@Composable
private fun AdjustSlider(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = LumoraType.heading.copy(fontSize = 13.sp))
            Spacer(Modifier.weight(1f))
            Text(String.format("%+.2f", value), style = LumoraType.micro, color = Gold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = min..max,
            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = LineStrong),
            modifier = Modifier.height(24.dp)
        )
    }
}

@Composable
private fun ExportOverlay(settings: FilmSettings, baseBmp: Bitmap?, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember {
        mutableStateOf("Lumora " + java.text.SimpleDateFormat("d MMM HH.mm", java.util.Locale.US).format(java.util.Date()))
    }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.96f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF17170F))
                .border(1.dp, Line, RoundedCornerShape(20.dp))
                .padding(20.dp)
        ) {
            LumoraLabel("EXPORT")
            Spacer(Modifier.height(8.dp))
            Text("High-resolution export", style = LumoraType.title.copy(fontSize = 22.sp))
            Spacer(Modifier.height(6.dp))
            Text(
                "The original is never modified. This look is baked into a new JPEG, saved to Lumora storage and published to your gallery.",
                style = LumoraType.body
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("File name", color = BoneDim) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold,
                    unfocusedBorderColor = LineStrong,
                    focusedTextColor = Bone,
                    unfocusedTextColor = Bone
                )
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("CANCEL", color = Bone, onClick = onDismiss)
                Pill(if (working) "EXPORTING…" else "EXPORT JPEG", color = Gold, filled = true, onClick = {
                    if (!working) {
                        val b = baseBmp
                        if (b == null) {
                            status = "Image still loading."
                        } else {
                            working = true
                            scope.launch {
                                status = "Rendering full look…"
                                val result = withContext(Dispatchers.Default) { runCatching { FilmEngine.render(b, settings) }.getOrNull() }
                                if (result == null) {
                                    status = "Could not render the image."
                                    working = false
                                    return@launch
                                }
                                status = "Writing JPEG…"
                                val safe = name.replace(Regex("[^A-Za-z0-9 _.-]"), "_").ifBlank { "Lumora export" }
                                val file = File(Media.capturesDir(ctx), "EXPORT_${System.currentTimeMillis()}_$safe.jpg")
                                runCatching { file.outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, 95, it) } }
                                result.recycle()
                                Media.publishToGallery(ctx, file, file.name)
                                status = "Saved · ${file.name}"
                                working = false
                                delay(500)
                                onDone()
                            }
                        }
                    }
                })
            }
            status?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = LumoraType.micro, color = Gold)
            }
        }
    }
}
