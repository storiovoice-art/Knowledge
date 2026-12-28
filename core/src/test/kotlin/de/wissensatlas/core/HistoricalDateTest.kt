package de.wissensatlas.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoricalDateTest {
    @Test fun `kein Jahr null und lückenloser Übergang`() {
        assertFalse(HistoricalDate(0).isValid)
        assertEquals(1, YearRange(-1, 1).span)
        assertTrue(HistoricalDate(-1) < HistoricalDate(1))
        assertTrue(HistoricalDate(-218) < HistoricalDate(-216))
    }

    @Test fun `Überlappung über Ränder und Epochengrenze`() {
        val war = YearRange(-218, -201)
        assertTrue(war.overlaps(YearRange(-216, -216)))
        assertTrue(war.overlaps(YearRange(-201, 14)))
        assertFalse(war.overlaps(YearRange(-200, 300)))
        assertTrue(YearRange(-27, 14).overlaps(YearRange(1, 1)))
    }

    @Test fun `deutsche Ausgabe`() {
        assertEquals("18. Mai 1804", HistoricalDate(1804, 5, 18).format())
        assertEquals("um 216 v. Chr.", HistoricalDate(-216, circa = true).format())
        assertEquals("14 n. Chr.", HistoricalDate(14).format())
        assertEquals("218–201 v. Chr.", YearRange(-218, -201).format())
        assertEquals("27 v. Chr.–14 n. Chr.", YearRange(-27, 14).format())
    }

    @Test fun `ungültige Tage`() {
        assertFalse(HistoricalDate(1804, 2, 30).isValid)
        assertFalse(HistoricalDate(1804, null, 3).isValid)
    }

    @Test fun `Jahre in der Suche`() {
        assertEquals(YearRange(-216, -216), YearParser.find("216 v. Chr.")?.range)
        assertEquals(YearRange(-216, -216), YearParser.find("schlacht 216 v.chr")?.range)
        assertEquals(YearRange(-218, -201), YearParser.find("218 bis 201 v. Chr.")?.range)
        assertEquals(YearRange(-218, -201), YearParser.find("218–201 v. Chr.")?.range)
        assertEquals(YearRange(-27, 14), YearParser.find("27 v. Chr. bis 14 n. Chr.")?.range)
        assertEquals(YearRange(1804, 1804), YearParser.find("Kaiser 1804")?.range)
        assertNull(YearParser.find("Artikel 67"))
        assertEquals(-218, YearParser.parseSingle("218 v. Chr."))
        assertEquals(-218, YearParser.parseSingle("-218"))
        assertNull(YearParser.parseSingle("0"))
        assertNull(YearParser.parseSingle("abc"))
    }
}
