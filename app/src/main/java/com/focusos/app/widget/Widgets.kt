package com.focusos.app.widget

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.focusos.app.MainActivity
import com.focusos.app.R
import com.focusos.app.block.MusicPlayer
import com.focusos.app.block.Session
import com.focusos.app.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val INK = ColorProvider(Color(0xFF141414))
private val SOFT = ColorProvider(Color(0xB3141414))
private val WHITE = ColorProvider(Color.White)

private fun bg(s: Subject?) = when (s) {
    Subject.MATHS -> R.drawable.wg_maths; Subject.SCIENCE -> R.drawable.wg_science; Subject.IT -> R.drawable.wg_it
    Subject.ENGLISH -> R.drawable.wg_english; Subject.HINDI -> R.drawable.wg_hindi; Subject.SS -> R.drawable.wg_ss; null -> R.drawable.wg_cream
}
/** Text colour that reads on each subject colour. */
private fun on(s: Subject?) = if (s == Subject.MATHS || s == Subject.SS || s == Subject.IT) WHITE else INK
private fun onSoft(s: Subject?) = if (s == Subject.MATHS || s == Subject.SS || s == Subject.IT) ColorProvider(Color(0xD9FFFFFF)) else SOFT

private fun open() = actionStartActivity<MainActivity>()

@Composable
private fun Card(res: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(GlanceModifier.fillMaxSize().background(ImageProvider(res)).padding(start = 16.dp, top = 14.dp, end = 20.dp, bottom = 18.dp).clickable(open()), content = content)
}

@Composable
private fun Pill(text: String) {
    Text(text, GlanceModifier.background(ImageProvider(R.drawable.wg_pill)).padding(horizontal = 10.dp, vertical = 4.dp), style = TextStyle(color = INK, fontSize = 12.sp, fontWeight = FontWeight.Bold))
}

// ---------------- Up next ----------------
class NextWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { NextContent(context) }
}
class NextReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = NextWidget() }

@Composable
private fun NextContent(ctx: Context) {
    val d = Store.data
    val a = d.active
    val streak = Stats.streak(d)
    if (a != null && Session.remainingMs(ctx, a) > 0) {
        val rem = Session.remainingMs(ctx, a)
        Card(bg(a.subject)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("FOCUSING · ${a.subject.short.uppercase()}", GlanceModifier.defaultWeight(), style = TextStyle(color = onSoft(a.subject), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                Pill("🔥 $streak")
            }
            Spacer(GlanceModifier.defaultWeight())
            val rv = RemoteViews(ctx.packageName, R.layout.wg_chrono).apply {
                setChronometer(R.id.wg_chrono, SystemClock.elapsedRealtime() + rem, null, true)
                setChronometerCountDown(R.id.wg_chrono, true)
                if (on(a.subject) == WHITE) setTextColor(R.id.wg_chrono, android.graphics.Color.WHITE)
            }
            AndroidRemoteViews(rv)
            Text(a.task, style = TextStyle(color = onSoft(a.subject), fontSize = 13.sp), maxLines = 1)
        }
        return
    }
    val today = LocalDate.now()
    val now = Planner.nowMin()
    val blocks = d.blocks[today].orEmpty()
    val next = blocks.firstOrNull { it.kind == BlockKind.STUDY && it.status == BlockStatus.PLANNED && it.endMin > now }
    val e = Exams.next(d.settings, today)
    Card(bg(next?.subject)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (next != null) "UP NEXT · ${Planner.fmtAmPm(next.startMin)}" else "ALL DONE TODAY", GlanceModifier.defaultWeight(), style = TextStyle(color = onSoft(next?.subject), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            Pill("🔥 $streak")
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(next?.subject?.label ?: "Rest well, ${d.settings.name}", style = TextStyle(color = on(next?.subject), fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        Text(next?.task ?: (e?.let { "${it.kind.label} ${it.subject.short} in ${ChronoUnit.DAYS.between(today, it.date)} days" } ?: "Nothing left on the plan"), style = TextStyle(color = onSoft(next?.subject), fontSize = 13.sp), maxLines = 2)
    }
}

// ---------------- Exam countdown ----------------
class CountdownWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { CountdownContent() }
}
class CountdownReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = CountdownWidget() }

@Composable
private fun CountdownContent() {
    val d = Store.data
    val today = LocalDate.now()
    val e = Exams.next(d.settings, today)
    val days = e?.let { ChronoUnit.DAYS.between(today, it.date) } ?: 0
    Card(bg(e?.subject)) {
        Text(e?.kind?.label?.uppercase() ?: "EXAMS", style = TextStyle(color = onSoft(e?.subject), fontSize = 11.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.defaultWeight())
        Text(if (e == null) "✓" else if (days == 0L) "Today" else "$days", style = TextStyle(color = on(e?.subject), fontSize = if (days == 0L) 30.sp else 48.sp, fontWeight = FontWeight.Bold))
        Text(if (e == null) "All papers done" else if (days == 1L) "day to ${e.subject.short}" else if (days == 0L) "${e.subject.short}, all the best!" else "days to ${e.subject.short}",
            style = TextStyle(color = onSoft(e?.subject), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

// ---------------- Streak + today ----------------
class StreakWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { StreakContent() }
}
class StreakReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = StreakWidget() }

@Composable
private fun StreakContent() {
    val d = Store.data
    val today = LocalDate.now()
    val streak = Stats.streak(d)
    val mins = Stats.minutesOn(d, today)
    val due = Revision.due(d, today).size
    // A little 7-day bar strip, tallest bar = best day
    val week = (6 downTo 0).map { Stats.minutesOn(d, today.minusDays(it.toLong())) }
    val best = (week.maxOrNull() ?: 1).coerceAtLeast(1)
    Card(R.drawable.wg_cream) {
        Text("🔥 $streak day${if (streak == 1) "" else "s"}", style = TextStyle(color = INK, fontSize = 20.sp, fontWeight = FontWeight.Bold))
        Text(if (mins > 0) "${Stats.hm(mins)} today" else "Not started today", style = TextStyle(color = SOFT, fontSize = 12.sp))
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.Bottom) {
            week.forEachIndexed { i, m ->
                Box(GlanceModifier.defaultWeight().height((4 + 26 * m / best).dp).padding(horizontal = 2.dp)) {
                    Box(GlanceModifier.fillMaxSize().background(if (i == 6) Color(0xFFFF8A3D) else if (m >= 30) Color(0xFF2FBF71) else Color(0x33141414)).cornerRadius(3.dp)) {}
                }
            }
        }
        if (due > 0) Text("$due card${if (due > 1) "s" else ""} due", GlanceModifier.padding(top = 4.dp), style = TextStyle(color = INK, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

// ---------------- Music ----------------
class MusicWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { MusicContent() }
}
class MusicReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MusicWidget() }

class ToggleMusic : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            MusicPlayer.init(context)
            val s = MusicPlayer.state.value
            if (s.mode == MusicPlayer.Mode.NONE) MusicPlayer.playStation(s.station ?: "fluid") else MusicPlayer.toggle()
        }
        kotlinx.coroutines.delay(600); Widgets.refresh(context)
    }
}
class NextMusic : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        kotlinx.coroutines.withContext(Dispatchers.Main) { MusicPlayer.init(context); if (MusicPlayer.state.value.mode == MusicPlayer.Mode.NONE) MusicPlayer.playStation("fluid") else MusicPlayer.next() }
        kotlinx.coroutines.delay(600); Widgets.refresh(context)
    }
}

@Composable
private fun MusicContent() {
    val s = MusicPlayer.state.value
    val station = MusicPlayer.stations.firstOrNull { it.id == s.station }
    val title = when (s.mode) { MusicPlayer.Mode.RADIO -> station?.name ?: "Radio"; MusicPlayer.Mode.SONGS -> s.playlist ?: "My songs"; else -> "Study music" }
    val sub = when { s.mode == MusicPlayer.Mode.NONE -> "Tap play for lo-fi radio"; s.nowTitle.isNotBlank() -> s.nowTitle; else -> if (s.playing) "Playing" else "Paused" }
    Row(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.wg_night)).padding(horizontal = 14.dp, vertical = 8.dp).clickable(open()), verticalAlignment = Alignment.CenterVertically) {
        Text("♪", style = TextStyle(color = ColorProvider(Color(0xFFFFC83D)), fontSize = 22.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(title, style = TextStyle(color = ColorProvider(Color(0xFFFFF4E6)), fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(sub, style = TextStyle(color = ColorProvider(Color(0xFFC9D6F2)), fontSize = 12.sp), maxLines = 1)
        }
        Box(GlanceModifier.size(40.dp).background(ImageProvider(R.drawable.wg_btn)).clickable(actionRunCallback<ToggleMusic>()), contentAlignment = Alignment.Center) {
            Image(ImageProvider(if (s.playing) R.drawable.wg_ic_pause else R.drawable.wg_ic_play), "Play or pause", GlanceModifier.size(22.dp))
        }
        Spacer(GlanceModifier.width(8.dp))
        Box(GlanceModifier.size(40.dp).background(ImageProvider(R.drawable.wg_btn)).clickable(actionRunCallback<NextMusic>()), contentAlignment = Alignment.Center) {
            Image(ImageProvider(R.drawable.wg_ic_next), "Next", GlanceModifier.size(22.dp))
        }
    }
}

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            runCatching { NextWidget().updateAll(app) }
            runCatching { CountdownWidget().updateAll(app) }
            runCatching { StreakWidget().updateAll(app) }
            runCatching { MusicWidget().updateAll(app) }
        }
    }
}
