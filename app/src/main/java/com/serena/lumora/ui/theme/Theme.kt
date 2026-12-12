package com.serena.lumora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ── Lumora editorial palette ────────────────────────────────────────────────
val Ink = Color(0xFF0E0E0C)          // deep charcoal-black
val InkSoft = Color(0xFF171713)
val Bone = Color(0xFFF4F1EA)         // warm paper
val BoneDim = Color(0xFFB9B4A7)
val Gold = Color(0xFFC8A96A)         // brass accent
val GoldSoft = Color(0x33C8A96A)
val Sage = Color(0xFF9DB29A)         // positive/score
val Rust = Color(0xFFC97B5A)         // warning
val Line = Color(0x1FF4F1EA)         // hairline on dark
val LineStrong = Color(0x33F4F1EA)

val Display = FontFamily.Serif
val Text = FontFamily.SansSerif

private val Scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Ink,
    secondary = Bone,
    onSecondary = Ink,
    background = Ink,
    onBackground = Bone,
    surface = InkSoft,
    onSurface = Bone,
    surfaceVariant = Color(0xFF201F19),
    onSurfaceVariant = BoneDim,
    outline = LineStrong,
    error = Rust
)

object LumoraType {
    val display = TextStyle(fontFamily = Display, fontWeight = FontWeight.Normal, fontSize = 34.sp, letterSpacing = (-0.5).sp, color = Bone)
    val title = TextStyle(fontFamily = Display, fontWeight = FontWeight.Normal, fontSize = 25.sp, letterSpacing = (-0.3).sp, color = Bone)
    val heading = TextStyle(fontFamily = Text, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = Bone)
    val body = TextStyle(fontFamily = Text, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp, color = BoneDim)
    val label = TextStyle(fontFamily = Text, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, letterSpacing = 1.6.sp, color = Gold)
    val micro = TextStyle(fontFamily = Text, fontWeight = FontWeight.Medium, fontSize = 9.5.sp, letterSpacing = 1.2.sp, color = BoneDim)
}

private val Typography = Typography(
    displayLarge = LumoraType.display,
    headlineMedium = LumoraType.title,
    titleMedium = LumoraType.heading,
    bodyMedium = LumoraType.body,
    labelMedium = LumoraType.micro
)

@Composable
fun LumoraTheme(content: @Composable () -> Unit) {
    // Lumora is a permanently editorial-dark experience.
    isSystemInDarkTheme()
    MaterialTheme(colorScheme = Scheme, typography = Typography, content = content)
}
