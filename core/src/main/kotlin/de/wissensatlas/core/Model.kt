package de.wissensatlas.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Höchste Schema-Version, die diese App lesen kann. */
const val SUPPORTED_SCHEMA_VERSION = 1

/**
 * Ein Wissenspaket. Pakete sind rein deklarativ und werden als Ganzes geprüft und übernommen.
 * [contentVersion] steigt je [packageId]; [Article.revision] steigt je Artikel.
 */
@Serializable
data class ContentPackage(
    val schemaVersion: Int,
    val packageId: String,
    val contentVersion: Int,
    val title: String,
    val description: String = "",
    val language: String = "de",
    val facets: List<FacetDefinition> = emptyList(),
    val subjects: List<Subject> = emptyList(),
    val sources: List<Source> = emptyList(),
    val articles: List<Article> = emptyList(),
    val comparisons: List<Comparison> = emptyList(),
    val timelines: List<Timeline> = emptyList(),
    val removedArticles: List<RemovedArticle> = emptyList(),
)

/** Beschriftung und Reihenfolge eines Filterfelds. Neue Felder brauchen keine neue App. */
@Serializable
data class FacetDefinition(
    val id: String,
    val label: String,
    val order: Int = 100,
    /** Erläuterung, etwa zur Trennung von heutiger Lage und historischer Zugehörigkeit. */
    val hint: String? = null,
)

@Serializable
data class Subject(
    val id: String,
    val title: String,
    val description: String = "",
    val order: Int = 100,
    val subtopics: List<Subtopic> = emptyList(),
)

@Serializable
data class Subtopic(val id: String, val title: String, val order: Int = 100)

@Serializable
data class Source(
    val id: String,
    val organization: String,
    val title: String,
    val url: String,
    val language: String,
    /** Kurzname für den Verweis unter einem Absatz. */
    val shortLabel: String,
    val author: String? = null,
    val locator: String? = null,
    val published: String? = null,
    val retrieved: String? = null,
)

@Serializable
enum class ArticleType(val label: String, val plural: String) {
    @SerialName("person") PERSON("Person", "Persönlichkeiten"),
    @SerialName("ereignis") EVENT("Ereignis", "Ereignisse"),
    @SerialName("epoche") EPOCH("Epoche", "Epochen"),
    @SerialName("staat") STATE("Staat", "Staaten und Reiche"),
    @SerialName("institution") INSTITUTION("Institution", "Institutionen"),
    @SerialName("verfahren") PROCEDURE("Verfahren", "Verfahren"),
    @SerialName("begriff") CONCEPT("Begriff", "Begriffe"),
    @SerialName("wort") WORD("Wort", "Wörter"),
    @SerialName("stil") STYLE("Stil", "Stile"),
    @SerialName("werk") WORK("Werk", "Werke"),
    @SerialName("prozess") PROCESS("Prozess", "Prozesse"),
    @SerialName("phaenomen") PHENOMENON("Phänomen", "Phänomene"),
}

@Serializable
data class Article(
    val id: String,
    val revision: Int,
    val title: String,
    val question: String,
    val type: ArticleType,
    val subject: String,
    val subtopics: List<String>,
    /** Kernaussage; Absätze dürfen Begriffslinks der Form [[artikel-id|Text]] enthalten. */
    val summary: List<Paragraph>,
    val sections: List<Section> = emptyList(),
    val aliases: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val language: String = "de",
    /** Filterfeld-ID → Werte. */
    val facets: Map<String, List<String>> = emptyMap(),
    val periods: List<Period> = emptyList(),
    val related: List<Related> = emptyList(),
    val dataSeries: List<DataSeriesRef> = emptyList(),
    /** Woher der Text stammt, z. B. „Startbestand“. */
    val origin: String,
    /** Stand des Inhalts, ISO-Datum. Kein Prüfdatum. */
    val contentAsOf: String? = null,
    /** Nur bei tatsächlich erfolgter inhaltlicher Prüfung gesetzt. */
    val review: Review? = null,
    /** Ab diesem Datum gelten veränderliche Angaben als älter. */
    val validUntil: String? = null,
    /** Was sich in dieser Fassung geändert hat. */
    val changeNote: String? = null,
)

@Serializable
data class Review(val date: String, val method: String)

@Serializable
data class Paragraph(
    val text: String,
    val sources: List<String>,
    /** Optionaler vorangestellter Hinweis, etwa „Beispiel“ oder „Deutung“. */
    val lead: String? = null,
    val kind: StatementKind = StatementKind.STATEMENT,
)

@Serializable
enum class StatementKind(val label: String?) {
    @SerialName("aussage") STATEMENT(null),
    @SerialName("beispiel") EXAMPLE("Eigenes Beispiel"),
    @SerialName("deutung") INTERPRETATION("Deutung"),
    @SerialName("schaetzung") ESTIMATE("Schätzung"),
    @SerialName("offen") OPEN_QUESTION("Offene Frage"),
}

@Serializable
enum class Depth(val label: String) {
    @SerialName("zusammenhang") CONTEXT("Zusammenhänge"),
    @SerialName("vertiefung") DEEPER("Vertiefen"),
}

@Serializable
data class Section(
    val id: String,
    val heading: String,
    val depth: Depth,
    val paragraphs: List<Paragraph>,
)

@Serializable
data class Related(val articleId: String, val reason: String)

/** Verweis auf eine datierte Zahlenreihe. Der Wert selbst steht nie im Paket. */
@Serializable
data class DataSeriesRef(
    val provider: String,
    val indicator: String,
    val country: String,
    val countryLabel: String,
    val label: String,
    val unit: String,
    val sourceNote: String,
    val license: String,
    val licenseUrl: String,
    val pageUrl: String,
    val caveat: String,
)

@Serializable
data class RemovedArticle(
    val id: String,
    val revision: Int,
    val reason: String,
    val replacedBy: String? = null,
)

@Serializable
data class Comparison(
    val id: String,
    val title: String,
    val question: String,
    val left: ComparisonSide,
    val right: ComparisonSide,
    val rows: List<ComparisonRow>,
)

@Serializable
data class ComparisonSide(val label: String, val articleId: String? = null)

@Serializable
data class ComparisonRow(val aspect: String, val left: ComparisonCell, val right: ComparisonCell)

@Serializable
data class ComparisonCell(val text: String, val sources: List<String>)

@Serializable
data class Timeline(
    val id: String,
    val title: String,
    val question: String = "",
    val events: List<TimelineEvent>,
)

@Serializable
data class TimelineEvent(
    val date: HistoricalDate,
    val title: String,
    val text: String,
    val sources: List<String>,
    val end: HistoricalDate? = null,
    val articleId: String? = null,
)

/** Kleines Begleitdokument eines Artikelkanals. */
@Serializable
data class ChannelManifest(
    val schemaVersion: Int,
    val packageId: String,
    val contentVersion: Int,
    /** Relativ zur Adresse des Manifests. */
    val packagePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val title: String = "",
)

/** Alle Quellen-IDs eines Artikels in Lesereihenfolge. */
fun Article.sourceIds(): List<String> =
    (summary + sections.flatMap { it.paragraphs }).flatMap { it.sources }.distinct()

fun Article.allParagraphs(): List<Paragraph> = summary + sections.flatMap { it.paragraphs }

fun Article.plainText(): String =
    allParagraphs().joinToString("\n") { listOfNotNull(it.lead, RichText.plain(it.text)).joinToString(" ") }

fun Article.wordCount(): Int =
    (listOf(question, plainText()) + sections.map { it.heading })
        .sumOf { part -> part.split(Regex("\\s+")).count { it.isNotBlank() } }

/** Lesezeit bei rund 200 Wörtern je Minute, aufgerundet. */
fun Article.readingMinutes(): Int = maxOf(1, (wordCount() + 199) / 200)
