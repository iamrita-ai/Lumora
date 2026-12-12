package com.serena.lumora.ui.discover

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.serena.lumora.data.media.Media
import com.serena.lumora.data.vision.CompositionEngine
import com.serena.lumora.ui.camera.CameraVm
import com.serena.lumora.ui.components.EditorialHeader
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
import com.serena.lumora.vision.FrameUtils.toAnalysisBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.abs

@Composable
fun DiscoverScreen(vm: CameraVm, onOpenProfiles: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    val engine = remember { CompositionEngine() }
    var scanning by remember { mutableStateOf(true) }
    var frameBmp by remember { mutableStateOf<Bitmap?>(null) }
    var previewUseCase by remember { mutableStateOf<Preview?>(null) }
    var showReference by remember { mutableStateOf(false) }
    var refBmp by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        val provider = withContext(Dispatchers.Main) { ProcessCameraProvider.getInstance(ctx).get() }
        provider.unbindAll()
        val preview = Preview.Builder().build().also { previewUseCase = it }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetResolution(Size(480, 640))
            .build()
        var lastTick = 0L
        analysis.setAnalyzer(Executors.newSingleThreadExecutor()) { proxy: ImageProxy ->
            try {
                val now = System.currentTimeMillis()
                if (scanning && now - lastTick > 300) {
                    lastTick = now
                    val bmp = proxy.toAnalysisBitmap(120)
                    if (bmp != null) {
                        frameBmp = bmp
                        val a = engine.analyze(engine.loadFrame(bmp))
                        vm.analysis = a
                        val (_, instr) = engine.primaryInstruction(a)
                        vm.lastInstruction = instr
                    }
                }
            } catch (_: Throwable) {
            } finally {
                proxy.close()
            }
        }
        runCatching { provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } }
    }

    val a = vm.analysis

    LazyColumn(Modifier.fillMaxSize().background(Ink)) {
        item {
            Column(Modifier.statusBarsPadding().padding(top = 10.dp)) {
                EditorialHeader(
                    kicker = "AUTO AESTHETIC SPOT FINDER",
                    title = "Find the shot",
                    subtitle = "Live analysis of your camera's visible frame. Suggestions are relative to your current viewpoint."
                )
            }
        }

        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(Color(0xFF050505))
            ) {
                if (granted) {
                    AndroidView(
                        factory = { c -> PreviewView(c).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } },
                        modifier = Modifier.fillMaxSize(),
                        update = { view -> previewUseCase?.setSurfaceProvider(view.surfaceProvider) }
                    )
                }
                frameBmp?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alpha = 0.9f
                    )
                }
                DiscoverOverlay(a)
                Row(Modifier.align(Alignment.TopEnd).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (scanning) Sage else BoneDim))
                    Spacer(Modifier.width(6.dp))
                    Text(if (scanning) "SCANNING" else "PAUSED", style = LumoraType.micro, color = Bone)
                }
                Row(
                    Modifier.align(Alignment.BottomStart).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Pill(if (scanning) "PAUSE SCAN" else "RESUME SCAN", color = Gold, onClick = { scanning = !scanning })
                    Pill("REFERENCE", color = Bone, onClick = { showReference = true })
                }
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    LumoraLabel("CURRENT FRAME")
                    Spacer(Modifier.height(3.dp))
                    Text(vm.lastInstruction, style = LumoraType.heading)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "${a.dominantTone} · subject ${if (a.subjectCentroid != null) "detected" else "not isolated"} · horizon tilt ${"%.1f".format(a.horizonTilt)}°",
                        style = LumoraType.micro, color = BoneDim
                    )
                }
                Spacer(Modifier.width(12.dp))
                ScoreBadge(a.score)
            }
        }

        item { Hairline(Modifier.padding(horizontal = 20.dp)) }

        item {
            Spacer(Modifier.height(8.dp))
            LumoraLabel("CHOOSE A COMPOSITION", Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                "Each suggestion is scored from the current frame. Tap one to hold it as your target.",
                style = LumoraType.micro, color = BoneDim, modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(8.dp))
        }

        items(a.candidates) { c ->
            val selected = vm.selectedStyle == c.style
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) Gold.copy(alpha = 0.10f) else InkSoft)
                    .border(1.dp, if (selected) Gold.copy(alpha = 0.7f) else Line, RoundedCornerShape(16.dp))
                    .clickable { vm.selectedStyle = if (selected) null else c.style }
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.style.label, style = LumoraType.heading)
                        Spacer(Modifier.height(3.dp))
                        Text(c.reason, style = LumoraType.micro, color = BoneDim)
                    }
                    Text(
                        "${c.score}",
                        style = LumoraType.title, color = if (c.score >= 75) Sage else if (c.score >= 50) Gold else Rust
                    )
                }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Gold, modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(c.move, style = LumoraType.body.copy(color = Bone))
                }
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            LumoraLabel("POSES THAT WORK HERE", Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(6.dp))
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(a.poseIdeas) { p ->
                    Column(
                        Modifier
                            .width(190.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(InkSoft)
                            .border(1.dp, Line, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(p.title, style = LumoraType.heading.copy(fontSize = LumoraType.heading.fontSize * 0.85f), color = Bone)
                        Spacer(Modifier.height(4.dp))
                        Text(p.cue, style = LumoraType.micro, color = BoneDim)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(InkSoft)
                    .border(1.dp, Line, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                LumoraLabel("HOW IT WORKS")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Lumora analyses only what your camera can currently see. Movement suggestions are relative to the current viewpoint — " +
                        "it cannot inspect places outside the frame. Scan slowly as you pan so the analyser gathers more context, and watch the horizon line before shooting.",
                    style = LumoraType.body
                )
                Spacer(Modifier.height(10.dp))
                LumoraLabel("LIGHT TODAY")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Conditions read as ${a.dominantTone.lowercase()}. " +
                        if ((a.parts["Light"] ?: 60) < 60) "Consider +EV compensation or turning toward softer light."
                        else "Exposure looks healthy — keep EV near zero.",
                    style = LumoraType.body
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("APPLY A PROFILE →", color = Gold, onClick = onOpenProfiles)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showReference) {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) { Media.decodeScaled(ctx, uri, 900) }
                    if (bmp != null) {
                        refBmp = bmp
                        showReference = false
                        val refAnalysis = engine.analyze(engine.loadFrame(bmp))
                        vm.notice = buildReferenceHint(refAnalysis, vm.analysis)
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.97f)), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(26.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                LumoraLabel("REFERENCE COMPOSITION")
                Spacer(Modifier.height(10.dp))
                Text(
                    "Import a photograph you love. Lumora compares subject placement, framing size and horizon, then turns it into guidance for your current scene.",
                    style = LumoraType.body, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                refBmp?.let { b ->
                    Image(
                        bitmap = b.asImageBitmap(), contentDescription = "Reference",
                        modifier = Modifier.height(190.dp).clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.height(14.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("CHOOSE PHOTO", color = Gold, filled = true, onClick = { picker.launch("image/*") })
                    Pill("CLOSE", color = Bone, onClick = { showReference = false })
                }
            }
        }
    }
}

private fun buildReferenceHint(ref: CompositionEngine.Analysis, live: CompositionEngine.Analysis): String {
    val sb = StringBuilder("Reference analysed. ")
    val rc = ref.subjectCentroid
    val lc = live.subjectCentroid
    if (rc != null && lc != null) {
        val dx = rc.first - lc.first
        if (abs(dx) > 0.06f) sb.append("Move your subject ${if (dx > 0) "right" else "left"} in frame. ")
        else sb.append("Subject position matches the reference. ")
        val df = (live.parts["Subject fill"] ?: 60) - (ref.parts["Subject fill"] ?: 60)
        when {
            df < -12 -> sb.append("The reference frames the subject larger — step closer or zoom in.")
            df > 12 -> sb.append("The reference frames the subject smaller — step back.")
        }
    } else {
        sb.append("Match the main subject's position, scale and horizon from the reference.")
    }
    return sb.toString().trim()
}

@Composable
private fun ScoreBadge(score: Int) {
    val col = if (score >= 75) Sage else if (score >= 50) Gold else Rust
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .border(2.dp, col, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$score", style = LumoraType.title.copy(fontSize = 22.sp), color = Bone)
            Text("SCORE", style = LumoraType.micro.copy(fontSize = 7.sp), color = BoneDim)
        }
    }
}

@Composable
private fun DiscoverOverlay(a: CompositionEngine.Analysis) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        for (i in 1..2) {
            drawLine(Gold.copy(alpha = 0.28f), Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), 1f)
            drawLine(Gold.copy(alpha = 0.28f), Offset(0f, h * i / 3f), Offset(w, h * i / 3f), 1f)
        }
        a.subjectBox?.let { b ->
            drawRoundRect(
                color = Gold.copy(alpha = 0.85f),
                topLeft = Offset(b.left * w, b.top * h),
                size = androidx.compose.ui.geometry.Size((b.right - b.left) * w, (b.bottom - b.top) * h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                style = Stroke(2f)
            )
        }
        a.subjectCentroid?.let { (cx, cy) ->
            val tx = if (cx < 0.5f) 2f / 3f else 1f / 3f
            drawLine(Gold.copy(alpha = 0.7f), Offset(cx * w, cy * h), Offset(tx * w, cy * h), 2f)
            drawCircle(Gold, 4f, Offset(tx * w, cy * h))
        }
    }
}
