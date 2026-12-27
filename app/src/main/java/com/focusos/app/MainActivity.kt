package com.focusos.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.focusos.app.data.Importer
import com.focusos.app.ui.FocusApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideBarsOnTablet()
        takeShared(intent)
        val parent = intent.getBooleanExtra("parent", false)
        val checkin = intent.getBooleanExtra("checkin", false)
        val open = intent.getStringExtra("open")
        setContent { FocusApp(parent, checkin, open) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBarsOnTablet()
    }

    /** On the tab the clock/date bar is hidden; a swipe down from the top shows it briefly. */
    private fun hideBarsOnTablet() {
        if (resources.configuration.smallestScreenWidthDp < 600) return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    /** ZIPs/PDFs shared from Files, WhatsApp or Drive go straight to the paper importer. */
    private fun takeShared(i: Intent?) {
        i ?: return
        val uris: List<Uri> = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(androidx.core.content.IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> androidx.core.content.IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList()
            Intent.ACTION_VIEW -> listOfNotNull(i.data)
            else -> emptyList()
        }
        if (uris.isNotEmpty()) Importer.pending.value = uris
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShared(intent)
        if (intent.getBooleanExtra("parent", false) || intent.getBooleanExtra("checkin", false) || intent.hasExtra("open")) recreate()
    }
}
