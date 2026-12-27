package com.focusos.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Sorts CBSE past papers on the device. Reads ZIPs (also ZIPs inside ZIPs) and PDFs,
 * drops exact and re-saved duplicates, works out subject, year, set and paper type
 * from folder names, file names and the first page's text, and sets aside anything
 * that isn't one of Akshar's six papers.
 */
object Importer {
    data class Flyer(val n: Int, val subject: Subject?)
    data class State(
        val running: Boolean = false,
        val current: String = "",
        val seen: Int = 0,
        val added: Int = 0,
        val dupes: Int = 0,
        val aside: Int = 0,
        val skipped: Int = 0,
        val perSubject: Map<Subject, Int> = emptyMap(),
        val last: Flyer? = null,
        val finished: Boolean = false,
    )

    val state = MutableStateFlow(State())
    /** Files shared or dropped into the app, waiting for the Papers tab. */
    val pending = MutableStateFlow<List<Uri>>(emptyList())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pdfInit = false

    fun dir(ctx: Context) = File(ctx.filesDir, "papers").apply { mkdirs() }
    fun fileOf(ctx: Context, p: Paper) = File(dir(ctx), p.file)

    fun start(ctx: Context, uris: List<Uri>) {
        if (uris.isEmpty() || state.value.running) return
        val app = ctx.applicationContext
        state.value = State(running = true)
        scope.launch {
            if (!pdfInit) { runCatching { PDFBoxResourceLoader.init(app) }; pdfInit = true }
            val hashes = Store.data.papers.map { it.hash }.toMutableSet()
            val fingers = Store.data.papers.map { it.finger }.filter { it.isNotEmpty() }.toMutableSet()
            for (u in uris) {
                val name = displayName(app, u)
                runCatching {
                    app.contentResolver.openInputStream(u)?.use { input ->
                        walk(app, name, input, "", hashes, fingers)
                    }
                }.onFailure { bump { it.copy(skipped = it.skipped + 1) } }
            }
            state.value = state.value.copy(running = false, finished = true, current = "")
        }
    }

    private fun bump(f: (State) -> State) { state.value = f(state.value) }

    private fun displayName(ctx: Context, u: Uri): String = runCatching {
        ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: u.lastPathSegment ?: "file"

    /** Stream that ignores close(), so a nested ZipInputStream can't close its parent. */
    private class Keep(i: InputStream) : FilterInputStream(i) { override fun close() {} }

    private fun walk(ctx: Context, name: String, input: InputStream, path: String, hashes: MutableSet<String>, fingers: MutableSet<String>) {
        val low = name.lowercase()
        when {
            low.endsWith(".zip") -> {
                val z = ZipInputStream(Keep(input), Charsets.ISO_8859_1)
                while (true) {
                    val e = runCatching { z.nextEntry }.getOrNull() ?: break
                    if (e.isDirectory) continue
                    val en = e.name.substringAfterLast('/')
                    if (en.startsWith(".") || e.name.contains("__MACOSX")) continue
                    walk(ctx, en, z, "$path/${name.substringBeforeLast('.')}/${e.name.substringBeforeLast('/', "")}", hashes, fingers)
                }
            }
            low.endsWith(".pdf") -> {
                val bytes = readCapped(input, 60L * 1024 * 1024) ?: run { bump { it.copy(skipped = it.skipped + 1, seen = it.seen + 1) }; return }
                pdf(ctx, name, path, bytes, hashes, fingers)
            }
            else -> bump { it.copy(skipped = it.skipped + 1, seen = it.seen + 1) }
        }
    }

    private fun readCapped(i: InputStream, cap: Long): ByteArray? {
        val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024); var total = 0L
        while (true) { val n = i.read(buf); if (n < 0) break; total += n; if (total > cap) return null; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun pdf(ctx: Context, name: String, path: String, bytes: ByteArray, hashes: MutableSet<String>, fingers: MutableSet<String>) {
        bump { it.copy(current = name, seen = it.seen + 1) }
        val h = sha(bytes)
        if (h in hashes) { bump { it.copy(dupes = it.dupes + 1) }; return }
        hashes += h
        val text = runCatching {
            PDDocument.load(bytes).use { doc ->
                PDFTextStripper().apply { startPage = 1; endPage = minOf(2, doc.numberOfPages) }.getText(doc)
            }
        }.getOrDefault("")
        val norm = text.lowercase().filter { it.isLetterOrDigit() }
        val finger = if (norm.length > 300) sha(norm.take(6000).toByteArray()) else ""
        if (finger.isNotEmpty() && finger in fingers) { bump { it.copy(dupes = it.dupes + 1) }; return }
        if (finger.isNotEmpty()) fingers += finger

        val c = classify("$path/$name", text)
        val id = UUID.randomUUID().toString()
        val folder = c.subject?.name?.lowercase() ?: "aside"
        val rel = "$folder/$id.pdf"
        runCatching { File(dir(ctx), folder).mkdirs(); File(dir(ctx), rel).writeBytes(bytes) }.onFailure { bump { s -> s.copy(skipped = s.skipped + 1) }; return }
        val p = Paper(id, c.subject, c.year, c.kind, c.set, name.removeSuffix(".pdf").removeSuffix(".PDF"), rel, h, finger, c.aside)
        Store.update { it.copy(papers = it.papers + p) }
        bump { s ->
            if (c.subject == null) s.copy(aside = s.aside + 1, last = Flyer(s.seen, null))
            else s.copy(added = s.added + 1, perSubject = s.perSubject + (c.subject to (s.perSubject[c.subject] ?: 0) + 1), last = Flyer(s.seen, c.subject))
        }
    }

    data class Guess(val subject: Subject?, val year: Int, val kind: PaperKind, val set: String, val aside: String)

    private val others = listOf(
        Regex("""\b(class|cl)[\s\-_]*(xii|12|xi|11|ix|9)\b""") to "Not Class 10",
        Regex("""\b241\b|math[a-z]*[\s\-_]*basic|basic[\s\-_]*math""") to "Maths Basic (this app uses Standard)",
        Regex("""\b184\b|lang(uage)?[\s\-_&and]*lit""") to "English Lang & Lit (this app uses Communicative)",
        Regex("""\b002\b|hindi[\s\-_]*(course)?[\s\-_]*['"(]?a\b|हिंदी\s*\(?\s*अ\s*\)?|हिन्दी\s*\(?\s*अ\s*\)?""") to "Hindi A (this app uses Hindi B)",
        Regex("""sanskrit|संस्कृत|french|german|urdu|punjabi|bengali|tamil|telugu|marathi|gujarati""") to "Another language",
        Regex("""computer[\s\-_]*appl|\b165\b|artificial[\s\-_]*intel|\b417\b|home[\s\-_]*sci|painting|\bmusic\b|retail|tourism|beauty|agricultur|banking|healthcare""") to "Another subject",
    )

    private fun score(t: String, w: Int): Map<Subject, Int> {
        val m = mutableMapOf<Subject, Int>()
        fun add(s: Subject, n: Int) { m[s] = (m[s] ?: 0) + n * w }
        if (Regex("""\b041\b|math[a-z]*[\s\-_]*(std|standard)|\bmaths?\b|mathematics|गणित""").containsMatchIn(t)) add(Subject.MATHS, if (t.contains("041")) 5 else 2)
        if (Regex("""social[\s\-_]*sc|\bsst\b|\bs\.?s\.?t\b|\b087\b|सामाजिक|history|geography|civics|political sci|democratic politics|contemporary india|\beco(nomics)?\b""").containsMatchIn(t)) add(Subject.SS, if (t.contains("087")) 5 else 2)
        if (Regex("""\b086\b|(?<!social[\s\-_]{0,3})(?<!computer[\s\-_]{0,3})\bscience\b|\bsci\b|विज्ञान""").containsMatchIn(t)) add(Subject.SCIENCE, if (t.contains("086")) 5 else 1)
        if (Regex("""\b402\b|information[\s\-_]*tech|\bit\b(?![\s\-_]*(is|was|has))|\bi\.t\.?\b""").containsMatchIn(t)) add(Subject.IT, if (t.contains("402")) 5 else 2)
        if (Regex("""\b101\b|english[\s\-_]*(comm|communicative)|\beng(lish)?\b""").containsMatchIn(t)) add(Subject.ENGLISH, if (t.contains("101") || t.contains("comm")) 5 else 2)
        if (Regex("""\b085\b|hindi|हिंदी|हिन्दी""").containsMatchIn(t)) add(Subject.HINDI, if (t.contains("085") || Regex("""hindi[\s\-_]*(course)?[\s\-_]*['"(]?b\b|\(\s*ब\s*\)|पाठ्यक्रम\s*[-–]?\s*ब""").containsMatchIn(t)) 5 else 2)
        return m
    }

    private fun textScore(t: String): Map<Subject, Int> {
        val m = mutableMapOf<Subject, Int>()
        val head = t.take(700)
        val codes = mapOf("041" to Subject.MATHS, "086" to Subject.SCIENCE, "402" to Subject.IT, "101" to Subject.ENGLISH, "085" to Subject.HINDI, "087" to Subject.SS)
        codes.forEach { (c, s) -> if (Regex("""\b$c\b""").containsMatchIn(t.take(1500))) m[s] = (m[s] ?: 0) + 5 }
        fun add(s: Subject, r: String) { if (Regex(r).containsMatchIn(head)) m[s] = (m[s] ?: 0) + 3 }
        add(Subject.MATHS, """mathematics|गणित""")
        add(Subject.SS, """social science|सामाजिक विज्ञान""")
        add(Subject.SCIENCE, """(?<!social )(?<!computer )\bscience\b|(?<!सामाजिक )विज्ञान""")
        add(Subject.IT, """information technology""")
        add(Subject.ENGLISH, """english\s*\(?\s*communicative""")
        add(Subject.HINDI, """hindi|हिंदी|हिन्दी""")
        return m
    }

    fun classify(pathName: String, text: String): Guess {
        val n = pathName.lowercase().replace('_', ' ').replace('-', ' ')
        val fileOnly = n.substringAfterLast('/')
        val t = text.lowercase().take(5000)
        // Something clearly not in the plan: say why.
        val other = others.firstOrNull { (r, _) -> r.containsMatchIn(fileOnly) }?.second
            ?: others.firstOrNull { (r, _) -> r.containsMatchIn(t.take(1500)) }?.second
        val sc = mutableMapOf<Subject, Int>()
        listOf(score(fileOnly, 4), score(n, 2), textScore(t)).forEach { m -> m.forEach { (k, v) -> sc[k] = (sc[k] ?: 0) + v } }
        val best = sc.maxByOrNull { it.value }
        val subject = if (other == null && best != null && best.value >= 2) best.key else null
        val aside = when { other != null -> other; subject == null -> "Couldn't tell the subject"; else -> "" }

        val all = "$fileOnly $n $t"
        val sample = Regex("""sample|\bsqp\b|specimen""").containsMatchIn("$fileOnly $n") || t.take(800).contains("sample question paper")
        val ms = Regex("""marking|\bms\b|scheme|answer[\s]*key|answers|solution|value points""").containsMatchIn("$fileOnly $n") ||
            Regex("""marking scheme|expected answers?\s*/\s*value points|अंक\s*योजना""").containsMatchIn(t.take(1500))
        val kind = when { sample && ms -> PaperKind.SMS; sample -> PaperKind.SQP; ms -> PaperKind.MS; else -> PaperKind.QP }
        val years = Regex("""\b20(1[5-9]|2[0-7])\b""")
        val year = years.find(fileOnly)?.value?.toInt() ?: years.find(n)?.value?.toInt()
            ?: years.findAll(t.take(1500)).map { it.value.toInt() }.maxOrNull() ?: 0
        val set = Regex("""\b(\d{1,3})\s*/\s*(\d{1,2})\s*/\s*(\d{1,2})\b""").find(t.take(2000))?.let { "${it.groupValues[1]}/${it.groupValues[2]}/${it.groupValues[3]}" }
            ?: Regex("""\b(\d{1,3}) (\d) (\d)\b""").find(fileOnly)?.let { "${it.groupValues[1]}/${it.groupValues[2]}/${it.groupValues[3]}" }
            ?: Regex("""\bset\s*([1-4])\b""").find(all)?.let { "Set ${it.groupValues[1]}" } ?: ""
        return Guess(subject, year, kind, set, aside)
    }

    /** The marking scheme that belongs to this paper, if one was imported. */
    fun schemeFor(p: Paper, all: List<Paper>): Paper? {
        if (p.kind == PaperKind.MS || p.kind == PaperKind.SMS) return null
        val want = if (p.kind == PaperKind.SQP) PaperKind.SMS else PaperKind.MS
        val c = all.filter { it.subject == p.subject && it.kind == want && it.year == p.year }
        return c.firstOrNull { p.set.isNotBlank() && it.set == p.set } ?: c.singleOrNull()
            ?: c.firstOrNull { p.set.isBlank() && it.set.isBlank() }
    }

    fun move(p: Paper, to: Subject?, ctx: Context) {
        val folder = to?.name?.lowercase() ?: "aside"
        val nf = "$folder/${p.id}.pdf"
        runCatching { File(dir(ctx), folder).mkdirs(); fileOf(ctx, p).renameTo(File(dir(ctx), nf)) }
        Store.update { d -> d.copy(papers = d.papers.map { if (it.id == p.id) it.copy(subject = to, file = nf, aside = if (to == null) "Moved here" else "") else it }) }
    }

    fun delete(p: Paper, ctx: Context) {
        runCatching { fileOf(ctx, p).delete() }
        Store.update { d -> d.copy(papers = d.papers.filter { it.id != p.id }) }
    }
}
