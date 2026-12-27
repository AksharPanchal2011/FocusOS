package com.focusos.app.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Spaced revision for mistake cards: day 1, 3, 7, then cleared. */
object Revision {
    private val gaps = listOf(1L, 3L, 7L)
    fun due(d: AppData, on: LocalDate = LocalDate.now()) = d.mistakes.filter { !it.cleared && !it.due.isAfter(on) }

    fun add(subject: Subject, text: String, photo: String, source: String) {
        Store.update { it.copy(mistakes = it.mistakes + Mistake(UUID.randomUUID().toString(), subject, text, photo, source)) }
    }

    fun gotIt(id: String) = Store.update { d ->
        d.copy(mistakes = d.mistakes.map { m ->
            if (m.id != id) m else {
                val next = m.stage + 1
                if (next >= gaps.size) m.copy(stage = next, cleared = true) else m.copy(stage = next, due = LocalDate.now().plusDays(gaps[next]))
            }
        })
    }

    fun notYet(id: String) = Store.update { d -> d.copy(mistakes = d.mistakes.map { if (it.id == id) it.copy(stage = 0, due = LocalDate.now().plusDays(1)) else it }) }

    fun delete(ctx: Context, m: Mistake) {
        if (m.photo.isNotBlank()) runCatching { File(ctx.filesDir, m.photo).delete() }
        Store.update { d -> d.copy(mistakes = d.mistakes.filter { it.id != m.id }) }
    }
}

object Stats {
    private val zone get() = ZoneId.systemDefault()
    fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    private fun mins(l: SessionLog) = ((l.end - l.start) / 60000).toInt()

    /** Days in a row with at least 30 focused minutes. Today counts once it's earned; it doesn't break the streak before then. */
    fun streak(d: AppData, today: LocalDate = LocalDate.now()): Int {
        val byDay = d.sessions.groupBy { dayOf(it.start) }.mapValues { e -> e.value.sumOf { mins(it) } }
        var day = if ((byDay[today] ?: 0) >= 30) today else today.minusDays(1)
        var n = 0
        while ((byDay[day] ?: 0) >= 30) { n++; day = day.minusDays(1) }
        return n
    }

    fun minutesOn(d: AppData, day: LocalDate) = d.sessions.filter { dayOf(it.start) == day }.sumOf { mins(it) }
    fun blocksOn(d: AppData, day: LocalDate) = d.sessions.count { dayOf(it.start) == day && mins(it) >= 20 }

    fun weekStart(today: LocalDate = LocalDate.now()) = today.with(DayOfWeek.MONDAY)

    fun hm(m: Int) = if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"

    /** Plain-text weekly report for the parent, ready to share on WhatsApp. */
    fun weekly(d: AppData, today: LocalDate = LocalDate.now()): String {
        val from = today.minusDays(6)
        val ss = d.sessions.filter { !dayOf(it.start).isBefore(from) && !dayOf(it.start).isAfter(today) }
        val total = ss.sumOf { mins(it) }
        val bySub = ss.groupBy { it.subject }.mapValues { e -> e.value.sumOf { mins(it) } }.toList().sortedByDescending { it.second }
        val papers = ss.count { it.task.startsWith("Timed paper") || it.task.startsWith("Board rehearsal") }
        val marks = d.marks.filter { !it.date.isBefore(from) }
        val attempts = ss.flatMap { it.attempts }.groupBy { it.label }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
        val early = d.unlocks.count { !dayOf(it.at).isBefore(from) }
        val revised = d.mistakes.count { it.cleared }
        val hindi = d.hindi.filter { !it.date.isBefore(from) }
        return buildString {
            appendLine("FocusOS weekly report · ${d.settings.name}")
            appendLine("${from.dayOfMonth}/${from.monthValue} to ${today.dayOfMonth}/${today.monthValue}")
            appendLine()
            appendLine("Studied: ${hm(total)} across ${ss.size} blocks (${(0..6).count { minutesOn(d, today.minusDays(it.toLong())) >= 30 }}/7 days)")
            appendLine("Streak: ${streak(d, today)} days")
            if (bySub.isNotEmpty()) appendLine("By subject: " + bySub.joinToString(", ") { "${it.first.short} ${hm(it.second)}" })
            appendLine("Full papers: $papers")
            if (marks.isNotEmpty()) appendLine("Marks: " + marks.joinToString(", ") { "${it.subject.short} ${it.scored.toInt()}/${it.max.toInt()}" })
            appendLine("Mistake cards: ${d.mistakes.size} logged, $revised cleared, ${Revision.due(d, today).size} due")
            if (hindi.isNotEmpty()) appendLine("Hindi pages: ${hindi.size}, neatness avg ${"%.1f".format(hindi.map { it.neat }.average())}/5")
            appendLine("Blocked apps tried: " + if (attempts.isEmpty()) "none" else attempts.take(3).joinToString(", ") { "${it.first} ×${it.second}" })
            if (early > 0) appendLine("Blocks you ended early: $early")
        }.trim()
    }
}

/** Section layout used for self-marking. Matches the current CBSE pattern; editable in the screen. */
object Pattern {
    fun of(s: Subject): List<Pair<String, Int>> = when (s) {
        Subject.MATHS -> listOf("A · MCQ" to 20, "B · 2 marks" to 10, "C · 3 marks" to 18, "D · 5 marks" to 20, "E · Case study" to 12)
        Subject.SCIENCE -> listOf("A · MCQ" to 20, "B · 2 marks" to 12, "C · 3 marks" to 21, "D · 5 marks" to 15, "E · Case study" to 12)
        Subject.SS -> listOf("A · MCQ" to 20, "B · 2 marks" to 8, "C · 3 marks" to 15, "D · 5 marks" to 20, "E · Case study" to 12, "F · Map" to 5)
        Subject.ENGLISH -> listOf("A · Reading" to 20, "B · Writing + grammar" to 20, "C · Literature" to 40)
        Subject.HINDI -> listOf("क · अपठित" to 14, "ख · व्याकरण" to 16, "ग · पाठ्यपुस्तक" to 30, "घ · रचना" to 20)
        Subject.IT -> listOf("A · Objective" to 24, "B · Subjective" to 26)
    }
}

/** Phone ↔ tab: send a small progress file over Quick Share; the other device merges it. */
object Sync {
    fun export(ctx: Context): File {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "focusos-sync.json")
        val o = Store.encode(Store.data).put("syncFrom", android.os.Build.MODEL).put("syncAt", System.currentTimeMillis())
        o.remove("active"); o.remove("pinFails"); o.remove("pinLockedUntil"); o.remove("papers")
        f.writeText(o.toString())
        return f
    }

    fun looksLikeSync(ctx: Context, u: Uri): Boolean = runCatching {
        ctx.contentResolver.openInputStream(u)?.use { it.readNBytes(200_000) }?.let { String(it).contains("\"syncFrom\"") } ?: false
    }.getOrDefault(false)

    /** Merge: union of history by id; newer revision state wins for mistake cards. Local settings stay. */
    fun merge(ctx: Context, u: Uri): String {
        val txt = ctx.contentResolver.openInputStream(u)?.use { String(it.readBytes()) } ?: return "Couldn't read the file"
        val o = runCatching { JSONObject(txt) }.getOrNull() ?: return "That isn't a FocusOS sync file"
        if (!o.has("syncFrom")) return "That isn't a FocusOS sync file"
        val other = Store.decode(o)
        var added = 0
        Store.update { d ->
            val sess = (d.sessions + other.sessions.filter { s -> d.sessions.none { it.id == s.id } }.also { added += it.size }).sortedBy { it.start }
            val marks = d.marks + other.marks.filter { m -> d.marks.none { it.id == m.id } }
            val mist = (d.mistakes + other.mistakes).groupBy { it.id }.map { (_, v) -> v.maxBy { it.stage * 1000 + it.due.toEpochDay().toInt() % 1000 } }
            val hindi = d.hindi + other.hindi.filter { h -> d.hindi.none { it.id == h.id } }
            val unl = (d.unlocks + other.unlocks).distinctBy { it.at }
            val blocks = d.blocks.toMutableMap()
            other.blocks.forEach { (day, list) ->
                val mine = blocks[day]
                blocks[day] = if (mine == null) list else mine.map { b -> if (list.any { it.id == b.id && it.status == BlockStatus.DONE }) b.copy(status = BlockStatus.DONE) else b }
            }
            d.copy(sessions = sess, marks = marks, mistakes = mist, hindi = hindi, unlocks = unl, blocks = blocks)
        }
        return "Synced from ${o.optString("syncFrom")}: $added new blocks"
    }
}
