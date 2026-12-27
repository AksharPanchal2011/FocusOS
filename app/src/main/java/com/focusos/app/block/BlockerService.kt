package com.focusos.app.block

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.focusos.app.data.Store
import com.focusos.app.data.TamperLog

class BlockerService : AccessibilityService() {
    override fun onServiceConnected() { running = true }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        Blocker.handle(this, pkg)
    }
    override fun onInterrupt() {}
    override fun onDestroy() {
        running = false
        if (Session.isActive(this)) Store.update { it.copy(tamper = it.tamper + TamperLog(System.currentTimeMillis(), "App lock switched off during a block")) }
        super.onDestroy()
    }
    companion object { @Volatile var running = false }
}
