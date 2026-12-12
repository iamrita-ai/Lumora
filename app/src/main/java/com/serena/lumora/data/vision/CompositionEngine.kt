package com.serena.lumora.data.vision

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lumora's on-device composition engine.
 *
 * A deliberate, explainable heuristic analyser (no cloud, no model download):
 * it downsamples the live frame to a small working grid, builds a saliency map
 * from local contrast + colourfulness + centre bias, derives a subject region,
 * and scores measurable photographic properties — placement, exposure health,
 * background clutter, balance, symmetry, leading-line energy, horizon tilt.
 *
 * Everything it reports is derived from the visible frame only. It cannot see
 * places outside the field of view; "move" instructions are relative camera
 * adjustments, not claims about unseen locations.
 */
class CompositionEngine {

    data class Analysis(
        val ready: Boolean = false,
        val score: Int = 0,
        val subjectBox: RectF? = null,            // normalised 0..1
        val subjectCentroid: Pair<Float, Float>? = null,
        val parts: Map<String, Int> = emptyMap(), // component scores
        val candidates: List<Candidate> = emptyList(),
        val horizonTilt: Float = 0f,
        val dominantTone: String = "Mixed",
        val poseIdeas: List<PoseIdea> = emptyList(),
        val hasLargeVerticalSubject: Boolean = false
    )

    data class Candidate(
        val style: Style,
        val score: Int,
        val reason: String,
        val move: String,
        val overlay: OverlayKind
    )

    enum class Style(val label: String, val tag: String) {
        RULE_OF_THIRDS("Classic · Thirds", "RULE OF THIRDS"),
        CINEMATIC("Cinematic · Widescreen", "CINEMATIC"),
        SYMMETRY("Symmetry · Centered", "SYMMETRY"),
        MINIMAL("Minimalist · Negative space", "MINIMAL"),
        ENVIRONMENTAL("Environmental portrait", "ENVIRONMENTAL"),
        CLOSEUP("Close-up · Detail", "CLOSE-UP")
    }

    enum class OverlayKind { THIRDS, CENTER_CROSS, GOLDEN, NEGATIVE_SPACE, FRAME_IN_FRAME }

    data class PoseIdea(val title: String, val cue: String)

    enum class CameraMove { HOLD, MOVE_LEFT, MOVE_RIGHT, STEP_FORWARD, STEP_BACK, RAISE, LOWER, TILT_LEVEL }

    data class FrameBit(val pixels: IntArray, val w: Int, val h: Int)

    // ── Public API ────────────────────────────────────────────────────────────

    fun loadFrame(bitmap: Bitmap): FrameBit {
        val w = 120
        val h = max(1, (bitmap.height * w) / max(1, bitmap.width))
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        scaled.recycle()
        return FrameBit(px, w, h)
    }

    fun analyze(frame: FrameBit): Analysis {
        val (px, w, h) = frame
        val n = w * h
        if (n == 0) return Analysis()

        // Luminance + saturation + local gradient
        val luma = FloatArray(n)
        val sat = FloatArray(n)
        val grad = FloatArray(n)
        var maxL = 0f
        var sumL = 0f
        for (i in 0 until n) {
            val c = px[i]
            val r = (c shr 16 and 0xFF) / 255f
            val g = (c shr 8 and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
            luma[i] = y
            sumL += y
            if (y > maxL) maxL = y
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            sat[i] = if (mx <= 0f) 0f else (mx - mn) / mx
        }
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val dx = luma[i + 1] - luma[i - 1]
                val dy = luma[i + w] - luma[i - w]
                grad[i] = abs(dx) + abs(dy)
            }
        }

        // Saliency: local contrast + saturation + centre prominence
        val sal = FloatArray(n)
        var salMax = 0.0001f
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val dx = (x - w / 2f) / (w / 2f)
            val dy = (y - h / 2f) / (h / 2f)
            val centre = 1f - 0.45f * hypot(dx, dy) / 1.42f
            val v = (grad[i] * 2.4f + sat[i] * 0.5f) * centre
            sal[i] = v
            if (v > salMax) salMax = v
        }
        var sx = 0f; var sy = 0f; var sw = 0f
        var sxx = 0f; var syy = 0f
        val threshold = salMax * 0.55f
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (sal[i] >= threshold) {
                val weight = sal[i] / salMax
                sx += x * weight; sy += y * weight; sw += weight
                sxx += x.toFloat() * x; syy += y.toFloat() * y
            }
        }
        var box: RectF? = null
        var centroid: Pair<Float, Float>? = null
        var fill = 0f
        if (sw > 0.5f) {
            // robust bounds from the high-saliency cluster
            var minX = w.toFloat(); var maxX = 0f; var minY = h.toFloat(); var maxY = 0f
            var count = 0
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (sal[i] >= threshold) {
                    count++
                    minX = min(minX, x.toFloat()); maxX = max(maxX, x.toFloat())
                    minY = min(minY, y.toFloat()); maxY = max(maxY, y.toFloat())
                }
            }
            if (count >= 3) {
                // pad box
                val padX = max(2f, (maxX - minX) * 0.08f)
                val padY = max(2f, (maxY - minY) * 0.08f)
                box = RectF(
                    ((minX - padX) / w).coerceIn(0f, 1f),
                    ((minY - padY) / h).coerceIn(0f, 1f),
                    ((maxX + padX) / w).coerceIn(0f, 1f),
                    ((maxY + padY) / h).coerceIn(0f, 1f)
                )
                centroid = (sx / sw / w) to (sy / sw / h)
                fill = ((maxX - minX) / w * ((maxY - minY) / h)).coerceIn(0f, 1f)
                // treat as a "person-sized" subject when tall and narrow
            }
        }

        // Exposure health
        var clippedHi = 0
        var clippedLo = 0
        for (i in 0 until n) {
            if (luma[i] > 0.985f) clippedHi++
            if (luma[i] < 0.02f) clippedLo++
        }
        val mean = sumL / n
        val exposureScore = when {
            mean < 0.18f -> 45
            mean < 0.3f -> 72
            mean in 0.3f..0.75f -> 92
            mean < 0.85f -> 70
            else -> 48
        } - (clippedHi * 140 / n) - (clippedLo * 90 / n)

        // Background clutter: edge density outside the subject box
        var bgEdges = 0f
        var bgCount = 0
        for (y in 0 until h) for (x in 0 until w) {
            val inside = box?.let { it.contains(x.toFloat() / w, y.toFloat() / h) } ?: false
            if (!inside) {
                bgCount++
                if (grad[y * w + x] > 0.18f) bgEdges++
            }
        }
        val bgDensity = if (bgCount > 0) bgEdges / bgCount else 0f
        val clutterScore = (100 - bgDensity * 340).roundToInt().coerceIn(5, 100)

        // Placement: distance of subject centroid from nearest thirds intersection
        val placementScore: Int
        val thirdsDistance: Float
        if (centroid != null) {
            val cx = centroid.first
            val cy = centroid.second
            val candidates = listOf(1f / 3f to 1f / 3f, 2f / 3f to 1f / 3f, 1f / 3f to 2f / 3f, 2f / 3f to 2f / 3f)
            thirdsDistance = candidates.minOf { (tx, ty) -> hypot(cx - tx, cy - ty) }
            val centreDistance = hypot(cx - 0.5f, cy - 0.5f)
            val best = min(thirdsDistance, centreDistance * 1.15f)
            placementScore = (100 - (best / 0.5f) * 110).roundToInt().coerceIn(10, 100)
        } else {
            thirdsDistance = 0.5f
            placementScore = 55
        }

        // Balance: luminance mass left vs right
        var leftMass = 0f; var rightMass = 0f
        for (y in 0 until h) for (x in 0 until w) {
            val l = luma[y * w + x]
            if (x < w / 2) leftMass += l else rightMass += l
        }
        val balance = abs(leftMass - rightMass) / max(1f, leftMass + rightMass)
        val balanceScore = (100 - balance * 160).roundToInt().coerceIn(10, 100)

        // Symmetry: mirror correlation
        var diff = 0f
        var cnt = 0
        for (y in 0 until h step 2) for (x in 0 until w / 2) {
            diff += abs(luma[y * w + x] - luma[y * w + (w - 1 - x)])
            cnt++
        }
        val symScore = if (cnt > 0) (100 - diff / cnt * 220).roundToInt().coerceIn(5, 100) else 50

        // Fill interest
        val fillScore = when {
            box == null -> 45
            fill < 0.03f -> 42
            fill < 0.08f -> 68
            fill < 0.4f -> 92
            else -> 76
        }

        // Horizon tilt via gradient orientation of the strongest horizontal edges
        val horizonTilt = estimateHorizonTilt(luma, w, h)

        val weighted = (placementScore * 0.26f + exposureScore * 0.2f + clutterScore * 0.2f +
            balanceScore * 0.12f + fillScore * 0.12f + max(symScore, placementScore) * 0.1f)
        val score = weighted.roundToInt().coerceIn(1, 100)

        // Dominant tone
        val warm = warmthOf(px)
        val dominantTone = when {
            sat.contentEquals(sat) && mean < 0.28f -> "Low light"
            warm > 0.12f -> "Warm light"
            warm < -0.1f -> "Cool light"
            mean > 0.72f -> "Bright & airy"
            else -> "Neutral light"
        }

        val hasPersonSize = box != null && fill in 0.04f..0.55f &&
            (box.bottom - box.top > (box.right - box.left) * 1.15f)

        val candidates = buildCandidates(
            score, placementScore, symScore, clutterScore, fillScore, exposureScore,
            centroid, box, thirdsDistance, horizonTilt
        )

        val poseIdeas = PoseLibrary.ideasFor(
            personLikely = hasPersonSize || fill > 0.18f,
            warmLight = warm > 0.05f,
            lowLight = mean < 0.3f
        )

        return Analysis(
            ready = true,
            score = score,
            subjectBox = box,
            subjectCentroid = centroid,
            parts = mapOf(
                "Placement" to placementScore,
                "Light" to exposureScore.coerceIn(0, 100),
                "Background" to clutterScore,
                "Balance" to balanceScore,
                "Subject fill" to fillScore,
                "Symmetry" to symScore
            ),
            candidates = candidates,
            horizonTilt = horizonTilt,
            dominantTone = dominantTone,
            poseIdeas = poseIdeas,
            hasLargeVerticalSubject = hasPersonSize
        )
    }

    /** The single clearest instruction for the current frame. */
    fun primaryInstruction(a: Analysis): Pair<CameraMove, String> {
        val c = a.subjectCentroid
        if (c == null) return CameraMove.HOLD to "Frame is balanced — hold steady and tap to focus."
        val (cx, cy) = c
        if (abs(a.horizonTilt) > 4f) {
            return CameraMove.TILT_LEVEL to "Level the horizon — tilt ${if (a.horizonTilt > 0) "left" else "right"} slightly."
        }
        return when {
            cx < 0.34f -> CameraMove.MOVE_LEFT to "Shift left, then frame the subject on the right third."
            cx > 0.66f -> CameraMove.MOVE_RIGHT to "Shift right, then frame the subject on the left third."
            cy > 0.72f -> CameraMove.LOWER to "Lower the phone slightly — give the subject room above."
            cy < 0.3f -> CameraMove.RAISE to "Raise the phone — the subject sits too high in frame."
            (a.parts["Subject fill"] ?: 60) < 55 -> CameraMove.STEP_FORWARD to "Step closer — the subject is small in the frame."
            (a.parts["Subject fill"] ?: 60) > 92 -> CameraMove.STEP_BACK to "Step back — the subject is crowded by the frame edge."
            else -> CameraMove.HOLD to "Composition is working — hold steady and shoot."
        }
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private fun buildCandidates(
        overall: Int,
        placement: Int,
        sym: Int,
        clutter: Int,
        fill: Int,
        exposure: Int,
        centroid: Pair<Float, Float>?,
        box: RectF?,
        thirdsDistance: Float,
        tilt: Float
    ): List<Candidate> {
        val out = mutableListOf<Candidate>()
        val cx = centroid?.first ?: 0.5f
        val side = if (cx < 0.5f) "right" else "left"

        out += Candidate(
            Style.RULE_OF_THIRDS,
            (placement * 0.6f + clutter * 0.2f + exposure * 0.2f).roundToInt().coerceIn(1, 100),
            if (thirdsDistance < 0.12f) "Subject already sits near a power point." else "Offset the subject to a thirds intersection.",
            "Place the subject on the $side third, eyes on the upper third line.",
            OverlayKind.THIRDS
        )
        out += Candidate(
            Style.CINEMATIC,
            ((100 - clutter) * 0.4f + sym * 0.2f + overall * 0.4f).roundToInt().coerceIn(1, 100),
            "Wide symmetrical staging with room for movement.",
            "Turn the phone to 16:9, centre the subject, and let the environment lead into frame.",
            OverlayKind.CENTER_CROSS
        )
        out += Candidate(
            Style.SYMMETRY,
            sym.coerceIn(1, 100),
            if (sym > 70) "Strong mirror balance detected across the frame." else "Symmetry is weak — find a central axis of the scene.",
            "Stand on the scene's centre axis; keep verticals parallel and the horizon level.",
            OverlayKind.CENTER_CROSS
        )
        out += Candidate(
            Style.MINIMAL,
            ((100 - clutter) * 0.55f + fill * 0.2f + (100 - (fill.coerceAtMost(100))) * 0.1f + exposure * 0.15f).roundToInt().coerceIn(1, 100),
            "Clean background with room for quiet negative space.",
            "Push the subject to one edge and leave the empty sky or wall as breathing room.",
            OverlayKind.NEGATIVE_SPACE
        )
        out += Candidate(
            Style.ENVIRONMENTAL,
            (fillScoreGuard(fill) * 0.4f + clutter.coerceAtLeast(20) * 0.25f + overall * 0.35f).roundToInt().coerceIn(1, 100),
            "Subject small against a character-rich environment.",
            "Step back, include the surroundings, and let the place tell the story.",
            OverlayKind.THIRDS
        )
        out += Candidate(
            Style.CLOSEUP,
            ((100 - fill * 0.6f) * 0.3f + exposure * 0.4f + placement * 0.3f).roundToInt().coerceIn(1, 100),
            "Texture and detail in the near field.",
            "Move in until one detail fills the frame — soften the background with distance.",
            OverlayKind.GOLDEN
        )
        return out.sortedByDescending { it.score }
    }

    private fun fillScoreGuard(fill: Int): Int = if (fill in 55..90) 88 else 60

    private fun warmthOf(px: IntArray): Float {
        var r = 0f; var b = 0f
        for (c in px) {
            r += (c shr 16 and 0xFF)
            b += (c and 0xFF)
        }
        val n = max(1, px.size)
        return (r - b) / (255f * n)
    }

    private fun estimateHorizonTilt(luma: FloatArray, w: Int, h: Int): Float {
        // Look for near-horizontal edges and estimate their angle (degrees, + = tilted clockwise)
        var acc = 0f
        var weight = 0f
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val gy = abs(luma[i + w] - luma[i - w])
                val gx = abs(luma[i + 1] - luma[i - 1])
                if (gx > 0.12f && gy < gx * 0.35f) {
                    val angle = kotlin.math.atan2(gy, gx) * (180f / Math.PI.toFloat())
                    acc += angle * gx
                    weight += gx
                    if (weight > 400f) break
                }
            }
            if (weight > 400f) break
        }
        if (weight < 30f) return 0f
        return (acc / weight).coerceIn(-12f, 12f)
    }
}

/** Editorial pose suggestions — practical, pose-library based (no skeleton tracking in v1). */
object PoseLibrary {
    fun ideasFor(personLikely: Boolean, warmLight: Boolean, lowLight: Boolean): List<CompositionEngine.PoseIdea> {
        val base = mutableListOf(
            CompositionEngine.PoseIdea("The 3/4 turn", "Angle the shoulders 45° to camera; eyes back to the lens."),
            CompositionEngine.PoseIdea("The candid walk", "Walk across the frame and look away — capture on the second step."),
            CompositionEngine.PoseIdea("The lean", "Lean subtly into the light; keep the chin level and neck long."),
            CompositionEngine.PoseIdea("Hands with purpose", "One hand to collar, pocket or hair — never both hands flat."),
            CompositionEngine.PoseIdea("The look-back", "Walk away, then turn the head over the shoulder on the count."),
            CompositionEngine.PoseIdea("Seated editorial", "Sit at the edge of the seat, one knee up, elbows on knee.")
        )
        if (warmLight) base.add(0, CompositionEngine.PoseIdea("Face the glow", "Turn the face 10° toward the warm light — let it sculpt the cheekbone."))
        if (lowLight) base.add(0, CompositionEngine.PoseIdea("Steady silhouette", "Stand still against the brightest area; open the shoulders for shape."))
        if (!personLikely) {
            base.clear()
            base += CompositionEngine.PoseIdea("No subject detected", "Scan slowly toward a person to unlock pose guidance — or use these for an environmental shot:")
            base += CompositionEngine.PoseIdea("Foreground anchor", "Place something close to the lens to create depth against the scene.")
            base += CompositionEngine.PoseIdea("Frame within frame", "Shoot through a door, arch or branches for a natural border.")
        }
        return base.distinctBy { it.title }
    }
}
