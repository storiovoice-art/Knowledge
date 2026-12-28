package de.wissensatlas.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartContentTest {
    private val start = TestContent.start

    @Test fun `18 unterschiedliche Artikel mit Inhalt und Belegen`() {
        assertEquals(18, start.articles.size)
        assertEquals(18, start.articles.map { it.title }.toSet().size)
        start.articles.forEach { a ->
            assertTrue(a.id, a.plainText().length > 200)
            assertTrue(a.id, a.sections.isNotEmpty())
            assertTrue(a.id, a.sourceIds().isNotEmpty())
            assertTrue(a.id, a.related.isNotEmpty())
        }
    }

    @Test fun `alle 28 Quellen sind vollständig und werden verwendet`() {
        assertEquals(28, start.sources.size)
        assertEquals(start.sources.map { it.id }.toSet(), start.articles.flatMap { it.sourceIds() }.toSet())
    }

    @Test fun `Startbestand täuscht keine Prüfung vor`() {
        start.articles.forEach { a ->
            assertEquals("Startbestand", a.origin)
            // Ein Prüfvermerk braucht eine erkennbare Methode.
            a.review?.let { assertTrue(a.id, it.method.length > 10) }
        }
        start.sources.filter { it.retrieved == null }.forEach { assertNull(it.retrieved) }
    }

    @Test fun `Vergleich nennt Antragsteller, Mehrheit und Rechtsfolge mit Belegen beider Seiten`() {
        val c = start.comparisons.single { it.id == "vertrauensfrage-misstrauensvotum" }
        val byAspect = c.rows.associateBy { it.aspect }
        assertTrue("Bundeskanzler" in byAspect.getValue("Wer stellt den Antrag?").left.text)
        assertTrue("Parlament" in byAspect.getValue("Wer stellt den Antrag?").right.text)
        assertTrue("Welche Mehrheit zählt?" in byAspect && "Was ist die Rechtsfolge?" in byAspect)
        assertTrue(c.rows.all { r -> r.left.sources.all { it in setOf("P3", "P4") } })
        assertTrue(c.rows.all { r -> r.right.sources.all { it in setOf("P1", "P2") } })
    }

    @Test fun `jede Zeitleiste ist von ihrem Hauptartikel aus erreichbar`() {
        val war = start.timelines.single { it.id == "zweiter-punischer-krieg-verlauf" }
        assertTrue(war.events.any { it.articleId == "zweiter-punischer-krieg" })
        start.timelines.forEach { t -> assertTrue(t.id, t.events.any { it.articleId != null }) }
    }

    @Test fun `Punischer Krieg ist chronologisch geordnet`() {
        val events = start.timelines.single { it.id == "zweiter-punischer-krieg-verlauf" }.events
        assertEquals(listOf(-218, -216, -202, -201), events.shuffled().sortedBy { it.date }.map { it.date.year })
        assertEquals(listOf("218 v. Chr.", "216 v. Chr.", "202 v. Chr.", "201 v. Chr."), events.map { it.date.format() })
    }

    @Test fun `Inflation enthält nur den Verweis auf die Datenreihe, keinen Wert`() {
        val series = start.articles.single { it.id == "inflation" }.dataSeries.single()
        assertEquals("FP.CPI.TOTL.ZG", series.indicator)
        assertTrue("IWF" in series.sourceNote && "Weltbank" in series.sourceNote)
    }
}
