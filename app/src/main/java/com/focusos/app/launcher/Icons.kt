package com.focusos.app.launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(
    val pkg: String,
    val activity: String,
    val label: String,
    val category: String = "Other",
    val firstInstallTime: Long = 0L,
)

/** Installed apps + icons redrawn as frosted glass glyphs so every app matches the FocusOS home screen. */
object AppIcons {
    private val cache = LruCache<String, Bitmap>(160)
    private val tintCache = LruCache<String, Int>(160)

    suspend fun apps(ctx: Context): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != ctx.packageName || it.activityInfo.name.endsWith("MainActivity") }
            .map { r: ResolveInfo ->
                val pkg = r.activityInfo.packageName
                val label = r.loadLabel(pm).toString()
                val appInfo = r.activityInfo.applicationInfo
                val installedAt = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
                AppEntry(
                    pkg = pkg,
                    activity = r.activityInfo.name,
                    label = label,
                    category = resolveCategory(pkg, label, appInfo?.category ?: ApplicationInfo.CATEGORY_UNDEFINED),
                    firstInstallTime = installedAt,
                )
            }
            .distinctBy { it.pkg + it.activity }
            .sortedBy { it.label.lowercase() }
    }

    private fun resolveCategory(pkg: String, label: String, androidCat: Int): String {
        val p = pkg.lowercase()
        val l = label.lowercase()
        // Smart study/productivity/utility overrides so common tablet apps group cleanly like iOS App Library
        return when {
            p.contains("focusos") || p.contains("claude") || p.contains("openai") || p.contains("chatgpt") ||
                p.contains("perplexity") || p.contains("duolingo") || p.contains("khan") || p.contains("ncert") ||
                p.contains("byju") || p.contains("unacademy") || p.contains("kindle") || p.contains("books") ||
                p.contains("wikipedia") || p.contains("translate") || p.contains("chrome") || p.contains("firefox") ||
                p.contains("browser") || l.contains("read") || l.contains("book") || l.contains("study") -> "Study & Reading"

            p.contains("youtube") || p.contains("netflix") || p.contains("spotify") || p.contains("music") ||
                p.contains("hotstar") || p.contains("primevideo") || p.contains("twitch") || p.contains("mxplayer") ||
                p.contains("vlc") || l.contains("video") || l.contains("music") -> "Entertainment"

            p.contains("whatsapp") || p.contains("instagram") || p.contains("discord") || p.contains("telegram") ||
                p.contains("snapchat") || p.contains("twitter") || p.contains("reddit") || p.contains("facebook") ||
                p.contains("messaging") || p.contains("mms") || p.contains("dialer") || p.contains("contacts") -> "Social"

            p.contains("pinterest") || p.contains("camera") || p.contains("gallery") || p.contains("photos") ||
                p.contains("canva") || p.contains("lightroom") || p.contains("snapseed") || p.contains("capcut") ||
                p.contains("figma") || p.contains("sketch") || l.contains("photo") || l.contains("draw") -> "Creativity"

            p.contains("keep") || p.contains("note") || p.contains("notion") || p.contains("docs") ||
                p.contains("sheets") || p.contains("slides") || p.contains("drive") || p.contains("calendar") ||
                p.contains("gm") || p.contains("mail") || p.contains("office") || p.contains("pdf") -> "Productivity"

            p.contains("calculator") || p.contains("file") || p.contains("clock") || p.contains("alarm") ||
                p.contains("settings") || p.contains("compass") || p.contains("weather") || p.contains("recorder") ||
                p.contains("scanner") || p.contains("maps") -> "Utilities"

            androidCat == ApplicationInfo.CATEGORY_GAME ||
                androidCat == ApplicationInfo.CATEGORY_VIDEO ||
                androidCat == ApplicationInfo.CATEGORY_AUDIO -> "Entertainment"
            androidCat == ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            androidCat == ApplicationInfo.CATEGORY_IMAGE -> "Creativity"
            androidCat == ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
            androidCat == ApplicationInfo.CATEGORY_NEWS -> "Study & Reading"
            androidCat == ApplicationInfo.CATEGORY_MAPS -> "Utilities"
            else -> "Other"
        }
    }

    fun launch(ctx: Context, a: AppEntry, options: Bundle? = null) {
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(a.pkg, a.activity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            val opts = options ?: ActivityOptions.makeCustomAnimation(ctx, android.R.anim.fade_in, 0).toBundle()
            ctx.startActivity(intent, opts)
        }
    }

    suspend fun icon(ctx: Context, a: AppEntry, px: Int = 144): Bitmap? = cache.get(a.pkg) ?: withContext(Dispatchers.Default) {
        runCatching {
            val d = ctx.packageManager.getActivityIcon(android.content.ComponentName(a.pkg, a.activity))
            if (tintCache.get(a.pkg) == null) tintCache.put(a.pkg, extractTint(d))
            frost(d, px).also { cache.put(a.pkg, it) }
        }.getOrNull()
    }

    /** Dominant accent color extracted from the app's real icon for Liquid Glass bloom tinting. */
    suspend fun accent(ctx: Context, a: AppEntry): Color {
        tintCache.get(a.pkg)?.let { return Color(it) }
        val argb = withContext(Dispatchers.Default) {
            runCatching {
                val d = ctx.packageManager.getActivityIcon(android.content.ComponentName(a.pkg, a.activity))
                extractTint(d).also { tintCache.put(a.pkg, it) }
            }.getOrDefault(0xFF1A2548.toInt())
        }
        return Color(argb)
    }

    private fun extractTint(d: Drawable): Int {
        val sz = 32
        val b = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        d.setBounds(0, 0, sz, sz)
        d.draw(c)
        val p = IntArray(sz * sz)
        b.getPixels(p, 0, sz, 0, 0, sz, sz)
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var wSum = 0L
        for (v in p) {
            val a = v ushr 24
            if (a < 140) continue
            val r = (v shr 16) and 255
            val g = (v shr 8) and 255
            val bl = v and 255
            val maxC = maxOf(r, g, bl)
            val minC = minOf(r, g, bl)
            val sat = maxC - minC
            // Prefer colorful pixels over pure white/black backgrounds
            val weight = (1 + sat / 18).toLong()
            rSum += r * weight; gSum += g * weight; bSum += bl * weight; wSum += weight
        }
        if (wSum == 0L) return 0xFF1A2548.toInt()
        val r = (rSum / wSum).toInt().coerceIn(0, 255)
        val g = (gSum / wSum).toInt().coerceIn(0, 255)
        val bl = (bSum / wSum).toInt().coerceIn(0, 255)
        // Darken/harmonize slightly into a rich liquid-glass surface tone
        val dr = (18 + r * 0.24f).toInt().coerceIn(14, 95)
        val dg = (20 + g * 0.24f).toInt().coerceIn(16, 95)
        val db = (28 + bl * 0.26f).toInt().coerceIn(22, 110)
        return (0xFF shl 24) or (dr shl 16) or (dg shl 8) or db
    }

    /**
     * Keeps the app's glyph (adaptive icon foreground, or the whole icon) and turns it into
     * light frosted tones: shape and detail stay recognisable, colours go soft white like glass.
     */
    private fun frost(d: Drawable, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (d is AdaptiveIconDrawable && d.foreground != null) {
            val big = (px * 1.5f).toInt(); val off = -(big - px) / 2
            d.foreground.setBounds(off, off, off + big, off + big); d.foreground.draw(c)
            if (coverage(out) < 0.02f) { out.eraseColor(0); d.setBounds(0, 0, px, px); d.draw(c) }
        } else { d.setBounds(0, 0, px, px); d.draw(c) }
        val n = px * px; val p = IntArray(n); out.getPixels(p, 0, px, 0, 0, px, px)
        val bg = edgeColor(p, px)
        for (i in 0 until n) {
            val v = p[i]; val a = v ushr 24
            if (a == 0) continue
            val r = (v shr 16) and 255; val g = (v shr 8) and 255; val b = v and 255
            if (bg != null && near(v, bg)) { p[i] = 0; continue }
            val lum = (0.3f * r + 0.59f * g + 0.11f * b) / 255f
            val tone = (215 + 40 * lum).toInt().coerceIn(0, 255)
            val alpha = (a * (0.62f + 0.38f * lum)).toInt().coerceIn(0, 255)
            p[i] = (alpha shl 24) or (tone shl 16) or (tone shl 8) or tone
        }
        out.setPixels(p, 0, px, 0, 0, px, px)
        return out
    }

    private fun coverage(b: Bitmap): Float {
        var n = 0; val w = b.width; val step = 4
        for (y in 0 until w step step) for (x in 0 until w step step) if ((b.getPixel(x, y) ushr 24) > 40) n++
        return n / ((w / step) * (w / step)).toFloat()
    }

    private fun near(a: Int, b: Int): Boolean {
        val dr = ((a shr 16) and 255) - ((b shr 16) and 255); val dg = ((a shr 8) and 255) - ((b shr 8) and 255); val db = (a and 255) - (b and 255)
        return dr * dr + dg * dg + db * db < 1400 && (a ushr 24) > 200
    }

    private fun edgeColor(p: IntArray, w: Int): Int? {
        val counts = HashMap<Int, Int>()
        val idx = listOf(w * (w / 2) + w / 8, w * (w / 8) + w / 2, w * (w * 7 / 8) + w / 2, w * (w / 2) + w * 7 / 8)
        idx.forEach { i -> val v = p[i]; if ((v ushr 24) > 230) { val k = v and 0xF0F0F0; counts[k] = (counts[k] ?: 0) + 1 } }
        val best = counts.maxByOrNull { it.value } ?: return null
        if (best.value < 3) return null
        return idx.map { p[it] }.first { (it and 0xF0F0F0) == best.key }
    }
}
