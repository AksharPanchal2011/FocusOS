@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.focusos.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.focusos.app.data.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Composable
fun Doodle(color: Color, modifier: Modifier = Modifier) {
    val prog = remember { Animatable(if (Motion.instant) 1f else 0f) }
    LaunchedEffect(Unit) { prog.animateTo(1f, tween(900, 200, FastOutSlowInEasing)) }
    Canvas(modifier.size(130.dp, 14.dp)) {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(4f, size.height * 0.65f)
            cubicTo(size.width * 0.2f, 0f, size.width * 0.3f, size.height, size.width * 0.45f, size.height * 0.45f)
            cubicTo(size.width * 0.6f, 0f, size.width * 0.75f, size.height, size.width - 4f, size.height * 0.35f)
        }
        val m = android.graphics.PathMeasure(p.asAndroidPath(), false)
        val seg = android.graphics.Path(); m.getSegment(0f, m.length * prog.value, seg, true)
        drawPath(androidx.compose.ui.graphics.Path().apply { asAndroidPath().set(seg) }, color, style = Stroke(6f, cap = StrokeCap.Round))
    }
}

@Composable
fun ModePill(onPick: (ThemeMode) -> Unit) {
    val p = P
    val cur = Store.state.collectAsState().value.settings.theme
    val items = listOf(ThemeMode.LIGHT to Icons.Rounded.WbSunny, ThemeMode.DARK to Icons.Rounded.Contrast, ThemeMode.NIGHT to Icons.Rounded.Bedtime)
    Row(
        Modifier.clip(CircleShape).background(p.navBg).border(if (p.mood == Mood.NIGHT) 1.dp else 2.dp, p.line, CircleShape).padding(3.dp),
    ) {
        items.forEach { (m, ic) ->
            val on = cur == m || (cur == ThemeMode.AUTO && moodFor(ThemeMode.AUTO).name == m.name)
            val bg by animateColorAsState(if (on) (if (m == ThemeMode.LIGHT) Color(0xFFFFC83D) else if (m == ThemeMode.NIGHT) Color(0xFFFF9F5A) else p.ink) else Color.Transparent, label = "m")
            val tint = if (on) (if (m == ThemeMode.DARK) p.bg else Color(0xFF141414)) else p.muted
            Box(Modifier.size(38.dp, 32.dp).clip(CircleShape).background(bg).clickable { onPick(m) }, contentAlignment = Alignment.Center) {
                Icon(ic, m.name, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun CountUp(target: Int, style: androidx.compose.ui.text.TextStyle, color: Color) {
    val a = remember { Animatable(if (Motion.instant) target.toFloat() else 0f) }
    LaunchedEffect(target) { a.animateTo(target.toFloat(), tween(1100, easing = FastOutSlowInEasing)) }
    Text(a.value.toInt().toString(), style = style, color = color)
}

fun greetingWord(): String { val h = java.time.LocalTime.now().hour; return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; h < 20 -> "Good evening"; else -> "Good night" } }

@Composable
fun TodayScreen(
    d: AppData,
    wide: Boolean,
    onStart: (Block) -> Unit,
    onBlock: (Block) -> Unit,
    onSettings: () -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onRevision: () -> Unit = {},
    onMusic: () -> Unit = {},
    onFreeFocus: () -> Unit = {},
    onAllowedApps: () -> Unit = {},
) {
    val p = P
    val streak = remember(d.sessions.size) { Stats.streak(d) }
    val today = LocalDate.now()
    val blocks = d.blocks[today].orEmpty()
    val nowMin = Planner.nowMin()
    val next = blocks.firstOrNull { it.kind == BlockKind.STUDY && it.status == BlockStatus.PLANNED && it.endMin > nowMin }
        ?: blocks.firstOrNull { it.kind == BlockKind.STUDY && it.status == BlockStatus.PLANNED }
    val exam = Exams.next(d.settings, today)
    val days = exam?.let { ChronoUnit.DAYS.between(today, it.date).toInt() } ?: 0

    if (p.mood == Mood.NIGHT) { NightToday(d, blocks, wide, onBlock, onTheme, onSettings, onMusic, onFreeFocus, onAllowedApps); return }

    val header: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SquareIconBtn(Icons.Rounded.Settings, "Settings", onSettings)
            Spacer(Modifier.width(10.dp))
            SquareIconBtn(Icons.Rounded.MusicNote, "Music", onMusic)
            Spacer(Modifier.weight(1f))
            ModePill(onTheme)
        }
        Spacer(Modifier.height(18.dp))
        Text(today.format(DateTimeFormatter.ofPattern("EEE, MMM d")) + " · " + if (d.settings.dayMode == DayMode.SCHOOL) "School day" else "Holiday day", style = body(14, 700), color = p.muted)
        Spacer(Modifier.height(4.dp))
        Text(buildAnnotatedString {
            append("Hey ")
            withStyle(serif(40).toSpanStyle()) { append(d.settings.name + ",") }
            append("\n")
            append(if (next != null) "${next.subject?.short} is next." else "All done today.")
        }, style = hd(36), color = p.ink)
        Doodle(if (p.mood == Mood.DARK) Color(0xFF8FB2FF) else Subject.SS.color)
    }
    val hero: @Composable (Modifier) -> Unit = { m ->
        Brutal(m.fillMaxWidth(), padding = PaddingValues(0.dp), shape = RoundedCornerShape(24.dp)) {
            SunriseScene(Modifier.fillMaxSize(), dim = p.mood == Mood.DARK, growth = streak)
            StreakPill(streak, Modifier.align(Alignment.TopStart).padding(12.dp))
            if (exam != null) Row(Modifier.align(Alignment.BottomStart).padding(12.dp).clip(CircleShape).background(p.surface).border(2.dp, p.line, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${exam.kind.label} · ${exam.subject.short} in ", style = body(13, 700), color = p.ink)
                CountUp(days, body(13, 800), p.ink)
                Text(if (days == 1) " day" else " days", style = body(13, 700), color = p.ink)
            }
        }
    }
    val upNext: @Composable () -> Unit = {
        if (next != null) {
            // A small nudge every few seconds so the next block asks to be started
            val nudge = remember { Animatable(0f) }
            LaunchedEffect(next.id) {
                if (Motion.instant) return@LaunchedEffect
                while (true) {
                    kotlinx.coroutines.delay(7000)
                    listOf(-1.6f, 1.4f, -0.9f, 0.5f, 0f).forEach { nudge.animateTo(it, spring(0.4f, 1400f)) }
                }
            }
            Box(Modifier.graphicsLayer { rotationZ = nudge.value }) { UpNextCard(next) { onStart(next) } }
            Spacer(Modifier.height(14.dp))
        }
        FreeFocusQuickRow(d, onFreeFocus, onAllowedApps)
        if (d.mistakes.any { !it.cleared }) { Spacer(Modifier.height(14.dp)); RevisionDueCard(d, onRevision) }
    }
    val list: @Composable () -> Unit = { Timeline(blocks, nowMin, onBlock) }

    if (wide) {
        Row(Modifier.fillMaxSize().padding(28.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                header(); Spacer(Modifier.height(16.dp)); list(); Spacer(Modifier.height(40.dp))
            }
            Column(Modifier.weight(1.15f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                hero(Modifier.height(240.dp))
                upNext()
                BoardStrip(d)
                Spacer(Modifier.height(30.dp))
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 16.dp, bottom = 120.dp)) {
            header()
            Spacer(Modifier.height(14.dp))
            hero(Modifier.height(130.dp))
            Spacer(Modifier.height(18.dp))
            upNext()
            Spacer(Modifier.height(18.dp))
            list()
        }
    }
}

@Composable
fun FreeFocusQuickRow(d: AppData, onFreeFocus: () -> Unit, onAllowedApps: () -> Unit) {
    val p = P
    val allowedCount = d.settings.allowed.size
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Brutal(
            Modifier.weight(1.15f),
            fill = p.surface,
            shadow = 4.dp,
            shape = RoundedCornerShape(20.dp),
            padding = PaddingValues(14.dp),
            onClick = onFreeFocus,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3D7BFF)).border(2.dp, p.line, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Bolt, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text("START", style = body(11, 800), color = Color(0xFF141414), modifier = Modifier.clip(CircleShape).background(Color(0xFFFFC83D)).border(1.5.dp, p.line, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Column {
                    Text("Free Focus", style = hd(18), color = p.ink)
                    Text("Any subject · custom timer", style = body(12, 600), color = p.muted, maxLines = 1)
                }
            }
        }
        Brutal(
            Modifier.weight(0.85f),
            fill = p.surface,
            shadow = 4.dp,
            shape = RoundedCornerShape(20.dp),
            padding = PaddingValues(14.dp),
            onClick = onAllowedApps,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2FBF71)).border(2.dp, p.line, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Apps, null, tint = Color(0xFF141414), modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.ChevronRight, null, tint = p.muted, modifier = Modifier.size(20.dp))
                }
                Column {
                    Text("Allowed apps", style = hd(18), color = p.ink, maxLines = 1)
                    Text(
                        if (d.settings.strict) "$allowedCount · Strict" else "$allowedCount allowed",
                        style = body(12, 600),
                        color = p.muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun UpNextCard(b: Block, onStart: () -> Unit) {
    val c = b.subject?.color ?: Color(0xFFFFC83D)
    val ink = if (c.luminance() > 0.5f) Color(0xFF141414) else Color.White
    Brutal(Modifier.fillMaxWidth(), fill = c, shape = RoundedCornerShape(24.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("UP NEXT · ${Planner.fmt(b.startMin)}", style = body(12, 800), color = ink)
                Spacer(Modifier.weight(1f))
                Text("${b.durationMin} min", style = body(12, 800), color = ink, modifier = Modifier.border(2.dp, ink, CircleShape).padding(horizontal = 10.dp, vertical = 2.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(b.subject?.label ?: "", style = hd(28), color = ink)
            Text(b.task, style = body(14, 600), color = ink)
            Spacer(Modifier.height(4.dp))
            Text("Why: ${b.why}", style = body(12, 500), color = ink.copy(alpha = 0.75f))
            Spacer(Modifier.height(12.dp))
            Btn("Start focus", Modifier.fillMaxWidth(), fill = Color(0xFF141414), ink = Color.White, icon = Icons.Rounded.PlayArrow, iconTint = Color(0xFFFFC83D), shadowColor = Color(0xFF141414).copy(alpha = 0.35f), onClick = onStart)
        }
    }
}

@Composable
fun Timeline(blocks: List<Block>, nowMin: Int, onBlock: (Block) -> Unit) {
    val p = P
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEachIndexed { i, b ->
            var shown by remember(b.id) { mutableStateOf(Motion.instant) }
            LaunchedEffect(b.id) { delay(60L * i); shown = true }
            AnimatedVisibility(shown, enter = fadeIn(tween(350)) + slideInVertically(spring(0.7f, 300f)) { it / 2 }) {
                val done = b.status == BlockStatus.DONE || b.status == BlockStatus.SKIPPED
                val now = b.startMin <= nowMin && nowMin < b.endMin && !done
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onBlock(b) }
                        .graphicsLayer { alpha = if (done) 0.5f else 1f }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SubjectSquare(b.subject, 40.dp, tint = if (b.kind == BlockKind.FREE || b.kind == BlockKind.WIND_DOWN || b.kind == BlockKind.SCHOOL && b.subject == null) p.muted.copy(alpha = 0.25f) else null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(when (b.kind) { BlockKind.HINDI_WRITING -> "Hindi writing studio"; BlockKind.STUDY -> b.subject?.label ?: ""; else -> b.task.substringBefore(",") }, style = body(15, 700), color = p.ink)
                        Text(if (b.kind == BlockKind.STUDY) b.task else "${b.durationMin} min", style = body(12, 500), color = p.muted, maxLines = 1)
                    }
                    Text(when { b.status == BlockStatus.DONE -> "Done"; b.status == BlockStatus.SKIPPED -> "Moved"; now -> "Now"; else -> Planner.fmt(b.startMin) }, style = body(12, 800), color = if (now) p.ink else p.muted)
                }
            }
        }
    }
}

@Composable
fun BoardStrip(d: AppData) {
    val p = P
    val today = LocalDate.now()
    Column {
        Text("Board papers · all at 10:30 AM", style = body(15, 800), color = p.ink)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Exams.boards(d.settings).forEach { e ->
                val past = e.date.isBefore(today)
                Column(Modifier.weight(1f).graphicsLayer { alpha = if (past) 0.45f else 1f }.clip(RoundedCornerShape(12.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(12.dp))) {
                    Box(Modifier.fillMaxWidth().height(10.dp).background(e.subject.color))
                    Column(Modifier.padding(8.dp)) {
                        Text(e.date.format(DateTimeFormatter.ofPattern("MMM d")), style = body(11, 800), color = p.ink)
                        Text(e.subject.short, style = body(11, 600), color = p.muted, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun NightToday(
    d: AppData,
    blocks: List<Block>,
    wide: Boolean,
    onBlock: (Block) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onSettings: () -> Unit,
    onMusic: () -> Unit = {},
    onFreeFocus: () -> Unit = {},
    onAllowedApps: () -> Unit = {},
) {
    val p = P
    val nowMin = Planner.nowMin()
    val rest = blocks.filter { it.endMin > nowMin - 120 }
    Box(Modifier.fillMaxSize()) {
        NightScene(Modifier.fillMaxWidth().height(if (wide) 330.dp else 400.dp), ground = 0.5f)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(greetingWord() + ",", style = hd(36), color = p.ink)
                    Text(d.settings.name, style = serif(40), color = p.ink)
                    Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d")) + " · night mode", style = body(13, 600), color = Color(0xFFC9D6F2))
                }
                Column(horizontalAlignment = Alignment.End) {
                    ModePill(onTheme); Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x66000000)).clickable(onClick = onSettings), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Settings, "Settings", tint = Color.White) }
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x66000000)).clickable(onClick = onMusic), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MusicNote, "Music", tint = Color.White) }
                    }
                }
            }
            Spacer(Modifier.height(if (wide) 150.dp else 220.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(p.bg).padding(22.dp).padding(bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tonight", style = hd(22), color = p.ink); Spacer(Modifier.weight(1f))
                    Text("Screen warmed", style = body(12, 800), color = p.accent)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.weight(1.1f).clip(RoundedCornerShape(16.dp)).background(p.accent.copy(alpha = 0.16f)).border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).clickable(onClick = onFreeFocus).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Bolt, null, tint = p.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Free Focus", style = body(14, 800), color = p.ink)
                            Text("Any subject", style = body(11, 600), color = p.muted)
                        }
                    }
                    Row(
                        Modifier.weight(0.9f).clip(RoundedCornerShape(16.dp)).background(Color(0x14FFFFFF)).border(1.dp, p.line, RoundedCornerShape(16.dp)).clickable(onClick = onAllowedApps).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Apps, null, tint = Color(0xFF7FD9A8), modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Allowed apps", style = body(14, 800), color = p.ink, maxLines = 1)
                            Text("${d.settings.allowed.size} allowed", style = body(11, 600), color = p.muted)
                        }
                    }
                }
                if (rest.isEmpty()) Text("Nothing left. Rest up.", style = body(15, 600), color = p.muted)
                rest.forEach { b ->
                    val active = b.startMin <= nowMin && nowMin < b.endMin && b.status != BlockStatus.DONE
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onBlock(b) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(if (active) p.accent else Color(0x14FFFFFF)), contentAlignment = Alignment.Center) {
                            Icon(if (b.kind == BlockKind.WIND_DOWN) Icons.Rounded.Bedtime else subjectIcon(b.subject), null, tint = if (active) p.onAccent else Color(0xFFC9D6F2), modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(when (b.kind) { BlockKind.STUDY -> b.subject?.label ?: ""; BlockKind.HINDI_WRITING -> "Hindi writing studio"; else -> b.task.substringBefore(",") }, style = body(15, 700), color = p.ink)
                            Text(if (b.status == BlockStatus.DONE) "done" else if (active) "now" else b.task, style = body(12, 500), color = if (active) Color(0xFFFFB98A) else p.muted, maxLines = 1)
                        }
                        Text(Planner.fmtAmPm(b.startMin), style = body(12, 600), color = p.muted)
                    }
                }
            }
        }
    }
}
