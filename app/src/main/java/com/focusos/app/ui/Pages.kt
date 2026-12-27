@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.focusos.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.focusos.app.data.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

@Composable
fun PageTitle(big: String, italic: String? = null) {
    Text(androidx.compose.ui.text.buildAnnotatedString {
        append(big); if (italic != null) { append("\n"); withStyle(serif(40).toSpanStyle()) { append(italic) } }
    }, style = hd(36), color = P.ink)
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, number: Boolean = false, single: Boolean = true) {
    val p = P
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
        if (value.isEmpty()) Text(hint, style = body(15, 500), color = p.muted)
        BasicTextField(value, onChange, singleLine = single, textStyle = body(15, 600).copy(color = p.ink), cursorBrush = SolidColor(p.ink),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default, modifier = Modifier.fillMaxWidth())
    }
}

// ---------------- PLAN ----------------
@Composable
fun PlanScreen(d: AppData, onBlock: (LocalDate, Block) -> Unit) {
    val p = P
    val today = LocalDate.now()
    var day by remember { mutableStateOf(today) }
    LaunchedEffect(day) { Planner.ensure(day) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("The plan.", "Day by day.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            (0..13).forEach { i ->
                val dd = today.plusDays(i.toLong())
                val on = dd == day
                val exam = Exams.onDate(d.settings, dd)
                val bg by animateColorAsState(if (on) p.ink else p.surface, label = "dd")
                Column(Modifier.width(56.dp).clip(RoundedCornerShape(16.dp)).background(bg).border(2.dp, exam?.subject?.color ?: p.line, RoundedCornerShape(16.dp)).clickable { day = dd }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(dd.dayOfWeek.name.take(3), style = body(11, 800), color = if (on) p.bg else p.muted)
                    Text(dd.dayOfMonth.toString(), style = hd(22), color = if (on) p.bg else p.ink)
                    Box(Modifier.size(6.dp).clip(CircleShape).background(exam?.subject?.color ?: Color.Transparent))
                }
            }
        }
        Exams.onDate(d.settings, day)?.let { e ->
            Brutal(Modifier.fillMaxWidth(), fill = e.subject.color) { Text("${e.kind.label}: ${e.subject.label} paper, 10:30 AM", style = body(15, 800), color = Color(0xFF141414)) }
        }
        val blocks = d.blocks[day].orEmpty()
        Timeline(blocks, if (day == today) Planner.nowMin() else -1) { onBlock(day, it) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Rebuild this day", Modifier.weight(1f), fill = p.surface, ink = p.ink, icon = Icons.Rounded.Refresh) { Planner.regenerate(day) }
        }
        Text("The plan uses days left to each paper, your recent marks, and daily Hindi writing. Every block says why it's there.", style = body(13, 500), color = p.muted)
        Spacer(Modifier.height(6.dp))
        Text("Road to the boards", style = hd(22), color = p.ink)
        Exams.upcoming(d.settings, today).forEach { e ->
            val days = ChronoUnit.DAYS.between(today, e.date)
            Row(verticalAlignment = Alignment.CenterVertically) {
                SubjectSquare(e.subject, 36.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${e.subject.label} · ${e.kind.label}", style = body(14, 700), color = p.ink)
                    Text(e.date.format(DateTimeFormatter.ofPattern("EEE, MMM d")), style = body(12, 500), color = p.muted)
                }
                Text(if (days == 0L) "Today" else "$days d", style = hd(18), color = p.ink)
            }
        }
    }
}

// ---------------- PAPERS / MARKS ----------------
@Composable
fun PapersScreen(d: AppData, onOpen: (Paper) -> Unit) {
    var shelf by remember { mutableStateOf<Shelf>(Shelf.Home) }
    val st by Importer.state.collectAsState()
    Box(Modifier.fillMaxSize()) {
    AnimatedContent(shelf, transitionSpec = {
        if (targetState is Shelf.Of) (slideInHorizontally(spring(0.85f, 380f)) { it / 2 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
        else (slideInHorizontally(spring(0.85f, 380f)) { -it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { it / 2 } + fadeOut())
    }, label = "shelf") { sh ->
        when (sh) {
            is Shelf.Of -> ShelfScreen(d, sh.s, { shelf = Shelf.Home }, onOpen)
            Shelf.Home -> PapersHome(d) { shelf = Shelf.Of(it) }
        }
    }
    val boom = if (st.finished && st.added > 0) "import-${st.seen}" else null
    Confetti(boom, fire = boom != null)
    }
}

@Composable
private fun PapersHome(d: AppData, onShelf: (Subject?) -> Unit) {
    val p = P
    var adding by remember { mutableStateOf(false) }
    var hover by remember { mutableStateOf(false) }
    val pick = rememberImportLauncher()
    Column(Modifier.fillMaxSize().paperDrop { hover = it }.verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("Every paper.", "Every mark.")
        ImportCard(hover, pick)
        ImportProgress()
        Text("Past papers", style = body(16, 800), color = p.ink)
        val shelves: List<Subject?> = Subject.entries + listOf(null)
        shelves.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { s ->
                    val ps = d.papers.filter { it.subject == s }
                    val qs = ps.filter { it.kind == PaperKind.QP || it.kind == PaperKind.SQP }
                    val ms = d.marks.filter { it.subject == s }.sortedByDescending { it.date }
                    val sub = when {
                        s == null -> if (ps.isEmpty()) "Other subjects land here" else "${ps.size} files"
                        ms.isNotEmpty() -> "Last test: ${fmtNum(ms.first().scored)}/${fmtNum(ms.first().max)}"
                        qs.isNotEmpty() -> "${qs.count { it.done }} of ${qs.size} done"
                        else -> s.code
                    }
                    PaperFolder(s, if (s == null) ps.size else qs.size, qs.count { it.done }, sub, { onShelf(s) }, Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Brutal(Modifier.fillMaxWidth(), fill = p.surface, onClick = { adding = !adding }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (adding) Icons.Rounded.Close else Icons.Rounded.Add, null, tint = p.ink); Spacer(Modifier.width(10.dp))
                Text(if (adding) "Close" else "Add test marks", style = body(16, 800), color = p.ink)
            }
        }
        AnimatedVisibility(adding, enter = expandVertically(spring(0.8f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) { AddMark { adding = false } }
        if (d.marks.isNotEmpty()) {
            Text("All marks", style = body(16, 800), color = p.ink)
            d.marks.sortedByDescending { it.date }.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SubjectSquare(m.subject, 34.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${m.test} · ${m.subject.short}", style = body(14, 700), color = p.ink)
                        if (m.lostWhere.isNotBlank()) Text("Lost: ${m.lostWhere}", style = body(12, 500), color = p.muted)
                    }
                    Text("${fmtNum(m.scored)}/${fmtNum(m.max)}", style = hd(18), color = p.ink)
                }
            }
        }
    }
}

fun fmtNum(f: Float) = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(f)

@Composable
fun AddMark(onSaved: () -> Unit) {
    val p = P
    var test by remember { mutableStateOf("Pre-Board 1") }
    var sub by remember { mutableStateOf(Subject.MATHS) }
    var scored by remember { mutableStateOf("") }
    var max by remember { mutableStateOf("80") }
    var lost by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Pre-Board 1", "Pre-Board 2", "Practice paper").forEach { Chip(it, test == it) { test = it; if (it == "Pre-Board 2" && sub == Subject.IT) max = "50" } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Subject.entries.forEach { s -> Chip(s.short, sub == s, s.color) { sub = s; max = if (s == Subject.IT) "50" else "80" } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(scored, { scored = it }, "Marks scored", Modifier.weight(1f), number = true)
            Field(max, { max = it }, "Out of", Modifier.weight(0.7f), number = true)
        }
        Field(lost, { lost = it }, "Where were marks lost? (e.g. Section D, silly mistakes)")
        Btn("Save marks", Modifier.fillMaxWidth(), fill = p.ink, ink = p.bg) {
            val sc = scored.toFloatOrNull(); val mx = max.toFloatOrNull()
            if (sc != null && mx != null && mx > 0) {
                Store.update { it.copy(marks = it.marks + Mark(UUID.randomUUID().toString(), test, sub, LocalDate.now(), sc, mx, lost)) }
                Planner.regenerate(LocalDate.now().plusDays(1))
                onSaved()
            }
        }
    }
}

// ---------------- REVIEW ----------------
@Composable
fun ReviewScreen(d: AppData, onRevision: () -> Unit = {}, onHindi: () -> Unit = {}) {
    val p = P
    val zone = ZoneId.systemDefault()
    val weekStart = LocalDate.now().with(DayOfWeek.MONDAY)
    val week = d.sessions.filter { !Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate().isBefore(weekStart) }
    val planned = (0..6).sumOf { i -> d.blocks[weekStart.plusDays(i.toLong())].orEmpty().count { it.kind == BlockKind.STUDY && !weekStart.plusDays(i.toLong()).isAfter(LocalDate.now()) } }
    val doneCount = week.count { !it.endedByParent }
    val mins = week.groupBy { it.subject }.mapValues { e -> e.value.sumOf { ((it.end - it.start) / 60000).toInt() } }
    val maxMin = (mins.values.maxOrNull() ?: 1).coerceAtLeast(1)
    val attempts = week.flatMap { it.attempts }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("This week,", "honestly.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Brutal(Modifier.weight(1f).height(110.dp), fill = Color(0xFFE6ECFF), onClick = onRevision, padding = PaddingValues(14.dp)) {
                Column(Modifier.fillMaxSize()) {
                    Icon(Icons.Rounded.Style, null, tint = Color(0xFF141414)); Spacer(Modifier.weight(1f))
                    Text("Mistake cards", style = body(15, 800), color = Color(0xFF141414))
                    Text("${Revision.due(d).size} due · ${d.mistakes.count { !it.cleared }} active", style = body(11, 600), color = Color(0xFF1E2B57))
                }
            }
            Brutal(Modifier.weight(1f).height(110.dp), fill = Subject.HINDI.color, onClick = onHindi, padding = PaddingValues(14.dp)) {
                Column(Modifier.fillMaxSize()) {
                    Icon(Icons.Rounded.Draw, null, tint = Color(0xFF141414)); Spacer(Modifier.weight(1f))
                    Text("Hindi studio", style = body(15, 800), color = Color(0xFF141414))
                    Text(if (d.hindi.any { it.date == LocalDate.now() }) "Today's page done ✓" else "${d.hindi.size} pages so far", style = body(11, 600), color = Color(0xFF3A1E06))
                }
            }
        }
        Brutal(Modifier.fillMaxWidth()) {
            Column {
                Text("Blocks finished", style = body(14, 700), color = p.muted)
                Row(verticalAlignment = Alignment.Bottom) { CountUp(doneCount, hd(52), p.ink); Text("  of $planned planned", style = serif(26), color = p.ink) }
            }
        }
        Text("Minutes by subject", style = body(16, 800), color = p.ink)
        Subject.entries.forEach { s ->
            val m = mins[s] ?: 0
            val f by animateFloatAsState(m.toFloat() / maxMin, tween(900, easing = FastOutSlowInEasing), label = "bar")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.short, style = body(13, 700), color = p.muted, modifier = Modifier.width(70.dp))
                Box(Modifier.weight(1f).height(16.dp).clip(CircleShape).background(p.muted.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f.coerceAtLeast(0.02f)).clip(CircleShape).background(s.color))
                }
                Text(" $m", style = body(13, 800), color = p.ink, modifier = Modifier.width(48.dp))
            }
        }
        val moons = week.filter { it.focus >= 0 }.groupBy { it.focus }.mapValues { it.value.size }
        Text("How blocks felt", style = body(16, 800), color = p.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Scattered", "Okay", "Deep").forEachIndexed { i, t ->
                Brutal(Modifier.weight(1f), shadow = 3.dp, padding = PaddingValues(12.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        MoonPhaseIcon(i, p.ink); Text("${moons[i] ?: 0}", style = hd(24), color = p.ink); Text(t, style = body(12, 600), color = p.muted)
                    }
                }
            }
        }
        val bySlot = week.filter { it.focus >= 0 }.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).hour / 4 }
        val best = bySlot.maxByOrNull { e -> e.value.map { it.focus }.average() }
        val topApp = attempts.groupBy { it.label }.maxByOrNull { it.value.size }
        Text("What the data says", style = body(16, 800), color = p.ink)
        val tips = buildList {
            if (best != null && best.value.size >= 2) add("Your deepest blocks this week started around ${best.key * 4}:00–${best.key * 4 + 4}:00. Hard subjects fit best there.")
            if (topApp != null) add("${topApp.key} was tried ${topApp.value.size} times during blocks, usually around minute ${topApp.value.map { it.minuteIn }.average().toInt()}.")
            val scattered = week.filter { it.focus == 0 }.groupBy { it.subject }.maxByOrNull { it.value.size }
            if (scattered != null && scattered.value.size >= 2) add("${scattered.key.short} blocks felt scattered ${scattered.value.size} times. Try a shorter block or a different time.")
            if (isEmpty()) add("Finish a few blocks and check in after each. Patterns show up here after 3 to 5 days.")
        }
        tips.forEach { t ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFE6ECFF)).border(2.dp, Color(0xFF3D7BFF), RoundedCornerShape(16.dp)).padding(14.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFF3D7BFF)); Spacer(Modifier.width(10.dp)); Text(t, style = body(13, 600), color = Color(0xFF1E2B57))
            }
        }
    }
}
