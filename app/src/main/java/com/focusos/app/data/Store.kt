package com.focusos.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

data class AppData(
    val settings: Settings = Settings(),
    val blocks: Map<LocalDate, List<Block>> = emptyMap(),
    val sessions: List<SessionLog> = emptyList(),
    val unlocks: List<UnlockLog> = emptyList(),
    val tamper: List<TamperLog> = emptyList(),
    val marks: List<Mark> = emptyList(),
    val active: ActiveSession? = null,
    val pinFails: Int = 0,
    val pinLockedUntil: Long = 0,
    val papers: List<Paper> = emptyList(),
    val mistakes: List<Mistake> = emptyList(),
    val hindi: List<HindiPage> = emptyList(),
)

object Store {
    private lateinit var file: File
    private val _state = MutableStateFlow(AppData())
    val state: StateFlow<AppData> get() = _state
    val data get() = _state.value

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "focusos.json")
        if (file.exists()) runCatching { _state.value = decode(JSONObject(file.readText())) }
    }

    @Synchronized
    fun update(f: (AppData) -> AppData) {
        val n = f(_state.value)
        _state.value = n
        if (!::file.isInitialized) return
        runCatching {
            val tmp = File(file.parentFile, "focusos.tmp")
            tmp.writeText(encode(n).toString())
            tmp.renameTo(file)
        }
    }

    fun updateSettings(f: (Settings) -> Settings) = update { it.copy(settings = f(it.settings)) }

    fun setBlocks(date: LocalDate, list: List<Block>) = update { it.copy(blocks = it.blocks + (date to list.sortedBy { b -> b.startMin })) }

    fun updateBlock(date: LocalDate, id: String, f: (Block) -> Block) = update { d ->
        val list = d.blocks[date] ?: return@update d
        d.copy(blocks = d.blocks + (date to list.map { if (it.id == id) f(it) else it }.sortedBy { it.startMin }))
    }

    // ---------- JSON ----------
    private fun ld(s: String) = LocalDate.parse(s)

    fun encode(d: AppData) = JSONObject().apply {
        put("settings", encS(d.settings))
        put("blocks", JSONObject().apply { d.blocks.forEach { (k, v) -> if (!k.isBefore(LocalDate.now().minusDays(60))) put(k.toString(), JSONArray(v.map(::encB))) } })
        put("sessions", JSONArray(d.sessions.map(::encL)))
        put("unlocks", JSONArray(d.unlocks.map { JSONObject().put("at", it.at).put("reason", it.reason).put("what", it.what) }))
        put("tamper", JSONArray(d.tamper.map { JSONObject().put("at", it.at).put("what", it.what) }))
        put("marks", JSONArray(d.marks.map { JSONObject().put("id", it.id).put("test", it.test).put("subject", it.subject.name).put("date", it.date.toString()).put("scored", it.scored.toDouble()).put("max", it.max.toDouble()).put("lost", it.lostWhere) }))
        d.active?.let { put("active", encA(it)) }
        put("pinFails", d.pinFails); put("pinLockedUntil", d.pinLockedUntil)
        put("papers", JSONArray(d.papers.map { JSONObject().put("id", it.id).put("subject", it.subject?.name ?: "").put("year", it.year).put("kind", it.kind.name)
            .put("set", it.set).put("name", it.name).put("file", it.file).put("hash", it.hash).put("finger", it.finger).put("aside", it.aside).put("added", it.added).put("done", it.done) }))
        put("mistakes", JSONArray(d.mistakes.map(::encM)))
        put("hindi", JSONArray(d.hindi.map(::encH)))
    }

    fun encM(m: Mistake) = JSONObject().put("id", m.id).put("subject", m.subject.name).put("text", m.text).put("photo", m.photo).put("source", m.source)
        .put("created", m.created.toString()).put("stage", m.stage).put("due", m.due.toString()).put("cleared", m.cleared)
    fun decM(o: JSONObject) = Mistake(o.getString("id"), Subject.valueOf(o.getString("subject")), o.optString("text"), o.optString("photo"), o.optString("source"),
        ld(o.optString("created", LocalDate.now().toString())), o.optInt("stage"), ld(o.optString("due", LocalDate.now().toString())), o.optBoolean("cleared"))
    fun encH(h: HindiPage) = JSONObject().put("id", h.id).put("date", h.date.toString()).put("photo", h.photo).put("neat", h.neat).put("task", h.task)
    fun decH(o: JSONObject) = HindiPage(o.getString("id"), ld(o.getString("date")), o.optString("photo"), o.optInt("neat", 3), o.optString("task"))

    fun decode(o: JSONObject): AppData {
        val blocks = mutableMapOf<LocalDate, List<Block>>()
        o.optJSONObject("blocks")?.let { bo -> bo.keys().forEach { k -> blocks[ld(k)] = bo.getJSONArray(k).objs().map(::decB) } }
        return AppData(
            settings = o.optJSONObject("settings")?.let(::decS) ?: Settings(),
            blocks = blocks,
            sessions = o.optJSONArray("sessions")?.objs()?.map(::decL) ?: emptyList(),
            unlocks = o.optJSONArray("unlocks")?.objs()?.map { UnlockLog(it.getLong("at"), it.getString("reason"), it.optString("what")) } ?: emptyList(),
            tamper = o.optJSONArray("tamper")?.objs()?.map { TamperLog(it.getLong("at"), it.getString("what")) } ?: emptyList(),
            marks = o.optJSONArray("marks")?.objs()?.map { Mark(it.getString("id"), it.getString("test"), Subject.valueOf(it.getString("subject")), ld(it.getString("date")), it.getDouble("scored").toFloat(), it.getDouble("max").toFloat(), it.optString("lost")) } ?: emptyList(),
            active = o.optJSONObject("active")?.let(::decA),
            pinFails = o.optInt("pinFails"), pinLockedUntil = o.optLong("pinLockedUntil"),
            papers = o.optJSONArray("papers")?.objs()?.map { Paper(it.getString("id"), it.optString("subject").takeIf { s -> s.isNotEmpty() }?.let { s -> Subject.valueOf(s) },
                it.optInt("year"), PaperKind.valueOf(it.optString("kind", "QP")), it.optString("set"), it.getString("name"), it.getString("file"), it.optString("hash"),
                it.optString("finger"), it.optString("aside"), it.optLong("added"), it.optBoolean("done")) } ?: emptyList(),
            mistakes = o.optJSONArray("mistakes")?.objs()?.map(::decM) ?: emptyList(),
            hindi = o.optJSONArray("hindi")?.objs()?.map(::decH) ?: emptyList(),
        )
    }

    private fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strs() = (0 until length()).map { getString(it) }
    private fun JSONArray.strLists() = (0 until length()).map { optJSONArray(it)?.strs() ?: emptyList() }

    private fun encS(s: Settings) = JSONObject().apply {
        put("name", s.name); put("onboarded", s.onboarded); put("theme", s.theme.name); put("dayMode", s.dayMode.name)
        put("wake", s.wakeMin); put("sleep", s.sleepMin); put("schoolWake", s.schoolWakeMin); put("blockLen", s.blockLen); put("nap", s.napOn)
        put("blocked", JSONArray(s.blocked.toList())); put("allowed", JSONArray(s.allowed.toList())); put("strict", s.strict)
        put("pinHash", s.pinHash); put("pinSalt", s.pinSalt); put("recovery", s.recoveryHash); put("ifThen", s.ifThen); put("sciDate", s.scienceBoardDate.toString())
        put("google", s.googleEmail); put("playlist", s.playlist); put("notif", s.notifOn); put("musicFolder", s.musicFolder)
        put("homeApps", JSONArray(s.homeApps)); put("dockApps", JSONArray(s.dockApps))
        put("extraPages", JSONArray(s.extraPages.map { JSONArray(it) }))
        put("homeSeeded", s.homeSeeded)
    }
    private fun decS(o: JSONObject) = Settings(
        name = o.optString("name", "Akshar"), onboarded = o.optBoolean("onboarded"),
        theme = ThemeMode.valueOf(o.optString("theme", "AUTO")), dayMode = DayMode.valueOf(o.optString("dayMode", "HOLIDAY")),
        wakeMin = o.optInt("wake", 570), sleepMin = o.optInt("sleep", 1410), schoolWakeMin = o.optInt("schoolWake", 360),
        blockLen = o.optInt("blockLen", 90), napOn = o.optBoolean("nap", true),
        blocked = o.optJSONArray("blocked")?.strs()?.toSet() ?: Settings.DEFAULT_BLOCKED,
        allowed = o.optJSONArray("allowed")?.strs()?.toSet() ?: emptySet(), strict = o.optBoolean("strict"),
        pinHash = o.optString("pinHash"), pinSalt = o.optString("pinSalt"), recoveryHash = o.optString("recovery"),
        ifThen = o.optString("ifThen", Settings().ifThen), scienceBoardDate = ld(o.optString("sciDate", "2027-02-22")),
        googleEmail = o.optString("google"), playlist = o.optString("playlist", "lofi"), notifOn = o.optBoolean("notif", true), musicFolder = o.optString("musicFolder"),
        homeApps = o.optJSONArray("homeApps")?.strs() ?: emptyList(), dockApps = o.optJSONArray("dockApps")?.strs() ?: emptyList(),
        extraPages = o.optJSONArray("extraPages")?.strLists() ?: emptyList(),
        homeSeeded = o.optBoolean("homeSeeded"),
    )

    private fun encB(b: Block) = JSONObject().put("id", b.id).put("date", b.date.toString()).put("start", b.startMin).put("dur", b.durationMin)
        .put("kind", b.kind.name).put("subject", b.subject?.name ?: "").put("task", b.task).put("why", b.why).put("status", b.status.name)
    private fun decB(o: JSONObject) = Block(o.getString("id"), ld(o.getString("date")), o.getInt("start"), o.getInt("dur"), BlockKind.valueOf(o.getString("kind")),
        o.optString("subject").takeIf { it.isNotEmpty() }?.let { Subject.valueOf(it) }, o.getString("task"), o.optString("why"), BlockStatus.valueOf(o.getString("status")))

    private fun encAt(a: Attempt) = JSONObject().put("pkg", a.pkg).put("label", a.label).put("min", a.minuteIn).put("at", a.at)
    private fun decAt(o: JSONObject) = Attempt(o.getString("pkg"), o.optString("label"), o.getInt("min"), o.getLong("at"))

    private fun encL(l: SessionLog) = JSONObject().put("id", l.id).put("block", l.blockId ?: "").put("subject", l.subject.name).put("task", l.task)
        .put("start", l.start).put("end", l.end).put("planned", l.plannedMin).put("parent", l.endedByParent).put("focus", l.focus).put("done", l.taskDone)
        .put("pulled", l.pulledBy).put("attempts", JSONArray(l.attempts.map(::encAt))).put("paper", l.paperId ?: "").put("freeFocus", l.freeFocus)
    private fun decL(o: JSONObject) = SessionLog(o.getString("id"), o.optString("block").ifEmpty { null }, Subject.valueOf(o.getString("subject")), o.getString("task"),
        o.getLong("start"), o.getLong("end"), o.getInt("planned"), o.optBoolean("parent"), o.optInt("focus", -1), o.optInt("done", -1), o.optString("pulled"),
        o.optJSONArray("attempts")?.objs()?.map(::decAt) ?: emptyList(), o.optString("paper").ifEmpty { null }, o.optBoolean("freeFocus", false))

    private fun encA(a: ActiveSession) = JSONObject().put("id", a.id).put("block", a.blockId ?: "").put("subject", a.subject.name).put("task", a.task)
        .put("startWall", a.startWall).put("endWall", a.endWall).put("startEl", a.startElapsed).put("boot", a.bootCount).put("dur", a.durationMs)
        .put("ifThen", a.ifThen).put("attempts", JSONArray(a.attempts.map(::encAt))).put("paper", a.paperId ?: "").put("freeFocus", a.freeFocus)
    private fun decA(o: JSONObject) = ActiveSession(o.getString("id"), o.optString("block").ifEmpty { null }, Subject.valueOf(o.getString("subject")), o.getString("task"),
        o.getLong("startWall"), o.getLong("endWall"), o.getLong("startEl"), o.getInt("boot"), o.getLong("dur"), o.optString("ifThen"),
        o.optJSONArray("attempts")?.objs()?.map(::decAt) ?: emptyList(), o.optString("paper").ifEmpty { null }, o.optBoolean("freeFocus", false))
}
