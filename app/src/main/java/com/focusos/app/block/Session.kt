package com.focusos.app.block

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings as AS
import com.focusos.app.data.*
import java.time.LocalDate
import java.util.UUID

object Session {
    fun bootCount(ctx: Context) = runCatching { AS.Global.getInt(ctx.contentResolver, AS.Global.BOOT_COUNT) }.getOrDefault(-1)

    fun remainingMs(ctx: Context, a: ActiveSession): Long {
        val byWall = a.endWall - System.currentTimeMillis()
        if (a.bootCount == bootCount(ctx) && a.bootCount != -1) {
            val byElapsed = a.durationMs - (SystemClock.elapsedRealtime() - a.startElapsed)
            return byElapsed   // immune to clock changes
        }
        return byWall
    }

    fun isActive(ctx: Context): Boolean {
        val a = Store.data.active ?: return false
        return remainingMs(ctx, a) > 0
    }

    fun start(ctx: Context, subject: Subject, task: String, minutes: Int, blockId: String?, paperId: String? = null, freeFocus: Boolean = false) {
        val now = System.currentTimeMillis()
        val ms = minutes * 60_000L
        val a = ActiveSession(UUID.randomUUID().toString(), blockId, subject, task, now, now + ms, SystemClock.elapsedRealtime(), bootCount(ctx), ms, Store.data.settings.ifThen, paperId = paperId, freeFocus = freeFocus)
        Store.update { it.copy(active = a) }
        if (blockId != null) Store.updateBlock(LocalDate.now(), blockId) { it.copy(status = BlockStatus.ACTIVE) }
        ctx.startForegroundService(Intent(ctx, FocusService::class.java))
        com.focusos.app.widget.Widgets.refresh(ctx)
    }

    fun recordAttempt(ctx: Context, pkg: String, label: String) {
        val a = Store.data.active ?: return
        val minute = ((a.durationMs - remainingMs(ctx, a)) / 60_000).toInt()
        val last = a.attempts.lastOrNull()
        if (last != null && last.pkg == pkg && System.currentTimeMillis() - last.at < 4000) return
        Store.update { it.copy(active = a.copy(attempts = a.attempts + Attempt(pkg, label, minute, System.currentTimeMillis()))) }
    }

    /** Ends the active session. Returns the log id so the UI can ask for a check-in. */
    fun finish(ctx: Context, byParent: Boolean, reason: String = ""): String? {
        val a = Store.data.active ?: return null
        val log = SessionLog(a.id, a.blockId, a.subject, a.task, a.startWall, System.currentTimeMillis(), (a.durationMs / 60_000).toInt(), byParent, attempts = a.attempts, paperId = a.paperId, freeFocus = a.freeFocus)
        Store.update { d ->
            d.copy(active = null, sessions = d.sessions + log,
                papers = if (a.paperId != null && !byParent) d.papers.map { if (it.id == a.paperId) it.copy(done = true) else it } else d.papers,
                unlocks = if (byParent) d.unlocks + UnlockLog(System.currentTimeMillis(), reason, "Ended ${a.displayShort} early") else d.unlocks)
        }
        a.blockId?.let { bid ->
            Store.data.blocks.forEach { (date, list) -> if (list.any { it.id == bid }) Store.updateBlock(date, bid) { it.copy(status = BlockStatus.DONE) } }
        }
        ctx.stopService(Intent(ctx, FocusService::class.java))
        runCatching { Notifier.reschedule(ctx) }
        com.focusos.app.widget.Widgets.refresh(ctx)
        return log.id
    }

    fun addMinutes(ctx: Context, min: Int) {
        val a = Store.data.active ?: return
        Store.update { it.copy(active = a.copy(endWall = a.endWall + min * 60_000L, durationMs = a.durationMs + min * 60_000L)) }
        ctx.startForegroundService(Intent(ctx, FocusService::class.java))
    }
}
