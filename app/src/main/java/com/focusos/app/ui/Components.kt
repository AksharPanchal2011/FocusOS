@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.focusos.app.ui

import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.focusos.app.data.Subject

fun subjectIcon(s: Subject?): ImageVector = when (s) {
    Subject.MATHS -> Icons.Rounded.Functions
    Subject.SCIENCE -> Icons.Rounded.Science
    Subject.IT -> Icons.Rounded.Code
    Subject.ENGLISH -> Icons.Rounded.MenuBook
    Subject.HINDI -> Icons.Rounded.Edit
    Subject.SS -> Icons.Rounded.Public
    null -> Icons.Rounded.Bedtime
}

/** Neo-brutal card: thick outline + hard shadow that the card sinks into when pressed. */
@Composable
fun Brutal(
    modifier: Modifier = Modifier,
    fill: Color = P.surface,
    shape: Shape = RoundedCornerShape(22.dp),
    shadow: Dp = 5.dp,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val p = P
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val night = p.mood == Mood.NIGHT
    val sh = if (night) 0.dp else shadow
    val push by animateDpAsState(if (pressed) sh else 0.dp, spring(dampingRatio = 0.5f, stiffness = 900f), label = "push")
    val sc by animateFloatAsState(if (pressed && night) 0.97f else 1f, spring(0.5f), label = "sc")
    Box(modifier.scale(sc), propagateMinConstraints = true) {
        if (sh > 0.dp) Box(Modifier.matchParentSize().offset(sh, sh).background(p.shadow, shape))
        val clickMod = if (onClick != null || onLongClick != null) Modifier.combinedClickable(src, null,
            onLongClick = onLongClick?.let { { haptic.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
            onClick = { onClick?.invoke() }) else Modifier
        Box(
            Modifier.offset(push, push)
                .clip(shape)
                .background(fill, shape)
                .then(if (night) Modifier.border(1.dp, p.line, shape) else Modifier.border(2.5.dp, p.line, shape))
                .then(clickMod)
                .padding(padding),
            content = content,
        )
    }
}

@Composable
fun Btn(
    text: String, modifier: Modifier = Modifier, fill: Color = P.accent, ink: Color = P.onAccent,
    icon: ImageVector? = null, iconTint: Color = ink, height: Dp = 54.dp, shadowColor: Color? = null, onClick: () -> Unit,
) {
    val p = P
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val night = p.mood == Mood.NIGHT
    val sh = if (night) 0.dp else 4.dp
    val push by animateDpAsState(if (pressed) sh else 0.dp, spring(0.45f, 1000f), label = "b")
    val sc by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.45f), label = "bs")
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.height(height).scale(if (night) sc else 1f)) {
        if (sh > 0.dp) Box(Modifier.matchParentSize().offset(sh, sh).background(shadowColor ?: p.shadow, shape))
        Row(
            Modifier.matchParentSize().offset(push, push).clip(shape).background(fill)
                .then(if (night) Modifier else Modifier.border(2.5.dp, p.line, shape))
                .clickable(src, null, onClick = onClick),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, style = body(16, 800), color = ink)
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, color: Color = P.accent, onClick: () -> Unit) {
    val p = P
    val bg by animateColorAsState(if (selected) color else p.chipBg, label = "c")
    val sc by animateFloatAsState(if (selected) 1.06f else 1f, spring(0.4f, 600f), label = "cs")
    val ink = if (selected) (if (color.luminance() > 0.5f) Color(0xFF141414) else Color.White) else p.ink
    Box(
        Modifier.scale(sc).clip(CircleShape).background(bg)
            .border(if (p.mood == Mood.NIGHT) 1.dp else 2.dp, if (p.mood == Mood.NIGHT) p.line else p.line, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, style = body(14, 700), color = ink) }
}

fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
fun SubjectSquare(s: Subject?, size: Dp = 40.dp, tint: Color? = null) {
    val p = P
    val c = tint ?: s?.color ?: p.muted.copy(alpha = 0.3f)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(c)
            .then(if (p.mood == Mood.NIGHT) Modifier else Modifier.border(2.dp, Color(0xFF141414), RoundedCornerShape(12.dp))),
        contentAlignment = Alignment.Center,
    ) { Icon(subjectIcon(s), null, tint = Color(0xFF141414), modifier = Modifier.size(size * 0.5f)) }
}

@Composable
fun SquareIconBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Brutal(Modifier.size(46.dp), shadow = 3.dp, shape = RoundedCornerShape(14.dp), onClick = onClick, padding = PaddingValues(0.dp)) {
        Icon(icon, desc, tint = P.ink, modifier = Modifier.align(Alignment.Center).size(22.dp))
    }
}

@Composable
fun Label(text: String, style: TextStyle = body(12, 800), color: Color = P.muted) = Text(text.uppercase(), style = style.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(1.2f, androidx.compose.ui.unit.TextUnitType.Sp)), color = color)

/** One-shot confetti burst in the subject colours. Change [key] to fire again. */
@Composable
fun Confetti(key: Any?, modifier: Modifier = Modifier, fire: Boolean = true) {
    if (!fire || Motion.instant) return
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { t.snapTo(0f); t.animateTo(1f, tween(2600, easing = LinearEasing)) }
    val colors = remember { listOf(Color(0xFF7B61FF), Color(0xFF2FBF71), Color(0xFFFF4F8B), Color(0xFFFFC83D), Color(0xFFFF8A3D), Color(0xFF3D7BFF)) }
    val parts = remember(key) {
        val r = java.util.Random()
        List(80) {
            val ang = Math.toRadians(-90.0 + (r.nextDouble() - 0.5) * 110)
            val sp = 900f + r.nextFloat() * 900f
            floatArrayOf(Math.cos(ang).toFloat() * sp, Math.sin(ang).toFloat() * sp, r.nextFloat() * 720f - 360f, r.nextInt(6).toFloat(), 8f + r.nextFloat() * 10f, r.nextFloat())
        }
    }
    if (t.value >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val s = t.value * 2.6f
        val ox = size.width / 2; val oy = size.height * 0.95f
        parts.forEach { pa ->
            val x = ox + pa[0] * s * 0.55f + kotlin.math.sin((s * 6 + pa[5] * 10).toDouble()).toFloat() * 14f
            val y = oy + pa[1] * s + 0.5f * 1500f * s * s
            val a = (1f - t.value).coerceIn(0f, 1f)
            rotate(pa[2] * s, androidx.compose.ui.geometry.Offset(x, y)) {
                drawRect(colors[pa[3].toInt()].copy(alpha = a), androidx.compose.ui.geometry.Offset(x - pa[4] / 2, y - pa[4] / 4), androidx.compose.ui.geometry.Size(pa[4], pa[4] / 2))
            }
        }
    }
}
