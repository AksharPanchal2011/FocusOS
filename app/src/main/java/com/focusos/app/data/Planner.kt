package com.focusos.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Rule-based planner. Every block carries a plain "why". */
object Planner {

    private val baseNeed = mapOf(
        Subject.HINDI to 1.35, Subject.ENGLISH to 1.2, Subject.SCIENCE to 1.1,
        Subject.MATHS to 1.1, Subject.SS to 1.0, Subject.IT to 0.8,
    )

    fun ensure(date: LocalDate) {
        if (Store.data.blocks[date] == null) Store.setBlocks(date, generate(date, Store.data))
    }

    fun regenerate(date: LocalDate) {
        val keep = Store.data.blocks[date].orEmpty().filter { it.status == BlockStatus.DONE || it.status == BlockStatus.ACTIVE }
        val fresh = generate(date, Store.data).filter { f -> keep.none { k -> overlaps(k, f) } }
        Store.setBlocks(date, keep + fresh)
    }

    private fun overlaps(a: Block, b: Block) = a.startMin < b.endMin && b.startMin < a.endMin

    fun marksFactor(d: AppData, s: Subject): Double {
        val m = d.marks.filter { it.subject == s && it.max > 0 }.sortedByDescending { it.date }.take(3)
        if (m.isEmpty()) return 1.0
        val pct = m.map { it.scored / it.max }.average()
        return 0.7 + (1 - pct) * 3.0     // 100% -> 0.7, 90% -> 1.0, 70% -> 1.6
    }

    private fun weights(date: LocalDate, d: AppData): Map<Subject, Pair<Double, String>> {
        val s = d.settings
        return Subject.entries.associateWith { sub ->
            val next = Exams.nextFor(s, sub, date)
            if (next == null) return@associateWith 0.0 to "No paper left"
            val days = ChronoUnit.DAYS.between(date, next.date).toDouble()
            val urgency = 6.0 / (days + 4.0)
            val mf = marksFactor(d, sub)
            val w = (baseNeed[sub] ?: 1.0) * urgency * mf
            val why = when {
                days <= 1 -> "${next.kind.label} ${sub.short} is tomorrow"
                mf > 1.15 -> "Recent ${sub.short} marks show room to gain"
                days <= 6 -> "${next.kind.label} ${sub.short} in ${days.toInt()} days"
                sub == Subject.HINDI -> "Hindi needs steady writing practice"
                else -> "Keeps ${sub.short} fresh before ${next.kind.label} (${days.toInt()} days)"
            }
            w to why
        }
    }

    private fun taskFor(sub: Subject, date: LocalDate, slot: Int, d: AppData): String {
        val next = Exams.nextFor(d.settings, sub, date)
        val days = next?.let { ChronoUnit.DAYS.between(date, it.date) } ?: 99
        val paperYear = 2024 - ((date.dayOfYear + slot) % 6)
        return when {
            days <= 1 -> "Final revision: formulas, mistakes and key answers"
            slot % 3 == 0 -> "Timed ${paperYear} board paper"
            slot % 3 == 1 -> when (sub) {
                Subject.ENGLISH -> "Writing section + reading passage practice"
                Subject.HINDI -> "Letter or essay, then grammar"
                Subject.MATHS -> "Section C and D practice, then fix mistakes"
                Subject.SCIENCE -> "Recall chapters without notes, then check"
                Subject.SS -> "Map work + case-based questions"
                Subject.IT -> "Practical questions + short answers"
            }
            else -> "Mistake log revision + sample paper sections"
        }
    }

    fun generate(date: LocalDate, d: AppData): List<Block> {
        val s = d.settings
        val examToday = Exams.onDate(s, date)
        val school = s.dayMode == DayMode.SCHOOL && examToday == null
        val len = s.blockLen
        val slots = mutableListOf<Pair<Int, Int>>() // start, duration
        var rehearsal = false
        val out = mutableListOf<Block>()
        fun id() = UUID.randomUUID().toString()
        val sleepCut = s.sleepMin - 45

        if (examToday != null) {
            out += Block(id(), date, 10 * 60 + 30, 180, BlockKind.SCHOOL, examToday.subject, "${examToday.kind.label} paper", "Exam day. All the best!", )
            slots += 16 * 60 to len
            slots += 18 * 60 + 30 to len
        } else if (school) {
            out += Block(id(), date, 8 * 60, 390, BlockKind.SCHOOL, null, "School", "School day routine")
            slots += 16 * 60 to len
            slots += 19 * 60 to len
            slots += 21 * 60 to 60
        } else if (rehearsalDay(date, d)) {
            // Weekend board rehearsal: a full paper at real board time, 10:30 to 1:30
            rehearsal = true
            val napStart = 14 * 60 + 30
            if (s.napOn) out += Block(id(), date, napStart, 90, BlockKind.FREE, null, "Free time, nap if you like", "You earned it after the rehearsal")
            slots += 16 * 60 to len
            slots += 19 * 60 to len
            if (21 * 60 + 15 + 60 <= sleepCut) slots += 21 * 60 + 15 to 60
        } else {
            var t = ((s.wakeMin + 30 + 14) / 15) * 15
            slots += t to len; t += len + 15
            slots += t to len; t += len
            val napStart = 14 * 60 + 30
            if (s.napOn) out += Block(id(), date, napStart, 90, BlockKind.FREE, null, "Free time, nap if you like", "Rest keeps evening blocks sharp")
            slots += 16 * 60 to len
            slots += 19 * 60 to len
            if (21 * 60 + 15 + 60 <= sleepCut) slots += 21 * 60 + 15 to 60
        }

        // Hindi writing studio every day until Hindi board
        val hindiLeft = Exams.nextFor(s, Subject.HINDI, date) != null
        if (hindiLeft) out += Block(id(), date, 18 * 60, 20, BlockKind.HINDI_WRITING, Subject.HINDI, "Writing studio: one timed page, neat handwriting", "Daily practice is what improves handwriting")

        val w = weights(date, d).mapValues { it.value.first }.toMutableMap()
        val why = weights(date, d).mapValues { it.value.second }
        // exam tomorrow: everything to that subject
        val tomorrowExam = Exams.onDate(s, date.plusDays(1))
        var last: Subject? = null
        if (rehearsal) {
            val sub = tomorrowExam?.subject ?: w.maxByOrNull { it.value }?.key ?: Subject.MATHS
            out += Block(id(), date, 10 * 60 + 30, if (sub == Subject.IT) 120 else 180, BlockKind.STUDY, sub, "Board rehearsal: full paper at 10:30",
                "Same time as the real board, so 10:30 feels normal on exam day")
            w[sub] = (w[sub] ?: 1.0) * 0.45; last = sub
        }
        slots.filter { it.first + it.second <= sleepCut + 60 }.forEachIndexed { i, (start, dur) ->
            val sub = tomorrowExam?.subject ?: w.filterKeys { it != last || w.size == 1 }.maxByOrNull { it.value }?.key ?: Subject.MATHS
            out += Block(id(), date, start, dur, BlockKind.STUDY, sub, taskFor(sub, date, i, d), why[sub] ?: "")
            w[sub] = (w[sub] ?: 1.0) * 0.45
            last = sub
        }
        out += Block(id(), date, s.sleepMin - 60, 60, BlockKind.WIND_DOWN, null, "Wind down, phone rests", "Sleep is when revision sticks")
        return out.sortedBy { it.startMin }
    }

    /** Move a block to the next free slot today (or tomorrow if the day is full). */
    fun pushLater(date: LocalDate, id: String): String {
        val list = Store.data.blocks[date].orEmpty()
        val b = list.firstOrNull { it.id == id } ?: return ""
        val cut = Store.data.settings.sleepMin - 45
        var t = maxOf(b.endMin + 15, nowMin())
        val others = list.filter { it.id != id && it.status != BlockStatus.SKIPPED && it.kind != BlockKind.FREE }
        while (t + b.durationMin <= cut) {
            val clash = others.firstOrNull { it.startMin < t + b.durationMin && t < it.endMin }
            if (clash == null) {
                Store.updateBlock(date, id) { it.copy(startMin = t, why = "Moved from ${fmt(b.startMin)}") }
                return "Moved to ${fmt(t)}"
            }
            t = clash.endMin + 15
        }
        Store.updateBlock(date, id) { it.copy(status = BlockStatus.SKIPPED) }
        val tomorrow = date.plusDays(1)
        ensure(tomorrow)
        val tl = Store.data.blocks[tomorrow].orEmpty()
        val target = tl.firstOrNull { it.kind == BlockKind.STUDY && it.status == BlockStatus.PLANNED && it.subject != b.subject }
        if (target != null) Store.updateBlock(tomorrow, target.id) { it.copy(subject = b.subject, task = b.task, why = "Moved from yesterday") }
        return "Day is full, moved to tomorrow"
    }

    /** Saturdays and Sundays on holiday routine, when there's no exam that day. */
    fun rehearsalDay(date: LocalDate, d: AppData): Boolean {
        val s = d.settings
        if (s.dayMode == DayMode.SCHOOL || Exams.onDate(s, date) != null) return false
        if (date.dayOfWeek != java.time.DayOfWeek.SATURDAY && date.dayOfWeek != java.time.DayOfWeek.SUNDAY) return false
        return s.wakeMin <= 9 * 60 + 45 && Exams.next(s, date) != null
    }

    fun nowMin(): Int { val n = java.time.LocalTime.now(); return n.hour * 60 + n.minute }
    fun fmt(m: Int): String { val h = (m / 60) % 24; val mm = m % 60; val hh = if (h % 12 == 0) 12 else h % 12; return "%d:%02d".format(hh, mm) }
    fun fmtAmPm(m: Int) = fmt(m) + if ((m / 60) % 24 < 12) " AM" else " PM"
}
