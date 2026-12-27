@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.focusos.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.focusos.app.block.Session
import com.focusos.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF141414)

/** Folder key: a subject, or null for the "Set aside" pile. */
sealed class Shelf { object Home : Shelf(); data class Of(val s: Subject?) : Shelf() }

@Composable
fun rememberImportLauncher(): () -> Unit {
    val ctx = LocalContext.current
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> Importer.start(ctx, uris) }
    return { l.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/pdf", "application/octet-stream")) }
}

/** Lets files dragged from another app (split screen on the tab) drop straight in. */
@Composable
fun Modifier.paperDrop(onHover: (Boolean) -> Unit): Modifier {
    val ctx = LocalContext.current
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = onHover(true)
            override fun onExited(event: DragAndDropEvent) = onHover(false)
            override fun onEnded(event: DragAndDropEvent) = onHover(false)
            override fun onDrop(event: DragAndDropEvent): Boolean {
                onHover(false)
                val e = event.toAndroidDragEvent()
                (ctx as? Activity)?.requestDragAndDropPermissions(e)
                val clip = e.clipData ?: return false
                val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                Importer.start(ctx, uris)
                return uris.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = { ev -> ev.mimeTypes().any { it.contains("zip") || it.contains("pdf") || it == "application/octet-stream" } }, target = target)
}

@Composable
fun ImportCard(hover: Boolean, onPick: () -> Unit) {
    val st by Importer.state.collectAsState()
    val inf = rememberInfiniteTransition(label = "imp")
    val bob by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val sc by animateFloatAsState(if (hover) 1.04f else 1f, spring(0.45f, 500f), label = "hv")
    Brutal(Modifier.fillMaxWidth().scale(sc), fill = if (hover) Color(0xFF7FD9A8) else Color(0xFFFFC83D), onClick = if (st.running) null else onPick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp)) {
                // Two papers sliding into a box
                Box(Modifier.offset(x = 10.dp, y = (2 + bob * 6).dp).rotate(8f).size(28.dp, 34.dp).clip(RoundedCornerShape(5.dp)).background(Color.White).border(2.dp, Ink, RoundedCornerShape(5.dp)))
                Box(Modifier.offset(x = 4.dp, y = (6 - bob * 4).dp).rotate(-6f).size(28.dp, 34.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFFFF6D8)).border(2.dp, Ink, RoundedCornerShape(5.dp)))
                Box(Modifier.align(Alignment.BottomCenter).size(52.dp, 24.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFFF8A3D)).border(2.5.dp, Ink, RoundedCornerShape(6.dp)))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (hover) "Drop it here" else "Import past papers", style = body(17, 800), color = Ink)
                Text("ZIPs or PDFs. Duplicates and other subjects get sorted out.", style = body(12, 600), color = Ink.copy(alpha = 0.75f))
            }
            Icon(Icons.Rounded.Unarchive, null, tint = Ink)
        }
    }
}

@Composable
fun ImportProgress() {
    val p = P
    val st by Importer.state.collectAsState()
    AnimatedVisibility(st.running || st.finished, enter = expandVertically(spring(0.8f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Brutal(Modifier.fillMaxWidth(), fill = p.surface) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (st.running) {
                        val inf = rememberInfiniteTransition(label = "spin")
                        val r by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "r")
                        Icon(Icons.Rounded.Autorenew, null, tint = p.ink, modifier = Modifier.rotate(r))
                    } else Icon(Icons.Rounded.TaskAlt, null, tint = Color(0xFF2FBF71))
                    Spacer(Modifier.width(10.dp))
                    Text(if (st.running) "Sorting… ${st.seen} files" else "Done. ${st.seen} files checked", style = body(15, 800), color = p.ink, modifier = Modifier.weight(1f))
                    if (!st.running) Text("OK", style = body(14, 800), color = p.muted, modifier = Modifier.clip(CircleShape).clickable { Importer.state.value = Importer.State() }.padding(8.dp))
                }
                if (st.running && st.current.isNotBlank()) Text(st.current, style = body(12, 500), color = p.muted, maxLines = 1)
                // Falling paper: a new one drops every time a file is sorted
                if (st.running) Box(Modifier.fillMaxWidth().height(40.dp)) {
                    AnimatedContent(st.last, transitionSpec = {
                        (slideInVertically(spring(0.55f, 300f)) { -it } + fadeIn()) togetherWith (slideOutVertically(tween(260)) { it } + fadeOut(tween(260)))
                    }, label = "fly", modifier = Modifier.align(Alignment.Center)) { f ->
                        if (f != null) Box(Modifier.size(28.dp, 34.dp).rotate(if (f.n % 2 == 0) -8f else 8f).clip(RoundedCornerShape(5.dp)).background(f.subject?.color ?: p.muted).border(2.dp, Ink, RoundedCornerShape(5.dp)))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("Added", st.added, Color(0xFF2FBF71), Modifier.weight(1f))
                    Stat("Duplicates", st.dupes, Color(0xFFFFC83D), Modifier.weight(1f))
                    Stat("Set aside", st.aside, Color(0xFFFF8A3D), Modifier.weight(1f))
                }
                if (st.skipped > 0) Text("${st.skipped} non-PDF files skipped.", style = body(12, 600), color = p.muted)
            }
        }
    }
}

@Composable
private fun Stat(label: String, n: Int, c: Color, modifier: Modifier) {
    val p = P
    val v by animateIntAsState(n, tween(500), label = "n")
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.22f)).border(2.dp, c, RoundedCornerShape(14.dp)).padding(10.dp)) {
        Text("$v", style = hd(24), color = p.ink)
        Text(label, style = body(11, 700), color = p.muted)
    }
}

/** A subject folder whose tab bounces and shows "+n" when papers land in it. */
@Composable
fun PaperFolder(s: Subject?, count: Int, done: Int, sub: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = P
    val st by Importer.state.collectAsState()
    val landed = s?.let { st.perSubject[it] } ?: if (s == null) st.aside else 0
    var bounce by remember { mutableStateOf(false) }
    LaunchedEffect(landed) { if (landed > 0) { bounce = true; kotlinx.coroutines.delay(160); bounce = false } }
    val lift by animateDpAsState(if (bounce) (-10).dp else 0.dp, spring(0.35f, 700f), label = "lift")
    val color = s?.color ?: Color(0xFFB8B2A6)
    Box(modifier.padding(top = 12.dp)) {
        Box(Modifier.padding(start = 10.dp).offset(y = (-12).dp + lift).size(72.dp, 18.dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(color).border(2.dp, p.line, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)))
        Brutal(Modifier.fillMaxWidth().height(118.dp), shadow = 4.dp, shape = RoundedCornerShape(16.dp), padding = PaddingValues(12.dp), onClick = onClick) {
            Column(Modifier.fillMaxSize()) {
                Row {
                    if (s != null) SubjectSquare(s, 34.dp) else Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(color).border(2.dp, Ink, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Inventory2, null, tint = Ink, modifier = Modifier.size(17.dp)) }
                    Spacer(Modifier.weight(1f))
                    AnimatedContent(count, transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) }, label = "cnt") { c ->
                        Text(if (c > 0) "$c" else "", style = hd(20), color = p.ink)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(s?.short ?: "Set aside", style = body(16, 800), color = p.ink)
                Text(sub, style = body(11, 600), color = p.muted, maxLines = 1)
            }
        }
        if (count > 0 && s != null) {
            val prog by animateFloatAsState(done.toFloat() / count, tween(700), label = "pr")
            Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 6.dp).fillMaxWidth(0.6f).height(4.dp).clip(CircleShape).background(p.muted.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(prog).background(color))
            }
        }
    }
}

@Composable
fun ShelfScreen(d: AppData, s: Subject?, onBack: () -> Unit, onOpen: (Paper) -> Unit) {
    val p = P
    val ctx = LocalContext.current
    BackHandler(onBack = onBack)
    val list = d.papers.filter { it.subject == s }.sortedWith(compareByDescending<Paper> { it.year }.thenBy { it.kind.ordinal }.thenBy { it.set })
    var menu by remember { mutableStateOf<Paper?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onBack); Spacer(Modifier.width(14.dp))
            Column {
                Text(s?.label ?: "Set aside", style = hd(28), color = p.ink)
                Text(if (s == null) "Not one of Akshar's papers, or the subject wasn't clear" else "${list.count { it.kind == PaperKind.QP || it.kind == PaperKind.SQP }} papers · ${list.count { it.done }} done", style = body(12, 600), color = p.muted)
            }
        }
        if (list.isEmpty()) Text("Nothing here yet. Import a ZIP from the Papers page.", style = body(14, 600), color = p.muted)
        list.groupBy { it.year }.forEach { (year, items) ->
            Label(if (year > 0) "$year" else "Year unknown")
            items.forEachIndexed { i, paper ->
                var shown by remember { mutableStateOf(Motion.instant) }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(i * 45L); shown = true }
                AnimatedVisibility(shown, enter = slideInHorizontally(spring(0.8f, 400f)) { it / 3 } + fadeIn()) {
                    PaperRow(paper, Importer.schemeFor(paper, d.papers) != null, { onOpen(paper) }, { menu = paper })
                }
                AnimatedVisibility(menu?.id == paper.id) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.chipBg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (paper.aside.isNotBlank()) Text("Why it's here: ${paper.aside}", style = body(12, 600), color = p.muted)
                        Text("Move to", style = body(13, 800), color = p.ink)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Subject.entries.filter { it != s }.forEach { t -> Chip(t.short, false, t.color) { Importer.move(paper, t, ctx); menu = null } }
                            if (s != null) Chip("Set aside", false) { Importer.move(paper, null, ctx); menu = null }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(if (paper.done) "Mark not done" else "Mark done", false) { Store.update { dd -> dd.copy(papers = dd.papers.map { if (it.id == paper.id) it.copy(done = !it.done) else it }) }; menu = null }
                            Chip("Delete", false, Color(0xFFFF5A5A)) { Importer.delete(paper, ctx); menu = null }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaperRow(paper: Paper, hasScheme: Boolean, onOpen: () -> Unit, onMore: () -> Unit) {
    val p = P
    val isMs = paper.kind == PaperKind.MS || paper.kind == PaperKind.SMS
    Brutal(Modifier.fillMaxWidth(), shadow = 3.dp, shape = RoundedCornerShape(16.dp), padding = PaddingValues(12.dp), onClick = onOpen, onLongClick = onMore) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp, 44.dp).clip(RoundedCornerShape(6.dp)).background(if (isMs) Color(0xFFE6ECFF) else (paper.subject?.color ?: Color(0xFFB8B2A6)).copy(alpha = 0.35f)).border(2.dp, p.line, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Icon(if (isMs) Icons.Rounded.FactCheck else Icons.Rounded.Description, null, tint = p.ink, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(paper.title, style = body(15, 800), color = p.ink)
                Text(buildString { append(paper.kind.label); if (hasScheme) append(" · scheme paired") }, style = body(12, 600), color = p.muted, maxLines = 1)
            }
            if (paper.done) Icon(Icons.Rounded.CheckCircle, "Done", tint = Color(0xFF2FBF71))
            Icon(Icons.Rounded.MoreVert, "More", tint = p.muted, modifier = Modifier.clip(CircleShape).clickable(onClick = onMore).padding(6.dp))
        }
    }
}

/** Full-screen PDF reader with pinch zoom and a paper/scheme switch. */
@Composable
fun PaperViewer(paper: Paper, inFocus: Boolean, onClose: () -> Unit) {
    if (inFocus) CompositionLocalProvider(LocalPal provides NightPal) { ViewerBody(paper, true, onClose) } else ViewerBody(paper, false, onClose)
}

@Composable
private fun ViewerBody(paper: Paper, inFocus: Boolean, onClose: () -> Unit) {
    val p = P
    val ctx = LocalContext.current
    val d by Store.state.collectAsState()
    val scheme = remember(paper.id, d.papers.size) { Importer.schemeFor(paper, d.papers) }
    var showScheme by remember { mutableStateOf(false) }
    val cur = if (showScheme && scheme != null) scheme else paper
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            SquareIconBtn(Icons.Rounded.Close, "Close", onClose); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${paper.subject?.short ?: ""} ${paper.title}".trim(), style = body(16, 800), color = p.ink, maxLines = 1)
                Text(cur.kind.label, style = body(12, 600), color = p.muted)
            }
            if (scheme != null && !inFocus) Chip(if (showScheme) "Paper" else "Scheme", showScheme, Color(0xFF3D7BFF)) { showScheme = !showScheme }
        }
        if (!inFocus && paper.subject != null && (paper.kind == PaperKind.QP || paper.kind == PaperKind.SQP) && d.active == null) {
            val mins = if (paper.subject == Subject.IT) 120 else 180
            Btn("Start timed paper · ${mins / 60} h", Modifier.fillMaxWidth().padding(horizontal = 14.dp), fill = paper.subject.color, ink = Ink, icon = Icons.Rounded.Timer, height = 48.dp) {
                Session.start(ctx, paper.subject, "Timed paper: ${paper.title}", mins, null, paper.id); onClose()
            }
            Spacer(Modifier.height(8.dp))
        }
        key(cur.id) { PdfPages(Importer.fileOf(ctx, cur), Modifier.weight(1f).fillMaxWidth()) }
    }
}

@Composable
fun PdfPages(file: java.io.File, modifier: Modifier) {
    val p = P
    val r = remember(file) { runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull() }
    DisposableEffect(r) { onDispose { runCatching { r?.close() } } }
    val count = remember(r) { runCatching { r?.pageCount ?: 0 }.getOrDefault(0) }
    if (r == null || count == 0) { Box(modifier, contentAlignment = Alignment.Center) { Text("Couldn't open this PDF.", style = body(14, 600), color = p.muted) }; return }
    val lock = remember { Mutex() }
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    val ts = rememberTransformableState { z, pan, _ ->
        scale = (scale * z).coerceIn(1f, 4f)
        off = if (scale == 1f) Offset.Zero else off + pan
    }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(0.dp)).transformable(ts, canPan = { scale > 1f })) {
        val wPx = with(LocalDensity.current) { maxWidth.toPx() }.toInt().coerceAtMost(1800)
        LazyColumn(Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = off.x; translationY = off.y },
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(List(count) { it }) { _, i ->
                var bmp by remember { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(i, wPx) {
                    bmp = withContext(Dispatchers.IO) {
                        lock.withLock {
                            runCatching {
                                r.openPage(i).use { pg ->
                                    val h = (wPx.toFloat() * pg.height / pg.width).toInt()
                                    Bitmap.createBitmap(wPx, h, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(android.graphics.Color.WHITE); pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                                }
                            }.getOrNull()
                        }
                    }
                }
                val a by animateFloatAsState(if (bmp != null) 1f else 0f, tween(300), label = "pg")
                Box(Modifier.fillMaxWidth().aspectRatio(0.707f).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.5.dp, p.line.copy(alpha = 0.5f), RoundedCornerShape(8.dp))) {
                    bmp?.let { Image(it.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxSize().graphicsLayer { alpha = a }, contentScale = ContentScale.Fit) }
                    Text("${i + 1}", style = body(11, 700), color = Color(0xFF777777), modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
                }
            }
        }
    }
}
