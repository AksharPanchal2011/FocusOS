package com.focusos.app

import android.app.Application
import com.focusos.app.block.FocusService
import com.focusos.app.block.MusicService
import com.focusos.app.data.Store

class FocusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        com.focusos.app.block.MusicPlayer.init(this)
        FocusService.channels(this)
        MusicService.createChannel(this)
        com.focusos.app.block.Notifier.channels(this)
        runCatching { com.focusos.app.block.Notifier.reschedule(this) }
    }
}
