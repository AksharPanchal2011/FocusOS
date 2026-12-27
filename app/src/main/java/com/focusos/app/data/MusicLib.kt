package com.focusos.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Playlists: each one is a folder inside FocusOS. Songs are copied in from audio files or ZIPs. */
object MusicLib {
    private val audio = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")
    data class Add(val running: Boolean = false, val playlist: String = "", val added: Int = 0, val skipped: Int = 0, val current: String = "")
    val adding = MutableStateFlow(Add())
    /** Bumped whenever playlists or songs change, so screens refresh. */
    val version = MutableStateFlow(0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun root(ctx: Context) = File(ctx.filesDir, "music").apply { mkdirs() }
    fun playlists(ctx: Context): List<String> = root(ctx).listFiles()?.filter { it.isDirectory }?.sortedBy { it.lastModified() }?.map { it.name } ?: emptyList()
    fun songs(ctx: Context, pl: String): List<File> = File(root(ctx), pl).listFiles()?.filter { it.isFile && it.extension.lowercase() in audio }?.sortedBy { it.name.lowercase() } ?: emptyList()

    private fun clean(n: String) = n.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(40)

    fun create(ctx: Context, name: String): String? {
        val n = clean(name).ifBlank { return null }
        val f = File(root(ctx), n)
        if (f.exists()) return null
        f.mkdirs(); version.value++
        return n
    }

    fun rename(ctx: Context, from: String, to: String): String? {
        val n = clean(to).ifBlank { return null }
        val t = File(root(ctx), n)
        if (t.exists() || !File(root(ctx), from).renameTo(t)) return null
        version.value++; return n
    }

    fun delete(ctx: Context, pl: String) { File(root(ctx), pl).deleteRecursively(); version.value++ }
    fun deleteSong(f: File) { f.delete(); version.value++ }

    private class Keep(i: InputStream) : FilterInputStream(i) { override fun close() {} }

    fun add(ctx: Context, pl: String, uris: List<Uri>) {
        if (uris.isEmpty() || adding.value.running) return
        val app = ctx.applicationContext
        val dir = File(root(app), pl).apply { mkdirs() }
        adding.value = Add(true, pl)
        scope.launch {
            for (u in uris) {
                val name = runCatching { app.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull() ?: u.lastPathSegment ?: "song"
                runCatching { app.contentResolver.openInputStream(u)?.use { take(name, it, dir) } }.onFailure { bump(skip = true) }
            }
            adding.value = adding.value.copy(running = false, current = ""); version.value++
        }
    }

    private fun bump(skip: Boolean = false, cur: String = "") {
        val a = adding.value
        adding.value = if (skip) a.copy(skipped = a.skipped + 1) else a.copy(added = a.added + 1, current = cur)
    }

    private fun take(name: String, input: InputStream, dir: File) {
        val ext = name.substringAfterLast('.', "").lowercase()
        when {
            ext == "zip" -> {
                val z = ZipInputStream(Keep(input), Charsets.ISO_8859_1)
                while (true) {
                    val e = runCatching { z.nextEntry }.getOrNull() ?: break
                    if (e.isDirectory || e.name.contains("__MACOSX")) continue
                    val n = e.name.substringAfterLast('/')
                    if (n.startsWith(".")) continue
                    take(n, z, dir)
                }
            }
            ext in audio -> {
                var f = File(dir, clean(name.substringBeforeLast('.')) + "." + ext)
                if (f.exists()) { bump(skip = true); return }      // same song already in this playlist
                f.outputStream().use { input.copyTo(it) }
                if (f.length() == 0L) { f.delete(); bump(skip = true) } else bump(cur = f.nameWithoutExtension)
            }
            else -> bump(skip = true)
        }
    }
}
