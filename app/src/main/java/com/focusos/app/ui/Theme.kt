package com.focusos.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp
import com.focusos.app.R
import com.focusos.app.data.ThemeMode
import java.time.LocalTime

enum class Mood { LIGHT, DARK, NIGHT }

data class Pal(
    val mood: Mood,
    val bg: Color, val surface: Color, val ink: Color, val muted: Color,
    val line: Color, val shadow: Color, val accent: Color, val onAccent: Color,
    val parent: Color, val chipBg: Color, val navBg: Color,
)

val LightPal = Pal(Mood.LIGHT, Color(0xFFFBF6EC), Color.White, Color(0xFF141414), Color(0xFF5B574E),
    Color(0xFF141414), Color(0xFF141414), Color(0xFF141414), Color.White, Color(0xFFFF9F5A), Color.White, Color.White)
val DarkPal = Pal(Mood.DARK, Color(0xFF16171B), Color(0xFF24262D), Color(0xFFF4EFE3), Color(0xFFABA699),
    Color(0xFFF4EFE3), Color(0xFF000000), Color(0xFFF4EFE3), Color(0xFF141414), Color(0xFFFF9F5A), Color(0xFF24262D), Color(0xFF24262D))
val NightPal = Pal(Mood.NIGHT, Color(0xFF0F1E3C), Color(0xFF132850), Color(0xFFFFF4E6), Color(0xFF9FB3D9),
    Color(0x33FFFFFF), Color(0x00000000), Color(0xFFFF9F5A), Color(0xFF1A1206), Color(0xFFFF9F5A), Color(0x1AFFFFFF), Color(0xD90E1A34))

fun moodFor(mode: ThemeMode, now: LocalTime = LocalTime.now()): Mood = when (mode) {
    ThemeMode.LIGHT -> Mood.LIGHT
    ThemeMode.DARK -> Mood.DARK
    ThemeMode.NIGHT -> Mood.NIGHT
    ThemeMode.AUTO -> if (now.hour >= 20 || now.hour < 6) Mood.NIGHT else Mood.LIGHT
}

fun palFor(m: Mood) = when (m) { Mood.LIGHT -> LightPal; Mood.DARK -> DarkPal; Mood.NIGHT -> NightPal }

@Composable
fun animatedPal(target: Pal): Pal {
    val t = tween<Color>(650)
    @Composable fun a(c: Color) = animateColorAsState(c, t, label = "pal").value
    return target.copy(
        bg = a(target.bg), surface = a(target.surface), ink = a(target.ink), muted = a(target.muted),
        line = a(target.line), shadow = a(target.shadow), accent = a(target.accent), onAccent = a(target.onAccent),
        chipBg = a(target.chipBg), navBg = a(target.navBg),
    )
}

val LocalPal = staticCompositionLocalOf { LightPal }
val P: Pal @Composable get() = LocalPal.current

@OptIn(ExperimentalTextApi::class)
private fun archivo(w: Int) = Font(R.font.archivo, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
@OptIn(ExperimentalTextApi::class)
private fun dm(w: Int) = Font(R.font.dm_sans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Archivo = FontFamily(archivo(600), archivo(700), archivo(800), archivo(900))
val Serif = FontFamily(Font(R.font.instrument_serif_italic, FontWeight.Normal, FontStyle.Italic))
val Body = FontFamily(dm(400), dm(500), dm(600), dm(700), dm(800))

fun hd(size: Int, w: Int = 800) = TextStyle(fontFamily = Archivo, fontWeight = FontWeight(w), fontSize = size.sp, lineHeight = (size * 1.05).sp, letterSpacing = (-0.03 * size).sp)
fun serif(size: Int) = TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = size.sp, lineHeight = (size * 1.05).sp)
fun body(size: Int, w: Int = 500) = TextStyle(fontFamily = Body, fontWeight = FontWeight(w), fontSize = size.sp, lineHeight = (size * 1.4).sp)

object Motion { @JvmField var instant = false }
