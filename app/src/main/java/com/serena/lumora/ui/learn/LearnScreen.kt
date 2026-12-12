package com.serena.lumora.ui.learn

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.serena.lumora.data.media.Media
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

private data class Lesson(
    val kicker: String,
    val title: String,
    val read: String,
    val practice: String
)

private val lessons = listOf(
    Lesson(
        "01 · COMPOSITION", "The rule of thirds",
        "Divide the frame with two horizontal and two vertical lines. Placing your subject where lines cross creates tension and balance at once. Centring is not wrong — it is a deliberate choice for symmetry and stillness.",
        "Turn on the thirds grid in Lumora's camera and frame five photographs with the subject's eyes on the upper third line."
    ),
    Lesson(
        "02 · COMPOSITION", "Leading lines",
        "Roads, railings, shadows and shorelines pull the viewer's eye through the frame. Lines that start at a corner and end on your subject create depth. Diagonal lines feel dynamic; horizontal lines feel calm.",
        "Use Find the shot: look for a strong line and position yourself so it points at your subject."
    ),
    Lesson(
        "03 · COMPOSITION", "Symmetry & geometry",
        "Architecture, reflections and corridors invite axis-aligned shots. Stand exactly on the centre axis, keep verticals parallel, and let the horizon sit level — Lumora's horizon indicator helps.",
        "Find a symmetrical scene, centre yourself, and use the level line until it turns green before capturing."
    ),
    Lesson(
        "04 · COMPOSITION", "Negative space",
        "Empty sky, blank walls and still water give a photograph room to breathe. Minimal frames rely on a small subject and a large, quiet field — often one third subject, two thirds space.",
        "Compose a portrait where the subject occupies under one third of the frame, surrounded by clean space."
    ),
    Lesson(
        "05 · PEOPLE", "Portrait composition",
        "Photograph at eye level, keep the eyes in sharp focus, and use a longer focal length (2× or 3×) to compress features naturally. Leave space in the direction the subject looks.",
        "Take three portraits at 1×, 2× and 3× and compare the face rendering."
    ),
    Lesson(
        "06 · PEOPLE", "Posing people",
        "Give people something to do: a 3/4 shoulder turn, a hand in a pocket, a candid walk. Direct small changes, not grand poses. Capture between instructions — the in-between moments are often the best.",
        "Use the pose cards in Discover with a friend and capture the moment after each instruction."
    ),
    Lesson(
        "07 · STREET", "Street photography",
        "Anticipate scenes: find light and a background first, then wait for a person to enter the frame. Keep your camera ready at 1× and shoot quietly. Respect people's privacy and local rules.",
        "Choose one background and wait for three different subjects to pass through it."
    ),
    Lesson(
        "08 · LANDSCAPE", "Landscapes",
        "Shoot the hour after sunrise and before sunset. Level the horizon, use foreground interest for depth, and stop down where the device allows. A distant subject gains scale from a close foreground.",
        "Capture one landscape with a foreground element in the lower third and compare with a plain shot."
    ),
    Lesson(
        "09 · EXPOSURE", "The exposure triangle",
        "ISO, shutter speed and lens aperture trade off against each other. Bright light means low ISO and fast shutter. Evening light forces a choice: raise ISO for speed, or slow the shutter and hold still.",
        "Open Fine controls, set ISO manually on a supported device, and observe how the preview reacts."
    ),
    Lesson(
        "10 · LIGHT", "Reading light",
        "Hard side light sculpts faces; overcast light flatters and flattens; backlight creates silhouettes and halos. Golden hour is warm and low — soften it with exposure compensation instead of filters.",
        "Photograph the same subject front-lit, side-lit and back-lit within one session."
    ),
    Lesson(
        "11 · LENSES", "Focal length & zoom",
        "1× is the natural eye view, wider lenses exaggerate foregrounds, and 2–3× compresses backgrounds behind portraits. Beyond the sensor's native range Lumora labels zoom as digital — use it when framing needs it, not for 'more detail'.",
        "Capture one scene at 0.5×, 1×, 2×, 5× and compare perspective and detail."
    ),
    Lesson(
        "12 · CRAFT", "Film photography",
        "Film looks are about restraint: soft highlight roll-off, gentle contrast, grain and slightly lifted blacks. Start from a Lumora film preset, then reduce it by half — subtlety is the difference between style and gimmick.",
        "Open Film Lab, apply Warm Film, then halve its strength with the sliders to taste."
    )
)

@Composable
fun LearnScreen(onTryCamera: () -> Unit) {
    var open by remember { mutableStateOf<Lesson?>(null) }
    val ctx = LocalContext.current

    Box(Modifier.fillMaxSize().background(Ink)) {
        if (open == null) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
                        EditorialHeader(
                            kicker = "LEARN PHOTOGRAPHY",
                            title = "Twelve short lessons",
                            subtitle = "Visual fundamentals you can practise immediately in Lumora.",
                            trailing = { Pill("CAMERA", color = Gold, onClick = onTryCamera) }
                        )
                    }
                }
                items(lessons) { l ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(InkSoft)
                            .border(1.dp, Line, RoundedCornerShape(16.dp))
                            .clickable { open = l }
                            .padding(14.dp)
                    ) {
                        LumoraLabel(l.kicker)
                        Spacer(Modifier.height(4.dp))
                        Text(l.title, style = LumoraType.heading)
                        Spacer(Modifier.height(3.dp))
                        Text(l.read, style = LumoraType.micro, color = BoneDim, maxLines = 2)
                    }
                }
                item {
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Hairline()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "LUMORA · SEE BEYOND THE FRAME",
                            style = LumoraType.micro, color = BoneDim
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "A note on inspiration: Lumora's composition-guidance spirit is inspired by Framed, and its configuration studio by LMC 8.4. Lumora is an independent app — it does not bundle or redistribute either product.",
                            style = LumoraType.micro.copy(color = BoneDim)
                        )
                        Spacer(Modifier.height(30.dp))
                    }
                }
            }
        } else {
            LessonDetail(open!!, onBack = { open = null }, onPractice = onTryCamera)
        }
    }
}

@Composable
private fun LessonDetail(l: Lesson, onBack: () -> Unit, onPractice: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = Bone) }
            LumoraLabel(l.kicker)
        }
        Column(Modifier.padding(horizontal = 22.dp)) {
            Text(l.title, style = LumoraType.display)
            Spacer(Modifier.height(14.dp))
            Text(l.read, style = LumoraType.body.copy(color = Bone))
            Spacer(Modifier.height(18.dp))
            // Simple visual diagram for thirds-based lessons
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                drawRect(Gold.copy(alpha = 0.15f))
                drawRect(Gold.copy(alpha = 0.6f), style = Stroke(2f))
                for (i in 1..2) {
                    drawLine(Bone.copy(alpha = 0.5f), Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1.5f)
                    drawLine(Bone.copy(alpha = 0.5f), Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1.5f)
                }
                drawCircle(Gold, 7f, Offset(size.width * 2f / 3f, size.height / 3f))
            }
            Spacer(Modifier.height(18.dp))
            LumoraLabel("PRACTISE NOW")
            Spacer(Modifier.height(6.dp))
            Text(l.practice, style = LumoraType.body)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("OPEN CAMERA", color = Gold, filled = true, onClick = onPractice)
                Pill("BACK TO LESSONS", color = Bone, onClick = onBack)
            }
            Spacer(Modifier.height(50.dp))
        }
    }
}
