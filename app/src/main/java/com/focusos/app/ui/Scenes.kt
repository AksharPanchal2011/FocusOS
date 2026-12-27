package com.focusos.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.sin

private fun DrawScope.poly(c: Color, vararg pts: Pair<Float, Float>) {
    val p = Path()
    pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x * size.width, y * size.height) else p.lineTo(x * size.width, y * size.height) }
    p.close(); drawPath(p, c)
}

private fun DrawScope.pine(x: Float, base: Float, h: Float, w: Float, c: Color) {
    val p = Path().apply { moveTo(x, base - h); lineTo(x + w / 2, base); lineTo(x - w / 2, base); close() }
    drawPath(p, c)
}

/** Flat sunrise landscape: drifting clouds, flapping birds, breathing sun. */
@Composable
fun SunriseScene(modifier: Modifier, dim: Boolean = false, growth: Int = 0) {
    val t = rememberInfiniteTransition(label = "sun")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(26000, easing = LinearEasing)), label = "d")
    val flap by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "f")
    val breathe by t.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val growA = remember { Animatable(if (Motion.instant) 1f else 0f) }
    LaunchedEffect(growth) { growA.animateTo(1f, tween(2200, easing = FastOutSlowInEasing)) }
    val grow = growA.value
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFFBFE6F2), Color(0xFFFFE2B0), Color(0xFFFFC98A))))
        drawCircle(Color(0xFFFFF1B8).copy(alpha = 0.45f), h * 0.42f * breathe, Offset(w * 0.53f, h * 0.62f))
        drawCircle(Color(0xFFFFF1B8), h * 0.28f, Offset(w * 0.53f, h * 0.62f))
        // clouds
        val cw = Color.White.copy(alpha = 0.9f)
        for ((i, y) in listOf(0.3f, 0.2f).withIndex()) {
            val x = ((drift + i * 0.5f) % 1f) * (w + 160f) - 120f
            drawRoundRect(cw, Offset(x, h * y), Size(110f, 22f), androidx.compose.ui.geometry.CornerRadius(11f))
            drawRoundRect(cw, Offset(x + 30f, h * y + 28f), Size(80f, 18f), androidx.compose.ui.geometry.CornerRadius(9f))
        }
        // birds
        val wing = sin(flap * 2 * PI).toFloat() * 6f
        for ((bx, by) in listOf(0.46f to 0.33f, 0.53f to 0.27f, 0.6f to 0.36f)) {
            val x = bx * w + drift * 40f; val y = by * h
            val p = Path().apply { moveTo(x - 9f, y - wing); lineTo(x, y); lineTo(x + 9f, y - wing) }
            drawPath(p, Color(0xFF7A4A35), style = Stroke(3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        poly(Color(0xFFE98E5D), 0f to 0.77f, 0.15f to 0.55f, 0.26f to 0.68f, 0.38f to 0.5f, 0.5f to 0.73f, 0.65f to 0.56f, 0.8f to 0.7f, 0.92f to 0.52f, 1f to 0.61f, 1f to 1f, 0f to 1f)
        poly(Color(0xFFB85C3C), 0f to 0.86f, 0.18f to 0.7f, 0.33f to 0.83f, 0.47f to 0.72f, 0.65f to 0.86f, 0.83f to 0.73f, 1f to 0.83f, 1f to 1f, 0f to 1f)
        poly(Color(0xFF23344F), 0f to 0.9f, 0.3f to 0.93f, 0.55f to 0.89f, 1f to 0.9f, 1f to 1f, 0f to 1f)
        poly(Color(0xFF5E7BA6), 0.41f to 1f, 0.5f to 0.92f, 0.58f to 0.89f, 0.66f to 0.93f, 0.73f to 1f)
        val pc = Color(0xFF23344F)
        pine(w * 0.07f, h * 0.91f, h * 0.24f, 20f, pc); pine(w * 0.12f, h * 0.92f, h * 0.16f, 15f, pc)
        pine(w * 0.86f, h * 0.91f, h * 0.26f, 20f, pc); pine(w * 0.92f, h * 0.92f, h * 0.17f, 15f, pc)
        // Streak garden: one new tree per streak day (up to 14), growing in with grow
        val spots = listOf(0.2f, 0.78f, 0.27f, 0.71f, 0.33f, 0.36f, 0.64f, 0.16f, 0.42f, 0.58f, 0.24f, 0.75f, 0.03f, 0.97f)
        val tc = listOf(Color(0xFF3FA36B), Color(0xFF58B97E), Color(0xFF2F8A5A))
        for (i in 0 until minOf(growth, spots.size)) {
            val g = (grow * growth - i).coerceIn(0f, 1f)
            if (g <= 0f) continue
            val x = w * spots[i]; val base = h * (0.94f + (i % 3) * 0.015f)
            pine(x, base, h * (0.17f + (i % 4) * 0.035f) * g, (14f + (i % 3) * 4f) * g, tc[i % 3])
        }
        if (dim) drawRect(Color.Black.copy(alpha = 0.18f))
    }
}

/** Moonlit mountains with twinkling stars. [ground] = where the landscape sits (0..1 of height). */
@Composable
fun NightScene(modifier: Modifier, moon: Boolean = true, ground: Float = 0.55f) {
    val t = rememberInfiniteTransition(label = "night")
    val tw by t.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "tw")
    val glow by t.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(3500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    val stars = remember { List(46) { Triple(Math.random().toFloat(), Math.random().toFloat() * 0.9f, Math.random().toFloat()) } }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF16264A), Color(0xFF2B4C84))))
        stars.forEach { (x, y, ph) ->
            if (y < ground) {
                val a = 0.35f + 0.65f * ((sin((tw + ph) * 2 * PI).toFloat() + 1f) / 2f)
                drawCircle(Color.White.copy(alpha = a), 1.4f + ph * 2.2f, Offset(x * w, y * h))
            }
        }
        if (moon) {
            val c = Offset(w * 0.76f, h * ground * 0.38f); val r = minOf(w, h) * 0.085f
            drawCircle(Color(0xFFFFF6D8).copy(alpha = 0.12f), r * 1.7f * glow, c)
            drawCircle(Color(0xFFFFF6D8), r, c)
            drawCircle(Color(0xFF22386B), r * 0.9f, c + Offset(r * 0.42f, -r * 0.3f))
        }
        val g = ground
        poly(Color(0xFF3A78D8), 0f to g + 0.12f, 0.17f to g, 0.33f to g + 0.08f, 0.53f to g - 0.1f, 0.72f to g + 0.06f, 0.89f to g - 0.02f, 1f to g + 0.05f, 1f to 1f, 0f to 1f)
        poly(Color(0xFF9CC2F5), 0.53f to g - 0.1f, 0.47f to g - 0.03f, 0.52f to g - 0.04f, 0.555f to g - 0.01f, 0.6f to g - 0.05f)
        poly(Color(0xFF1F55B0), 0f to g + 0.2f, 0.22f to g + 0.1f, 0.42f to g + 0.18f, 0.64f to g + 0.09f, 0.83f to g + 0.17f, 1f to g + 0.13f, 1f to 1f, 0f to 1f)
        poly(Color(0xFF132A57), 0f to g + 0.28f, 0.3f to g + 0.24f, 0.6f to g + 0.29f, 1f to g + 0.25f, 1f to 1f, 0f to 1f)
        val pc = Color(0xFF0D1D3D); val base = h * (g + 0.27f)
        listOf(0.04f to 0.16f, 0.1f to 0.1f, 0.7f to 0.2f, 0.77f to 0.13f, 0.84f to 0.24f, 0.92f to 0.12f).forEach { (x, hh) -> pine(w * x, base, h * hh * 0.7f, w * 0.06f, pc) }
    }
}

/** Ring + moon that fills from new to full as [progress] goes 0..1. */
@Composable
fun MoonTimer(progress: Float, modifier: Modifier, ring: Color = Color(0xFFFF9F5A), track: Color = Color.White.copy(alpha = 0.14f), sky: Color = Color(0xFF1D3566)) {
    val p by animateFloatAsState(progress, tween(900), label = "mp")
    val t = rememberInfiniteTransition(label = "mt")
    val glow by t.animateFloat(0.9f, 1.1f, infiniteRepeatable(tween(3000), RepeatMode.Reverse), label = "mg")
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = center
        val sw = r * 0.06f
        drawCircle(track, r - sw, c, style = Stroke(sw))
        drawArc(ring, -90f, 360f * p, false, Offset(c.x - r + sw, c.y - r + sw), Size((r - sw) * 2, (r - sw) * 2), style = Stroke(sw, cap = StrokeCap.Round))
        val mr = r * 0.56f
        drawCircle(Color(0xFFFFF6D8).copy(alpha = 0.1f), mr * 1.3f * glow, c)
        drawCircle(Color(0xFFFFF6D8), mr, c)
        // shadow disc slides off as progress grows: new moon -> full moon
        val dx = mr * 2.1f * p.coerceIn(0f, 1f)
        if (p < 0.999f) {
            val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, mr)) }
            clipPath(clip) { drawCircle(sky, mr * 1.02f, c + Offset(dx, -dx * 0.25f)) }
        }
    }
}
