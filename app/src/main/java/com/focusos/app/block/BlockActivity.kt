package com.focusos.app.block

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.focusos.app.MainActivity
import com.focusos.app.data.Store
import com.focusos.app.ui.*
import kotlinx.coroutines.delay

class BlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { android.media.MediaPlayer.create(this, com.focusos.app.R.raw.fos_thunk)?.apply { setOnCompletionListener { it.release() }; start() } }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = goStudy() })
        setContent { BlockUi(intent.getStringExtra("app") ?: "That app", ::goStudy, ::goParent) }
    }

    private fun goStudy() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        finish()
    }
    private fun goParent() {
        startActivity(Intent(this, MainActivity::class.java).putExtra("parent", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        finish()
    }
}

@Composable
fun BlockUi(app: String, onBack: () -> Unit, onParent: () -> Unit) {
    val a = Store.state.collectAsState().value.active
    val pink = Color(0xFFFF4F8B)
    val ink = Color(0xFFF4EFE3)
    val pop = remember { Animatable(if (Motion.instant) 1f else 0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(0.4f, 300f)) }
    val wob = rememberInfiniteTransition(label = "w").animateFloat(-8f, -3f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "r")
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val total = a?.durationMs ?: 1
    val left = (a?.endWall ?: now) - now
    val frac = (1f - left.toFloat() / total).coerceIn(0f, 1f)
    val endTxt = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(a?.endWall ?: now))
    Column(Modifier.fillMaxSize().background(Color(0xFF16171B)).padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.scale(pop.value).rotate(wob.value).size(124.dp).clip(RoundedCornerShape(34.dp)).background(pink).border(2.5.dp, ink, RoundedCornerShape(34.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Lock, null, tint = Color(0xFF141414), modifier = Modifier.size(58.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text("Not now,", style = hd(48), color = ink, textAlign = TextAlign.Center)
        Text("$app.", style = serif(52), color = pink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        if (a != null) Text("${(total - left) / 60000} minutes into ${a.subject.short}.\n$app opens again at $endTxt.", style = body(16, 500), color = Color(0xFFABA699), textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).border(2.dp, ink, CircleShape)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Color(0xFFFFC83D)))
        }
        Spacer(Modifier.height(26.dp))
        CompositionLocalProvider(LocalPal provides DarkPal) {
            Btn("Back to ${a?.subject?.short ?: "study"}", Modifier.fillMaxWidth(), fill = ink, ink = Color(0xFF141414), shadowColor = pink, onClick = onBack)
        }
        Spacer(Modifier.height(18.dp))
        Text("Parent unlock", style = body(14, 800), color = Color(0xFFFF9F5A), modifier = Modifier.clip(CircleShape).clickable(onClick = onParent).padding(10.dp))
    }
}
