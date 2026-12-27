package com.focusos.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.focusos.app.block.BlockUi
import com.focusos.app.data.*
import com.focusos.app.ui.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class Shots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 1.0)

    private fun seed() {
        Motion.instant = true
        Store.update { AppData(settings = Settings(onboarded = true)) }
        val today = LocalDate.now()
        Store.setBlocks(today, Planner.generate(today, Store.data))
        Store.update { it.copy(marks = listOf(Mark("1", "Pre-Board 1", Subject.MATHS, today, 72f, 80f, "Section D"))) }
        fun pp(id: String, s: Subject?, y: Int, k: PaperKind, set: String, done: Boolean = false, aside: String = "") = Paper(id, s, y, k, set, id, "x/$id.pdf", id, "", aside, 0, done)
        Store.update { it.copy(papers = listOf(
            pp("a", Subject.MATHS, 2025, PaperKind.QP, "30/1/1", true), pp("b", Subject.MATHS, 2025, PaperKind.MS, "30/1/1"), pp("c", Subject.MATHS, 2024, PaperKind.QP, "30/2/1"),
            pp("d", Subject.MATHS, 2024, PaperKind.QP, "30/3/1"), pp("e", Subject.MATHS, 2026, PaperKind.SQP, ""), pp("f", Subject.MATHS, 2026, PaperKind.SMS, ""),
            pp("g", Subject.SCIENCE, 2025, PaperKind.QP, "31/1/1"), pp("h", Subject.HINDI, 2024, PaperKind.QP, "4/1/1"), pp("i", null, 2024, PaperKind.QP, "", aside = "Maths Basic (this app uses Standard)"),
        )) }
        Importer.state.value = Importer.State(finished = true, seen = 48, added = 31, dupes = 12, aside = 5)
        val now = System.currentTimeMillis()
        Store.update { it.copy(sessions = (0..5).map { i -> SessionLog("s$i", null, Subject.entries[i], "t", now - i * 86_400_000L - 7_200_000, now - i * 86_400_000L - 1_800_000, 90, false) },
            mistakes = listOf(Mistake("m1", Subject.SCIENCE, "Q14: forgot to write the unit of resistance", source = "2024 Board", due = today), Mistake("m2", Subject.MATHS, "Section D: sign error in quadratic roots", stage = 1, due = today),
                Mistake("m3", Subject.SS, "Map: mixed up Bhakra Nangal and Tehri", stage = 2, due = today.plusDays(4))),
            hindi = (0..6).map { i -> HindiPage("h$i", today.minusDays(i.toLong()), "", 2 + (6 - i) / 2, "t") }) }
    }

    private val reg = object : androidx.activity.result.ActivityResultRegistryOwner {
        override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {}
        }
    }
    @Composable private fun Wrap(p: Pal, c: @Composable () -> Unit) = CompositionLocalProvider(LocalPal provides p, androidx.activity.compose.LocalActivityResultRegistryOwner provides reg) { Box(Modifier.fillMaxSize().background(p.bg)) { c() } }

    @Test fun todayLight() { seed(); paparazzi.snapshot { Wrap(LightPal) { TodayScreen(Store.data, false, {}, {}, {}, {}) } } }
    @Test fun todayDark() { seed(); paparazzi.snapshot { Wrap(DarkPal) { TodayScreen(Store.data, false, {}, {}, {}, {}) } } }
    @Test fun todayNight() { seed(); paparazzi.snapshot { Wrap(NightPal) { TodayScreen(Store.data, false, {}, {}, {}, {}) } } }
    @Test fun focus() {
        seed()
        val a = ActiveSession("x", null, Subject.ENGLISH, "Letter writing + reading", System.currentTimeMillis() - 2_940_000, System.currentTimeMillis() + 2_460_000, 0, -1, 5_400_000, Settings().ifThen)
        Store.update { it.copy(active = a) }
        paparazzi.snapshot { Wrap(NightPal) { FocusScreen(a, false, {}, {}) } }
    }
    @Test fun checkin() { seed(); paparazzi.snapshot { Wrap(LightPal) { CheckInScreen(SessionLog("l", null, Subject.ENGLISH, "t", 0, 5_400_000, 90, false, attempts = listOf(Attempt("r", "distractions", 52, 0)))) {} } } }
    @Test fun papers() { seed(); paparazzi.snapshot { Wrap(LightPal) { PapersScreen(Store.data) {} } } }
    @Test fun shelf() { seed(); paparazzi.snapshot { Wrap(LightPal) { ShelfScreen(Store.data, Subject.MATHS, {}, {}) } } }
    @Test fun revision() { seed(); paparazzi.snapshot { Wrap(LightPal) { RevisionScreen(Store.data) {} } } }
    @Test fun hindi() { seed(); paparazzi.snapshot { Wrap(LightPal) { HindiStudio(Store.data) {} } } }
    @Test fun selfmark() { seed(); paparazzi.snapshot { Wrap(LightPal) { SelfMarkScreen(Store.data.papers.first()) {} } } }
    @Test fun report() { seed(); paparazzi.snapshot { Wrap(LightPal) { androidx.compose.foundation.layout.Column(Modifier.background(LightPal.bg)) { WeeklyReport(Store.data) } } } }
    @Test fun music() { seed(); com.focusos.app.block.MusicPlayer.state.value = com.focusos.app.block.MusicPlayer.State(mode = com.focusos.app.block.MusicPlayer.Mode.RADIO, station = "fluid", playing = true, nowTitle = "Nujabes · Aruarian Dance", mix = mapOf("rain" to 0.5f))
        paparazzi.snapshot { Wrap(LightPal) { MusicScreen(false) {} } } }
    @Test fun launcher() { seed(); paparazzi.snapshot { com.focusos.app.launcher.LauncherRoot(0) } }
    @Test fun plan() { seed(); paparazzi.snapshot { Wrap(LightPal) { PlanScreen(Store.data) { _, _ -> } } } }
    @Test fun review() { seed(); paparazzi.snapshot { Wrap(DarkPal) { ReviewScreen(Store.data) } } }
    @Test fun pin() { seed(); paparazzi.snapshot { Wrap(DarkPal) { PinPad("Parent mode", "End English 41 min early") { null } } } }
    @Test fun lock() { seed(); paparazzi.snapshot { BlockUi("distractions", {}, {}) } }
    @Test fun settings() { seed(); paparazzi.snapshot { Wrap(LightPal) { SettingsScreen(Store.data, {}, {}) } } }
}

class TabletShots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2000, screenHeight = 1600, density = com.android.resources.Density.XHIGH), maxPercentDifference = 1.0)
    @Test fun todayTablet() {
        Motion.instant = true
        Store.update { AppData(settings = Settings(onboarded = true)) }
        Store.setBlocks(LocalDate.now(), Planner.generate(LocalDate.now(), Store.data))
        paparazzi.snapshot { CompositionLocalProvider(LocalPal provides LightPal) { Box(Modifier.fillMaxSize().background(LightPal.bg)) { TodayScreen(Store.data, true, {}, {}, {}, {}) } } }
    }
    @Test fun launcherTablet() {
        Motion.instant = true
        Store.update { AppData(settings = Settings(onboarded = true)) }
        Store.setBlocks(LocalDate.now(), Planner.generate(LocalDate.now(), Store.data))
        paparazzi.snapshot { com.focusos.app.launcher.LauncherRoot(0) }
    }
}
