package de.wissensatlas.app

import de.wissensatlas.app.data.BookmarkRow
import de.wissensatlas.app.data.ContentRepository
import de.wissensatlas.app.data.ImportOrigin
import de.wissensatlas.app.data.PersonalRepository
import de.wissensatlas.core.ArticleFilter
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.RemovedArticle
import de.wissensatlas.core.sourceIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = PlainApp::class, sdk = [35])
class ContentRepositoryTest {
    private val db = TestSupport.contentDb()
    private val personalDb = TestSupport.personalDb()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val repo = ContentRepository(db, scope)
    private val personal = PersonalRepository(personalDb)

    @Before fun install() = runBlocking {
        assertTrue(repo.import(TestSupport.start, ImportOrigin.APP) is ImportCheck.Accepted)
        repo.state.first { it.loaded }
        Unit
    }

    @After fun close() {
        scope.stopAndWait()
        db.close()
        personalDb.close()
    }

    private suspend fun state(until: (de.wissensatlas.app.data.ContentState) -> Boolean) = repo.state.first(until)

    @Test fun `Grundbestand vollständig, nichts als neu markiert`() {
        val state = repo.state.value
        assertEquals(18, state.heads.size)
        assertEquals(28, state.sources.size)
        assertTrue(state.changes.isEmpty())
        assertEquals(listOf("antike"), state.articles.getValue("hannibal").subtopics)
    }

    @Test fun `SQLite-Volltext findet verlangte Schreibweisen`() = runBlocking {
        mapOf(
            "Hannibal" to "hannibal", "Hannibal Barkas" to "hannibal", "Cannae" to "schlacht-von-cannae",
            "Kannä" to "schlacht-von-cannae", "Napoléon" to "napoleon-bonaparte", "Roemische Republik" to "roemische-republik",
            "Misstrauensvotum" to "konstruktives-misstrauensvotum", "Rom" to "roemische-republik", "Hanibal" to "hannibal",
            "216 v. Chr." to "schlacht-von-cannae", "Belagerungsgerät" to "schlacht-von-cannae",
        ).forEach { (query, id) ->
            assertEquals(query, id, repo.search.search(repo.state.value.heads, query, ArticleFilter()).hits.firstOrNull()?.id)
        }
        listOf("\"", "*", "NEAR/3", "-", "title:x OR", "'; DROP TABLE article; --").forEach {
            repo.search.search(repo.state.value.heads, it, ArticleFilter())
        }
        assertEquals(18, repo.state.value.heads.size)
    }

    @Test fun `gültiges Update ändert einen Artikel, hält das Lesezeichen und erzeugt keine Dublette`() = runBlocking {
        personal.setBookmark("inflation", "Inflation", true)
        val check = repo.import(TestSupport.update, ImportOrigin.FILE) as ImportCheck.Accepted
        assertEquals(1, check.plan.changed.size)
        val state = state { it.articles.getValue("inflation").revision == 2 }
        assertEquals(18, state.heads.size)
        assertNotNull(state.changes["inflation"])
        assertEquals(listOf("inflation"), db.content().match("verketten* OR multipliziert*"))
        assertEquals("inflation", personalDb.personal().bookmarks().first().single().articleId)
        // Dasselbe Paket ein zweites Mal ist kein neuer Stand.
        val again = repo.import(TestSupport.update, ImportOrigin.FILE) as ImportCheck.Rejected
        assertEquals(ImportCheck.Reason.OUTDATED, again.reason)
    }

    @Test fun `fehlerhaftes Update ändert nichts`() = runBlocking {
        val before = db.content().articlesNow()
        val broken = TestSupport.startPackage().articles.first { it.id == "hannibal" }
            .let { a -> a.copy(revision = 2, summary = a.summary.map { it.copy(sources = listOf("X9")) }) }
        assertTrue(repo.import(TestSupport.encode(TestSupport.update(broken)), ImportOrigin.FILE) is ImportCheck.Rejected)
        assertTrue(repo.import("{ kaputt".toByteArray(), ImportOrigin.FILE) is ImportCheck.Rejected)
        assertEquals(before, db.content().articlesNow())
        assertEquals(1, repo.packages.first().size)
    }

    @Test fun `App-Neustart überschreibt keinen neueren Stand`() = runBlocking {
        repo.import(TestSupport.update, ImportOrigin.FILE)
        // Neue App-Fassung mit älterem Inflationsartikel.
        val bundled = TestSupport.startPackage().let { it.copy(contentVersion = it.contentVersion + 1) }
        val check = repo.import(TestSupport.encode(bundled), ImportOrigin.APP) as ImportCheck.Accepted
        assertEquals(listOf("inflation"), check.plan.keptNewer.map { it.id })
        assertEquals(2, state { it.articles.getValue("inflation").revision == 2 }.articles.getValue("inflation").revision)
    }

    @Test fun `entfernter Artikel hinterlässt nachvollziehbaren Hinweis`() = runBlocking {
        personal.setBookmark("eventually", "Eventually", true)
        val start = TestSupport.startPackage()
        val removal = TestSupport.update().copy(
            removedArticles = listOf(RemovedArticle("eventually", 2, "Zusammengelegt", "politics-und-policy")),
        )
        assertTrue(repo.import(TestSupport.encode(removal), ImportOrigin.FILE) is ImportCheck.Accepted)
        val state = state { "eventually" !in it.articles }
        assertEquals(start.articles.size - 1, state.heads.size)
        assertEquals("Eventually", state.removed.getValue("eventually").title)
        assertTrue(db.content().match("eventually*").none { it == "eventually" })
        assertEquals(1, personalDb.personal().bookmarks().first().size)
    }

    @Test fun `Sicherung und Rückspielung persönlicher Daten`() = runBlocking {
        personal.setBookmark("hannibal", "Hannibal", true)
        personal.saveNote("hannibal", "Hannibal", "Karte ansehen")
        val rome = personal.createCollection("Rom")!!
        assertEquals(rome, personal.createCollection(" Rom "))
        personal.setInCollection(rome, "hannibal", "Hannibal", true)
        personal.saveLink("https://de.wikipedia.org/wiki/Rom", "Rom", "Wikipedia (Deutsch)")
        val file = personal.export()

        val otherDb = TestSupport.personalDb()
        val other = PersonalRepository(otherDb)
        otherDb.personal().put(BookmarkRow("claude-monet", "Claude Monet", 1))
        assertEquals(4, other.restore(file).getOrThrow())
        assertEquals(setOf("hannibal", "claude-monet"), otherDb.personal().bookmarks().first().map { it.articleId }.toSet())
        assertEquals("Karte ansehen", otherDb.personal().notes().first().single().text)
        assertEquals("hannibal", otherDb.personal().items().first().single().articleId)
        assertTrue(other.restore("{}").isSuccess)
        assertTrue(other.restore("kaputt").isFailure)
        assertTrue(other.restore("""{"format":"anderes"}""").isFailure)
        otherDb.close()
    }

    @Test fun `Erweiterungspaket ergänzt den Bestand, ist auffindbar und behält Merkliste`() = runBlocking {
        personal.setBookmark("vertrauensfrage", "Vertrauensfrage", true)
        assertTrue(repo.import(TestSupport.expansion, ImportOrigin.FILE) is ImportCheck.Accepted)
        val state = state { it.heads.size > 18 }
        assertEquals(18, state.heads.count { it.id in TestSupport.startPackage().articles.map { a -> a.id } })
        assertEquals("minderheitsregierung", repo.search.search(state.heads, "Minderheitsregierung", ArticleFilter()).hits.first().id)
        // „Rom“ trennt Republik und Kaiserzeit, sobald es beide Einträge gibt.
        val rome = repo.search.search(state.heads, "Rom", ArticleFilter()).hits.take(2).map { it.id }.toSet()
        assertEquals(setOf("roemische-republik", "prinzipat"), rome)
        assertTrue(state.comparisonsOf("koalition").isNotEmpty())
        assertTrue(state.articles.getValue("koalition").summary.first().sources.all { it in state.sources })
        assertEquals(listOf("vertrauensfrage"), personal.dao.bookmarks().first().map { it.articleId })
    }

    @Test fun `Zwischenstände sind nie gemischt`() = runBlocking {
        val seen = java.util.Collections.synchronizedList(mutableListOf<de.wissensatlas.app.data.ContentState>())
        val collector = scope.launch { repo.state.collect { seen += it } }
        repo.import(TestSupport.expansion, ImportOrigin.FILE)
        val removal = TestSupport.update().copy(removedArticles = listOf(RemovedArticle("eventually", 2, "Test")))
        repo.import(TestSupport.encode(removal), ImportOrigin.FILE)
        state { "eventually" !in it.articles }
        collector.cancel()
        seen.toList().forEach { s ->
            assertTrue(s.articles.values.flatMap { it.sourceIds() }.all { it in s.sources })
            assertEquals("eventually" in s.articles, "eventually" !in s.removed)
        }
    }
}
