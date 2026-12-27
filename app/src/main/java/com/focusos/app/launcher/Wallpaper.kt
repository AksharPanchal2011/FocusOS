package com.focusos.app.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Your own home screen photo. Copied into the app (shrunk to screen size) so it survives if the original is deleted. */
object Wallpaper {
    val version = MutableStateFlow(0)
    private fun file(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    suspend fun set(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1; while (maxOf(o.outWidth, o.outHeight) / sample > 4400) sample *= 2
            val b = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@runCatching false
            val sc = 2400f / maxOf(b.width, b.height)
            val out = if (sc < 1f) Bitmap.createScaledBitmap(b, (b.width * sc).toInt(), (b.height * sc).toInt(), true) else b
            file(ctx).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            version.value++; true
        }.getOrDefault(false)
    }

    fun reset(ctx: Context) { file(ctx).delete(); version.value++ }
    fun has(ctx: Context) = file(ctx).exists()
    fun load(ctx: Context): Bitmap? = runCatching { BitmapFactory.decodeFile(file(ctx).path) }.getOrNull()
}

/** The custom photo (with a soft dark scrim so widgets stay readable), or the built-in snowy valley. */
@Composable
fun HomeBackdrop(modifier: Modifier) {
    val ctx = LocalContext.current
    val v by Wallpaper.version.collectAsState()
    val bmp by produceState<Bitmap?>(null, v) { value = withContext(Dispatchers.IO) { Wallpaper.load(ctx) } }
    Box(modifier) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x40000000), Color(0x10000000), Color(0x59000000)))))
        } else SnowNight(Modifier.fillMaxSize())
    }
}

@Composable
fun rememberWallpaperPicker(onResult: (Boolean) -> Unit = {}): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val l = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { onResult(Wallpaper.set(ctx, uri)) }
    }
    return { l.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
