package com.focusos.app.block

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import com.focusos.app.MainActivity
import com.focusos.app.R
import java.util.concurrent.Executors

/**
 * Foreground media playback service that exposes FocusOS MusicPlayer to Android's
 * system media controls (Notification Bar, Lock Screen, Bluetooth headsets) with
 * Play/Pause, Previous, Next, Stop, album art, and a live seek bar for local songs.
 */
class MusicService : Service() {
    private var session: MediaSession? = null
    private val artExec = Executors.newSingleThreadExecutor()
    private var lastArtKey: String? = null
    private var cachedArt: Bitmap? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel(this)
        session = MediaSession(this, "FocusOSMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (!MusicPlayer.state.value.playing) MusicPlayer.toggle()
                }
                override fun onPause() {
                    if (MusicPlayer.state.value.playing) MusicPlayer.toggle()
                }
                override fun onSkipToNext() { MusicPlayer.next() }
                override fun onSkipToPrevious() { MusicPlayer.prev() }
                override fun onSeekTo(pos: Long) { MusicPlayer.seekTo(pos) }
                override fun onStop() { MusicPlayer.stopMain() }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PREV -> MusicPlayer.prev()
            ACTION_TOGGLE -> MusicPlayer.toggle()
            ACTION_NEXT -> MusicPlayer.next()
            ACTION_STOP -> {
                MusicPlayer.stopMain()
                stopSelfSafe()
                return START_NOT_STICKY
            }
        }
        val st = MusicPlayer.state.value
        if (st.mode == MusicPlayer.Mode.NONE) {
            stopSelfSafe()
            return START_NOT_STICKY
        }
        updateMedia(st)
        return START_NOT_STICKY
    }

    private fun stopSelfSafe() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun updateMedia(st: MusicPlayer.State) {
        val ms = session ?: return
        val isSongs = st.mode == MusicPlayer.Mode.SONGS
        val station = if (!isSongs) MusicPlayer.stations.firstOrNull { it.id == st.station } else null
        val title = when {
            isSongs -> st.songs.getOrNull(st.songIndex)?.title?.ifBlank { null } ?: st.nowTitle.ifBlank { "FocusOS Music" }
            else -> st.nowTitle.ifBlank { station?.name ?: "FocusOS Radio" }
        }
        val artist = when {
            isSongs -> st.playlist?.ifBlank { null } ?: "FocusOS Music"
            else -> "${station?.name ?: "FocusOS"} · FocusOS Radio"
        }
        val duration = if (isSongs) MusicPlayer.durationMs() else 0L
        val position = if (isSongs) MusicPlayer.positionMs() else PlaybackState.PLAYBACK_POSITION_UNKNOWN

        val artKey = if (isSongs) (MusicPlayer.currentSongUri()?.toString() ?: "song_default") else "radio_${station?.id ?: "default"}"
        if (artKey != lastArtKey) {
            lastArtKey = artKey
            val accent = station?.color?.toInt() ?: 0xFF7B61FF.toInt()
            cachedArt = buildFallbackArt(accent, isSongs)
            if (isSongs) {
                val uri = MusicPlayer.currentSongUri()
                if (uri != null) {
                    artExec.execute {
                        val bmp = extractEmbeddedArt(uri)
                        if (bmp != null && lastArtKey == artKey && running) {
                            cachedArt = bmp
                            android.os.Handler(mainLooper).post {
                                if (running && MusicPlayer.state.value.mode != MusicPlayer.Mode.NONE) {
                                    publishNotificationAndSession(MusicPlayer.state.value)
                                }
                            }
                        }
                    }
                }
            }
        }

        publishNotificationAndSession(st, title, artist, duration, position, ms)
    }

    private fun publishNotificationAndSession(
        st: MusicPlayer.State,
        titleOverride: String? = null,
        artistOverride: String? = null,
        durationOverride: Long? = null,
        positionOverride: Long? = null,
        msOverride: MediaSession? = null,
    ) {
        val ms = msOverride ?: session ?: return
        val isSongs = st.mode == MusicPlayer.Mode.SONGS
        val station = if (!isSongs) MusicPlayer.stations.firstOrNull { it.id == st.station } else null
        val title = titleOverride ?: when {
            isSongs -> st.songs.getOrNull(st.songIndex)?.title?.ifBlank { null } ?: st.nowTitle.ifBlank { "FocusOS Music" }
            else -> st.nowTitle.ifBlank { station?.name ?: "FocusOS Radio" }
        }
        val artist = artistOverride ?: when {
            isSongs -> st.playlist?.ifBlank { null } ?: "FocusOS Music"
            else -> "${station?.name ?: "FocusOS"} · FocusOS Radio"
        }
        val duration = durationOverride ?: if (isSongs) MusicPlayer.durationMs() else 0L
        val position = positionOverride ?: if (isSongs) MusicPlayer.positionMs() else PlaybackState.PLAYBACK_POSITION_UNKNOWN
        val art = cachedArt

        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "FocusOS")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, if (isSongs && duration > 0L) duration else -1L)
        if (art != null) metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
        ms.setMetadata(metaBuilder.build())

        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_STOP
        if (isSongs && duration > 0L) actions = actions or PlaybackState.ACTION_SEEK_TO

        val pbState = when {
            st.buffering -> PlaybackState.STATE_BUFFERING
            st.playing -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        ms.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(pbState, position, if (st.playing) 1f else 0f)
                .build()
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra("open", "music")
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(this, 100, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous, "Previous", actionPi(ACTION_PREV, 101)
        ).build()
        val playPauseAction = Notification.Action.Builder(
            if (st.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (st.playing) "Pause" else "Play",
            actionPi(ACTION_TOGGLE, 102)
        ).build()
        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next, "Next", actionPi(ACTION_NEXT, 103)
        ).build()
        val stopAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel, "Stop", actionPi(ACTION_STOP, 104)
        ).build()

        val notif = Notification.Builder(this, CH_MUSIC)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(artist)
            .setLargeIcon(art)
            .setContentIntent(contentPi)
            .setDeleteIntent(actionPi(ACTION_STOP, 105))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(st.playing)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(ms.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun actionPi(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, MusicService::class.java).setAction(action)
        return PendingIntent.getService(this, reqCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun extractEmbeddedArt(uri: Uri): Bitmap? = runCatching {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(this, uri)
            val bytes = mmr.embeddedPicture ?: return null
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } finally {
            runCatching { mmr.release() }
        }
    }.getOrNull()

    private fun buildFallbackArt(accentColor: Int, isSongs: Boolean): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(accentColor, 0xFF0E1B3A.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        // Subtle vinyl / moon ring motif
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawCircle(size / 2f, size / 2f, size * 0.34f, ringPaint)
        c.drawCircle(size / 2f, size / 2f, size * 0.22f, ringPaint)

        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isSongs) 0xFFFFF4E6.toInt() else 0xFFFFC83D.toInt()
        }
        c.drawCircle(size / 2f, size / 2f, size * 0.12f, discPaint)

        val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E1B3A.toInt() }
        if (!isSongs) {
            // Crescent moon cutout for Radio
            c.drawCircle(size / 2f + size * 0.05f, size / 2f - size * 0.03f, size * 0.10f, holePaint)
        } else {
            // Vinyl spindle hole for Songs
            c.drawCircle(size / 2f, size / 2f, size * 0.035f, holePaint)
        }
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x44FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        c.drawRoundRect(RectF(10f, 10f, size - 10f, size - 10f), 28f, 28f, framePaint)
        return bmp
    }

    override fun onDestroy() {
        running = false
        runCatching {
            session?.isActive = false
            session?.release()
        }
        session = null
        artExec.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val CH_MUSIC = "music"
        private const val NOTIF_ID = 2
        const val ACTION_SYNC = "com.focusos.app.music.SYNC"
        const val ACTION_PREV = "com.focusos.app.music.PREV"
        const val ACTION_TOGGLE = "com.focusos.app.music.TOGGLE"
        const val ACTION_NEXT = "com.focusos.app.music.NEXT"
        const val ACTION_STOP = "com.focusos.app.music.STOP"

        @Volatile
        var running: Boolean = false
            private set

        fun createChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val ch = NotificationChannel(CH_MUSIC, "Music playback", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(ch)
        }

        fun sync(ctx: Context) {
            val st = MusicPlayer.state.value
            if (st.mode == MusicPlayer.Mode.NONE) {
                if (running) {
                    runCatching { ctx.stopService(Intent(ctx, MusicService::class.java)) }
                }
                return
            }
            val i = Intent(ctx, MusicService::class.java).setAction(ACTION_SYNC)
            runCatching {
                if (running) ctx.startService(i)
                else ctx.startForegroundService(i)
            }
        }
    }
}
