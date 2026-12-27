@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.focusos.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.focusos.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

private val Ink = Color(0xFF141414)

// ---------------- photos ----------------
/** Opens the camera; on success the photo is shrunk to ~1600px and its path (inside app files) is returned. */
@Composable
fun rememberPhotoTaker(onDone: (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val l = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val rel = pending ?: return@rememberLauncherForActivityResult
        val f = File(ctx.filesDir, rel)
        if (!ok || !f.exists() || f.length() == 0L) { f.delete(); return@rememberLauncherForActivityResult }
        scope.launch { withContext(Dispatchers.IO) { shrink(f) }; onDone(rel) }
    }
    return {
        val rel = "photos/${UUID.randomUUID()}.jpg"
        val f = File(ctx.filesDir, rel).apply { parentFile?.mkdirs() }
        pending = rel
        runCatching { l.launch(FileProvider.getUriForFile(ctx, "com.focusos.app.files", f)) }
    }
}

private fun shrink(f: File) = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
    var sample = 1; while (maxOf(o.outWidth, o.outHeight) / sample > 3200) sample *= 2
    val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching
    val sc = 1600f / maxOf(b.width, b.height)
    val out = if (sc < 1f) Bitmap.createScaledBitmap(b, (b.width * sc).toInt(), (b.height * sc).toInt(), true) else b
    val rot = runCatching { android.media.ExifInterface(f.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
    val deg = when (rot) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
    val fin = if (deg != 0f) Bitmap.createBitmap(out, 0, 0, out.width, out.height, android.graphics.Matrix().apply { postRotate(deg) }, true) else out
    f.outputStream().use { fin.compress(Bitmap.CompressFormat.JPEG, 85, it) }
}

@Composable
fun Photo(rel: String, modifier: Modifier, crop: Boolean = true) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, rel) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(File(ctx.filesDir, rel).path, BitmapFactory.Options().apply { inSampleSize = if (crop) 4 else 1 }) }.getOrNull()
        }
    }
    Box(modifier.background(Color(0xFFEDE6D6))) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit) }
            ?: Icon(Icons.Rounded.Image, null, tint = Color(0xFF9A917F), modifier = Modifier.align(Alignment.Center))
    }
}

// ---------------- streak ----------------
@Composable
fun StreakPill(n: Int, modifier: Modifier = Modifier) {
    val p = P
    val inf = rememberInfiniteTransition(label = "fl")
    val flick by inf.animateFloat(0.9f, 1.12f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "f")
    Row(modifier.clip(CircleShape).background(p.surface).border(2.dp, p.line, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("🔥", style = body(14, 700), modifier = Modifier.scale(if (n > 0 && !Motion.instant) flick else 1f))
        Spacer(Modifier.width(4.dp))
        CountUp(n, body(13, 800), p.ink)
        Text(if (n == 1) " day" else " days", style = body(13, 700), color = p.ink)
    }
}

// ---------------- mistake cards ----------------
@Composable
fun RevisionDueCard(d: AppData, onOpen: () -> Unit) {
    val due = Revision.due(d).size
    val total = d.mistakes.count { !it.cleared }
    if (total == 0) return
    Brutal(Modifier.fillMaxWidth(), fill = Color(0xFFE6ECFF), onClick = onOpen, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp)) {
                repeat(3) { i -> Box(Modifier.offset(x = (i * 4).dp, y = (i * 3).dp).rotate(-8f + i * 6).size(30.dp, 38.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).border(2.dp, Ink, RoundedCornerShape(6.dp))) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (due > 0) "$due revision card${if (due > 1) "s" else ""} due" else "No cards due today", style = body(16, 800), color = Ink)
                Text("$total in the mistake log", style = body(12, 600), color = Color(0xFF1E2B57))
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Ink)
        }
    }
}

@Composable
fun RevisionScreen(d: AppData, onClose: () -> Unit) {
    val p = P
    val ctx = LocalContext.current
    BackHandler(onBack = onClose)
    val due = remember { Revision.due(d).map { it.id } }
    var idx by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var cleared by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onClose); Spacer(Modifier.width(14.dp))
            Text("Mistake cards", style = hd(28), color = p.ink, modifier = Modifier.weight(1f))
            SquareIconBtn(if (adding) Icons.Rounded.Close else Icons.Rounded.Add, "Add") { adding = !adding }
        }
        AnimatedVisibility(adding, enter = expandVertically(spring(0.8f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) { AddMistake(null, "Added by hand") { adding = false } }
        val cur = due.getOrNull(idx)?.let { id -> d.mistakes.firstOrNull { it.id == id } }
        if (due.isNotEmpty()) Text(if (cur != null) "Card ${idx + 1} of ${due.size}. Try it in your head first, then flip." else "All done for today. $cleared got right.", style = body(14, 600), color = p.muted)
        AnimatedContent(cur?.id, transitionSpec = {
            (slideInHorizontally(spring(0.8f, 320f)) { it } + fadeIn()) togetherWith (slideOutHorizontally(tween(260)) { -it } + fadeOut() + scaleOut(targetScale = 0.9f))
        }, label = "card") { id ->
            val m = d.mistakes.firstOrNull { it.id == id }
            if (m != null) FlipCard(m, onGot = { Revision.gotIt(m.id); cleared++; idx++ }, onNot = { Revision.notYet(m.id); idx++ })
            else if (due.isNotEmpty()) Box(Modifier.fillMaxWidth().height(200.dp)) {
                Text("🎉", style = hd(60), modifier = Modifier.align(Alignment.Center))
                Confetti("rev-done")
            }
        }
        Text("All cards", style = body(16, 800), color = p.ink)
        if (d.mistakes.isEmpty()) Text("No mistakes logged yet. After a paper, add the questions you lost marks on. They come back after 1, 3 and 7 days until you get them right.", style = body(14, 500), color = p.muted)
        d.mistakes.sortedWith(compareBy<Mistake> { it.cleared }.thenBy { it.due }).forEach { m ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(14.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SubjectSquare(m.subject, 32.dp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.text.ifBlank { "Photo card" }, style = body(13, 700), color = p.ink, maxLines = 2)
                    Text(if (m.cleared) "Cleared ✓" else "Next: ${m.due.format(DateTimeFormatter.ofPattern("d MMM"))}", style = body(11, 600), color = p.muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(3) { i -> Box(Modifier.size(8.dp).clip(CircleShape).background(if (i < m.stage) Color(0xFF2FBF71) else p.muted.copy(alpha = 0.25f))) } }
                Icon(Icons.Rounded.DeleteOutline, "Delete", tint = p.muted, modifier = Modifier.padding(start = 6.dp).clip(CircleShape).clickable { Revision.delete(ctx, m) }.padding(4.dp))
            }
        }
    }
}

@Composable
private fun FlipCard(m: Mistake, onGot: () -> Unit, onNot: () -> Unit) {
    val p = P
    var flipped by remember(m.id) { mutableStateOf(false) }
    val rot by animateFloatAsState(if (flipped) 180f else 0f, spring(0.7f, 220f), label = "flip")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().height(300.dp).graphicsLayer { rotationY = rot; cameraDistance = 14 * density }.clickable { flipped = !flipped }) {
            val front = rot < 90f
            Box(Modifier.matchParentSize().offset(5.dp, 5.dp).background(p.shadow, RoundedCornerShape(24.dp)))
            Column(
                Modifier.matchParentSize().graphicsLayer { rotationY = if (front) 0f else 180f }.clip(RoundedCornerShape(24.dp))
                    .background(if (front) m.subject.color else p.surface).border(2.5.dp, p.line, RoundedCornerShape(24.dp)).padding(18.dp),
            ) {
                Label("${m.subject.short} · ${m.source}".trim(' ', '·'), color = if (front) Ink.copy(alpha = 0.7f) else p.muted)
                Spacer(Modifier.height(10.dp))
                if (front) {
                    if (m.photo.isNotBlank()) Photo(m.photo, Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(2.dp, Ink, RoundedCornerShape(14.dp)))
                    else Spacer(Modifier.weight(1f))
                    Text(m.text, style = body(17, 800), color = Ink, maxLines = 4)
                    Spacer(Modifier.height(6.dp))
                    Text("Tap to flip", style = body(12, 700), color = Ink.copy(alpha = 0.6f))
                } else {
                    Text("Could you do it?", style = hd(26), color = p.ink)
                    Spacer(Modifier.height(8.dp))
                    Text("Be honest. If you'd still lose a mark, it comes back tomorrow. Get it right three times and it's cleared.", style = body(14, 600), color = p.muted)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(3) { i -> Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(if (i < m.stage) Color(0xFF2FBF71) else p.muted.copy(alpha = 0.2f))) } }
                }
            }
        }
        AnimatedVisibility(flipped, enter = fadeIn() + expandVertically()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Not yet", Modifier.weight(1f), fill = p.surface, ink = p.ink, icon = Icons.Rounded.Replay, onClick = onNot)
                Btn("Got it", Modifier.weight(1f), fill = Color(0xFF2FBF71), ink = Ink, icon = Icons.Rounded.Check, onClick = onGot)
            }
        }
    }
}

@Composable
fun AddMistake(subject: Subject?, source: String, onSaved: () -> Unit) {
    val p = P
    var sub by remember { mutableStateOf(subject ?: Subject.MATHS) }
    var text by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf("") }
    val snap = rememberPhotoTaker { photo = it }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.chipBg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (subject == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Subject.entries.forEach { s -> Chip(s.short, sub == s, s.color) { sub = s } }
        }
        Field(text, { text = it }, "What went wrong? e.g. Q14: forgot units, Section C", single = false)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (photo.isNotBlank()) Photo(photo, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).border(2.dp, p.line, RoundedCornerShape(12.dp)))
            Btn(if (photo.isBlank()) "Snap the question" else "Retake", Modifier.weight(1f), fill = p.surface, ink = p.ink, icon = Icons.Rounded.PhotoCamera, height = 48.dp, onClick = snap)
        }
        Btn("Add card", Modifier.fillMaxWidth(), fill = p.ink, ink = p.bg, icon = Icons.Rounded.AddCard, height = 48.dp) {
            if (text.isNotBlank() || photo.isNotBlank()) { Revision.add(sub, text.trim(), photo, source); text = ""; photo = ""; onSaved() }
        }
    }
}

// ---------------- self-marking ----------------
@Composable
fun SelfMarkScreen(paper: Paper, onClose: () -> Unit) {
    val p = P
    val ctx = LocalContext.current
    val d by Store.state.collectAsState()
    BackHandler(onBack = onClose)
    val sub = paper.subject ?: Subject.MATHS
    val pattern = remember(sub) { Pattern.of(sub) }
    val scores = remember { mutableStateListOf<Float>().apply { pattern.forEach { add(it.second.toFloat()) } } }
    val scheme = remember(d.papers.size) { Importer.schemeFor(paper, d.papers) }
    var showScheme by remember { mutableStateOf(scheme != null) }
    var adding by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val max = pattern.sumOf { it.second }
    val total = scores.sum()
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg)) {
        val wide = maxWidth >= 720.dp
        val viewer: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Paper", !showScheme) { showScheme = false }
                    if (scheme != null) Chip("Marking scheme", showScheme, Color(0xFF3D7BFF)) { showScheme = true }
                }
                key(showScheme) { PdfPages(Importer.fileOf(ctx, if (showScheme && scheme != null) scheme else paper), Modifier.weight(1f).fillMaxWidth()) }
            }
        }
        val panel: @Composable (Modifier) -> Unit = { m ->
            Column(m.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    val shown by animateFloatAsState(total, spring(0.8f, 300f), label = "tot")
                    Text(fmtNum((shown * 2).toInt() / 2f), style = hd(44), color = p.ink)
                    Text(" / $max", style = hd(22), color = p.muted, modifier = Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    Text("${(total * 100 / max).toInt()}%", style = body(16, 800), color = sub.color)
                }
                Text("Start full, take off what the scheme says you'd lose.", style = body(12, 600), color = p.muted)
                pattern.forEachIndexed { i, (name, mx) ->
                    val v = scores[i]
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = body(14, 800), color = p.ink)
                            Box(Modifier.padding(top = 4.dp).fillMaxWidth(0.9f).height(5.dp).clip(CircleShape).background(p.muted.copy(alpha = 0.18f))) {
                                val f by animateFloatAsState(v / mx, spring(0.7f), label = "s$i")
                                Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(sub.color))
                            }
                        }
                        Icon(Icons.Rounded.Remove, "Less", tint = p.ink, modifier = Modifier.clip(CircleShape).clickable { scores[i] = (v - 1f).coerceAtLeast(0f) }.padding(8.dp))
                        Text("${fmtNum(v)}/$mx", style = body(15, 800), color = p.ink, modifier = Modifier.widthIn(min = 54.dp), textAlign = TextAlign.Center)
                        Icon(Icons.Rounded.Add, "More", tint = p.ink, modifier = Modifier.clip(CircleShape).clickable { scores[i] = (v + 1f).coerceAtMost(mx.toFloat()) }.padding(8.dp))
                    }
                }
                Btn(if (adding) "Close" else "Add a mistake card", Modifier.fillMaxWidth(), fill = p.surface, ink = p.ink, icon = Icons.Rounded.AddCard, height = 48.dp) { adding = !adding }
                AnimatedVisibility(adding) { AddMistake(sub, paper.title) { adding = false } }
                Btn(if (saved) "Saved ✓" else "Save marks", Modifier.fillMaxWidth(), fill = sub.color, ink = Ink, icon = Icons.Rounded.Check) {
                    if (saved) { onClose(); return@Btn }
                    val worst = pattern.indices.sortedBy { scores[it] / pattern[it].second }.take(2).filter { scores[it] < pattern[it].second }
                    val lost = worst.joinToString(", ") { "${pattern[it].first.substringBefore(" ·")} (${fmtNum(scores[it])}/${pattern[it].second})" }
                    Store.update { it.copy(marks = it.marks + Mark(UUID.randomUUID().toString(), "Paper: ${paper.title}", sub, LocalDate.now(), total, max.toFloat(), lost),
                        papers = it.papers.map { pp -> if (pp.id == paper.id) pp.copy(done = true) else pp }) }
                    Planner.regenerate(LocalDate.now().plusDays(1))
                    saved = true
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                SquareIconBtn(Icons.Rounded.Close, "Close", onClose); Spacer(Modifier.width(12.dp))
                Column { Text("Mark it: ${sub.short}", style = hd(22), color = p.ink); Text(paper.title, style = body(12, 600), color = p.muted) }
            }
            if (wide) Row(Modifier.weight(1f)) { viewer(Modifier.weight(1.3f).fillMaxHeight()); panel(Modifier.weight(1f).fillMaxHeight()) }
            else Column(Modifier.weight(1f)) { viewer(Modifier.weight(1f).fillMaxWidth()); panel(Modifier.heightIn(max = 380.dp).fillMaxWidth()) }
        }
        if (saved) Confetti("marked-${paper.id}")
    }
}

// ---------------- Hindi handwriting studio ----------------
private val hindiTasks = listOf(
    "अनुच्छेद लेखन: 'परीक्षा से पहले की रात' (120 शब्द)", "औपचारिक पत्र: प्रधानाचार्य को अवकाश हेतु प्रार्थना-पत्र",
    "सूचना लेखन: विद्यालय में पुस्तक मेला", "विज्ञापन लेखन: पानी बचाओ अभियान", "संदेश लेखन: मित्र को जन्मदिन की बधाई",
    "ई-मेल: नगर निगम को सफ़ाई की शिकायत", "अनुच्छेद लेखन: 'मोबाइल फ़ोन: वरदान या अभिशाप'", "अनौपचारिक पत्र: छोटे भाई को पढ़ाई पर सलाह",
    "लघुकथा: 'ईमानदारी का फल' (100 शब्द)", "अनुच्छेद लेखन: 'मेरा प्रिय त्योहार'",
)

fun hindiTaskFor(date: LocalDate) = hindiTasks[(date.toEpochDay() % hindiTasks.size).toInt()]

@Composable
fun HindiStudio(d: AppData, onClose: () -> Unit) {
    val p = P
    BackHandler(onBack = onClose)
    val today = LocalDate.now()
    val todays = d.hindi.firstOrNull { it.date == today }
    var neat by remember { mutableIntStateOf(3) }
    var viewing by remember { mutableStateOf<HindiPage?>(null) }
    val snap = rememberPhotoTaker { rel ->
        Store.update { it.copy(hindi = it.hindi.filter { h -> h.date != today } + HindiPage(UUID.randomUUID().toString(), today, rel, neat, hindiTaskFor(today))) }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onClose); Spacer(Modifier.width(14.dp))
                Column { Text("Hindi studio", style = hd(28), color = p.ink); Text("One neat page a day", style = body(12, 600), color = p.muted) }
            }
            Brutal(Modifier.fillMaxWidth(), fill = Subject.HINDI.color) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Today's page", color = Ink.copy(alpha = 0.7f))
                    Text(hindiTaskFor(today), style = body(18, 800), color = Ink)
                    Text("Slow and neat. Straight shirorekha, even spacing, clear matras. Write for 20 minutes, then snap it.", style = body(13, 600), color = Ink.copy(alpha = 0.8f))
                }
            }
            Text("How neat was it?", style = body(15, 800), color = p.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..5).forEach { i ->
                    val on = i <= neat
                    val sc by animateFloatAsState(if (i == neat) 1.2f else 1f, spring(0.35f, 600f), label = "st$i")
                    Icon(if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder, "$i", tint = if (on) Color(0xFFFFC83D) else p.muted, modifier = Modifier.size(38.dp).scale(sc).clip(CircleShape).clickable { neat = i; todays?.let { t -> Store.update { dd -> dd.copy(hindi = dd.hindi.map { if (it.id == t.id) it.copy(neat = i) else it }) } } })
                }
            }
            Btn(if (todays == null) "Snap today's page" else "Retake today's photo", Modifier.fillMaxWidth(), fill = p.ink, ink = p.bg, icon = Icons.Rounded.PhotoCamera, onClick = snap)
            val pages = d.hindi.sortedByDescending { it.date }
            if (pages.size >= 2) {
                Text("Neatness trend", style = body(16, 800), color = p.ink)
                Row(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(16.dp)).padding(10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pages.take(14).reversed().forEachIndexed { i, h ->
                        var shown by remember { mutableStateOf(Motion.instant) }
                        LaunchedEffect(Unit) { kotlinx.coroutines.delay(i * 50L); shown = true }
                        val f by animateFloatAsState(if (shown) h.neat / 5f else 0f, spring(0.6f, 200f), label = "h$i")
                        Box(Modifier.weight(1f).fillMaxHeight(f.coerceAtLeast(0.02f)).clip(RoundedCornerShape(4.dp)).background(Subject.HINDI.color))
                    }
                }
            }
            if (pages.isNotEmpty()) {
                Text("Your pages", style = body(16, 800), color = p.ink)
                pages.groupBy { it.date.with(java.time.DayOfWeek.MONDAY) }.forEach { (wk, list) ->
                    Label("Week of ${wk.format(DateTimeFormatter.ofPattern("d MMM"))}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        list.forEachIndexed { i, h ->
                            Box(Modifier.size(96.dp, 128.dp).rotate(if (i % 2 == 0) -2f else 2f).clip(RoundedCornerShape(10.dp)).border(2.dp, p.line, RoundedCornerShape(10.dp)).clickable { viewing = h }) {
                                Photo(h.photo, Modifier.fillMaxSize())
                                Text(h.date.format(DateTimeFormatter.ofPattern("d MMM")) + " · " + "★".repeat(h.neat), style = body(10, 800), color = Color.White,
                                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x99000000)).padding(4.dp))
                            }
                        }
                    }
                }
            } else Text("Your page photos will line up here week by week, so you can both see the handwriting change.", style = body(14, 500), color = p.muted)
        }
        AnimatedVisibility(viewing != null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut()) {
            val v = viewing
            if (v != null) Box(Modifier.fillMaxSize().background(Color(0xEE000000)).clickable { viewing = null }) {
                Photo(v.photo, Modifier.fillMaxSize().padding(16.dp), crop = false)
                Text("${v.date.format(DateTimeFormatter.ofPattern("EEE d MMM"))} · ${v.task}", style = body(13, 700), color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
            }
        }
    }
}

// ---------------- weekly report (parent) ----------------
@Composable
fun WeeklyReport(d: AppData) {
    val p = P
    val ctx = LocalContext.current
    val text = remember(d.sessions.size, d.marks.size, d.mistakes.size) { Stats.weekly(d) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Last 7 days", style = body(16, 800), color = p.ink)
        Text(text, style = body(14, 600), color = p.ink, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(16.dp)).padding(14.dp))
        Btn("Share on WhatsApp", Modifier.fillMaxWidth(), fill = Color(0xFF25D366), ink = Ink, icon = Icons.Rounded.Share) {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            val wa = Intent(i).setPackage("com.whatsapp")
            runCatching { ctx.startActivity(wa) }.onFailure { ctx.startActivity(Intent.createChooser(i, "Share report")) }
        }
        Text("Every Sunday at 7 PM the phone also shows a reminder that the report is ready.", style = body(12, 500), color = p.muted)
    }
}

/** Sync card for Settings: sends progress to the other device with Quick Share. */
@Composable
fun SyncCard() {
    val p = P
    val ctx = LocalContext.current
    Brutal(Modifier.fillMaxWidth(), onClick = {
        val f = Sync.export(ctx)
        val uri = FileProvider.getUriForFile(ctx, "com.focusos.app.files", f)
        val i = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Send to the other device (Quick Share)"))
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SyncAlt, null, tint = p.ink); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Sync phone and tab", style = body(16, 800), color = p.ink)
                Text("Send progress with Quick Share. On the other device, open it with FocusOS.", style = body(12, 600), color = p.muted)
            }
        }
    }
}
