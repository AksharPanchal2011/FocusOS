package com.focusos.app.block

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import com.focusos.app.MainActivity
import com.focusos.app.R
import com.focusos.app.data.Store

class FocusService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var lastPkg = ""

    private val tick = object : Runnable {
        override fun run() {
            val a = Store.data.active
            if (a == null) { stopSelf(); return }
            val rem = Session.remainingMs(this@FocusService, a)
            if (rem <= 0) {
                Session.finish(this@FocusService, false)
                notifyDone(a.displayShort)
                stopSelf(); return
            }
            if (!BlockerService.running) pollUsage()
            h.postDelayed(this, if (BlockerService.running) 5000 else 1200)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val a = Store.data.active ?: run { stopSelf(); return START_NOT_STICKY }
        val rem = Session.remainingMs(this, a)
        val n = Notification.Builder(this, CH_FOCUS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(if (a.freeFocus) "Free Focus block" else "${a.displayShort} focus block")
            .setContentText(a.task)
            .setUsesChronometer(true).setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + rem)
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        h.removeCallbacks(tick); h.post(tick)
        return START_STICKY
    }

    private fun pollUsage() {
        val um = getSystemService(UsageStatsManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val ev = runCatching { um.queryEvents(now - 6000, now) }.getOrNull() ?: return
        val e = UsageEvents.Event()
        var pkg: String? = null
        while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) pkg = e.packageName }
        if (pkg != null && pkg != lastPkg) { lastPkg = pkg; Blocker.handle(this, pkg) }
    }

    private fun notifyDone(sub: String) {
        val streak = com.focusos.app.data.Stats.streak(Store.data)
        Notifier.post(this, Notifier.Kind.DONE, "$sub block done 🎉", listOf("Tap to check in, then take a 15 minute break.", "Streak: $streak days. Check in, then rest your eyes.", "Moon's full. Check in and stretch.").random(), force = true)
    }

    override fun onDestroy() { h.removeCallbacks(tick); super.onDestroy() }

    companion object {
        const val CH_FOCUS = "focus"; const val CH_DONE = "done"
        fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_FOCUS, "Focus block", NotificationManager.IMPORTANCE_LOW))
        }
    }
}
