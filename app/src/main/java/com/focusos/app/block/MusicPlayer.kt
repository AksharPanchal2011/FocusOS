package com.focusos.app.block

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.focusos.app.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * All study music lives inside FocusOS, so there's no other app to wander into.
 *  - Radio: free 24/7 lo-fi / ambient stations (SomaFM, listener-supported).
 *  - Sounds: built-in loops (made for FocusOS) that can be layered, work offline.
 *  - Songs: your own audio files from a folder on the device.
 * If the radio drops (power cut, Wi-Fi down) it switches to rain + lo-fi keys, and back again when the net returns.
 */
object MusicPlayer {
    data class Station(val id: String, val name: String, val vibe: String, val color: Long)
    val stations = listOf(
        Station("fluid", "Fluid", "Instrumental hip-hop, lo-fi beats", 0xFF7B61FF),
        Station("groovesalad", "Groove Salad", "Chilled downtempo grooves", 0xFF2FBF71),
        Station("dronezone", "Drone Zone", "Deep ambient, no beats", 0xFF3D7BFF),
        Station("deepspaceone", "Deep Space One", "Spacey ambient, very calm", 0xFF1E2B57),
        Station("sonicuniverse", "Sonic Universe", "Jazz, mellow and smooth", 0xFFFF8A3D),
        Station("missioncontrol", "Mission Control", "Ambient + NASA radio chatter", 0xFFFF4F8B),
    )

    data class Sound(val id: String, val name: String, val res: Int)
    val sounds = listOf(
        Sound("rain", "Rain", R.raw.amb_rain), Sound("keys", "Lo-fi keys", R.raw.amb_keys), Sound("waves", "Waves", R.raw.amb_waves),
        Sound("fire", "Fireplace", R.raw.amb_fire), Sound("brown", "Brown noise", R.raw.amb_brown),
    )

    data class Song(val uri: Uri, val title: String)
    enum class Mode { NONE, RADIO, SONGS }
    data class State(
        val mode: Mode = Mode.NONE,
        val station: String? = null,
        val playing: Boolean = false,
        val buffering: Boolean = false,
        val nowTitle: String = "",
        val mix: Map<String, Float> = emptyMap(),
        val songs: List<Song> = emptyList(),
        val songIndex: Int = -1,
        val playlist: String? = null,
        val shuffle: Boolean = false,
        val note: String? = null,
        val fellBack: Boolean = false,
    ) {
        val anything get() = playing || mix.isNotEmpty()
    }

    val state = MutableStateFlow(State())
    private lateinit var app: Context
    private var main: ExoPlayer? = null
    private val loops = mutableMapOf<String, ExoPlayer>()
    private val h = Handler(Looper.getMainLooper())
    private val auto = mutableSetOf<String>()

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { h.postDelayed({ if (state.value.fellBack) resumeRadio() }, 2500) }
            })
        }
    }

    private fun syncMedia() {
        if (::app.isInitialized) MusicService.sync(app)
    }

    fun positionMs(): Long = runCatching { main?.currentPosition ?: 0L }.getOrDefault(0L)
    fun durationMs(): Long = runCatching { main?.duration?.takeIf { it > 0L } ?: 0L }.getOrDefault(0L)
    fun currentSongUri(): Uri? = state.value.let { if (it.mode == Mode.SONGS) it.songs.getOrNull(it.songIndex)?.uri else null }

    fun seekTo(ms: Long) {
        main?.seekTo(ms.coerceAtLeast(0L))
        syncMedia()
    }

    private fun attrs(music: Boolean) = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(if (music) C.AUDIO_CONTENT_TYPE_MUSIC else C.AUDIO_CONTENT_TYPE_UNKNOWN).build()

    private fun mainPlayer(): ExoPlayer = main ?: ExoPlayer.Builder(app).build().also { p ->
        p.setAudioAttributes(attrs(true), true)
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.value = state.value.copy(playing = isPlaying)
                com.focusos.app.widget.Widgets.refresh(app)
                syncMedia()
            }
            override fun onPlaybackStateChanged(s: Int) {
                state.value = state.value.copy(buffering = s == Player.STATE_BUFFERING)
                syncMedia()
            }
            override fun onMediaMetadataChanged(m: MediaMetadata) {
                val t = listOfNotNull(m.artist?.toString(), m.title?.toString()).joinToString(" · ").ifBlank { m.displayTitle?.toString() ?: "" }
                if (t.isNotBlank() && t != state.value.nowTitle) {
                    state.value = state.value.copy(nowTitle = t)
                    com.focusos.app.widget.Widgets.refresh(app)
                    syncMedia()
                }
            }
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                if (state.value.mode == Mode.SONGS) {
                    val i = p.currentMediaItemIndex
                    state.value = state.value.copy(songIndex = i, nowTitle = state.value.songs.getOrNull(i)?.title ?: "")
                    syncMedia()
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                if (state.value.mode == Mode.RADIO) fallBack() else state.value = state.value.copy(note = "Couldn't play that file, skipping").also { runCatching { p.seekToNextMediaItem(); p.prepare(); p.play() } }
            }
        })
        main = p
    }

    private fun url(id: String, alt: Boolean = false) = "https://${if (alt) "ice2" else "ice1"}.somafm.com/$id-128-mp3"

    fun playStation(id: String) {
        val st = stations.firstOrNull { it.id == id } ?: return
        val p = mainPlayer()
        p.repeatMode = Player.REPEAT_MODE_OFF; p.shuffleModeEnabled = false
        p.setMediaItem(MediaItem.Builder().setUri(url(id)).setMediaMetadata(MediaMetadata.Builder().setTitle(st.name).build()).build())
        p.prepare(); p.play()
        state.value = state.value.copy(mode = Mode.RADIO, station = id, nowTitle = st.vibe, note = null, fellBack = false)
        syncMedia()
    }

    /** Net dropped: keep the mood going with built-in sounds. */
    private fun fallBack() {
        val s = state.value
        main?.stop()
        auto.clear()
        if (!s.mix.containsKey("rain")) { setSound("rain", 0.5f); auto += "rain" }
        if (!s.mix.containsKey("keys")) { setSound("keys", 0.7f); auto += "keys" }
        state.value = state.value.copy(playing = false, fellBack = true, note = "No internet, so playing rain + lo-fi keys. Radio comes back by itself.")
        syncMedia()
    }

    private fun resumeRadio() {
        val id = state.value.station ?: return
        if (state.value.mode != Mode.RADIO) return
        playStation(id)
        // fade the fallback sounds out
        auto.toList().forEach { k -> stopSound(k) }; auto.clear()
        state.value = state.value.copy(note = "Internet's back. Radio on again.")
    }

    fun setSongs(list: List<Song>) { state.value = state.value.copy(songs = list) }

    fun playList(name: String, list: List<Song>, index: Int) {
        state.value = state.value.copy(songs = list, playlist = name)
        playSong(index)
    }

    fun playSong(index: Int) {
        val s = state.value; if (s.songs.isEmpty()) return
        val p = mainPlayer()
        p.setMediaItems(s.songs.map { MediaItem.Builder().setUri(it.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).build()).build() }, index.coerceIn(0, s.songs.size - 1), 0)
        p.repeatMode = Player.REPEAT_MODE_ALL; p.shuffleModeEnabled = s.shuffle
        p.prepare(); p.play()
        state.value = s.copy(mode = Mode.SONGS, songIndex = index, nowTitle = s.songs[index].title, note = null, fellBack = false)
        syncMedia()
    }

    fun toggleShuffle() {
        val n = !state.value.shuffle
        main?.shuffleModeEnabled = n
        state.value = state.value.copy(shuffle = n)
    }

    fun toggle() {
        val p = main ?: return
        if (p.isPlaying) p.pause() else { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
    }

    fun next() { main?.let { if (state.value.mode == Mode.SONGS) it.seekToNextMediaItem() else shiftStation(1) } }
    fun prev() { main?.let { if (state.value.mode == Mode.SONGS) it.seekToPreviousMediaItem() else shiftStation(-1) } }
    private fun shiftStation(d: Int) {
        val i = stations.indexOfFirst { it.id == state.value.station }.coerceAtLeast(0)
        playStation(stations[(i + d + stations.size) % stations.size].id)
    }

    fun stopMain() {
        main?.stop()
        state.value = state.value.copy(mode = Mode.NONE, playing = false, nowTitle = "", fellBack = false)
        syncMedia()
    }

    fun setSound(id: String, vol: Float) {
        val snd = sounds.firstOrNull { it.id == id } ?: return
        val p = loops[id] ?: ExoPlayer.Builder(app).build().also { pl ->
            pl.setAudioAttributes(attrs(false), false)
            pl.setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://${app.packageName}/${snd.res}")))
            pl.repeatMode = Player.REPEAT_MODE_ONE
            pl.prepare(); pl.play()
            loops[id] = pl
        }
        p.volume = vol.coerceIn(0f, 1f)
        state.value = state.value.copy(mix = state.value.mix + (id to vol))
    }

    fun stopSound(id: String) {
        val p = loops.remove(id) ?: return
        // gentle fade-out
        var v = p.volume
        val r = object : Runnable { override fun run() { v -= 0.08f; if (v <= 0f) { p.release() } else { p.volume = v; h.postDelayed(this, 60) } } }
        h.post(r)
        state.value = state.value.copy(mix = state.value.mix - id)
    }

    fun stopAll() { stopMain(); loops.keys.toList().forEach { stopSound(it) } }

    /** Lists audio files in the chosen folder (and one level of subfolders). */
    fun scanFolder(ctx: Context, tree: Uri): List<Song> {
        val out = mutableListOf<Song>()
        fun walk(docId: String, depth: Int) {
            val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0); val name = c.getString(1) ?: continue; val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { if (depth < 2) walk(id, depth + 1) }
                    else if (mime.startsWith("audio/") || name.substringAfterLast('.').lowercase() in setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav"))
                        out += Song(DocumentsContract.buildDocumentUriUsingTree(tree, id), name.substringBeforeLast('.'))
                }
            }
        }
        runCatching { walk(DocumentsContract.getTreeDocumentId(tree), 0) }
        return out.sortedBy { it.title.lowercase() }
    }
}
