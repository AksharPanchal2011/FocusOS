package com.focusos.app.block

import com.focusos.app.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The line bank. {placeholders} are filled from real data; a line is only used when
 * every placeholder it needs has a value, and the last few used lines are skipped.
 */
object Lines {
    private val bank: Map<String, List<String>> = mapOf(
        "soon.t" to listOf("{sub} in 10 minutes", "{sub} at {time}", "10 min to {sub}", "Up next: {sub}", "{sub} block, {len} min"),
        "soon" to listOf(
            "{task}. Water, desk, phone face down.",
            "{task}. Get the book open before the timer starts.",
            "Ten minutes. Clear the desk, fill the bottle, then {sub}.",
            "{task}. {len} minutes and the moon fills up.",
            "{sub} is next. {days} days to {kind} {next}, every block counts.",
            "{task}. You've studied {today} today, let's add to it.",
            "Streak is at {streak} days. This block keeps it going.",
            "{sub} at {time}. Start on time and the evening stays free.",
            "{task}. Start with the part you'd rather skip.",
            "{due} revision cards are waiting too. A quick look after this block?",
            "Last time {topapp} pulled you away around minute {topmin}. The if-then plan has it covered.",
            "Bathroom, water, snack now, so nothing pulls you out at minute 40.",
        ),
        "soon.hindi" to listOf(
            "Hindi studio: one page, slow and neat. Snap it when you're done.",
            "20 minutes of Hindi writing. Neat beats fast today.",
            "Hindi page time. Leave space between words and keep the shirorekha straight.",
            "One Hindi page today. Compare it with last week's photo after.",
        ),
        "soon.rehearsal" to listOf(
            "Board rehearsal at 10:30: full {sub} paper, exactly like the real day.",
            "Rehearsal in 10. Pen, pencil, scale, water. Board-day setup.",
            "Same time as the boards. Read the paper for 15 min, then write.",
        ),
        "morning.t" to listOf("Morning, {name}", "Good morning, {name} ☀️", "Rise and shine, {name}", "Today's plan is ready", "{days} days to {kind} {next}"),
        "morning" to listOf(
            "{blocks} blocks today, starting with {first}. You've got this.",
            "First up: {first}. {days} days to {kind} {next}.",
            "Plan: {blocks} blocks, first is {first}. Streak at {streak} days.",
            "{due} revision cards are due. Do them before the first block for a quick win.",
            "{blocks} blocks planned. Start {first} on time and the evening's yours.",
            "Yesterday: {yday}. Let's match it today.",
            "{days} days to {kind} {next}. Today's first block is {first}.",
        ),
        "morning.rehearsal" to listOf(
            "Board rehearsal today at 10:30: {first}. Breakfast by 10.",
            "It's rehearsal day. Full paper at 10:30, just like the boards.",
            "10:30 rehearsal today. Be at the desk by 10:20 with everything ready.",
        ),
        "exam.t" to listOf("{days} days to {kind} {next}", "{kind} {next}: {days} days", "Countdown: {next}"),
        "exam" to listOf(
            "{days} days. That's around {blockleft} study blocks. Every one counts.",
            "{kind} {next} in {days} days. A paper a week from now on keeps it sharp.",
            "{days} days to {next}. Clear your due revision cards and you're ahead.",
            "{next} in {days} days. Past papers done so far: {paperscount}.",
        ),
        "exam.close" to listOf(
            "{kind} {next} is close. Revise mistakes and formulas, no new chapters.",
            "Almost there. Sleep on time tonight, a rested brain scores better.",
            "{next} soon. Go through your mistake cards one more time.",
        ),
        "streak.t" to listOf("Streak saver", "Don't break it", "Keep the streak alive", "{streak}-day streak at risk"),
        "streak" to listOf(
            "{streak} days in a row. 30 minutes tonight keeps it alive.",
            "Your {streak}-day streak needs just one block tonight.",
            "One short block and the landscape keeps growing. {streak} days so far.",
            "Don't let {streak} days end here. Even 30 minutes counts.",
        ),
        "streak.zero" to listOf(
            "Start a streak tonight. 30 minutes is enough for day one.",
            "Day one starts with one block. Pick the easiest subject.",
        ),
        "day.t" to listOf("Today: {today}", "Nice work, {name}", "Day wrapped up"),
        "day" to listOf(
            "{today} across {blocksdone} blocks. Wind down, phone rests.",
            "{today} done. Tomorrow starts with {tomorrow}.",
            "{blocksdone} blocks today. Sleep is when revision sticks.",
        ),
        "day.big" to listOf(
            "{today} today. That's a big day. Rest well. 🌙",
            "{today} across {blocksdone} blocks. Proper work. Sleep on time.",
            "Huge day: {today}. Streak at {streak}. Tomorrow: {tomorrow}.",
        ),
        "weekly" to listOf(
            "This week: {week}. Open Parent mode › Report to share it.",
            "{week} studied this week. The full report is in Parent mode.",
        ),
    )

    private val recent = ArrayDeque<String>()

    fun pick(key: String, f: Map<String, String>): String {
        val all = bank[key].orEmpty()
        val ok = all.filter { t -> Regex("""\{(\w+)}""").findAll(t).all { !f[it.groupValues[1]].isNullOrBlank() } }
        val pool = ok.filter { it !in recent }.ifEmpty { ok }.ifEmpty { listOf(all.firstOrNull() ?: "") }
        val t = pool.random()
        recent.addLast(t); if (recent.size > 12) recent.removeFirst()
        return Regex("""\{(\w+)}""").replace(t) { f[it.groupValues[1]] ?: "" }
    }

    fun facts(d: AppData, today: LocalDate): Map<String, String> {
        val s = d.settings
        val e = Exams.next(s, today)
        val days = e?.let { ChronoUnit.DAYS.between(today, it.date) }
        val blocks = d.blocks[today].orEmpty().filter { it.kind == BlockKind.STUDY || it.kind == BlockKind.HINDI_WRITING }
        val first = blocks.firstOrNull { it.status == BlockStatus.PLANNED && it.kind == BlockKind.STUDY }
        val tom = d.blocks[today.plusDays(1)].orEmpty().firstOrNull { it.kind == BlockKind.STUDY }
        val wk = d.sessions.filter { Stats.dayOf(it.start).isAfter(today.minusDays(7)) }
        val top = wk.flatMap { it.attempts }.groupBy { it.label }.maxByOrNull { it.value.size }
        val yday = Stats.minutesOn(d, today.minusDays(1))
        val streak = Stats.streak(d, today)
        val due = Revision.due(d, today).size
        val tmin = Stats.minutesOn(d, today)
        return mapOf(
            "name" to s.name,
            "next" to (e?.subject?.short ?: ""),
            "kind" to (e?.kind?.label ?: ""),
            "days" to (days?.toString() ?: ""),
            "blockleft" to (days?.let { (it * 3).toString() } ?: ""),
            "blocks" to (blocks.count { it.kind == BlockKind.STUDY }.takeIf { it > 0 }?.toString() ?: ""),
            "first" to (first?.let { "${it.subject?.short} at ${Planner.fmtAmPm(it.startMin)}" } ?: ""),
            "tomorrow" to (tom?.let { "${it.subject?.short} at ${Planner.fmtAmPm(it.startMin)}" } ?: ""),
            "streak" to streak.toString(),
            "due" to (if (due > 0) due.toString() else ""),
            "today" to (if (tmin > 0) Stats.hm(tmin) else ""),
            "yday" to (if (yday > 0) Stats.hm(yday) else ""),
            "blocksdone" to Stats.blocksOn(d, today).toString(),
            "topapp" to (top?.key ?: ""),
            "topmin" to (top?.value?.first()?.minuteIn?.toString() ?: ""),
            "week" to wk.sumOf { ((it.end - it.start) / 60000).toInt() }.let { if (it > 0) Stats.hm(it) else "" },
            "paperscount" to d.papers.count { it.done }.toString(),
        )
    }
}
