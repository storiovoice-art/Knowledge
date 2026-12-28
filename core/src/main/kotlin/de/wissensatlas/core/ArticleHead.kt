package de.wissensatlas.core

/** Kopfdaten eines Artikels: alles, was Listen, Filter und Rangfolge brauchen. */
data class ArticleHead(
    val id: String,
    val title: String,
    val question: String,
    val teaser: String,
    val type: ArticleType,
    val subject: String,
    val subtopics: List<String>,
    val aliases: List<String>,
    val tags: List<String>,
    val facets: Map<String, List<String>>,
    val periods: List<Period>,
    val readingMinutes: Int,
    val revision: Int = 1,
) {
    fun values(field: String): List<String> = when (field) {
        FilterFields.SUBJECT -> listOf(subject)
        FilterFields.SUBTOPIC -> subtopics
        FilterFields.TYPE -> listOf(type.name)
        else -> facets[field].orEmpty()
    }

    val shortestSpan: Int get() = periods.minOfOrNull { it.range.span } ?: Int.MAX_VALUE
}

fun Article.toHead() = ArticleHead(
    id = id,
    title = title,
    question = question,
    teaser = summary.joinToString(" ") { RichText.plain(it.text) },
    type = type,
    subject = subject,
    subtopics = subtopics,
    aliases = aliases,
    tags = tags,
    facets = facets,
    periods = periods,
    readingMinutes = readingMinutes(),
    revision = revision,
)

object FilterFields {
    const val SUBJECT = "fach"
    const val SUBTOPIC = "unterthema"
    const val TYPE = "typ"
    val BUILT_IN = listOf(SUBJECT, SUBTOPIC, TYPE)
}
