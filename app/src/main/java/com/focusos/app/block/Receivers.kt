package com.focusos.app.block

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusos.app.data.Store
import com.focusos.app.data.TamperLog

class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Turning this off lets FocusOS be uninstalled. This is logged for the parent."
    override fun onDisabled(context: Context, intent: Intent) {
        Store.update { it.copy(tamper = it.tamper + TamperLog(System.currentTimeMillis(), "Uninstall protection switched off")) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { Notifier.reschedule(context) }
        val a = Store.data.active ?: return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED)
            Store.update { it.copy(tamper = it.tamper + TamperLog(System.currentTimeMillis(), "Phone restarted during a block")) }
        if (Session.remainingMs(context, a) > 0) context.startForegroundService(Intent(context, FocusService::class.java))
        else Session.finish(context, false)
    }
}
