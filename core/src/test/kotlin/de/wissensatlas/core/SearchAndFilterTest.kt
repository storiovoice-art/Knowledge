package de.wissensatlas.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndFilterTest {
    private val heads = TestContent.heads
    private suspend fun search(q: String, f: ArticleFilter = ArticleFilter()) = TestContent.engine.search(heads, q, f)
    private fun filter(vararg p: Pair<String, String>) =
        p.fold(ArticleFilter()) { f, (field, value) -> f.toggle(field, value) }

    private fun ids(f: ArticleFilter) = heads.filter(f::matches).map { it.id }.toSet()

    @Test fun `verlangte Suchbegriffe führen zum richtigen ersten Treffer`() = runTest {
        mapOf(
            "Hannibal" to "hannibal", "Hannibal Barkas" to "hannibal", "Cannae" to "schlacht-von-cannae",
            "Kannä" to "schlacht-von-cannae", "Napoléon" to "napoleon-bonaparte", "napoleon" to "napoleon-bonaparte",
            "Roemische Republik" to "roemische-republik", "romische republik" to "roemische-republik",
            "Misstrauensvotum" to "konstruktives-misstrauensvotum", "Rom" to "roemische-republik",
            "Vertrauensfrage" to "vertrauensfrage", "MONET" to "claude-monet", "votum" to "konstruktives-misstrauensvotum",
        ).forEach { (query, id) ->
            val result = search(query)
            assertEquals(query, id, result.hits.firstOrNull()?.id)
            assertNull(query, result.correction)
        }
    }

    @Test fun `Tippfehler wird offen korrigiert und lässt sich abschalten`() = runTest {
        val result = search("Hanibal")
        assertEquals(SearchResult.Correction("Hanibal", "Hannibal"), result.correction)
        assertEquals("hannibal", result.hits.first().id)
        assertTrue(TestContent.engine.search(heads, "Hanibal", ArticleFilter(), allowCorrection = false).hits.isEmpty())
    }

    @Test fun `Sonderzeichen und FTS-Operatoren sind wirkungslos`() = runTest {
        assertEquals("hannibal*", TextFold.ftsMatch("\"Hannibal*\" -"))
        assertEquals("title* or* 1*", TextFold.ftsMatch("title: OR 1"))
        assertNull(TextFold.ftsMatch("\"*()-:"))
        listOf("\"", "*", "NEAR(", "' OR 1=1 --", "  ").forEach { search(it) }
        assertTrue(search("***").hits.isEmpty())
    }

    @Test fun `216 v Chr zeigt Cannae zuerst`() = runTest {
        val result = search("216 v. Chr.")
        assertEquals("schlacht-von-cannae", result.hits.first().id)
        assertEquals(YearRange(-216, -216), result.recognisedYears)
        assertFalse(result.hits.any { it.id == "alexander-der-grosse" })
    }

    @Test fun `Geschichte und Antike und Person`() {
        val f = filter(FilterFields.SUBJECT to "geschichte", FilterFields.SUBTOPIC to "antike", FilterFields.TYPE to "PERSON")
        assertEquals(setOf("hannibal", "alexander-der-grosse"), ids(f))
    }

    @Test fun `Frankreich und Person`() {
        assertEquals(setOf("napoleon-bonaparte", "claude-monet"), ids(filter("land" to "Frankreich", FilterFields.TYPE to "PERSON")))
    }

    @Test fun `heutiger Landesfilter schreibt Hannibal keine Nationalität zu`() {
        val hannibal = heads.single { it.id == "hannibal" }
        assertTrue(hannibal.values("land").isEmpty())
        assertEquals(listOf("Karthago"), hannibal.values("historischer-staat"))
    }

    @Test fun `Zeitraum erfasst die Schlacht`() {
        val f = ArticleFilter(years = YearRange(-218, -201))
        assertTrue("schlacht-von-cannae" in ids(f))
        assertFalse("napoleon-bonaparte" in ids(f))
    }

    @Test fun `ODER innerhalb eines Felds, UND zwischen Feldern`() {
        val f = filter(FilterFields.TYPE to "PERSON", FilterFields.TYPE to "EVENT", FilterFields.SUBJECT to "geschichte")
        assertEquals(
            setOf("hannibal", "alexander-der-grosse", "napoleon-bonaparte", "schlacht-von-cannae", "zweiter-punischer-krieg"),
            ids(f),
        )
        assertEquals(3, f.activeCount)
        assertTrue(f.toggle(FilterFields.TYPE, "PERSON").toggle(FilterFields.TYPE, "EVENT")
            .toggle(FilterFields.SUBJECT, "geschichte").isEmpty)
    }

    @Test fun `Filterwerte haben immer Treffer`() {
        val f = filter(FilterFields.SUBJECT to "geschichte")
        Filters.groups(heads, f, listOf(FilterFields.SUBJECT, FilterFields.TYPE, "land", "wortart")).forEach { group ->
            group.options.forEach { option ->
                val only = f.without(group.field).toggle(group.field, option.value)
                assertEquals("${group.field}=${option.value}", option.count, heads.count(only::matches))
                assertTrue(option.count > 0)
            }
        }
    }

    @Test fun `null Treffer bieten passende Lockerung`() = runTest {
        val f = filter(FilterFields.SUBJECT to "biologie").copy(years = YearRange(-218, -201))
        val result = search("Hannibal", f)
        assertTrue(result.hits.isEmpty())
        assertTrue(result.relaxations.isEmpty() || result.relaxations.all { it.count > 0 })
        val single = search("Hannibal", filter(FilterFields.SUBJECT to "biologie"))
        assertNotNull(single.relaxations.firstOrNull { it.kind == Relaxation.Kind.FIELD && it.count > 0 })
    }

    @Test fun `zerlegte Umlaute werden erkannt`() {
        assertEquals("kannae", TextFold.fold("Kanna\u0308"))
        assertEquals("napoleon", TextFold.fold("NAPOLÉON"))
        assertEquals("strasse", TextFold.fold("Straße"))
    }
}
