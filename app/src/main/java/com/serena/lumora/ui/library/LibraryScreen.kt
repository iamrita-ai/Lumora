package com.serena.lumora.ui.library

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.serena.lumora.LumoraApplication
import com.serena.lumora.data.config.LumoraConfig
import com.serena.lumora.data.config.LumoraJson
import com.serena.lumora.data.db.CaptureEntity
import com.serena.lumora.data.db.ProfileEntity
import com.serena.lumora.data.exif.ExifReader
import com.serena.lumora.data.exif.ExifReport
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
import com.serena.lumora.ui.theme.LineStrong
import com.serena.lumora.ui.theme.LumoraType
import com.serena.lumora.ui.theme.Rust
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun LibraryScreen(onEdit: (Uri, Long) -> Unit, onNewShot: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as LumoraApplication
    val scope = rememberCoroutineScope()

    var captures by remember { mutableStateOf<List<CaptureEntity>>(emptyList()) }
    var filterFav by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CaptureEntity?>(null) }
    var importedExif by remember { mutableStateOf<Pair<Uri, ExifReport>?>(null) }

    LaunchedEffect(Unit) {
        app.db.captures().all().collectLatest { list -> captures = list }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val copy = withContext(Dispatchers.IO) { Media.importToStorage(ctx, uri) }
                if (copy != null) {
                    val exif = withContext(Dispatchers.IO) { ExifReader.read(ctx, Uri.fromFile(copy)) }
                    if (exif != null) {
                        importedExif = Uri.fromFile(copy) to exif
                    } else {
                        val id = withContext(Dispatchers.IO) {
                            app.db.captures().insert(
                                CaptureEntity(
                                    uri = Uri.fromFile(copy).toString(),
                                    fileName = copy.name,
                                    presetName = "Imported"
                                )
                            )
                        }
                        onEdit(Uri.fromFile(copy), id)
                    }
                }
            }
        }
    }

    val shown = if (filterFav) captures.filter { it.favorite } else captures

    Column(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
            EditorialHeader(
                kicker = "PHOTO LIBRARY",
                title = "Your frames",
                subtitle = "${captures.size} photographs · originals preserved untouched",
                trailing = {
                    Pill("IMPORT", color = Gold, onClick = { importer.launch("image/*") })
                }
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Pill("ALL · ${captures.size}", color = if (!filterFav) Gold else BoneDim, filled = !filterFav, onClick = { filterFav = false })
            Pill("FAVOURITES · ${captures.count { it.favorite }}", color = if (filterFav) Gold else BoneDim, filled = filterFav, onClick = { filterFav = true })
        }

        if (shown.isEmpty()) {
            EmptyState(
                "No photographs yet",
                "Frames you capture with Lumora appear here with the complete recipe that made them. You can also import a photograph to extract its EXIF settings.",
                "OPEN CAMERA", onNewShot
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 3.dp, vertical = 3.dp)
            ) {
                items(shown, key = { it.id }) { c ->
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .background(InkSoft)
                            .clickable { selected = c }
                    ) {
                        AsyncImage(
                            model = c.uri,
                            contentDescription = c.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (c.favorite) {
                            Icon(
                                Icons.Filled.Favorite, null, tint = Gold,
                                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).width(15.dp)
                            )
                        }
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(4.dp)
                                .clip(RoundedCornerShape(5.dp)).background(Ink.copy(alpha = 0.6f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(c.presetName.ifBlank { "Lumora" }, style = LumoraType.micro.copy(fontSize = 6.5.sp), color = Bone)
                        }
                    }
                }
            }
        }
    }

    selected?.let { c ->
        CaptureDetail(
            capture = c,
            onClose = { selected = null },
            onEdit = { selected = null; onEdit(Uri.parse(c.uri), c.id) },
            onToggleFav = {
                scope.launch {
                    app.db.captures().setFavorite(c.id, !c.favorite)
                    selected = c.copy(favorite = !c.favorite)
                }
            },
            onDelete = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { File(Uri.parse(c.uri).path ?: "").delete() }
                        app.db.captures().delete(c)
                    }
                    selected = null
                }
            }
        )
    }

    importedExif?.let { (uri, exif) ->
        ExternalExifSheet(
            uri = uri, exif = exif,
            onClose = { importedExif = null },
            onCreateConfig = { name, note ->
                scope.launch {
                    val cfg = buildConfigFromExif(exif, name, note)
                    withContext(Dispatchers.IO) {
                        app.db.profiles().insert(
                            ProfileEntity(
                                name = name,
                                description = note,
                                json = LumoraJson.encode(cfg),
                                builtIn = false,
                                source = "exif",
                                deviceModel = exif.model ?: "",
                                previewUri = uri.toString()
                            )
                        )
                        app.db.captures().insert(
                            CaptureEntity(uri = uri.toString(), fileName = "imported_${System.currentTimeMillis()}.jpg", presetName = "Imported")
                        )
                    }
                    importedExif = null
                }
            }
        )
    }
}

private fun buildConfigFromExif(exif: ExifReport, name: String, note: String): LumoraConfig =
    LumoraConfig(
        name = name,
        description = note.ifBlank { "Created from EXIF of an imported photograph. Missing values use Lumora defaults." },
        author = "Lumora user",
        device = com.serena.lumora.data.config.DeviceInfo(
            model = exif.model ?: "",
            manufacturer = exif.make ?: "",
            lens = exif.lens ?: ""
        ),
        capture = com.serena.lumora.data.config.CaptureSettings(
            isoMode = if (exif.iso != null) "manual" else "auto",
            iso = exif.iso?.toIntOrNull() ?: 0,
            ev = 0
        ),
        compatibilityNotes = "Derived from available EXIF only (${exif.found}/${exif.total} fields). Processing parameters of the original camera app cannot be recovered from an exported JPEG."
    )

@Composable
private fun CaptureDetail(
    capture: CaptureEntity,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    onToggleFav: () -> Unit,
    onDelete: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var exif by remember { mutableStateOf<ExifReport?>(null) }
    var showRecipe by remember { mutableStateOf(false) }

    LaunchedEffect(capture.id) {
        exif = withContext(Dispatchers.IO) {
            runCatching { ExifReader.read(ctx, Uri.parse(capture.uri)) }.getOrNull()
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(380.dp).background(Color.Black)) {
                AsyncImage(
                    model = capture.uri,
                    contentDescription = "Photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(onClick = onClose, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
                    Icon(Icons.Filled.Close, "Close", tint = Bone)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Pill("EDIT IN FILM LAB", color = Gold, filled = true, onClick = onEdit)
                IconButton(onClick = onToggleFav) {
                    Icon(
                        if (capture.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        "Favourite", tint = if (capture.favorite) Gold else Bone
                    )
                }
                IconButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        File(Uri.parse(capture.uri).path ?: return@launch).takeIf { it.exists() }?.let { f ->
                            Media.shareFile(ctx, f, "image/jpeg")
                        }
                    }
                }) { Icon(Icons.Filled.Share, "Share", tint = Bone) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete", tint = Rust) }
            }
            Hairline(Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(10.dp))
            Column(Modifier.padding(horizontal = 18.dp)) {
                LumoraLabel("CAPTURE RECIPE")
                Spacer(Modifier.height(4.dp))
                Text(capture.presetName.ifBlank { "Original" }, style = LumoraType.title.copy(fontSize = 22.sp))
                Spacer(Modifier.height(8.dp))
                RecipeRow("File", capture.fileName)
                RecipeRow("Zoom", if (capture.zoomRatio > 0) "${capture.zoomRatio}×" else "—")
                RecipeRow("ISO", if (capture.iso > 0) "${capture.iso}" else "Not recorded")
                RecipeRow("Shutter", if (capture.exposureMs > 0) "1/${capture.exposureMs} s" else "Not recorded")
                RecipeRow("Focal", if (capture.focalMm > 0) "${capture.focalMm} mm" else "Not recorded")
                RecipeRow("Lens", capture.lensLabel.ifBlank { "—" })
                RecipeRow("Captured", java.text.SimpleDateFormat("d MMM yyyy · HH:mm", java.util.Locale.US).format(java.util.Date(capture.timestamp)))

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LumoraLabel("EXIF · ${exif?.found ?: 0}/${exif?.total ?: 0} FIELDS FOUND")
                    Spacer(Modifier.weight(1f))
                    if (capture.recipeJson.isNotBlank()) {
                        Text("VIEW RECIPE JSON", style = LumoraType.micro, color = Gold,
                            modifier = Modifier.clickable { showRecipe = !showRecipe })
                    }
                }
                Spacer(Modifier.height(6.dp))
                exifRow("Camera", exif?.let { listOfNotNull(it.make, it.model).joinToString(" ") })
                exifRow("Lens", exif?.lens)
                exifRow("Exposure", exif?.let { listOfNotNull(it.shutter, it.aperture, it.iso?.let { i -> "ISO $i" }).joinToString(" · ") })
                exifRow("Focal", exif?.focalLength)
                exifRow("White balance", exif?.whiteBalance)
                exifRow("Software", exif?.software)
                exifRow("Orientation", exif?.orientation)
                if (showRecipe && capture.recipeJson.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        capture.recipeJson,
                        style = LumoraType.micro.copy(fontSize = 8.5.sp, color = BoneDim),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF12120E))
                            .padding(10.dp)
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun RecipeRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, style = LumoraType.body.copy(fontSize = 12.sp), color = BoneDim, modifier = Modifier.width(92.dp))
        Text(v, style = LumoraType.body.copy(fontSize = 12.sp), color = Bone)
    }
}

@Composable
private fun exifRow(k: String, v: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, style = LumoraType.body.copy(fontSize = 12.sp), color = BoneDim, modifier = Modifier.width(92.dp))
        Text(v ?: "—", style = LumoraType.body.copy(fontSize = 12.sp), color = if (v != null) Bone else BoneDim)
    }
}

@Composable
private fun ExternalExifSheet(
    uri: Uri,
    exif: ExifReport,
    onClose: () -> Unit,
    onCreateConfig: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(exif.model ?: "Imported camera profile") }
    var note by remember { mutableStateOf("") }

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
            LumoraLabel("EXTERNAL PHOTOGRAPH")
            Spacer(Modifier.height(6.dp))
            Text("Extract available settings", style = LumoraType.title.copy(fontSize = 22.sp))
            Spacer(Modifier.height(6.dp))
            Text(
                "Only metadata that actually exists in this file is shown. Processing parameters of another camera app cannot be recovered from an exported JPEG.",
                style = LumoraType.body
            )
            Spacer(Modifier.height(12.dp))
            AsyncImage(
                model = uri,
                contentDescription = "Imported photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(12.dp))
            exifRow("Camera", listOfNotNull(exif.make, exif.model).joinToString(" ").ifBlank { null })
            exifRow("Lens", exif.lens)
            exifRow("ISO", exif.iso)
            exifRow("Shutter", exif.shutter)
            exifRow("Aperture", exif.aperture)
            exifRow("Focal", exif.focalLength)
            exifRow("WB", exif.whiteBalance)
            exifRow("Date", exif.datetime)
            Spacer(Modifier.height(10.dp))
            Text(
                "Missing values will use Lumora defaults in the generated configuration.",
                style = LumoraType.micro, color = BoneDim
            )
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Configuration name", color = BoneDim) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold, unfocusedBorderColor = LineStrong,
                    focusedTextColor = Bone, unfocusedTextColor = Bone
                )
            )
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedTextField(
                value = note, onValueChange = { note = it },
                label = { Text("Note (optional)", color = BoneDim) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold, unfocusedBorderColor = LineStrong,
                    focusedTextColor = Bone, unfocusedTextColor = Bone
                )
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("CANCEL", color = Bone, onClick = onClose)
                Pill("CREATE CONFIGURATION", color = Gold, filled = true, onClick = { onCreateConfig(name.ifBlank { "Imported profile" }, note) })
            }
        }
    }
}
