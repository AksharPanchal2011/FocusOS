@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.focusos.app.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AS
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.focusos.app.block.AdminReceiver
import com.focusos.app.block.BlockerService
import com.focusos.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Peach = Color(0xFFFF9F5A)

@Composable
fun PinPad(title: String, sub: String, onPin: (String) -> String?) {
    val p = P
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Peach).border(2.dp, p.line, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Shield, null, tint = Color(0xFF141414)) }
            Spacer(Modifier.width(12.dp))
            Column { Text(title, style = hd(24), color = p.ink); Text(sub, style = body(13, 500), color = p.muted) }
        }
        Row(Modifier.offset(x = shake.value.dp).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(6) { i ->
                val on = i < pin.length
                val sc by animateFloatAsState(if (on) 1.15f else 1f, spring(0.3f, 800f), label = "dot")
                Box(Modifier.size((16 * sc).dp).clip(CircleShape).background(if (on) Peach else Color.Transparent).border(2.dp, if (on) Peach else p.muted, CircleShape))
            }
        }
        AnimatedVisibility(err != null) { Text(err ?: "", style = body(13, 700), color = Color(0xFFE5484D)) }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) Spacer(Modifier.size(70.dp, 60.dp)) else
                        Brutal(Modifier.size(70.dp, 60.dp), shadow = 3.dp, shape = RoundedCornerShape(18.dp), padding = PaddingValues(0.dp), onClick = {
                            if (k == "<") pin = pin.dropLast(1) else if (pin.length < 6) {
                                pin += k
                                if (pin.length == 6) {
                                    val e = onPin(pin)
                                    if (e != null) { err = e; pin = ""; scope.launch { for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) shake.animateTo(x, tween(45)) } }
                                }
                            }
                        }) {
                            if (k == "<") Icon(Icons.Rounded.Backspace, "Delete", tint = p.ink, modifier = Modifier.align(Alignment.Center))
                            else Text(k, style = hd(24), color = p.ink, modifier = Modifier.align(Alignment.Center))
                        }
                }
            }
        }
    }
}

fun pinError(r: Pin.Result): String? = when (r) {
    is Pin.Result.Ok -> null
    is Pin.Result.Wrong -> "Wrong PIN. ${r.left} tr${if (r.left == 1) "y" else "ies"} left."
    is Pin.Result.Locked -> "Too many tries. Locked until ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(r.until))}."
}

/** Parent gate: shows PIN pad, then [content] once unlocked. */
@Composable
fun ParentGate(sub: String, content: @Composable () -> Unit) {
    var ok by remember { mutableStateOf(false) }
    AnimatedContent(ok, transitionSpec = { fadeIn(tween(300)) + scaleIn(initialScale = 0.96f) togetherWith fadeOut(tween(200)) }, label = "gate") { unlocked ->
        if (unlocked) content() else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).padding(top = 20.dp)) {
            PinPad("Parent mode", sub) { pin -> val r = Pin.check(pin); if (r is Pin.Result.Ok) { ok = true; null } else pinError(r) }
        }
    }
}

// ---------------- Health check ----------------
data class Check(val title: String, val detail: String, val ok: Boolean, val fix: (Context) -> Unit)

fun checks(ctx: Context): List<Check> {
    val pm = ctx.getSystemService(PowerManager::class.java)
    val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
    val admin = ComponentName(ctx, AdminReceiver::class.java)
    val acc = AS.Secure.getString(ctx.contentResolver, AS.Secure.ENABLED_ACCESSIBILITY_SERVICES)?.contains(ctx.packageName) == true
    val usage = runCatching {
        val ao = ctx.getSystemService(android.app.AppOpsManager::class.java)
        ao.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), ctx.packageName) == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
    val notif = ctx.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
    fun open(i: Intent): (Context) -> Unit = { c -> runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    return listOf(
        Check("App lock (accessibility)", "Lets FocusOS cover distracting apps during blocks. Find FocusOS under Downloaded apps and turn it on.", acc, open(Intent(AS.ACTION_ACCESSIBILITY_SETTINGS))),
        Check("Display over other apps", "Needed to show the lock screen instantly.", AS.canDrawOverlays(ctx), open(Intent(AS.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))),
        Check("Usage access", "Backup way to spot blocked apps if Realme pauses the lock.", usage, open(Intent(AS.ACTION_USAGE_ACCESS_SETTINGS))),
        Check("Battery: no restrictions", "Stops Realme from closing FocusOS in the background.", pm.isIgnoringBatteryOptimizations(ctx.packageName),
            open(Intent(AS.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))),
        Check("Notifications", "Shows the timer and tells you when a block ends.", notif, open(Intent(AS.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AS.EXTRA_APP_PACKAGE, ctx.packageName))),
        Check("Uninstall protection", "Adds an extra step before FocusOS can be removed.", dpm.isAdminActive(admin),
            open(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin).putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Makes FocusOS harder to uninstall during exam season."))),
        Check("Reminders on time", "Lets block reminders arrive on the minute.", android.os.Build.VERSION.SDK_INT < 31 || ctx.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms(),
            open(Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", Uri.parse("package:${ctx.packageName}")))),
        Check("Realme auto-launch", "In Settings > Apps > Auto launch, turn FocusOS on. Also lock it in Recents (pull down on its card).", true,
            open(Intent(AS.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))),
    )
}

@Composable
fun HealthCheck(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(checks(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) list = checks(ctx) }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    val p = P
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        list.forEachIndexed { i, c ->
            val last = i == list.lastIndex
            Brutal(Modifier.fillMaxWidth(), shadow = 3.dp, onClick = { c.fix(ctx) }, padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val good = c.ok && !last
                    Box(Modifier.size(30.dp).clip(CircleShape).background(if (last) Color(0xFFFFC83D) else if (good) Color(0xFF2FBF71) else Color(0xFFFF4F8B)), contentAlignment = Alignment.Center) {
                        Icon(if (last) Icons.Rounded.Info else if (good) Icons.Rounded.Check else Icons.Rounded.PriorityHigh, null, tint = Color(0xFF141414), modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(c.title, style = body(15, 800), color = p.ink); Text(c.detail, style = body(12, 500), color = p.muted) }
                    if (!c.ok || last) Text("Fix", style = body(13, 800), color = p.ink)
                }
            }
        }
    }
}

// ---------------- App lists ----------------
data class AppInfo(val pkg: String, val label: String, val icon: androidx.compose.ui.graphics.ImageBitmap?)

fun installedApps(ctx: Context): List<AppInfo> {
    val pm = ctx.packageManager
    val launch = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    return launch.map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }.filter { it.packageName != ctx.packageName }
        .map { ai -> AppInfo(ai.packageName, pm.getApplicationLabel(ai).toString(), runCatching { pm.getApplicationIcon(ai).toBitmap(72, 72).asImageBitmap() }.getOrNull()) }
        .sortedBy { it.label.lowercase() }
}

@Composable
fun AppLists() {
    val ctx = LocalContext.current
    val p = P
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    LaunchedEffect(Unit) { apps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { installedApps(ctx) } }
    val s = Store.state.collectAsState().value.settings
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(16.dp)).clickable { Store.updateSettings { it.copy(strict = !it.strict) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Strict mode", style = body(15, 800), color = p.ink)
                Text("During blocks, block every app that isn't on the allowed list.", style = body(12, 500), color = p.muted)
            }
            Toggle(s.strict)
        }
        Text("Tap an app to switch it between Blocked, Allowed and Normal. Calls, SMS and alarms always work.", style = body(12, 500), color = p.muted)
        if (apps == null) Text("Loading apps…", style = body(14, 600), color = p.muted)
        apps?.forEach { a ->
            val state = when (a.pkg) { in s.blocked -> 1; in s.allowed -> 2; else -> 0 }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                Store.updateSettings { st ->
                    when (state) {
                        0 -> st.copy(blocked = st.blocked + a.pkg)
                        1 -> st.copy(blocked = st.blocked - a.pkg, allowed = st.allowed + a.pkg)
                        else -> st.copy(allowed = st.allowed - a.pkg)
                    }
                }
            }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (a.icon != null) Image(a.icon, null, Modifier.size(36.dp)) else Box(Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
                Text(a.label, style = body(15, 600), color = p.ink, modifier = Modifier.weight(1f))
                val (t, c) = when (state) { 1 -> "Blocked" to Color(0xFFFF4F8B); 2 -> "Allowed" to Color(0xFF2FBF71); else -> (if (s.strict) "Blocked" else "Normal") to p.surface }
                AnimatedContent(t, label = "st") { tt ->
                    Text(tt, style = body(12, 800), color = if (c == p.surface) p.muted else Color(0xFF141414), modifier = Modifier.clip(CircleShape).background(c).border(2.dp, p.line, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
        }
    }
}

@Composable
fun Toggle(on: Boolean) {
    val p = P
    val x by animateDpAsState(if (on) 22.dp else 0.dp, spring(0.55f, 700f), label = "tg")
    val bg by animateColorAsState(if (on) Color(0xFF2FBF71) else p.muted.copy(alpha = 0.3f), label = "tb")
    Box(Modifier.size(52.dp, 30.dp).clip(CircleShape).background(bg).border(2.dp, p.line, CircleShape).padding(3.dp)) {
        Box(Modifier.offset(x = x).size(24.dp).clip(CircleShape).background(Color.White).border(2.dp, Color(0xFF141414), CircleShape))
    }
}

// ---------------- Parent area ----------------
@Composable
fun ParentArea(d: AppData, startTab: Int = 0, onClose: () -> Unit) {
    val p = P
    var tab by remember { mutableIntStateOf(startTab) }
    var newPin by remember { mutableStateOf(false) }
    var rec by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onClose); Spacer(Modifier.width(14.dp))
            Text("Parent mode", style = hd(28), color = p.ink)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("App lists", "Logs", "Health check", "PIN", "Report").forEachIndexed { i, t -> Chip(t, tab == i, Peach) { tab = i } }
        }
        AnimatedContent(tab, transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut(tween(150)) }, label = "ptab") { t ->
            when (t) {
                0 -> AppLists()
                4 -> WeeklyReport(d)
                1 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val fmt = SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault())
                    Text("Early unlocks", style = body(16, 800), color = p.ink)
                    if (d.unlocks.isEmpty()) Text("None yet.", style = body(14, 500), color = p.muted)
                    d.unlocks.reversed().forEach { Text("${fmt.format(Date(it.at))} · ${it.what} · ${it.reason}", style = body(13, 600), color = p.ink) }
                    Spacer(Modifier.height(8.dp))
                    Text("Lock alerts", style = body(16, 800), color = p.ink)
                    if (d.tamper.isEmpty()) Text("Nothing unusual.", style = body(14, 500), color = p.muted)
                    d.tamper.reversed().forEach { Text("${fmt.format(Date(it.at))} · ${it.what}", style = body(13, 600), color = Color(0xFFE5484D)) }
                    Spacer(Modifier.height(8.dp))
                    Text("Blocked app tries (last 7 days)", style = body(16, 800), color = p.ink)
                    val since = System.currentTimeMillis() - 7 * 86400000L
                    val tries = d.sessions.filter { it.start > since }.flatMap { it.attempts }.groupBy { it.label }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
                    if (tries.isEmpty()) Text("None.", style = body(14, 500), color = p.muted)
                    tries.forEach { (l, n) -> Text("$l · $n", style = body(13, 600), color = p.ink) }
                }
                2 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HealthCheck()
                    val c2 = LocalContext.current
                    Btn("Test the lock: 2 minute block", Modifier.fillMaxWidth(), fill = Color(0xFFFFC83D), ink = Color(0xFF141414), icon = Icons.Rounded.Lock) {
                        com.focusos.app.block.Session.start(c2, Subject.ENGLISH, "Lock test", 2, null); onClose()
                    }
                    Text("Starts a 2 minute block. Try opening a blocked app: the lock screen should appear.", style = body(12, 500), color = p.muted)
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (rec != null) RecoveryCard(rec!!)
                    else if (!newPin) Btn("Change parent PIN", Modifier.fillMaxWidth(), fill = Peach, ink = Color(0xFF141414)) { newPin = true }
                    else SetPinFlow { r -> rec = r; newPin = false }
                }
            }
        }
    }
}

@Composable
fun RecoveryCard(code: String) {
    Brutal(Modifier.fillMaxWidth(), fill = Color(0xFFFFC83D)) {
        Column {
            Text("Recovery code", style = body(14, 800), color = Color(0xFF141414))
            Text(code, style = hd(30), color = Color(0xFF141414))
            Text("Write this down and keep it away from Akshar. It works in place of the PIN if you forget it.", style = body(13, 600), color = Color(0xFF141414))
        }
    }
}

@Composable
fun SetPinFlow(onDone: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    AnimatedContent(first, label = "setpin") { f ->
        if (f == null) PinPad("Set parent PIN", "Choose 6 digits. Only you should know it.") { first = it; null }
        else PinPad("Confirm PIN", "Type the same 6 digits again.") { if (it == f) { onDone(Pin.set(it)); null } else { first = null; "Didn't match. Start again." } }
    }
}
