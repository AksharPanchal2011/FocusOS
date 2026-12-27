@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.focusos.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.focusos.app.block.MusicPlayer
import com.focusos.app.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF141414)

private fun soundIcon(id: String): ImageVector = when (id) {
    "rain" -> Icons.Rounded.WaterDrop; "keys" -> Icons.Rounded.Piano; "waves" -> Icons.Rounded.Waves
    "fire" -> Icons.Rounded.LocalFireDepartment; else -> Icons.Rounded.GraphicEq
}
private fun soundColor(id: String) = when (id) {
    "rain" -> Color(0xFF3D7BFF); "keys" -> Color(0xFF7B61FF); "waves" -> Color(0xFF2FBF71); "fire" -> Color(0xFFFF8A3D); else -> Color(0xFFB8B2A6)
}

/** Spinning record that slows to a stop when paused. */
@Composable
fun Vinyl(spinning: Boolean, color: Color, modifier: Modifier = Modifier) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        if (spinning && !Motion.instant) while (true) angle.animateTo(angle.value + 360f, tween(2600, easing = LinearEasing))
        else angle.animateTo(angle.value + 40f, spring(1f, 60f))
    }
    Canvas(modifier.rotate(angle.value)) {
        val r = size.minDimension / 2
        drawCircle(Color(0xFF141414), r)
        for (k in 1..4) drawCircle(Color(0xFF2B2B2B), r * (0.55f + k * 0.1f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
        drawCircle(color, r * 0.38f)
        drawCircle(Color(0xFFFFF6D8), r * 0.07f)
        drawArc(Color.White.copy(alpha = 0.18f), -60f, 50f, false, Offset(r * 0.15f, r * 0.15f), androidx.compose.ui.geometry.Size(r * 1.7f, r * 1.7f), style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.08f))
    }
}

@Composable
fun MusicEq(on: Boolean, color: Color, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "eq")
    val hs = listOf(520, 380, 640, 450, 560).mapIndexed { i, ms -> inf.animateFloat(0.2f, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(i * 90)), label = "b$i") }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        hs.forEach { h ->
            val v by animateFloatAsState(if (on && !Motion.instant) h.value else if (on) 0.7f else 0.15f, label = "v")
            Box(Modifier.weight(1f).fillMaxHeight(v).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

/** Compact card for the focus screen: shows what's playing, opens the full music screen. */
@Composable
fun MusicMini(night: Boolean, onOpen: () -> Unit) {
    val st by MusicPlayer.state.collectAsState()
    val ink = if (night) Color(0xFFFFF4E6) else P.ink
    val muted = if (night) Color(0xFFC9D6F2) else P.muted
    val station = MusicPlayer.stations.firstOrNull { it.id == st.station }
    val accent = when (st.mode) { MusicPlayer.Mode.RADIO -> Color(station?.color ?: 0xFF7B61FF); MusicPlayer.Mode.SONGS -> Color(0xFFFF4F8B); else -> st.mix.keys.firstOrNull()?.let { soundColor(it) } ?: Color(0xFF2FBF71) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (night) Color(0x990A142C) else P.surface).border(1.dp, if (night) Color(0x1FFFFFFF) else P.line, RoundedCornerShape(20.dp))
        .clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Vinyl(st.playing, accent, Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(when { st.playing && st.mode == MusicPlayer.Mode.RADIO -> station?.name ?: "Radio"; st.playing -> st.playlist ?: "My songs"; st.mix.isNotEmpty() -> st.mix.keys.joinToString(" + ") { k -> MusicPlayer.sounds.first { it.id == k }.name }; else -> "Study music" },
                style = body(14, 800), color = ink, maxLines = 1)
            Text(when { st.buffering -> "Tuning in…"; st.nowTitle.isNotBlank() && st.playing -> st.nowTitle; st.note != null -> st.note!!; else -> "Radio, rain, lo-fi keys or your songs" }, style = body(12, 600), color = muted, maxLines = 1)
        }
        if (st.mode != MusicPlayer.Mode.NONE) Box(Modifier.size(42.dp).clip(CircleShape).background(accent).clickable { MusicPlayer.toggle() }, contentAlignment = Alignment.Center) {
            Icon(if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White)
        } else Icon(Icons.Rounded.ChevronRight, null, tint = ink)
    }
}

@Composable
fun MusicScreen(night: Boolean, onClose: () -> Unit) {
    if (night) CompositionLocalProvider(LocalPal provides NightPal) { MusicBody(onClose) } else MusicBody(onClose)
}

@Composable
private fun MusicBody(onClose: () -> Unit) {
    val p = P
    val ctx = LocalContext.current
    val st by MusicPlayer.state.collectAsState()
    var tab by remember { mutableIntStateOf(if (st.mode == MusicPlayer.Mode.SONGS) 2 else if (st.mode == MusicPlayer.Mode.NONE && st.mix.isNotEmpty()) 1 else 0) }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(p.bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onClose); Spacer(Modifier.width(14.dp))
                Column { Text("Music", style = hd(28), color = p.ink); Text("Plays inside FocusOS, nothing to scroll", style = body(12, 600), color = p.muted) }
            }
            AnimatedVisibility(st.note != null) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFC83D).copy(alpha = 0.25f)).border(2.dp, Color(0xFFFFC83D), RoundedCornerShape(14.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (st.fellBack) Icons.Rounded.WifiOff else Icons.Rounded.Info, null, tint = p.ink); Spacer(Modifier.width(10.dp))
                    Text(st.note ?: "", style = body(13, 600), color = p.ink, modifier = Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Radio", "Sounds", "My songs").forEachIndexed { i, t -> Chip(t, tab == i) { tab = i } }
            }
            AnimatedContent(tab, transitionSpec = { (slideInHorizontally(spring(0.85f, 400f)) { if (targetState > initialState) it / 3 else -it / 3 } + fadeIn()) togetherWith fadeOut(tween(120)) }, label = "mt") { t ->
                when (t) {
                    0 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MusicPlayer.stations.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { s ->
                                    val on = st.mode == MusicPlayer.Mode.RADIO && st.station == s.id
                                    val c = Color(s.color)
                                    val sc by animateFloatAsState(if (on) 1.03f else 1f, spring(0.4f, 500f), label = "s")
                                    Brutal(Modifier.weight(1f).height(128.dp).scale(sc), fill = if (on) c else p.surface, shadow = if (on) 5.dp else 3.dp, onClick = { if (on) MusicPlayer.toggle() else MusicPlayer.playStation(s.id) }, padding = PaddingValues(12.dp)) {
                                        Column(Modifier.fillMaxSize()) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Vinyl(on && st.playing, if (on) Color.White else c, Modifier.size(34.dp))
                                                Spacer(Modifier.weight(1f))
                                                if (on) MusicEq(st.playing, Color.White, Modifier.size(28.dp, 22.dp))
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Text(s.name, style = body(15, 800), color = if (on) Color.White else p.ink)
                                            Text(if (on && st.buffering) "Tuning in…" else s.vibe, style = body(11, 600), color = if (on) Color.White.copy(alpha = 0.85f) else p.muted, maxLines = 2)
                                        }
                                    }
                                }
                            }
                        }
                        Text("Free stations from SomaFM, listener-supported and ad-free. Needs Wi-Fi. If it drops, rain + lo-fi keys take over until it's back.", style = body(12, 500), color = p.muted)
                    }
                    1 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Tap to add a sound, slide to set its volume. Mix as many as you like. Works offline.", style = body(13, 600), color = p.muted)
                        MusicPlayer.sounds.forEach { s -> SoundTile(s, st.mix[s.id]) }
                    }
                    else -> SongsTab()
                }
            }
        }
        NowPlaying(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }
}

@Composable
private fun SoundTile(s: MusicPlayer.Sound, vol: Float?) {
    val p = P
    val on = vol != null
    val c = soundColor(s.id)
    val inf = rememberInfiniteTransition(label = "snd")
    val bob by inf.animateFloat(-3f, 3f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Brutal(Modifier.fillMaxWidth(), fill = if (on) c.copy(alpha = 0.18f) else p.surface, shadow = if (on) 4.dp else 2.dp, onClick = { if (on) MusicPlayer.stopSound(s.id) else MusicPlayer.setSound(s.id, 0.6f) }, padding = PaddingValues(12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(c).border(2.dp, Ink, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(soundIcon(s.id), null, tint = Color.White, modifier = Modifier.offset(y = if (on && !Motion.instant) bob.dp else 0.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(s.name, style = body(15, 800), color = p.ink, modifier = Modifier.weight(1f))
                Toggle(on)
            }
            AnimatedVisibility(on, enter = expandVertically(spring(0.8f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                VolumeSlider(vol ?: 0.6f, c, Modifier.padding(top = 12.dp)) { MusicPlayer.setSound(s.id, it) }
            }
        }
    }
}

@Composable
private fun VolumeSlider(v: Float, c: Color, modifier: Modifier, onChange: (Float) -> Unit) {
    val p = P
    var w by remember { mutableFloatStateOf(1f) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.VolumeDown, null, tint = p.muted, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f).height(28.dp).padding(horizontal = 8.dp)
            .onSizeChanged { w = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) { detectTapGestures { o -> onChange((o.x / w).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> onChange((ch.position.x / w).coerceIn(0f, 1f)) } }, contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(p.muted.copy(alpha = 0.2f)).border(1.5.dp, p.line, CircleShape))
            Box(Modifier.fillMaxWidth(v).height(10.dp).clip(CircleShape).background(c))
            Box(Modifier.fillMaxWidth(v).wrapContentWidth(Alignment.End)) { Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White).border(2.5.dp, Ink, CircleShape)) }
        }
        Icon(Icons.Rounded.VolumeUp, null, tint = p.muted, modifier = Modifier.size(18.dp))
    }
}


@Composable
private fun NowPlaying(modifier: Modifier) {
    val p = P
    val st by MusicPlayer.state.collectAsState()
    val show = st.mode != MusicPlayer.Mode.NONE || st.mix.isNotEmpty()
    AnimatedVisibility(show, modifier, enter = slideInVertically(spring(0.75f, 380f)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        val station = MusicPlayer.stations.firstOrNull { it.id == st.station }
        val accent = if (st.mode == MusicPlayer.Mode.RADIO) Color(station?.color ?: 0xFF7B61FF) else Color(0xFFFF4F8B)
        Box {
            if (p.mood != Mood.NIGHT) Box(Modifier.matchParentSize().offset(4.dp, 4.dp).clip(RoundedCornerShape(24.dp)).background(p.shadow))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.ink).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Vinyl(st.playing, accent, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(when (st.mode) { MusicPlayer.Mode.RADIO -> station?.name ?: "Radio"; MusicPlayer.Mode.SONGS -> st.playlist ?: "My songs"; else -> "Sounds" }, style = body(14, 800), color = p.bg, maxLines = 1)
                    Text(if (st.mode == MusicPlayer.Mode.NONE) st.mix.keys.joinToString(" + ") { k -> MusicPlayer.sounds.first { it.id == k }.name } else if (st.buffering) "Tuning in…" else st.nowTitle,
                        style = body(12, 600), color = p.bg.copy(alpha = 0.7f), maxLines = 1)
                }
                if (st.mode != MusicPlayer.Mode.NONE) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = p.bg, modifier = Modifier.clip(CircleShape).clickable { MusicPlayer.prev() }.padding(8.dp))
                    Box(Modifier.size(44.dp).clip(CircleShape).background(accent).clickable { MusicPlayer.toggle() }, contentAlignment = Alignment.Center) {
                        Icon(if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White)
                    }
                    Icon(Icons.Rounded.SkipNext, "Next", tint = p.bg, modifier = Modifier.clip(CircleShape).clickable { MusicPlayer.next() }.padding(8.dp))
                }
                Icon(Icons.Rounded.Close, "Stop all", tint = p.bg.copy(alpha = 0.7f), modifier = Modifier.clip(CircleShape).clickable { MusicPlayer.stopAll() }.padding(8.dp))
            }
        }
    }
}


private val plColors = listOf(Color(0xFFFF4F8B), Color(0xFF7B61FF), Color(0xFF2FBF71), Color(0xFFFFC83D), Color(0xFF3D7BFF), Color(0xFFFF8A3D))

/** Playlists as folders: make one, fill it with songs or a ZIP of songs, tap to play. */
@Composable
private fun SongsTab() {
    val p = P
    val ctx = LocalContext.current
    val st by MusicPlayer.state.collectAsState()
    val ver by com.focusos.app.data.MusicLib.version.collectAsState()
    val add by com.focusos.app.data.MusicLib.adding.collectAsState()
    val lists = remember(ver) { com.focusos.app.data.MusicLib.playlists(ctx) }
    var open by remember { mutableStateOf(st.playlist ?: lists.firstOrNull()) }
    if (open != null && open !in lists) open = lists.firstOrNull()
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> open?.let { com.focusos.app.data.MusicLib.add(ctx, it, uris) } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Playlists", style = body(15, 800), color = p.ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            lists.forEachIndexed { i, name ->
                val c = plColors[i % plColors.size]
                val on = open == name
                val playing = st.mode == MusicPlayer.Mode.SONGS && st.playlist == name
                val sc by animateFloatAsState(if (on) 1.05f else 1f, spring(0.4f, 500f), label = "pl")
                val count = remember(ver, name) { com.focusos.app.data.MusicLib.songs(ctx, name).size }
                Box(Modifier.width(150.dp).scale(sc).padding(top = 10.dp)) {
                    Box(Modifier.padding(start = 10.dp).offset(y = (-10).dp).size(56.dp, 14.dp).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)).background(c).border(2.dp, p.line, RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)))
                    Brutal(Modifier.fillMaxWidth().height(96.dp), fill = if (on) c else p.surface, shadow = if (on) 4.dp else 2.dp, shape = RoundedCornerShape(14.dp), padding = PaddingValues(10.dp), onClick = { open = name }) {
                        Column(Modifier.fillMaxSize()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.QueueMusic, null, tint = if (on) Color.White else c)
                                Spacer(Modifier.weight(1f))
                                if (playing) MusicEq(st.playing, if (on) Color.White else c, Modifier.size(22.dp, 18.dp))
                            }
                            Spacer(Modifier.weight(1f))
                            Text(name, style = body(14, 800), color = if (on) Color.White else p.ink, maxLines = 1)
                            Text("$count song${if (count == 1) "" else "s"}", style = body(11, 600), color = if (on) Color.White.copy(alpha = 0.85f) else p.muted)
                        }
                    }
                }
            }
            Box(Modifier.width(150.dp).padding(top = 10.dp)) {
                Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(14.dp)).border(2.dp, p.muted.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).clickable { naming = true; newName = "" }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CreateNewFolder, null, tint = p.muted)
                        Text("New playlist", style = body(13, 700), color = p.muted)
                    }
                }
            }
        }
        AnimatedVisibility(naming || renaming, enter = expandVertically(spring(0.8f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(newName, { newName = it }, if (renaming) "New name" else "Playlist name, e.g. Maths mood", Modifier.weight(1f))
                Btn(if (renaming) "Rename" else "Create", Modifier.width(110.dp), fill = p.ink, ink = p.bg, height = 50.dp) {
                    val r = if (renaming) open?.let { com.focusos.app.data.MusicLib.rename(ctx, it, newName) } else com.focusos.app.data.MusicLib.create(ctx, newName)
                    if (r != null) { open = r; naming = false; renaming = false }
                }
            }
        }
        if (lists.isEmpty() && !naming) Text("Make a playlist, then add songs to it: pick MP3 files or a ZIP full of songs. Make as many playlists as you like.", style = body(13, 600), color = p.muted)
        val pl = open
        if (pl != null) {
            val songs = remember(ver, pl) { com.focusos.app.data.MusicLib.songs(ctx, pl) }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pl, style = hd(22), color = p.ink, modifier = Modifier.weight(1f), maxLines = 1)
                Icon(Icons.Rounded.Edit, "Rename", tint = p.muted, modifier = Modifier.clip(CircleShape).clickable { renaming = !renaming; naming = false; newName = pl }.padding(8.dp))
                Icon(Icons.Rounded.DeleteOutline, "Hold to delete playlist", tint = p.muted, modifier = Modifier.clip(CircleShape).combinedClickableCompat { if (st.playlist == pl) MusicPlayer.stopMain(); com.focusos.app.data.MusicLib.delete(ctx, pl) }.padding(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Play", Modifier.weight(1f), fill = Color(0xFFFF4F8B), ink = Ink, icon = Icons.Rounded.PlayArrow, height = 48.dp) { if (songs.isNotEmpty()) MusicPlayer.playList(pl, songs.map { MusicPlayer.Song(Uri.fromFile(it), it.nameWithoutExtension) }, 0) }
                Btn("Add songs", Modifier.weight(1f), fill = p.surface, ink = p.ink, icon = Icons.Rounded.LibraryAdd, height = 48.dp) {
                    pick.launch(arrayOf("audio/*", "application/zip", "application/x-zip-compressed"))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("Shuffle", st.shuffle, Color(0xFFFF4F8B)) { MusicPlayer.toggleShuffle() }
                Spacer(Modifier.width(10.dp))
                Text("Add MP3s or a whole ZIP of songs", style = body(12, 600), color = p.muted)
            }
            AnimatedVisibility(add.running || (add.playlist == pl && add.added + add.skipped > 0)) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.chipBg).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (add.running) {
                        val inf = rememberInfiniteTransition(label = "ad")
                        val r by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "r")
                        Icon(Icons.Rounded.Autorenew, null, tint = p.ink, modifier = Modifier.rotate(r))
                    } else Icon(Icons.Rounded.TaskAlt, null, tint = Color(0xFF2FBF71))
                    Spacer(Modifier.width(8.dp))
                    Text(if (add.running) "Adding… ${add.added} so far ${add.current.let { if (it.isNotBlank()) "· $it" else "" }}" else "Added ${add.added} songs" + if (add.skipped > 0) ", skipped ${add.skipped} (duplicates or not audio)" else "",
                        style = body(12, 700), color = p.ink, maxLines = 1)
                }
            }
            if (songs.isEmpty()) Text("No songs here yet. Tap Add songs.", style = body(13, 600), color = p.muted)
            songs.forEachIndexed { i, f ->
                val on = st.mode == MusicPlayer.Mode.SONGS && st.playlist == pl && st.songIndex == i
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFFFF4F8B).copy(alpha = 0.18f) else p.surface)
                    .border(2.dp, if (on) Color(0xFFFF4F8B) else p.line, RoundedCornerShape(14.dp))
                    .clickable { MusicPlayer.playList(pl, songs.map { MusicPlayer.Song(Uri.fromFile(it), it.nameWithoutExtension) }, i) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (on) MusicEq(st.playing, Color(0xFFFF4F8B), Modifier.size(20.dp, 18.dp)) else Icon(Icons.Rounded.MusicNote, null, tint = p.muted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(f.nameWithoutExtension, style = body(14, if (on) 800 else 600), color = p.ink, maxLines = 1, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.Close, "Remove", tint = p.muted, modifier = Modifier.size(30.dp).clip(CircleShape).clickable { com.focusos.app.data.MusicLib.deleteSong(f) }.padding(6.dp))
                }
            }
        }
    }
}

/** Delete needs a long-press, so a stray tap can't wipe a playlist. */
private fun Modifier.combinedClickableCompat(onLong: () -> Unit) = this.pointerInput(Unit) { detectTapGestures(onLongPress = { onLong() }) }
