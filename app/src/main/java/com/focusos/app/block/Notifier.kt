package com.focusos.app.block

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import com.focusos.app.MainActivity
import com.focusos.app.R
import com.focusos.app.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Offline smart notifications: real facts dropped into a bank of hand-written lines, each type with its own sound. */
object Notifier {
    enum class Kind(val channel: String, val title: String, val sound: Int, val high: Boolean) {
        SOON("n_soon", "Block reminders", R.raw.fos_soon, true),
        DONE("n_done", "Block finished", R.raw.fos_done, true),
        MORNING("n_morning", "Morning plan", R.raw.fos_morning, false),
        STREAK("n_streak", "Streak saver", R.raw.fos_streak, true),
        EXAM("n_exam", "Exam countdown", R.raw.fos_exam, false),
        DAY("n_day", "End of day", R.raw.fos_tick, false),
        WEEKLY("n_weekly", "Weekly report", R.raw.fos_tick, false),
    }

    private const val CAP = 8

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        runCatching { nm.deleteNotificationChannel("done") }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        Kind.entries.forEach { k ->
            nm.createNotificationChannel(NotificationChannel(k.channel, k.title, if (k.high) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(Uri.parse("android.resource://${ctx.packageName}/${k.sound}"), attrs)
            })
        }
    }

    fun post(ctx: Context, k: Kind, title: String, text: String, extra: String? = null, force: Boolean = false) {
        if (!Store.data.settings.notifOn && !force) return
        if (!force && !underCap(ctx)) return
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (k == Kind.DONE) i.putExtra("checkin", true)
        if (extra != null) i.putExtra("open", extra)
        val n = Notification.Builder(ctx, k.channel).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setColor(0xFFFFC83D.toInt()).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, k.ordinal + 10, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(100 + k.ordinal, n)
    }

    private fun underCap(ctx: Context): Boolean {
        val sp = ctx.getSharedPreferences("notif", Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        val n = if (sp.getString("day", "") == today) sp.getInt("n", 0) else 0
        if (n >= CAP) return false
        sp.edit().putString("day", today).putInt("n", n + 1).apply()
        return true
    }

    private fun quiet(s: Settings, min: Int) = min >= s.sleepMin.coerceAtMost(1439) || min < s.wakeMin - 15

    // ---------- scheduling ----------
    private fun at(day: LocalDate, min: Int) = LocalDateTime.of(day, java.time.LocalTime.of((min / 60) % 24, min % 60)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun set(ctx: Context, code: Int, whenMs: Long, kind: String, arg: String = "") {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, code, Intent(ctx, AlarmReceiver::class.java).putExtra("kind", kind).putExtra("arg", arg),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        if (whenMs <= System.currentTimeMillis()) return
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
    }

    private fun cancel(ctx: Context, code: Int) {
        val pi = PendingIntent.getBroadcast(ctx, code, Intent(ctx, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
    }

    fun reschedule(ctx: Context) {
        val d = Store.data; val s = d.settings
        val today = LocalDate.now(); val now = System.currentTimeMillis()
        fun next(min: Int) = at(today, min).let { if (it > now) it else at(today.plusDays(1), min) }
        set(ctx, 100, next(s.wakeMin + 5), "MORNING")
        set(ctx, 101, next(12 * 60 + 30), "EXAM")
        set(ctx, 102, at(today, 20 * 60).let { if (it > now) it else at(today.plusDays(1), 20 * 60) }, "STREAK")
        set(ctx, 103, next(s.sleepMin - 75), "DAY")
        set(ctx, 104, at(today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)), 19 * 60).let { if (it > now) it else at(today.plusWeeks(1).with(DayOfWeek.SUNDAY), 19 * 60) }, "WEEKLY")
        (110 until 130).forEach { cancel(ctx, it) }
        var code = 110
        for (day in listOf(today, today.plusDays(1))) {
            d.blocks[day].orEmpty().filter { (it.kind == BlockKind.STUDY || it.kind == BlockKind.HINDI_WRITING) && it.status == BlockStatus.PLANNED }.forEach { b ->
                if (code < 130) set(ctx, code++, at(day, b.startMin - 10), "SOON", "${day}|${b.id}")
            }
        }
    }

    /** Called when an alarm fires: re-check the facts, then post (or stay quiet). */
    fun fire(ctx: Context, kind: String, arg: String) {
        val d = Store.data; val s = d.settings
        val today = LocalDate.now(); val nowMin = Planner.nowMin()
        if (d.active != null && kind != "WEEKLY") return       // never interrupt a block
        val f = Lines.facts(d, today)
        when (kind) {
            "MORNING" -> { Planner.ensure(today); post(ctx, Kind.MORNING, Lines.pick("morning.t", f), Lines.pick(if (Planner.rehearsalDay(today, d)) "morning.rehearsal" else "morning", Lines.facts(Store.data, today))) }
            "EXAM" -> {
                val e = Exams.next(s, today) ?: return
                val days = ChronoUnit.DAYS.between(today, e.date).toInt()
                if (days in setOf(60, 45, 30, 21, 14, 10, 7, 5, 3, 2, 1) && !quiet(s, nowMin)) post(ctx, Kind.EXAM, Lines.pick("exam.t", f), Lines.pick(if (days <= 3) "exam.close" else "exam", f))
            }
            "STREAK" -> if (Stats.minutesOn(d, today) < 30 && !quiet(s, nowMin)) post(ctx, Kind.STREAK, Lines.pick("streak.t", f), Lines.pick(if (f["streak"] == "0") "streak.zero" else "streak", f))
            "DAY" -> if (Stats.minutesOn(d, today) > 0) post(ctx, Kind.DAY, Lines.pick("day.t", f), Lines.pick(if (Stats.minutesOn(d, today) >= 180) "day.big" else "day", f))
            "WEEKLY" -> post(ctx, Kind.WEEKLY, "Weekly report is ready", Lines.pick("weekly", f), extra = "report")
            "SOON" -> {
                val (ds, id) = arg.split("|").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
                val b = d.blocks[runCatching { LocalDate.parse(ds) }.getOrNull() ?: return].orEmpty().firstOrNull { it.id == id } ?: return
                if (b.status != BlockStatus.PLANNED || quiet(s, nowMin)) return
                val bf = f + mapOf("sub" to (b.subject?.short ?: "Study"), "task" to b.task, "time" to Planner.fmtAmPm(b.startMin), "len" to "${b.durationMin}")
                val key = when { b.kind == BlockKind.HINDI_WRITING -> "soon.hindi"; b.task.startsWith("Board rehearsal") -> "soon.rehearsal"; else -> "soon" }
                post(ctx, Kind.SOON, Lines.pick("soon.t", bf), Lines.pick(key, bf))
            }
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { Notifier.fire(context, intent.getStringExtra("kind") ?: return, intent.getStringExtra("arg") ?: "") }
        Notifier.reschedule(context)
        com.focusos.app.widget.Widgets.refresh(context)
    }
}
