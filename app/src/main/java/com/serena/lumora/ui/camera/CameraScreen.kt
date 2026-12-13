package com.serena.lumora.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import com.serena.lumora.capture.BurstCapturer
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.serena.lumora.data.media.Media
import com.serena.lumora.data.vision.CompositionEngine
import com.serena.lumora.ui.components.LumoraLabel
import com.serena.lumora.ui.components.Pill
import com.serena.lumora.ui.theme.Bone
import com.serena.lumora.ui.theme.BoneDim
import com.serena.lumora.ui.theme.Gold
import com.serena.lumora.ui.theme.Ink
import com.serena.lumora.ui.theme.Line
import com.serena.lumora.ui.theme.LineStrong
import com.serena.lumora.ui.theme.LumoraType
import com.serena.lumora.ui.theme.Rust
import com.serena.lumora.ui.theme.Sage
import com.serena.lumora.vision.rememberRoll
import com.serena.lumora.vision.FrameUtils.toAnalysisBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CameraScreen(
    vm: CameraVm,
    onOpenLibrary: () -> Unit,
    onEdit: (Uri, Long) -> Unit,
    onSeeDiscover: () -> Unit
) {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (!granted) {
        PermissionGate { launcher.launch(Manifest.permission.CAMERA) }
        return
    }
    CameraContent(vm, onOpenLibrary, onEdit, onSeeDiscover)
}

@Composable
private fun PermissionGate(onAsk: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LumoraLabel("LUMORA CAMERA")
            Spacer(Modifier.height(14.dp))
            Text("Camera access is required to compose and capture.", style = LumoraType.title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("Frames are analysed entirely on-device for composition guidance.", style = LumoraType.body, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAsk, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) {
                Text("Allow camera")
            }
        }
    }
}

@Composable
private fun CameraContent(vm: CameraVm, onOpenLibrary: () -> Unit, onEdit: (Uri, Long) -> Unit, onSeeDiscover: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewUseCase by remember { mutableStateOf<Preview?>(null) }
    var zoomTick by remember { mutableIntStateOf(0) }

    val engine = remember { CompositionEngine() }
    val roll = rememberRoll()
    var showTune by remember { mutableStateOf(false) }
    var showLibPatcher by remember { mutableStateOf(false) }
    var showCoachPanel by remember { mutableStateOf(true) }
    var countdown by remember { mutableIntStateOf(-1) }

    // Restore persisted lib-patcher state and index the LMC8.4 folder once.
    LaunchedEffect(Unit) {
        vm.restoreTuning()
        vm.scanProfileFolder(ctx)
    }

    // ── CameraX binding ─────────────────────────────────────────────────────
    LaunchedEffect(vm.facingFront) {
        val provider = withContext(Dispatchers.Main.immediate) {
            ProcessCameraProvider.getInstance(ctx).get()
        }
        provider.unbindAll()

        val selector = if (vm.facingFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

        val preview = Preview.Builder().build().also { previewUseCase = it }
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(96)
            .build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetResolution(Size(480, 640))
            .build()

        var lastTick = 0L
        analysis.setAnalyzer(Executors.newSingleThreadExecutor()) { proxy: ImageProxy ->
            try {
                val now = System.currentTimeMillis()
                if (vm.coachEnabled && now - lastTick > 260) {
                    lastTick = now
                    val bmp = proxy.toAnalysisBitmap(120)
                    if (bmp != null) {
                        val a = engine.analyze(engine.loadFrame(bmp))
                        bmp.recycle()
                        val (_, instruction) = engine.primaryInstruction(a)
                        vm.analysis = a
                        vm.lastInstruction = instruction
                    }
                }
            } catch (_: Throwable) {
            } finally {
                proxy.close()
            }
        }

        val cam = runCatching {
            provider.bindToLifecycle(lifecycle, selector, preview, capture, analysis)
        }.getOrNull() ?: runCatching {
            provider.bindToLifecycle(lifecycle, selector, preview, capture)
        }.getOrNull()

        if (cam == null) {
            vm.notice = "This device could not start the camera pipeline."
            return@LaunchedEffect
        }
        camera = cam
        imageCapture = capture

        val zs = cam.cameraInfo.zoomState.value
        val c2 = runCatching { Camera2CameraInfo.from(cam.cameraInfo) }.getOrNull()
        val hw = c2?.getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
        val manual = hw != null && hw != android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
        vm.updateCaps(
            CameraCaps(
                cameraId = if (vm.facingFront) "front" else (c2?.cameraId ?: "back"),
                lensLabel = if (vm.facingFront) "Front camera" else "Rear camera",
                hardwareLevel = when (hw) {
                    android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                    android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                    android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                    android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                    else -> "—"
                },
                minZoom = zs?.minZoomRatio ?: 1f,
                maxZoom = zs?.maxZoomRatio ?: 1f,
                flashAvailable = cam.cameraInfo.hasFlashUnit(),
                manualSensor = manual,
                rawSupported = false
            )
        )
        cam.cameraInfo.zoomState.observe(lifecycle) { z: ZoomState ->
            vm.appliedZoom = z.zoomRatio
            zoomTick++
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() }
        }
    }

    // Apply zoom smoothly
    LaunchedEffect(vm.requestedZoom, camera) {
        val cam = camera ?: return@LaunchedEffect
        val zs = cam.cameraInfo.zoomState.value ?: return@LaunchedEffect
        val target = vm.requestedZoom.coerceIn(zs.minZoomRatio, zs.maxZoomRatio)
        cam.cameraControl.setLinearZoom(linearFromRatio(zs.minZoomRatio, zs.maxZoomRatio, target))
    }

    // Exposure compensation (±2 EV mapped to the device's AE range)
    LaunchedEffect(vm.evComp, camera) {
        val cam = camera ?: return@LaunchedEffect
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        val idx = ((vm.evComp / 2f) * range.upper.coerceAtLeast(range.lower * -1)).roundToInt()
            .coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(idx)
    }

    // Burst engine: one shutter press fires the HDR+ stack and saves the
    // *processed* frame, so the file on disk carries the Lumora look.
    val engineRef = remember { BurstCapturer(ctx, ctx.applicationContext as com.serena.lumora.LumoraApplication) }

    fun doCapture() {
        val cap = imageCapture ?: return
        val cam = camera ?: return
        if (vm.busy) return
        vm.busy = true
        cap.flashMode = when (vm.flash) {
            "on" -> ImageCapture.FLASH_MODE_ON
            "auto" -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
        scope.launch {
            try {
                val result = engineRef.captureBurst(cam, cap, lifecycle, vm.shotOptions())
                vm.lastBurstReport =
                    "${result.frameCount} frames · ${result.alignedFrames} aligned · ${result.mergeMs} ms · " +
                        "${result.width}×${result.height}"
                vm.finalizeCapture(ctx, result.outputFile, vm.caps.cameraId, vm.caps.lensLabel)
            } catch (t: Throwable) {
                vm.notice = "Burst capture failed: ${t.message ?: "unknown error"}"
            } finally {
                vm.busy = false
            }
        }
    }

    fun startTimerCapture() {
        if (vm.timer <= 0) {
            doCapture()
            return
        }
        scope.launch {
            for (i in vm.timer downTo 1) {
                countdown = i
                kotlinx.coroutines.delay(1000)
            }
            countdown = -1
            doCapture()
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        // ── Viewfinder ────────────────────────────────────────────────────
        AndroidView(
            factory = { c ->
                PreviewView(c).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 92.dp)
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        vm.setZoom(vm.requestedZoom * zoomChange)
                    }
                }
                .pointerInput(Unit) {
                    // LMC gesture: double-tap the viewfinder next to the shutter to
                    // pull the next config out of the internal LMC8.4 folder.
                    detectTapGestures(onDoubleTap = {
                        vm.notice = vm.loadNextProfile(ctx)
                    })
                },
            update = { view ->
                previewUseCase?.setSurfaceProvider(view.surfaceProvider)
            }
        )

        // ── Composition overlays ─────────────────────────────────────────
        ViewfinderOverlay(vm = vm, roll = roll, modifier = Modifier.fillMaxSize().padding(bottom = 92.dp))

        // ── Top bar ───────────────────────────────────────────────────────
        Row(
            Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("LUMORA", style = LumoraType.label.copy(letterSpacing = 3.sp))
                Text(
                    if (vm.activeProfileName.isBlank()) "See Beyond the Frame." else vm.activeProfileName,
                    style = LumoraType.micro, color = Bone
                )
            }
            IconButton(onClick = { vm.grid = cycleGrid(vm.grid); vm.settings.grid = vm.grid }) {
                Text("▦", style = LumoraType.heading, color = if (vm.grid == "off") BoneDim else Gold)
            }
            IconButton(onClick = { vm.timer = cycleTimer(vm.timer); vm.settings.timerSec = vm.timer }) {
                Text(
                    if (vm.timer == 0) "⏱" else "⏱${vm.timer}",
                    style = LumoraType.micro, color = if (vm.timer == 0) BoneDim else Gold
                )
            }
            IconButton(onClick = {
                vm.flash = when (vm.flash) { "off" -> "auto"; "auto" -> "on"; else -> "off" }
            }) {
                Text(
                    when (vm.flash) { "on" -> "⚡ON"; "auto" -> "⚡A"; else -> "⚡" },
                    style = LumoraType.micro, color = if (vm.flash == "off") BoneDim else Gold
                )
            }
        }

        // ── Coach card (top) ──────────────────────────────────────────────
        AnimatedVisibility(
            visible = vm.coachEnabled && vm.analysis.ready,
            enter = slideInVertically { -it },
            exit = slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 52.dp, start = 14.dp, end = 14.dp)
        ) {
            CoachCard(vm = vm, expanded = showCoachPanel, onToggle = { showCoachPanel = !showCoachPanel }, onSeeDiscover = onSeeDiscover)
        }

        // ── Zoom rail ─────────────────────────────────────────────────────
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 158.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val (qLabel, qDesc) = vm.zoomQuality()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(vm.zoomLabel(vm.appliedZoom.coerceAtLeast(1f)), style = LumoraType.micro, color = Bone)
                Spacer(Modifier.width(8.dp))
                Pill(text = qLabel, color = if (qLabel == "NATIVE") Sage else if (qLabel == "CAPPED") Rust else Gold)
            }
            Spacer(Modifier.height(3.dp))
            Text(qDesc, style = LumoraType.micro, color = BoneDim)
            Spacer(Modifier.height(2.dp))
            Box(Modifier.padding(horizontal = 44.dp)) {
                Slider(
                    value = linearFromRatio(vm.minZoom, vm.maxZoom, vm.effectiveZoom()),
                    onValueChange = { lin -> vm.setZoom(ratioFromLinear(vm.minZoom, vm.maxZoom, lin)) },
                    colors = SliderDefaults.colors(
                        thumbColor = Gold,
                        activeTrackColor = Gold.copy(alpha = 0.85f),
                        inactiveTrackColor = LineStrong
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)
            ) {
                items(vm.zoomChips()) { z ->
                    val selected = abs(vm.effectiveZoom() - z) < 0.08f
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(if (selected) Gold else Ink.copy(alpha = 0.6f))
                            .border(1.dp, if (selected) Gold else LineStrong, CircleShape)
                            .clickable { vm.setZoom(z) }
                            .padding(horizontal = 11.dp, vertical = 4.dp)
                    ) {
                        Text(vm.zoomLabel(z), style = LumoraType.micro, color = if (selected) Ink else Bone)
                    }
                }
            }
        }

        // ── LMC quick toggles (HDR / AWB / RES / Color Transform) ─────────
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 62.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickToggle(
                label = when (vm.hdrQuick) { "hdr2" -> "HDR²"; "hdr1" -> "HDR¹"; else -> "HDR·OFF" },
                active = vm.hdrQuick != "off",
                onClick = { vm.cycleHdr() }
            )
            Spacer(Modifier.width(7.dp))
            QuickToggle(
                label = when (vm.awbQuick) {
                    "auto" -> "AWB"
                    "daylight" -> "☀"
                    "cloudy" -> "☁"
                    "incandescent" -> "💡"
                    else -> "AWB·M"
                },
                active = vm.awbQuick != "auto",
                onClick = { vm.cycleAwb() }
            )
            Spacer(Modifier.width(7.dp))
            QuickToggle(
                label = when (vm.resQuick) { "up1" -> "RES 2×"; "up2" -> "RES 4×"; else -> "RES 1×" },
                active = vm.resQuick != "native",
                onClick = { vm.cycleRes() }
            )
            Spacer(Modifier.width(7.dp))
            QuickToggle(
                label = "CT",
                active = vm.colorTransform,
                onClick = { vm.toggleColorTransform() }
            )
            Spacer(Modifier.width(7.dp))
            QuickToggle(
                label = "${vm.burstFrames}×",
                active = vm.burstFrames > 1,
                onClick = { vm.cycleBurst() }
            )
        }

        // ── Capture row ───────────────────────────────────────────────────
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp)
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(Modifier.size(54.dp)) {
                IconButton(onClick = onOpenLibrary) { Icon(Icons.Filled.Star, "Library", tint = Bone) }
            }
            Box(
                Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .border(3.dp, Bone, CircleShape)
                    .clickable(enabled = !vm.busy) { startTimerCapture() }
                    .padding(7.dp)
                    .clip(CircleShape)
                    .background(if (vm.busy) BoneDim else Bone.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.AddCircle, "Capture", tint = Ink, modifier = Modifier.size(30.dp))
            }
            Box(Modifier.size(54.dp)) {
                IconButton(onClick = { vm.facingFront = !vm.facingFront }) {
                    Icon(Icons.Filled.AccountBox, "Switch camera", tint = Bone)
                }
            }
        }

        // ── Right-edge tools ─────────────────────────────────────────────
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp, bottom = 110.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = { showTune = true }) { Icon(Icons.Filled.Build, "Manual controls", tint = Bone) }
            Box(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .border(1.dp, Gold.copy(alpha = 0.7f), RoundedCornerShape(9.dp))
                    .clickable { showLibPatcher = true }
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) { Text("LIB", style = LumoraType.micro, color = Gold) }
            IconButton(onClick = { vm.coachEnabled = !vm.coachEnabled }) {
                Icon(Icons.Filled.Star, "Coach", tint = if (vm.coachEnabled) Gold else BoneDim)
            }
        }

        if (vm.busy) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink.copy(alpha = 0.82f))
                    .border(1.dp, Gold.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    "Capturing ${vm.burstFrames}-frame ${vm.hdrQuick.uppercase()} stack…",
                    style = LumoraType.micro, color = Gold
                )
            }
        }

        if (countdown > 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("$countdown", style = LumoraType.display.copy(fontSize = 96.sp), color = Bone)
            }
        }

        vm.notice?.let { n ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.copy(alpha = 0.95f))
                    .border(1.dp, Line, RoundedCornerShape(14.dp))
                    .clickable { vm.notice = null }
                    .padding(16.dp)
            ) { Text(n, style = LumoraType.body) }
        }

        AnimatedVisibility(
            visible = showTune,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            TuneSheet(vm = vm, onClose = { showTune = false })
        }

        AnimatedVisibility(
            visible = showLibPatcher,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            LibPatcherSheet(vm = vm, onClose = { showLibPatcher = false })
        }

        if (vm.showResult && vm.lastCapture != null) {
            val snap = vm.lastCapture!!
            CaptureResultSheet(
                previewUri = snap.previewUri,
                originalUri = snap.uri,
                onDismiss = { vm.dismissResult() },
                onOpenLibrary = { vm.dismissResult(); onOpenLibrary() },
                onEdit = { vm.dismissResult(); onEdit(snap.uri, snap.id) }
            )
        }
    }
}

private fun cycleGrid(g: String): String = when (g) {
    "thirds" -> "phi"
    "phi" -> "off"
    else -> "thirds"
}

private fun cycleTimer(t: Int): Int = when (t) {
    0 -> 3
    3 -> 10
    else -> 0
}

private fun linearFromRatio(min: Float, max: Float, ratio: Float): Float {
    if (max <= min) return 0f
    return ((ratio - min) / (max - min)).coerceIn(0f, 1f)
}

private fun ratioFromLinear(min: Float, max: Float, linear: Float): Float =
    min + (max - min) * linear.coerceIn(0f, 1f)

@Composable
private fun CoachCard(vm: CameraVm, expanded: Boolean, onToggle: () -> Unit, onSeeDiscover: () -> Unit) {
    val a = vm.analysis
    val main = a.candidates.firstOrNull()
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Ink.copy(alpha = 0.88f))
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                LumoraLabel("FRAME COACH · LIVE")
                Text(vm.lastInstruction, style = LumoraType.body.copy(color = Bone))
            }
            Spacer(Modifier.width(10.dp))
            ScoreRing(a.score)
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                a.parts.entries.take(3).forEach { (k, v) ->
                    Pill("$k $v", if (v >= 75) Sage else if (v >= 50) Gold else Rust, small = true)
                }
            }
            main?.let {
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Gold.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) { Text(it.style.label, style = LumoraType.micro, color = Gold) }
                    Spacer(Modifier.width(8.dp))
                    Text(it.move, style = LumoraType.micro, color = BoneDim, maxLines = 2)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "OPEN DISCOVER →", style = LumoraType.micro, color = Gold,
                    modifier = Modifier.clickable { onSeeDiscover() }
                )
                Text(
                    "HIDE", style = LumoraType.micro, color = BoneDim,
                    modifier = Modifier.clickable { onToggle() }
                )
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.End) {
                Text("DETAILS", style = LumoraType.micro, color = Gold, modifier = Modifier.clickable { onToggle() })
            }
        }
    }
}

@Composable
private fun ScoreRing(score: Int) {
    val col = if (score >= 75) Sage else if (score >= 50) Gold else Rust
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(color = LineStrong, style = Stroke(width = 4f))
            drawArc(
                color = col, startAngle = -90f, sweepAngle = 360f * (score / 100f),
                useCenter = false, style = Stroke(width = 5f)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$score", style = LumoraType.heading.copy(fontSize = 14.sp), color = Bone)
            Text("SCORE", style = LumoraType.micro.copy(fontSize = 6.sp), color = BoneDim)
        }
    }
}

@Composable
private fun ViewfinderOverlay(vm: CameraVm, roll: Float, modifier: Modifier = Modifier) {
    val a = vm.analysis
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (vm.grid) {
            "thirds" -> for (i in 1..2) {
                drawLine(Gold.copy(alpha = 0.35f), Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), 1.2f)
                drawLine(Gold.copy(alpha = 0.35f), Offset(0f, h * i / 3f), Offset(w, h * i / 3f), 1.2f)
            }
            "phi" -> {
                val phi = 0.618f
                drawLine(Gold.copy(alpha = 0.4f), Offset(w * phi, 0f), Offset(w * phi, h), 1.2f)
                drawLine(Gold.copy(alpha = 0.4f), Offset(w * (1 - phi), 0f), Offset(w * (1 - phi), h), 1.2f)
                drawLine(Gold.copy(alpha = 0.4f), Offset(0f, h * phi), Offset(w, h * phi), 1.2f)
                drawLine(Gold.copy(alpha = 0.4f), Offset(0f, h * (1 - phi)), Offset(w, h * (1 - phi)), 1.2f)
            }
            "center" -> {
                drawLine(LineStrong, Offset(w / 2, 0f), Offset(w / 2, h), 1f)
                drawLine(LineStrong, Offset(0f, h / 2), Offset(w, h / 2), 1f)
            }
        }

        if (vm.coachEnabled && a.ready) {
            a.subjectBox?.let { b ->
                drawRoundRect(
                    color = Gold.copy(alpha = 0.9f),
                    topLeft = Offset(b.left * w, b.top * h),
                    size = ComposeSize((b.right - b.left) * w, (b.bottom - b.top) * h),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = Stroke(width = 2.5f)
                )
                a.subjectCentroid?.let { (cx, cy) ->
                    drawCircle(Gold, radius = 4.5f, center = Offset(cx * w, cy * h))
                    val targetX = if (cx < 0.5f) w * 2f / 3f else w / 3f
                    drawLine(Gold.copy(alpha = 0.8f), Offset(cx * w, cy * h), Offset(targetX, cy * h), 2f)
                    val dir = if (targetX > cx * w) 1f else -1f
                    drawLine(Gold, Offset(targetX, cy * h), Offset(targetX - dir * 12f, cy * h - 6f), 2f)
                    drawLine(Gold, Offset(targetX, cy * h), Offset(targetX - dir * 12f, cy * h + 6f), 2f)
                }
            }
            val levelCol = if (abs(a.horizonTilt) < 1.2f && abs(roll) < 1.5f) Sage else if (abs(roll) < 5f) Gold else Rust
            val cy = h / 2
            drawLine(levelCol, Offset(w / 2 - 70f, cy), Offset(w / 2 - 26f, cy), 2f)
            drawLine(levelCol, Offset(w / 2 + 26f, cy), Offset(w / 2 + 70f, cy), 2f)
            if (abs(roll) > 0.8f) {
                val rad = Math.toRadians(-roll.toDouble())
                val len = 220f
                drawLine(
                    levelCol.copy(alpha = 0.8f),
                    Offset(w / 2 - (len / 2 * kotlin.math.cos(rad)).toFloat(), cy - (len / 2 * kotlin.math.sin(rad)).toFloat()),
                    Offset(w / 2 + (len / 2 * kotlin.math.cos(rad)).toFloat(), cy + (len / 2 * kotlin.math.sin(rad)).toFloat()),
                    2.2f
                )
            }
        }
    }
}

@Composable
private fun TuneSheet(vm: CameraVm, onClose: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(440.dp)
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Ink)
            .border(1.dp, Line, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fine controls", style = LumoraType.title)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Bone) }
        }
        Text(
            "Level ${vm.caps.hardwareLevel} · manual sensor ${if (vm.caps.manualSensor) "supported" else "unsupported"} · zoom to ${vm.maxZoom.coerceAtMost(100f).toInt()}×",
            style = LumoraType.micro, color = BoneDim
        )
        Spacer(Modifier.height(12.dp))

        LabeledSlider("Exposure compensation", "${String.format("%+.1f", vm.evComp)} EV", vm.evComp, -2f, 2f, Gold) { vm.evComp = it }
        LabeledSlider("White balance (look)", "${vm.wbKelvin} K", vm.wbKelvin.toFloat(), 2000f, 8000f, Gold) { vm.wbKelvin = it.roundToInt() }

        SettingRow("Manual ISO", if (vm.isoMode == "manual") "${vm.manualIso}" else "Auto") { on ->
            vm.isoMode = if (on) "manual" else "auto"
        }
        if (vm.isoMode == "manual") {
            LabeledSlider("ISO", "${vm.manualIso}", vm.manualIso.toFloat(), 50f, 6400f, Bone) { vm.manualIso = it.roundToInt() }
        }
        SettingRow("Manual shutter", if (vm.shutterMode == "manual") "1/${vm.manualShutterMs}s" else "Auto") { on ->
            vm.shutterMode = if (on) "manual" else "auto"
        }
        if (vm.shutterMode == "manual") {
            LabeledSlider("Shutter", "1/${vm.manualShutterMs} s", vm.manualShutterMs.toFloat(), 1f, 500f, Bone) { vm.manualShutterMs = it.roundToInt() }
        }

        Spacer(Modifier.height(10.dp))
        LumoraLabel("CAPTURE MODE")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("standard", "enhanced", "off").forEach { m ->
                val sel = vm.hdrMode == m
                Pill(m.replaceFirstChar { it.uppercase() } + " HDR", if (sel) Gold else BoneDim, filled = sel, onClick = { vm.hdrMode = m })
            }
        }
        Spacer(Modifier.height(12.dp))
        LumoraLabel("ASPECT")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("4:3", "16:9", "1:1", "3:4").forEach { r ->
                val sel = vm.aspect == r
                Pill(r, if (sel) Gold else BoneDim, filled = sel, onClick = { vm.aspect = r; vm.settings.aspect = r })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Manual ISO/shutter switches are capability-aware: on devices without Camera2 manual sensor support they remain hints only. " +
                "Lumora never claims 100× optical zoom — magnification beyond the sensor's native range is digital.",
            style = LumoraType.micro, color = BoneDim
        )
        Spacer(Modifier.height(30.dp))
    }
}

/** Small pill toggle used by the LMC quick bar. */
@Composable
private fun QuickToggle(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) Gold else Ink.copy(alpha = 0.55f))
            .border(1.dp, if (active) Gold else LineStrong, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(label, style = LumoraType.micro, color = if (active) Ink else Bone)
    }
}

/** Lib Patcher: the real tuning that is baked into every saved frame. */
@Composable
private fun LibPatcherSheet(vm: CameraVm, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val t = vm.tuning
    Column(
        Modifier
            .fillMaxWidth()
            .height(520.dp)
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Ink)
            .border(1.dp, Line, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lib Patcher", style = LumoraType.title)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Bone) }
        }
        Text("Applied to every saved frame · profile ${vm.loadedProfile?.name ?: "none"}", style = LumoraType.micro, color = BoneDim)
        Spacer(Modifier.height(10.dp))

        LumoraLabel("TONE")
        LabeledSlider("Exposure", "${String.format("%+.2f", t.exposure)} EV", t.exposure, -2f, 2f, Gold) { vm.updateTuning(t.copy(exposure = it)) }
        LabeledSlider("Contrast", fmt(t.contrast), t.contrast, -1f, 1f, Gold) { vm.updateTuning(t.copy(contrast = it)) }
        LabeledSlider("Shadows lift", fmt(t.shadows), t.shadows, -1f, 1f, Gold) { vm.updateTuning(t.copy(shadows = it)) }
        LabeledSlider("Highlight recovery", fmt(t.highlights), t.highlights, -1f, 1f, Gold) { vm.updateTuning(t.copy(highlights = it)) }
        LabeledSlider("Saturation", fmt(t.saturation), t.saturation, -1f, 1f, Gold) { vm.updateTuning(t.copy(saturation = it)) }
        LabeledSlider("Vibrance", fmt(t.vibrance), t.vibrance, -1f, 1f, Gold) { vm.updateTuning(t.copy(vibrance = it)) }

        Spacer(Modifier.height(8.dp))
        LumoraLabel("AWB GAINS (LIB PATCHER)")
        LabeledSlider("Red gain", "×${"%.2f".format(t.awbR)}", t.awbR, 0.6f, 1.5f, Gold) { vm.updateTuning(t.copy(awbR = it)) }
        LabeledSlider("Green gain", "×${"%.2f".format(t.awbG)}", t.awbG, 0.6f, 1.5f, Gold) { vm.updateTuning(t.copy(awbG = it)) }
        LabeledSlider("Blue gain", "×${"%.2f".format(t.awbB)}", t.awbB, 0.6f, 1.5f, Gold) { vm.updateTuning(t.copy(awbB = it)) }
        LabeledSlider("Warmth", fmt(t.warmth), t.warmth, -1f, 1f, Gold) { vm.updateTuning(t.copy(warmth = it)) }

        Spacer(Modifier.height(8.dp))
        LumoraLabel("DETAIL")
        LabeledSlider("Sharpness", "${(t.sharpen * 100).toInt()}%", t.sharpen, 0f, 1f, Bone) { vm.updateTuning(t.copy(sharpen = it)) }
        LabeledSlider("Luma denoise", "${(t.denoiseLuma * 100).toInt()}%", t.denoiseLuma, 0f, 1f, Bone) { vm.updateTuning(t.copy(denoiseLuma = it)) }
        LabeledSlider("Chroma denoise", "${(t.denoiseChroma * 100).toInt()}%", t.denoiseChroma, 0f, 1f, Bone) { vm.updateTuning(t.copy(denoiseChroma = it)) }

        Spacer(Modifier.height(8.dp))
        LumoraLabel("SENSOR NOISE MODEL")
        LabeledSlider("Read noise", "${"%.3f".format(t.noiseRead)}", t.noiseRead, 0f, 0.1f, Bone) { vm.updateTuning(t.copy(noiseRead = it)) }
        LabeledSlider("Shot noise", "${"%.3f".format(t.noiseShot)}", t.noiseShot, 0f, 0.15f, Bone) { vm.updateTuning(t.copy(noiseShot = it)) }
        LabeledSlider("Black level", "${"%.3f".format(t.blackLevel)}", t.blackLevel, -0.1f, 0.1f, Bone) { vm.updateTuning(t.copy(blackLevel = it)) }

        Spacer(Modifier.height(12.dp))
        LumoraLabel("LMC8.4 FOLDER")
        Text(
            "Profiles live in ${"LMC8.4"} inside app storage. Double-tap the viewfinder to load the next one. " +
                "XML values Lumora cannot honour are kept in the file and listed, never silently applied.",
            style = LumoraType.micro, color = BoneDim
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (vm.profileFiles.isEmpty()) "Folder empty" else vm.profileFiles.joinToString(" · "),
            style = LumoraType.micro, color = Gold
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { vm.notice = vm.saveProfileToFolder(ctx, vm.activeProfileName.ifBlank { "Lumora ${System.currentTimeMillis() % 10000}" }) },
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
            ) { Text("Save profile") }
            Button(
                onClick = { vm.notice = vm.loadNextProfile(ctx) },
                colors = ButtonDefaults.buttonColors(containerColor = LineStrong, contentColor = Bone)
            ) { Text("Load next") }
        }
        Spacer(Modifier.height(30.dp))
    }
}

private fun fmt(v: Float): String = String.format("%+.2f", v)

@Composable
private fun SettingRow(title: String, value: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = LumoraType.heading.copy(fontSize = 14.sp))
        Spacer(Modifier.width(8.dp))
        Text(value, style = LumoraType.micro, color = Gold)
        Spacer(Modifier.weight(1f))
        Switch(
            checked = value != "Auto",
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Gold.copy(alpha = 0.45f), checkedThumbColor = Gold)
        )
    }
}

@Composable
private fun LabeledSlider(
    title: String, valueLabel: String, value: Float, min: Float, max: Float, accent: Color,
    onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = LumoraType.heading.copy(fontSize = 13.5.sp))
            Spacer(Modifier.weight(1f))
            Text(valueLabel, style = LumoraType.micro, color = Gold)
        }
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onChange,
            valueRange = min..max,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = LineStrong),
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun CaptureResultSheet(
    previewUri: Uri?,
    originalUri: Uri,
    onDismiss: () -> Unit,
    onOpenLibrary: () -> Unit,
    onEdit: () -> Unit
) {
    val ctx = LocalContext.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(previewUri, originalUri) {
        bmp = withContext(Dispatchers.IO) {
            previewUri?.let { uri -> ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } }
                ?: Media.decodeScaled(ctx, originalUri, 1200)
        }
    }
    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.95f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .padding(22.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LumoraLabel("CAPTURED")
            Spacer(Modifier.height(12.dp))
            bmp?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "Capture preview",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("BACK TO CAMERA", color = Bone, onClick = onDismiss)
                Pill("FILM LAB", color = Gold, filled = true, onClick = onEdit)
                Pill("LIBRARY", color = Bone, onClick = onOpenLibrary)
            }
            Spacer(Modifier.height(10.dp))
            Text("Original kept untouched in Lumora storage.", style = LumoraType.micro, color = BoneDim)
        }
    }
}
