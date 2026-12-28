package de.wissensatlas.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageReaderTest {
    private val installed = TestContent.installed
    private fun rejected(bytes: ByteArray, state: InstalledContent = installed, m: ChannelManifest? = null) =
        PackageReader.check(bytes, state, m) as ImportCheck.Rejected

    private fun accepted(content: ContentPackage, state: InstalledContent = installed) =
        (PackageReader.check(TestContent.encode(content), state) as ImportCheck.Accepted).plan

    private fun update(vararg articles: Article, version: Int = 1, id: String = "test") =
        ContentPackage(1, id, version, "Test", articles = articles.toList())

    private val hannibal = TestContent.start.articles.single { it.id == "hannibal" }

    @Test fun `Beispiel-Update ändert genau einen Artikel`() {
        val plan = (PackageReader.check(TestContent.updateBytes, installed) as ImportCheck.Accepted).plan
        assertEquals(listOf("inflation"), plan.changed.map { it.id })
        assertTrue(plan.added.isEmpty() && plan.removed.isEmpty())
    }

    @Test fun `fehlerhaftes Paket nennt alle Fehlerarten`() {
        val result = rejected(TestContent.brokenBytes)
        assertEquals(ImportCheck.Reason.INVALID, result.reason)
        val text = result.problems.joinToString("\n")
        listOf("GIBTSNICHT", "kein-artikel", "HTML oder Skript", "Jahr null", "doppelt").forEach {
            assertTrue("$it fehlt in:\n$text", it in text)
        }
    }

    @Test fun `gleiche oder ältere Paketversion wird abgelehnt`() {
        assertEquals(ImportCheck.Reason.OUTDATED, rejected(TestContent.startBytes).reason)
        val newer = installed.copy(packageVersions = mapOf("test" to 5))
        assertEquals(ImportCheck.Reason.OUTDATED, rejected(TestContent.encode(update(version = 4)), newer).reason)
    }

    @Test fun `neueres Schema wird erkannt, auch mit unbekannten Feldern`() {
        val v2 = """{"schemaVersion":2,"packageId":"x","neu":{"a":1}}""".toByteArray()
        assertEquals(ImportCheck.Reason.NEWER_SCHEMA, rejected(v2).reason)
    }

    @Test fun `unlesbare und abgeschnittene Dateien`() {
        listOf("", "kein json", "[]", "{}", "{\"schemaVersion\":\"x\"}", "{\"schemaVersion\":{}}").forEach {
            assertEquals(it, ImportCheck.Reason.UNREADABLE, rejected(it.toByteArray()).reason)
        }
        val cut = TestContent.updateBytes.copyOf(TestContent.updateBytes.size / 2)
        assertEquals(ImportCheck.Reason.UNREADABLE, rejected(cut).reason)
    }

    @Test fun `Prüfsumme und Größe`() {
        val bytes = TestContent.updateBytes
        val good = ChannelManifest(1, "beispiel-update", 1, "p.json", bytes.size.toLong(), Checksums.sha256(bytes))
        assertTrue(PackageReader.check(bytes, installed, good) is ImportCheck.Accepted)
        assertEquals(ImportCheck.Reason.CHECKSUM, rejected(bytes, m = good.copy(sha256 = "00")).reason)
        assertEquals(ImportCheck.Reason.CHECKSUM, rejected(bytes, m = good.copy(sizeBytes = 3)).reason)
        assertEquals(ImportCheck.Reason.INVALID, rejected(bytes, m = good.copy(contentVersion = 9)).reason)
        assertEquals(ImportCheck.Reason.TOO_LARGE, rejected(ByteArray(PackageReader.MAX_PACKAGE_BYTES + 1)).reason)
    }

    @Test fun `neuere lokale Fassung bleibt erhalten`() {
        val state = installed.copy(articles = installed.articles + ("hannibal" to InstalledArticle(7, "x")))
        assertEquals(listOf("hannibal"), accepted(update(hannibal.copy(revision = 3)), state).keptNewer.map { it.id })
    }

    @Test fun `geänderter Inhalt ohne höhere Fassung ist ein Fehler`() {
        val result = rejected(TestContent.encode(update(hannibal.copy(title = "Anders"))))
        assertTrue(result.problems.any { "revision" in it })
    }

    @Test fun `entfernte Artikel kehren nur mit höherer Fassung zurück`() {
        val state = installed.copy(articles = installed.articles - "hannibal", removed = mapOf("hannibal" to 4))
        val old = hannibal.copy(revision = 4)
        assertEquals(1, accepted(update(old), state).keptNewer.size)
        assertEquals(1, accepted(update(old.copy(revision = 5)), state).added.size)
    }

    @Test fun `Entfernen braucht eine höhere Fassung und einen Grund`() {
        val content = update().copy(removedArticles = listOf(RemovedArticle("ambivalent", 2, "Zusammengelegt", "eventually")))
        assertEquals(listOf("ambivalent"), accepted(content).removed.map { it.id })
        val broken = content.copy(removedArticles = listOf(RemovedArticle("ambivalent", 2, "", "gibt-es-nicht")))
        assertEquals(2, rejected(TestContent.encode(broken)).problems.size)
    }

    @Test fun `Startseiten und unsichere Adressen gelten nicht als Beleg`() {
        assertTrue(PackageValidator.checkUrl("https://www.duden.de/") != null)
        assertTrue(PackageValidator.checkUrl("http://www.duden.de/x") != null)
        assertTrue(PackageValidator.checkUrl("javascript:alert(1)") != null)
        assertEquals(null, PackageValidator.checkUrl("https://www.duden.de/rechtschreibung/ambivalent"))
    }

    @Test fun `Absatz ohne Beleg wird abgelehnt`() {
        val noSource = hannibal.copy(revision = 2, summary = hannibal.summary.map { it.copy(sources = emptyList()) })
        assertTrue(rejected(TestContent.encode(update(noSource))).problems.any { "kein Beleg" in it })
    }
}
