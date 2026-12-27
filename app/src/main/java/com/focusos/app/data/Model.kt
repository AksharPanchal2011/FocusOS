package com.focusos.app.data

import androidx.compose.ui.graphics.Color
import java.time.LocalDate

enum class Subject(val label: String, val short: String, val code: String, val color: Color) {
    MATHS("Maths", "Maths", "041", Color(0xFF7B61FF)),
    SCIENCE("Science", "Science", "086", Color(0xFF2FBF71)),
    IT("IT", "IT", "402", Color(0xFFFF4F8B)),
    ENGLISH("English", "English", "101", Color(0xFFFFC83D)),
    HINDI("Hindi B", "Hindi", "085", Color(0xFFFF8A3D)),
    SS("Social Science", "SS", "087", Color(0xFF3D7BFF));
}

enum class ExamKind(val label: String) { PB2("Pre-Board 2"), BOARD("Board") }

data class Exam(val subject: Subject, val kind: ExamKind, val date: LocalDate)

enum class ThemeMode { AUTO, LIGHT, DARK, NIGHT }
enum class DayMode { HOLIDAY, SCHOOL }
enum class BlockStatus { PLANNED, ACTIVE, DONE, SKIPPED }
enum class BlockKind { STUDY, HINDI_WRITING, FREE, WIND_DOWN, SCHOOL }

data class Block(
    val id: String,
    val date: LocalDate,
    val startMin: Int,          // minutes from midnight
    val durationMin: Int,
    val kind: BlockKind,
    val subject: Subject?,
    val task: String,
    val why: String,
    val status: BlockStatus = BlockStatus.PLANNED,
) {
    val endMin get() = startMin + durationMin
}

data class Attempt(val pkg: String, val label: String, val minuteIn: Int, val at: Long)

data class SessionLog(
    val id: String,
    val blockId: String?,
    val subject: Subject,
    val task: String,
    val start: Long,
    val end: Long,
    val plannedMin: Int,
    val endedByParent: Boolean,
    val focus: Int = -1,       // 0 scattered, 1 okay, 2 deep
    val taskDone: Int = -1,    // 0 no, 1 partly, 2 yes
    val pulledBy: String = "",
    val attempts: List<Attempt> = emptyList(),
    val paperId: String? = null,
    val freeFocus: Boolean = false,
) {
    val displayShort get() = if (freeFocus) "Free Focus" else subject.short
}

data class UnlockLog(val at: Long, val reason: String, val what: String)
data class TamperLog(val at: Long, val what: String)
data class Mark(val id: String, val test: String, val subject: Subject, val date: LocalDate, val scored: Float, val max: Float, val lostWhere: String)

data class ActiveSession(
    val id: String,
    val blockId: String?,
    val subject: Subject,
    val task: String,
    val startWall: Long,
    val endWall: Long,
    val startElapsed: Long,
    val bootCount: Int,
    val durationMs: Long,
    val ifThen: String,
    val attempts: List<Attempt> = emptyList(),
    val paperId: String? = null,
    val freeFocus: Boolean = false,
) {
    val displaySubject get() = if (freeFocus) "Free Focus" else subject.label
    val displayShort get() = if (freeFocus) "Free Focus" else subject.short
    val displayColor get() = if (freeFocus) Color(0xFF3D7BFF) else subject.color
}

/** A mistake card. Comes back after 1, 3 and 7 days; "Not yet" sends it back to day 1. */
data class Mistake(
    val id: String,
    val subject: Subject,
    val text: String,
    val photo: String = "",
    val source: String = "",
    val created: LocalDate = LocalDate.now(),
    val stage: Int = 0,
    val due: LocalDate = LocalDate.now().plusDays(1),
    val cleared: Boolean = false,
)

data class HindiPage(val id: String, val date: LocalDate, val photo: String, val neat: Int, val task: String)

enum class PaperKind(val label: String) { QP("Question paper"), MS("Marking scheme"), SQP("Sample paper"), SMS("Sample marking scheme") }

data class Paper(
    val id: String,
    val subject: Subject?,
    val year: Int,
    val kind: PaperKind,
    val set: String,
    val name: String,
    val file: String,
    val hash: String,
    val finger: String,
    val aside: String = "",
    val added: Long = System.currentTimeMillis(),
    val done: Boolean = false,
) {
    val title get() = buildString {
        append(if (year > 0) "$year " else "")
        append(if (kind == PaperKind.SQP || kind == PaperKind.SMS) "Sample" else "Board")
        if (set.isNotBlank()) append(" · $set")
    }
}

data class Settings(
    val name: String = "Akshar",
    val onboarded: Boolean = false,
    val theme: ThemeMode = ThemeMode.AUTO,
    val dayMode: DayMode = DayMode.HOLIDAY,
    val wakeMin: Int = 9 * 60 + 30,
    val sleepMin: Int = 23 * 60 + 30,
    val schoolWakeMin: Int = 6 * 60,
    val blockLen: Int = 90,
    val napOn: Boolean = true,
    val blocked: Set<String> = DEFAULT_BLOCKED,
    val allowed: Set<String> = emptySet(),
    val strict: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val recoveryHash: String = "",
    val ifThen: String = "If I get distracted, I'll write the thought down and finish this section first.",
    val scienceBoardDate: LocalDate = LocalDate.of(2027, 2, 22),
    val googleEmail: String = "",
    val playlist: String = "lofi",
    val notifOn: Boolean = true,
    val musicFolder: String = "",
    val homeApps: List<String> = emptyList(),
    val dockApps: List<String> = emptyList(),
    val extraPages: List<List<String>> = emptyList(),
    val homeSeeded: Boolean = false,
) {
    companion object {
        val DEFAULT_BLOCKED = setOf(
            "com.reddit.frontpage", "com.pinterest", "com.google.android.youtube",
            "com.android.chrome", "com.heytap.browser", "com.coloros.browser", "org.mozilla.firefox",
            "com.opera.browser", "com.opera.mini.native", "com.brave.browser", "com.microsoft.emmx",
            "com.instagram.android", "com.google.android.apps.youtube.music", "com.snapchat.android",
        )
    }
}
