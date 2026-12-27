package com.focusos.app

import com.focusos.app.data.Importer
import com.focusos.app.data.PaperKind
import com.focusos.app.data.Subject
import org.junit.Assert.assertEquals
import org.junit.Test

class SortTest {
    private fun c(path: String, text: String = "") = Importer.classify(path, text)

    @Test fun names() {
        val cases = listOf(
            "/CBSE 2024/Maths Standard/30-1-1 Mathematics Standard.pdf" to Subject.MATHS,
            "/2023/MS_Maths_Std_30_2_1.pdf" to Subject.MATHS,
            "/x/Science 31-1-1.pdf" to Subject.SCIENCE,
            "/x/Social Science 32-1-1.pdf" to Subject.SS,
            "/x/SST 2022.pdf" to Subject.SS,
            "/x/English Communicative 101 2024.pdf" to Subject.ENGLISH,
            "/x/Hindi B 2023 set 1.pdf" to Subject.HINDI,
            "/x/Information Technology 402.pdf" to Subject.IT,
            "/IT/2024 QP.pdf" to Subject.IT,
        )
        cases.forEach { (p, s) -> assertEquals(p, s, c(p).subject) }
    }

    @Test fun aside() {
        listOf("/x/Maths Basic 430-1-1.pdf", "/x/Hindi A 2024.pdf", "/x/English Language and Literature.pdf", "/x/Sanskrit 2024.pdf", "/x/Class 12 Physics.pdf", "/x/IMG_2024.pdf")
            .forEach { assertEquals(it, null, c(it).subject) }
    }

    @Test fun fromText() {
        val g = c("/x/doc1.pdf", "Series X1YZW Set-1 Q.P. Code 31/1/1 SCIENCE Time allowed: 3 hours 2024")
        assertEquals(Subject.SCIENCE, g.subject); assertEquals("31/1/1", g.set); assertEquals(2024, g.year)
        val h = c("/x/scan.pdf", "हिंदी (पाठ्यक्रम ब) 085 2023 Marking Scheme")
        assertEquals(Subject.HINDI, h.subject); assertEquals(PaperKind.MS, h.kind)
        val ss = c("/x/a.pdf", "SOCIAL SCIENCE 087 2022")
        assertEquals(Subject.SS, ss.subject)
    }

    @Test fun kinds() {
        assertEquals(PaperKind.MS, c("/2024/Marking Scheme/Science 31-1-1.pdf").kind)
        assertEquals(PaperKind.SQP, c("/x/Science SQP 2025.pdf").kind)
        assertEquals(PaperKind.SMS, c("/x/Science SQP MS 2025.pdf").kind)
        assertEquals("31/1/1", c("/x/Science 31-1-1.pdf").set)
        assertEquals(2025, c("/x/Science SQP 2025.pdf").year)
    }
}
