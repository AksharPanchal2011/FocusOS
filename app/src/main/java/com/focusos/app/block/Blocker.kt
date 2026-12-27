package com.focusos.app.block

import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import com.focusos.app.data.Store

object Blocker {
    private val PROTECTED = setOf(
        "com.android.settings", "com.google.android.packageinstaller", "com.android.packageinstaller",
        "com.coloros.safecenter", "com.oplus.safecenter", "com.coloros.phonemanager", "com.oplus.battery",
        "com.coloros.oppoguardelf", "com.oplus.athena", "com.android.vending",
    )
    private val ALWAYS_OK = setOf(
        "com.android.systemui", "com.android.phone", "com.android.server.telecom", "com.google.android.dialer",
        "com.android.dialer", "com.android.contacts", "com.android.mms", "com.google.android.apps.messaging",
        "com.android.incallui", "com.android.deskclock", "com.coloros.alarmclock", "com.oplus.alarmclock",
        "com.android.calculator2", "com.coloros.calculator", "com.oplus.calculator", "com.android.emergency",
    )

    private var home: Set<String>? = null
    private var ime: Set<String>? = null

    private fun homes(ctx: Context): Set<String> = home ?: ctx.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet().also { home = it }

    private fun imes(ctx: Context): Set<String> = ime ?: runCatching {
        (ctx.getSystemService(android.view.inputmethod.InputMethodManager::class.java)).enabledInputMethodList.map { it.packageName }.toSet()
    }.getOrDefault(emptySet()).also { ime = it }

    fun shouldBlock(ctx: Context, pkg: String): Boolean {
        if (!Session.isActive(ctx)) return false
        if (pkg == ctx.packageName) return false
        val s0 = Store.data.settings
        if (pkg in s0.blocked && pkg !in PROTECTED) return true
        if (pkg in ALWAYS_OK || pkg in homes(ctx) || pkg in imes(ctx)) return false
        val dialer = runCatching { ctx.getSystemService(TelecomManager::class.java).defaultDialerPackage }.getOrNull()
        if (pkg == dialer) return false
        if (pkg in PROTECTED) return true
        val s = Store.data.settings
        if (pkg in s.allowed) return false
        if (pkg in s.blocked) return true
        return s.strict
    }

    fun handle(ctx: Context, pkg: String) {
        if (!shouldBlock(ctx, pkg)) return
        val label = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        val shown = if (pkg in PROTECTED) "Settings" else label
        Session.recordAttempt(ctx, pkg, shown)
        ctx.startActivity(Intent(ctx, BlockActivity::class.java).putExtra("app", shown)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
}
