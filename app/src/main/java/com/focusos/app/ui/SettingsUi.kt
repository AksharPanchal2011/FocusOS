@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.focusos.app.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.focusos.app.data.*
import java.time.LocalDate

@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val p = P
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = body(15, 700), color = p.ink, modifier = Modifier.weight(1f))
        IconBox(Icons.Rounded.Remove, onMinus)
        Text(value, style = hd(18), color = p.ink, modifier = Modifier.padding(horizontal = 12.dp))
        IconBox(Icons.Rounded.Add, onPlus)
    }
}

@Composable
private fun IconBox(i: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val p = P
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).border(2.dp, p.line, RoundedCornerShape(10.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(i, null, tint = p.ink) }
}

@Composable
fun SettingsScreen(d: AppData, onClose: () -> Unit, onAllowedApps: () -> Unit = {}, onParent: () -> Unit) {
    val p = P
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val s = d.settings
    fun re() { Planner.regenerate(LocalDate.now()); Planner.regenerate(LocalDate.now().plusDays(1)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp).padding(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { SquareIconBtn(Icons.Rounded.ArrowBack, "Back", onClose); Spacer(Modifier.width(14.dp)); Text("Settings", style = hd(28), color = p.ink) }
        GoogleCard(s.googleEmail)
        Text("Look", style = body(16, 800), color = p.ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ThemeMode.AUTO to "Auto (night after 8 PM)", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark", ThemeMode.NIGHT to "Night").forEach { (m, t) ->
                Chip(t, s.theme == m) { Store.updateSettings { it.copy(theme = m) } }
            }
        }
        Text("Routine", style = body(16, 800), color = p.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Holiday day", s.dayMode == DayMode.HOLIDAY) { Store.updateSettings { it.copy(dayMode = DayMode.HOLIDAY) }; re() }
            Chip("School day (8 to 2:30)", s.dayMode == DayMode.SCHOOL) { Store.updateSettings { it.copy(dayMode = DayMode.SCHOOL) }; re() }
        }
        Stepper("Wake up", Planner.fmtAmPm(s.wakeMin), { Store.updateSettings { it.copy(wakeMin = (it.wakeMin - 15).coerceAtLeast(300)) }; re() }, { Store.updateSettings { it.copy(wakeMin = (it.wakeMin + 15).coerceAtMost(720)) }; re() })
        Stepper("Sleep", Planner.fmtAmPm(s.sleepMin % 1440), { Store.updateSettings { it.copy(sleepMin = (it.sleepMin - 15).coerceAtLeast(1260)) }; re() }, { Store.updateSettings { it.copy(sleepMin = (it.sleepMin + 15).coerceAtMost(1440)) }; re() })
        Stepper("Block length", "${s.blockLen} min", { Store.updateSettings { it.copy(blockLen = (it.blockLen - 15).coerceAtLeast(45)) }; re() }, { Store.updateSettings { it.copy(blockLen = (it.blockLen + 15).coerceAtMost(150)) }; re() })
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(16.dp)).clickable { Store.updateSettings { it.copy(napOn = !it.napOn) }; re() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Afternoon nap slot (2:30 to 4)", style = body(15, 700), color = p.ink, modifier = Modifier.weight(1f)); Toggle(s.napOn)
        }
        Text("My if-then plan", style = body(16, 800), color = p.ink)
        Field(s.ifThen, { v -> Store.updateSettings { it.copy(ifThen = v) } }, "If I want to check my phone, I'll…", single = false)
        Text("Name", style = body(16, 800), color = p.ink)
        Field(s.name, { v -> Store.updateSettings { it.copy(name = v) } }, "Name")
        Text("Science board date (it may move)", style = body(16, 800), color = p.ink)
        Stepper("Science", s.scienceBoardDate.toString(), { Store.updateSettings { it.copy(scienceBoardDate = it.scienceBoardDate.minusDays(1)) } }, { Store.updateSettings { it.copy(scienceBoardDate = it.scienceBoardDate.plusDays(1)) } })
        Spacer(Modifier.height(8.dp))
        Brutal(Modifier.fillMaxWidth(), fill = Color(0xFF13234A), onClick = {
            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) }
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Home, null, tint = Color.White); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Home screen", style = body(16, 800), color = Color.White)
                    Text("Pick FocusOS Home for the glass look, or Realme's launcher to switch back", style = body(12, 600), color = Color(0xFFC9D6F2))
                }
            }
        }
        val pickWp = com.focusos.app.launcher.rememberWallpaperPicker()
        Btn("Choose home screen wallpaper", Modifier.fillMaxWidth(), fill = p.surface, ink = p.ink, icon = Icons.Rounded.Wallpaper, height = 50.dp, onClick = pickWp)
        SyncCard()
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, p.line, RoundedCornerShape(16.dp)).clickable { Store.updateSettings { it.copy(notifOn = !it.notifOn) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Smart reminders", style = body(15, 700), color = p.ink)
                Text("Block heads-ups, morning plan, streak saver. Max 8 a day, quiet at night.", style = body(12, 500), color = p.muted)
            }
            Toggle(s.notifOn)
        }
        Brutal(Modifier.fillMaxWidth(), fill = p.surface, shadow = 4.dp, onClick = onAllowedApps) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2FBF71)).border(2.dp, p.line, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Apps, null, tint = Color(0xFF141414), modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Allowed apps", style = body(16, 800), color = p.ink)
                    Text(
                        "${s.allowed.size} allowed · " + if (s.strict) "Strict mode on" else "${s.blocked.size} blocked during focus",
                        style = body(12, 600),
                        color = p.muted,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = p.muted)
            }
        }
        Btn("Parent mode", Modifier.fillMaxWidth(), fill = Color(0xFFFF9F5A), ink = Color(0xFF141414), icon = Icons.Rounded.Shield, onClick = onParent)
        Text("Unlock logs, PIN, weekly report and lock health check are in Parent mode.", style = body(12, 500), color = p.muted)
    }
}

@Composable
fun Onboarding(onDone: () -> Unit) {
    val p = P
    var step by remember { mutableIntStateOf(0) }
    var rec by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(p.bg)) {
        AnimatedContent(step, transitionSpec = { (slideInHorizontally(androidx.compose.animation.core.spring(0.8f, 300f)) { it } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) }, label = "onb") { st ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                when (st) {
                    0 -> {
                        Brutal(Modifier.fillMaxWidth().height(220.dp), padding = PaddingValues(0.dp)) { SunriseScene(Modifier.fillMaxSize()) }
                        Text(androidx.compose.ui.text.buildAnnotatedString { append("Hey "); withStyle(serif(46).toSpanStyle()) { append("${Store.data.settings.name},") }; append("\nlet's own these boards.") }, style = hd(38), color = p.ink)
                        Doodle(Subject.SS.color)
                        Text("FocusOS plans each day up to your last paper on Mar 8, keeps distractions away during study blocks, and learns what works for you. No scores, no streaks.", style = body(16, 500), color = p.muted)
                        Btn("Let's go", Modifier.fillMaxWidth(), fill = p.ink, ink = p.bg, icon = Icons.Rounded.ArrowForward) { step = 1 }
                    }
                    1 -> {
                        Text("Hand the phone to your parent.", style = hd(30), color = p.ink)
                        Text("They set a PIN that is the only way to end a block early.", style = body(15, 500), color = p.muted)
                        if (rec == null) SetPinFlow { r -> rec = r } else {
                            RecoveryCard(rec!!)
                            Btn("I've saved it", Modifier.fillMaxWidth(), fill = p.ink, ink = p.bg) { step = 2 }
                        }
                    }
                    else -> {
                        Text("Switch on the lock.", style = hd(30), color = p.ink)
                        Text("Tap each red item and allow it. Realme needs all of these or it may close the lock in the background.", style = body(15, 500), color = p.muted)
                        HealthCheck()
                        Btn("Done, show my day", Modifier.fillMaxWidth(), fill = Color(0xFFFFC83D), ink = Color(0xFF141414), icon = Icons.Rounded.WbSunny) {
                            Store.updateSettings { it.copy(onboarded = true) }; onDone()
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun GoogleCard(email: String) {
    val p = P
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)?.let { e -> Store.updateSettings { it.copy(googleEmail = e) } }
    }
    AnimatedContent(email.isBlank(), transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith fadeOut() }, label = "g") { out ->
        if (out) Brutal(Modifier.fillMaxWidth(), fill = Color.White, onClick = {
            pick.launch(android.accounts.AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null))
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoogleG(); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Sign in with Google", style = body(16, 800), color = Color(0xFF141414))
                    Text("Keeps your plan, marks and progress backed up", style = body(12, 600), color = Color(0xFF5A5A5A))
                }
            }
        } else Brutal(Modifier.fillMaxWidth(), fill = p.surface) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF3D7BFF)).border(2.dp, p.line, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    Text(email.first().uppercase(), style = hd(20), color = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(email, style = body(14, 800), color = p.ink, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CloudDone, null, tint = Color(0xFF2FBF71), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
                        Text("Progress backs up to Google", style = body(12, 600), color = p.muted)
                    }
                }
                Text("Sign out", style = body(13, 800), color = p.muted, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { Store.updateSettings { it.copy(googleEmail = "") } }.padding(8.dp))
            }
        }
    }
}

@Composable
private fun GoogleG() {
    Canvas(Modifier.size(30.dp)) {
        val st = androidx.compose.ui.graphics.drawscope.Stroke(size.minDimension * 0.2f)
        val inset = size.minDimension * 0.1f
        val tl = androidx.compose.ui.geometry.Offset(inset, inset); val sz = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset)
        drawArc(Color(0xFFEA4335), 200f, 120f, false, tl, sz, style = st)
        drawArc(Color(0xFFFBBC05), 140f, 60f, false, tl, sz, style = st)
        drawArc(Color(0xFF34A853), 40f, 100f, false, tl, sz, style = st)
        drawArc(Color(0xFF4285F4), 0f, 42f, false, tl, sz, style = st)
        drawRect(Color(0xFF4285F4), androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2 - size.minDimension * 0.1f), androidx.compose.ui.geometry.Size(size.width / 2 - inset, size.minDimension * 0.2f))
    }
}
