package de.wissensatlas.core

import java.io.File

object TestContent {
    private val dir = File(System.getProperty("wissensatlas.content"))
    fun bytes(path: String): ByteArray = File(dir, path).readBytes()

    val startBytes: ByteArray by lazy { bytes("start/wissensatlas-start.json") }
    val updateBytes: ByteArray by lazy { bytes("updates/beispiel-update.json") }
    val brokenBytes: ByteArray by lazy { javaClass.getResource("/fehlerhaftes-paket.json")!!.readBytes() }

    val start: ContentPackage by lazy {
        (PackageReader.check(startBytes, InstalledContent()) as ImportCheck.Accepted).plan.content
    }
    val heads by lazy { start.articles.map { it.toHead() } }

    /** Zustand nach Einspielen des Startbestands. */
    val installed by lazy {
        InstalledContent(
            packageVersions = mapOf(start.packageId to start.contentVersion),
            articles = start.articles.associate { it.id to InstalledArticle(it.revision, it.fingerprint()) },
            sourceIds = start.sources.map { it.id }.toSet(),
            subjects = start.subjects.associate { s -> s.id to s.subtopics.map { it.id }.toSet() },
            facetIds = start.facets.map { it.id }.toSet(),
        )
    }

    fun encode(content: ContentPackage) =
        ContentJson.encodeToString(ContentPackage.serializer(), content).toByteArray()

    /** Einfache Nachbildung des FTS-Index: jedes Suchwort muss am Anfang eines Indexworts stehen. */
    val engine = SearchEngine { expression ->
        val prefixes = expression.split(' ').map { it.removeSuffix("*") }
        start.articles.filter { a ->
            val index = TextFold.indexText(
                (listOf(a.title, a.question, a.plainText()) + a.aliases + a.tags + a.sections.map { it.heading })
                    .joinToString(" "),
            ).split(' ')
            prefixes.all { p -> index.any { it.startsWith(p) } }
        }.map { it.id }.toSet()
    }
}
