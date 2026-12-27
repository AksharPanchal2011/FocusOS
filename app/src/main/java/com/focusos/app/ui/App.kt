@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.focusos.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.focusos.app.block.Session
import com.focusos.app.data.*
import kotlinx.coroutines.delay
import java.time.LocalDate

sealed class Overlay {
    object None : Overlay()
    object Settings : Overlay()
    object Parent : Overlay()
    object ParentEnd : Overlay()
    data class CheckIn(val logId: String) : Overlay()
    data class Viewer(val paperId: String) : Overlay()
    data class SelfMark(val paperId: String) : Overlay()
    object Revision : Overlay()
    object Hindi : Overlay()
    object Report : Overlay()
    object Music : Overlay()
    object AllowedApps : Overlay()
}

@Composable
fun FocusApp(startParent: Boolean, startCheckIn: Boolean, startOpen: String? = null) {
    val d by Store.state.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val mood = remember(d.settings.theme, tick) { moodFor(d.settings.theme) }
    val pal = animatedPal(palFor(mood))
    var tab by remember { mutableIntStateOf(0) }
    var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }
    var sheet by remember { mutableStateOf<Pair<LocalDate, Block>?>(null) }
    var freeFocusOpen by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var toast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        Planner.ensure(LocalDate.now()); Planner.ensure(LocalDate.now().plusDays(1))
        val active = Store.data.active
        if (active != null && Session.remainingMs(ctx, active) <= 0) Session.finish(ctx, false)
        if (startParent) overlay = if (Store.data.active != null) Overlay.ParentEnd else Overlay.Parent
        else if (startOpen == "report") overlay = Overlay.Report
        else if (startOpen == "music") overlay = Overlay.Music
        else if (startCheckIn) Store.data.sessions.lastOrNull { it.focus < 0 }?.let { overlay = Overlay.CheckIn(it.id) }
    }
    val pending by Importer.pending.collectAsState()
    LaunchedEffect(pending) {
        if (pending.isEmpty()) return@LaunchedEffect
        val list = pending; Importer.pending.value = emptyList()
        val (sync, files) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { list.partition { Sync.looksLikeSync(ctx, it) } }
        sync.forEach { u -> toast = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Sync.merge(ctx, u) } }
        if (files.isNotEmpty()) { Importer.start(ctx, files); tab = 2; overlay = Overlay.None }
    }
    LaunchedEffect(Unit) { runCatching { com.focusos.app.block.Notifier.reschedule(ctx) } }
    LaunchedEffect(d.sessions.size, d.blocks[LocalDate.now()], d.mistakes) { delay(1500); com.focusos.app.widget.Widgets.refresh(ctx) }
    LaunchedEffect(toast) { if (toast != null) { delay(2600); toast = null } }

    CompositionLocalProvider(LocalPal provides pal) {
        BoxWithConstraints(Modifier.fillMaxSize().background(pal.bg)) {
            val wide = maxWidth >= 720.dp
            if (!d.settings.onboarded) { Onboarding { }; return@BoxWithConstraints }

            val active = d.active
            if (active != null && overlay != Overlay.ParentEnd) {
                BackHandler { toast = "Only a parent can end this block early." }
                FocusScreen(active, wide, onParent = { overlay = Overlay.ParentEnd }) {
                    Store.data.sessions.lastOrNull()?.let { overlay = Overlay.CheckIn(it.id) }
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    if (wide) Rail(tab) { tab = it; overlay = Overlay.None }
                    Box(Modifier.weight(1f).fillMaxHeight().statusBarsPadding()) {
                        AnimatedContent(tab, transitionSpec = {
                            (fadeIn(tween(260)) + slideInVertically(spring(0.85f, 380f)) { 40 }) togetherWith fadeOut(tween(160))
                        }, label = "tab") { t ->
                            when (t) {
                                0 -> TodayScreen(
                                    d, wide,
                                    onStart = { b -> startBlock(ctx, b) { toast = it } },
                                    onBlock = { sheet = LocalDate.now() to it },
                                    onSettings = { overlay = Overlay.Settings },
                                    onTheme = { m -> Store.updateSettings { it.copy(theme = m) } },
                                    onRevision = { overlay = Overlay.Revision },
                                    onMusic = { overlay = Overlay.Music },
                                    onFreeFocus = { freeFocusOpen = true },
                                    onAllowedApps = { overlay = Overlay.AllowedApps },
                                )
                                1 -> PlanScreen(d) { date, b -> sheet = date to b }
                                2 -> PapersScreen(d) { overlay = Overlay.Viewer(it.id) }
                                else -> ReviewScreen(d, { overlay = Overlay.Revision }) { overlay = Overlay.Hindi }
                            }
                        }
                        if (!wide) NavPill(tab, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp)) { tab = it }
                    }
                }
            }

            // Overlays
            AnimatedVisibility(overlay !is Overlay.None, enter = slideInVertically(spring(0.85f, 320f)) { it / 3 } + fadeIn(), exit = fadeOut(tween(180)) + slideOutVertically { it / 4 }) {
                Box(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding().navigationBarsPadding()) {
                    when (val o = overlay) {
                        Overlay.Settings -> { BackHandler { overlay = Overlay.None }; SettingsScreen(d, { overlay = Overlay.None }, onAllowedApps = { overlay = Overlay.AllowedApps }) { overlay = Overlay.Parent } }
                        Overlay.AllowedApps -> { BackHandler { overlay = Overlay.None }; AllowedAppsScreen(d) { overlay = Overlay.None } }
                        Overlay.Parent -> { BackHandler { overlay = Overlay.None }; ParentGate("Lists, logs and settings") { ParentArea(d) { overlay = Overlay.None } } }
                        Overlay.ParentEnd -> { BackHandler { overlay = Overlay.None }; ParentEnd(d, onCancel = { overlay = Overlay.None }) { logId -> overlay = if (logId != null) Overlay.CheckIn(logId) else Overlay.None } }
                        is Overlay.SelfMark -> d.papers.firstOrNull { it.id == o.paperId }?.let { SelfMarkScreen(it) { overlay = Overlay.None } }
                        Overlay.Revision -> RevisionScreen(d) { overlay = Overlay.None }
                        Overlay.Music -> MusicScreen(pal.mood == Mood.NIGHT) { overlay = Overlay.None }
                        Overlay.Hindi -> HindiStudio(d) { overlay = Overlay.None }
                        Overlay.Report -> { BackHandler { overlay = Overlay.None }; ParentGate("Weekly report") { ParentArea(d, 4) { overlay = Overlay.None } } }
                        is Overlay.Viewer -> d.papers.firstOrNull { it.id == o.paperId }?.let { PaperViewer(it, false) { overlay = Overlay.None } }
                        is Overlay.CheckIn -> d.sessions.firstOrNull { it.id == o.logId }?.let { log -> CheckInScreen(log, onMark = { pid -> overlay = Overlay.SelfMark(pid) }) { overlay = Overlay.None; toast = "Saved. Enjoy the break." } }
                        else -> {}
                    }
                }
            }

            BlockSheet(sheet, onDismiss = { sheet = null }, onStart = { b -> sheet = null; startBlock(ctx, b) { toast = it } }, onToast = { toast = it }, onHindi = { overlay = Overlay.Hindi })

            FreeFocusSheet(
                open = freeFocusOpen && overlay is Overlay.None,
                d = d,
                onDismiss = { freeFocusOpen = false },
                onAllowedApps = { overlay = Overlay.AllowedApps },
                onStart = { sub, task, minutes ->
                    freeFocusOpen = false
                    if (!checks(ctx).first().ok) toast = "Heads up: the app lock is off. Turn it on in Parent mode › Health check."
                    Session.start(
                        ctx = ctx,
                        subject = sub ?: Subject.SCIENCE,
                        task = task.ifBlank { if (sub == null) "Any subject" else "Free study" },
                        minutes = minutes,
                        blockId = null,
                        freeFocus = sub == null,
                    )
                },
            )

            AnimatedVisibility(toast != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
                Text(toast ?: "", style = body(14, 700), color = pal.bg, modifier = Modifier.clip(CircleShape).background(pal.ink).padding(horizontal = 18.dp, vertical = 12.dp))
            }
        }
    }
}

fun startBlock(ctx: android.content.Context, b: Block, toast: (String) -> Unit) {
    val sub = b.subject ?: return
    if (!checks(ctx).first().ok) toast("Heads up: the app lock is off. Turn it on in Parent mode › Health check.")
    val paper = if (b.task.startsWith("Board rehearsal")) Store.data.papers.firstOrNull { it.subject == sub && it.kind == PaperKind.QP && !it.done }
        ?: Store.data.papers.firstOrNull { it.subject == sub && it.kind == PaperKind.SQP && !it.done } else null
    Session.start(ctx, sub, if (paper != null) "Board rehearsal: ${paper.title}" else b.task, b.durationMin, b.id, paper?.id)
}

@Composable
fun FreeFocusSheet(
    open: Boolean,
    d: AppData,
    onDismiss: () -> Unit,
    onAllowedApps: () -> Unit,
    onStart: (Subject?, String, Int) -> Unit,
) {
    val p = P
    var selectedSubject by remember { mutableStateOf<Subject?>(null) } // null == Any Subject
    var task by remember { mutableStateOf("") }
    var minutes by remember { mutableIntStateOf(45) }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onDismiss))
        }
        AnimatedVisibility(open, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(spring(0.8f, 380f)) { it }, exit = slideOutVertically(tween(220)) { it }) {
            BackHandler(onBack = onDismiss)
            val accent = selectedSubject?.color ?: Color(0xFF3D7BFF)
            val btnInk = if (accent.luminance() > 0.5f) Color(0xFF141414) else Color.White
            Column(
                Modifier.fillMaxWidth().widthIn(max = 640.dp).clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(p.bg)
                    .border(if (p.mood == Mood.NIGHT) 1.dp else 2.5.dp, p.line, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp).clip(CircleShape).background(p.muted.copy(alpha = 0.4f)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(accent).border(if (p.mood == Mood.NIGHT) 1.dp else 2.5.dp, p.line, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (selectedSubject == null) Icons.Rounded.Bolt else subjectIcon(selectedSubject), null, tint = btnInk, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Free Focus", style = hd(24), color = p.ink)
                        Text("Unscheduled session · won't touch your timetable", style = body(12, 600), color = p.muted)
                    }
                }

                Text("Subject", style = body(13, 800), color = p.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Any Subject", selectedSubject == null, Color(0xFF3D7BFF)) { selectedSubject = null }
                    Subject.entries.forEach { sub ->
                        Chip(sub.short, selectedSubject == sub, sub.color) { selectedSubject = sub }
                    }
                }

                Text("What are you studying? (optional)", style = body(13, 800), color = p.muted)
                Field(task, { task = it }, "e.g. Revision, practice sheet, any chapter…")

                Text("Duration", style = body(13, 800), color = p.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(25, 45, 60, 90).forEach { m ->
                        Chip("$m min", minutes == m, Color(0xFFFFC83D)) { minutes = m }
                    }
                }
                Stepper(
                    label = "Custom time",
                    value = "$minutes min",
                    onMinus = { minutes = (minutes - 5).coerceAtLeast(10) },
                    onPlus = { minutes = (minutes + 5).coerceAtMost(180) },
                )

                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface)
                        .border(if (p.mood == Mood.NIGHT) 1.dp else 2.dp, p.line, RoundedCornerShape(16.dp))
                        .clickable(onClick = onAllowedApps).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2FBF71)).border(if (p.mood == Mood.NIGHT) 1.dp else 1.5.dp, p.line, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Apps, null, tint = Color(0xFF141414), modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Allowed apps", style = body(14, 800), color = p.ink)
                        Text(
                            "${d.settings.allowed.size} allowed · " + if (d.settings.strict) "Strict mode on" else "${d.settings.blocked.size} blocked",
                            style = body(12, 600),
                            color = p.muted,
                        )
                    }
                    Text("Edit", style = body(13, 800), color = p.ink)
                    Icon(Icons.Rounded.ChevronRight, null, tint = p.muted, modifier = Modifier.size(18.dp))
                }

                Btn(
                    text = if (selectedSubject == null) "Start Free Focus · $minutes min" else "Start ${selectedSubject!!.short} · $minutes min",
                    modifier = Modifier.fillMaxWidth(),
                    fill = accent,
                    ink = btnInk,
                    icon = Icons.Rounded.PlayArrow,
                ) {
                    onStart(selectedSubject, task.trim(), minutes)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
fun AllowedAppsScreen(d: AppData, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val p = P
    val s = d.settings
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Allowed, 2 = Blocked

    LaunchedEffect(Unit) {
        apps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { installedApps(ctx) }
    }

    val filtered = remember(apps, query, filter, s.allowed, s.blocked, s.strict) {
        val q = query.trim().lowercase()
        apps.orEmpty().filter { a ->
            val matchText = q.isEmpty() || a.label.lowercase().contains(q) || a.pkg.lowercase().contains(q)
            val isAllowed = a.pkg in s.allowed
            val isBlocked = (a.pkg in s.blocked) || (s.strict && !isAllowed)
            val matchFilter = when (filter) {
                1 -> isAllowed
                2 -> isBlocked
                else -> true
            }
            matchText && matchFilter
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onClose)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Allowed apps", style = hd(28), color = p.ink)
                Text("Pick which apps stay open during Focus blocks", style = body(12, 600), color = p.muted)
            }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface)
                .border(if (p.mood == Mood.NIGHT) 1.dp else 2.dp, p.line, RoundedCornerShape(16.dp))
                .clickable { Store.updateSettings { it.copy(strict = !it.strict) } }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Strict mode", style = body(15, 800), color = p.ink)
                Text("Block every app not toggled on below during focus.", style = body(12, 500), color = p.muted)
            }
            Toggle(s.strict)
        }

        Field(query, { query = it }, "Search apps…")

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("All", filter == 0, Color(0xFFFFC83D)) { filter = 0 }
            Chip("Allowed (${s.allowed.size})", filter == 1, Color(0xFF2FBF71)) { filter = 1 }
            Chip("Blocked", filter == 2, Color(0xFFFF4F8B)) { filter = 2 }
        }

        Text("Toggle an app ON to always allow it during Focus. Calls, SMS and alarms always work.", style = body(12, 500), color = p.muted)

        if (apps == null) {
            Text("Loading apps…", style = body(14, 600), color = p.muted)
        } else if (filtered.isEmpty()) {
            Text("No apps match.", style = body(14, 600), color = p.muted)
        } else {
            filtered.forEach { a ->
                val isAllowed = a.pkg in s.allowed
                val isBlocked = !isAllowed && (a.pkg in s.blocked || s.strict)
                val badgeText = when {
                    isAllowed -> "Allowed"
                    isBlocked -> "Blocked"
                    else -> "Normal"
                }
                val badgeBg = when {
                    isAllowed -> Color(0xFF2FBF71)
                    isBlocked -> Color(0xFFFF4F8B)
                    else -> p.bg
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface)
                        .border(if (p.mood == Mood.NIGHT) 1.dp else 2.dp, p.line, RoundedCornerShape(16.dp))
                        .clickable {
                            Store.updateSettings { st ->
                                if (a.pkg in st.allowed) {
                                    val restoreBlocked = if (a.pkg in Settings.DEFAULT_BLOCKED) st.blocked + a.pkg else st.blocked
                                    st.copy(allowed = st.allowed - a.pkg, blocked = restoreBlocked)
                                } else {
                                    st.copy(allowed = st.allowed + a.pkg, blocked = st.blocked - a.pkg)
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (a.icon != null) Image(a.icon, null, Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)))
                    else Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(p.muted.copy(alpha = 0.2f)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.label, style = body(15, 700), color = p.ink, maxLines = 1)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            badgeText,
                            style = body(11, 800),
                            color = if (badgeBg == p.bg) p.muted else Color(0xFF141414),
                            modifier = Modifier.clip(CircleShape).background(badgeBg).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Toggle(isAllowed)
                }
            }
        }
    }
}

@Composable
fun ParentEnd(d: AppData, onCancel: () -> Unit, onEnded: (String?) -> Unit) {
    val p = P
    val ctx = LocalContext.current
    var reason by remember { mutableStateOf("Emergency") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { SquareIconBtn(Icons.Rounded.Close, "Cancel", onCancel) }
        if (d.active == null) { Text("No block is running.", style = body(16, 600), color = p.ink); return@Column }
        Label("Reason", color = Color(0xFFFF9F5A))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Emergency", "Plan changed", "Break earned", "Add 15 min", "Other").forEach { Chip(it, reason == it, Color(0xFFFF9F5A)) { reason = it } }
        }
        PinPad("Parent mode", "End ${d.active.displayShort} early, or add time") { pin ->
            val r = Pin.check(pin)
            if (r is Pin.Result.Ok) {
                if (reason == "Add 15 min") { Session.addMinutes(ctx, 15); Store.update { it.copy(unlocks = it.unlocks + UnlockLog(System.currentTimeMillis(), reason, "Added 15 min")) }; onEnded(null) }
                else onEnded(Session.finish(ctx, true, reason))
                null
            } else pinError(r)
        }
    }
}

@Composable
fun BlockSheet(s: Pair<LocalDate, Block>?, onDismiss: () -> Unit, onStart: (Block) -> Unit, onToast: (String) -> Unit, onHindi: () -> Unit = {}) {
    val p = P
    var last by remember { mutableStateOf(s) }
    if (s != null) last = s
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(s != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onDismiss))
        }
        AnimatedVisibility(s != null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(spring(0.8f, 380f)) { it }, exit = slideOutVertically(tween(220)) { it }) {
            val (date, b) = last ?: return@AnimatedVisibility
            var pick by remember(b.id) { mutableStateOf(false) }
            BackHandler(onBack = onDismiss)
            Column(
                Modifier.fillMaxWidth().widthIn(max = 640.dp).clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(p.bg)
                    .border(if (p.mood == Mood.NIGHT) 1.dp else 2.5.dp, p.line, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .navigationBarsPadding().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp).clip(CircleShape).background(p.muted.copy(alpha = 0.4f)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SubjectSquare(b.subject, 48.dp); Spacer(Modifier.width(14.dp))
                    Column {
                        Text(b.subject?.label ?: b.task, style = hd(24), color = p.ink)
                        Text("${Planner.fmtAmPm(b.startMin)} · ${b.durationMin} min", style = body(13, 600), color = p.muted)
                    }
                }
                Text(b.task, style = body(15, 600), color = p.ink)
                if (b.why.isNotBlank()) Text("Why: ${b.why}", style = body(13, 500), color = p.muted)
                val studyable = (b.kind == BlockKind.STUDY || b.kind == BlockKind.HINDI_WRITING) && b.status != BlockStatus.DONE && date == LocalDate.now()
                if (b.kind == BlockKind.HINDI_WRITING) Btn("Open Hindi studio", Modifier.fillMaxWidth(), fill = p.surface, ink = p.ink, icon = Icons.Rounded.Draw) { onDismiss(); onHindi() }
                if (studyable) Btn("Start now", Modifier.fillMaxWidth(), fill = b.subject?.color ?: p.accent, ink = Color(0xFF141414), icon = Icons.Rounded.PlayArrow) { onStart(b) }
                if (b.kind == BlockKind.STUDY && b.status == BlockStatus.PLANNED) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Btn("Later", Modifier.weight(1f), fill = p.surface, ink = p.ink, icon = Icons.Rounded.Schedule) { onToast(Planner.pushLater(date, b.id)); onDismiss() }
                        Btn("Subject", Modifier.weight(1f), fill = p.surface, ink = p.ink, icon = Icons.Rounded.SwapHoriz) { pick = !pick }
                    }
                    AnimatedVisibility(pick) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Subject.entries.forEach { sub -> Chip(sub.short, b.subject == sub, sub.color) { Store.updateBlock(date, b.id) { it.copy(subject = sub, why = "You picked this") }; onDismiss() } }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

private val navItems = listOf(Icons.Rounded.Home to "Today", Icons.Rounded.CalendarMonth to "Plan", Icons.Rounded.Description to "Papers", Icons.Rounded.ShowChart to "Review")

@Composable
fun NavPill(tab: Int, modifier: Modifier, onTab: (Int) -> Unit) {
    val p = P
    Box(modifier.fillMaxWidth()) {
        if (p.mood != Mood.NIGHT) Box(Modifier.matchParentSize().offset(4.dp, 4.dp).clip(CircleShape).background(p.shadow))
        Row(
            Modifier.fillMaxWidth().height(64.dp).clip(CircleShape).background(p.navBg)
                .border(if (p.mood == Mood.NIGHT) 1.dp else 2.5.dp, p.line, CircleShape).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            navItems.forEachIndexed { i, (ic, label) -> NavItem(ic, label, i == tab) { onTab(i) } }
        }
    }
}

@Composable
private fun NavItem(ic: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val p = P
    val bg by animateColorAsState(if (on) p.accent else Color.Transparent, label = "n")
    Row(
        Modifier.height(46.dp).clip(CircleShape).background(bg).clickable(onClick = onClick).animateContentSize(spring(0.7f, 500f)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(ic, label, tint = if (on) p.onAccent else p.muted, modifier = Modifier.size(22.dp))
        if (on) { Spacer(Modifier.width(6.dp)); Text(label, style = body(14, 800), color = p.onAccent) }
    }
}

@Composable
fun Rail(tab: Int, onTab: (Int) -> Unit) {
    val p = P
    Column(
        Modifier.fillMaxHeight().width(92.dp).background(p.bg).border(if (p.mood == Mood.NIGHT) 0.dp else 0.dp, Color.Transparent).statusBarsPadding().padding(vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Canvas(Modifier.size(38.dp)) {
            drawCircle(Color(0xFFFFF6D8), size.minDimension / 2.6f)
            drawCircle(p.bg, size.minDimension / 2.8f, center.copy(x = center.x + 9f, y = center.y - 6f))
        }
        Spacer(Modifier.height(10.dp))
        navItems.forEachIndexed { i, (ic, label) ->
            val on = i == tab
            val bg by animateColorAsState(if (on) p.accent else Color.Transparent, label = "r")
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable { onTab(i) }, contentAlignment = Alignment.Center) {
                Icon(ic, label, tint = if (on) p.onAccent else p.muted)
            }
        }
    }
}
