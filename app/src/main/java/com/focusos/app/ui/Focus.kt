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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.focusos.app.block.Session
import com.focusos.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val NightInk = Color(0xFFFFF4E6)
private val NightMuted = Color(0xFFC9D6F2)
private val Glass = Color(0x990A142C)

@Composable
fun RollingDigits(text: String, style: androidx.compose.ui.text.TextStyle, color: Color) {
    Row {
        text.forEachIndexed { i, ch ->
            AnimatedContent(ch, transitionSpec = {
                (slideInVertically(spring(0.75f, 400f)) { -it } + fadeIn()) togetherWith (slideOutVertically(tween(220)) { it } + fadeOut())
            }, label = "d$i") { c -> Text(c.toString(), style = style, color = color) }
        }
    }
}

@Composable
fun FocusScreen(a: ActiveSession, wide: Boolean, onParent: () -> Unit, onFinished: () -> Unit) {
    val ctx = LocalContext.current
    var rem by remember { mutableLongStateOf(Session.remainingMs(ctx, a)) }
    LaunchedEffect(a.id, a.durationMs) {
        while (true) {
            rem = Session.remainingMs(ctx, Store.data.active ?: break)
            if (rem <= 0) { Session.finish(ctx, false); onFinished(); break }
            delay(250)
        }
    }
    val total = a.durationMs.coerceAtLeast(1)
    val prog = (1f - rem.toFloat() / total).coerceIn(0f, 1f)
    val s = (rem / 1000).coerceAtLeast(0)
    val time = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    var note by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var musicOpen by remember { mutableStateOf(false) }
    val paper = a.paperId?.let { id -> Store.state.collectAsState().value.papers.firstOrNull { it.id == id } }

    Box(Modifier.fillMaxSize().background(Color(0xFF0F1E3C))) {
        NightScene(Modifier.fillMaxSize(), moon = false, ground = if (wide) 0.72f else 0.7f)
        val timer: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.clip(CircleShape).background(Glass).border(1.dp, Color(0x24FFFFFF), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(a.displayColor)); Spacer(Modifier.width(8.dp))
                    Text("${a.displaySubject} · ${a.task}", style = body(13, 700), color = NightInk, maxLines = 1)
                }
                Spacer(Modifier.height(24.dp))
                MoonTimer(prog, Modifier.size(if (wide) 280.dp else 240.dp))
                Spacer(Modifier.height(10.dp))
                RollingDigits(time, hd(if (wide) 70 else 60, 800), NightInk)
                Text(if (prog < 0.98f) "left · the moon fills as you go" else "almost there", style = body(13, 600), color = NightMuted)
            }
        }
        val side: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Glass).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(20.dp)).padding(16.dp)) {
                    Label("My if-then", color = Color(0xFFFF9F5A)); Spacer(Modifier.height(4.dp))
                    Text(a.ifThen, style = body(15, 600), color = NightInk)
                }
                val blocked = Store.state.collectAsState().value.active?.attempts?.size ?: 0
                AnimatedVisibility(blocked > 0) {
                    Text("Blocked apps tried: $blocked. That's okay, you came back.", style = body(13, 600), color = NightMuted)
                }
                AnimatedVisibility(note != null) {
                    Text(note ?: "", style = body(13, 700), color = Color(0xFF7FD9A8))
                }
                if (paper != null) Btn("Open the paper", Modifier.fillMaxWidth(), fill = a.displayColor, ink = Color(0xFF141414), icon = Icons.Rounded.Description) { reading = true }
                MusicMini(true) { musicOpen = true }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Jot a thought", Modifier.weight(1f), fill = Color(0xCC0A142C), ink = NightInk, icon = Icons.Rounded.EditNote) { note = "Noted. Back to it, it'll wait." }
                    Btn("Parent", Modifier.weight(0.7f), fill = Color(0xFFFF9F5A), ink = Color(0xFF1A1206), icon = Icons.Rounded.Shield, onClick = onParent)
                }
            }
        }
        if (wide) Row(Modifier.fillMaxSize().padding(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1.1f), contentAlignment = Alignment.Center) { timer() }
            Box(Modifier.weight(1f)) { side() }
        } else Column(Modifier.fillMaxSize().padding(22.dp).padding(top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            timer(); Spacer(Modifier.weight(1f)); side()
        }
        AnimatedVisibility(musicOpen, enter = slideInVertically(spring(0.85f, 320f)) { it / 3 } + fadeIn(), exit = fadeOut() + slideOutVertically { it / 4 }) {
            Box(Modifier.fillMaxSize().statusBarsPadding()) { MusicScreen(true) { musicOpen = false } }
        }
        AnimatedVisibility(reading && paper != null, enter = slideInVertically(spring(0.85f, 320f)) { it / 3 } + fadeIn(), exit = fadeOut() + slideOutVertically { it / 4 }) {
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) { paper?.let { PaperViewer(it, true) { reading = false } } }
        }
    }
}

@Composable
fun MoonPhaseIcon(level: Int, ink: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(34.dp)) {
        val r = size.minDimension / 2 - 3f
        drawCircle(ink, r, center, style = androidx.compose.ui.graphics.drawscope.Stroke(4f))
        when (level) {
            0 -> drawArc(ink, -90f, 180f, true, center.copy(x = center.x - r * 0.6f, y = center.y - r), androidx.compose.ui.geometry.Size(r * 1.2f, r * 2))
            1 -> drawArc(ink, -90f, 180f, true, center.copy(x = center.x - r, y = center.y - r), androidx.compose.ui.geometry.Size(r * 2, r * 2))
            else -> drawCircle(ink, r, center)
        }
    }
}

@Composable
fun CheckInScreen(log: SessionLog, onMark: (String) -> Unit = {}, onDone: () -> Unit) {
    var addingMistake by remember { mutableStateOf(false) }
    val p = P
    var focus by remember { mutableIntStateOf(-1) }
    var done by remember { mutableIntStateOf(-1) }
    var pulled by remember { mutableStateOf("") }
    val tops = log.attempts.groupBy { it.label }.maxByOrNull { it.value.size }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState()).padding(22.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        val mins = ((log.end - log.start) / 60000).toInt()
        Text(" BLOCK DONE · $mins MIN ", style = body(12, 800), color = Color(0xFF141414), modifier = Modifier.clip(CircleShape).background(Color(0xFF2FBF71)).border(2.dp, Color(0xFF141414), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
        Text(androidx.compose.ui.text.buildAnnotatedString {
            append("How did\n"); withStyle(serif(40).toSpanStyle()) { append(log.displayShort) }; append(" go?")
        }, style = hd(36), color = p.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Scattered", "Okay", "Deep").forEachIndexed { i, t ->
                val on = focus == i
                val sc by animateFloatAsState(if (on) 1.06f else 1f, spring(0.35f, 500f), label = "t")
                Brutal(Modifier.weight(1f).height(108.dp).scale(sc), fill = if (on) Color(0xFF2FBF71) else p.surface, shadow = if (on) 5.dp else 0.dp, onClick = { focus = i }, padding = PaddingValues(8.dp)) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        MoonPhaseIcon(i, if (on) Color(0xFF141414) else p.ink); Spacer(Modifier.height(8.dp))
                        Text(t, style = body(13, 800), color = if (on) Color(0xFF141414) else p.ink)
                    }
                }
            }
        }
        Text("Finished the task?", style = body(14, 700), color = p.muted)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(2.5.dp, p.line, RoundedCornerShape(14.dp)).background(p.surface)) {
            listOf("Yes" to 2, "Partly" to 1, "No" to 0).forEach { (t, v) ->
                val bg by animateColorAsState(if (done == v) Color(0xFFFFC83D) else Color.Transparent, label = "s")
                Box(Modifier.weight(1f).background(bg).clickable { done = v }.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                    Text(t, style = body(15, 800), color = if (done == v) Color(0xFF141414) else p.ink)
                }
            }
        }
        Text("Anything pull you away?", style = body(14, 700), color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Nothing", "Phone", "Tired", "Noise", "Thoughts", "Hungry").forEach { c -> Chip(c, pulled == c, onClick = { pulled = c }) }
        }
        if (tops != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFE6ECFF)).border(2.dp, Color(0xFF3D7BFF), RoundedCornerShape(16.dp)).padding(14.dp)) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFF3D7BFF)); Spacer(Modifier.width(10.dp))
            Text("You tried ${tops.key} ${tops.value.size} time${if (tops.value.size > 1) "s" else ""}, first at minute ${tops.value.first().minuteIn}. A break just before then might help.", style = body(13, 600), color = Color(0xFF1E2B57))
        }
        Spacer(Modifier.height(6.dp))
        if (log.paperId != null) Btn("Mark it with the scheme", Modifier.fillMaxWidth(), fill = log.subject.color, ink = Color(0xFF141414), icon = Icons.Rounded.FactCheck) {
            Store.update { d -> d.copy(sessions = d.sessions.map { if (it.id == log.id) it.copy(focus = focus, taskDone = done, pulledBy = pulled) else it }) }
            onMark(log.paperId)
        }
        Btn(if (addingMistake) "Close" else "Add a mistake card", Modifier.fillMaxWidth(), fill = p.surface, ink = p.ink, icon = Icons.Rounded.AddCard, height = 48.dp) { addingMistake = !addingMistake }
        AnimatedVisibility(addingMistake) { AddMistake(log.subject, log.task.take(40)) { addingMistake = false } }
        Btn("Save · take a 15 min break", Modifier.fillMaxWidth(), fill = p.ink, ink = p.bg, shadowColor = Color(0xFFFFC83D)) {
            Store.update { d -> d.copy(sessions = d.sessions.map { if (it.id == log.id) it.copy(focus = focus, taskDone = done, pulledBy = pulled) else it }) }
            onDone()
        }
        Spacer(Modifier.height(30.dp))
    }
    Confetti(log.id)
    }
}
