package de.wissensatlas.core.net

import de.wissensatlas.core.TestContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDate

/** Fragt den echten Dienst ab. Läuft nur mit -PechteDienste, damit der Build nicht von fremden Servern abhängt. */
class LiveServiceTest {
    @Test fun `Weltbank liefert einen datierten Jahreswert`() = runBlocking {
        assumeTrue(System.getProperty("wissensatlas.echteDienste") == "true")
        val series = TestContent.start.articles.single { it.id == "inflation" }.dataSeries.single()
        val result = WorldBankClient(HttpFetcher()).latest(series)
        println("Weltbank: $result")
        assertTrue("$result", result is ObservationResult.Success)
        val value = (result as ObservationResult.Success).observation
        assertEquals("DEU", value.country)
        assertTrue(value.year in LocalDate.now().year - 3..LocalDate.now().year)
    }
}
