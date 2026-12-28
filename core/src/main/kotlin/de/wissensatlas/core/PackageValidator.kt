package de.wissensatlas.core

import java.net.URI
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Formale Prüfung eines Pakets. Sie findet Datenfehler, bestätigt aber keine inhaltliche Aussage.
 */
object PackageValidator {
    private val ID = Regex("[a-z0-9]+(-[a-z0-9]+)*")
    private val SOURCE_ID = Regex("[A-Za-z0-9]+(-[A-Za-z0-9]+)*")
    private val MARKUP = Regex("</?[a-zA-Z][^>]*>|&[a-zA-Z]+;|&#\\d+;|(?i:javascript:)")
    private val CONTROL = Regex("[\\p{Cc}\\u202A-\\u202E\\u2066-\\u2069&&[^\\n\\t]]")
    private const val MAX_PARAGRAPH = 4000

    fun validate(content: ContentPackage, installed: InstalledContent = InstalledContent()): List<String> {
        val problems = mutableListOf<String>()
        fun problem(where: String, what: String) { problems += "$where: $what" }

        fun checkText(where: String, text: String, max: Int = 400, required: Boolean = true) {
            if (required && text.isBlank()) problem(where, "Text fehlt")
            if (text.length > max) problem(where, "Text länger als $max Zeichen")
            if (MARKUP.containsMatchIn(text)) problem(where, "enthält HTML oder Skript")
            if (CONTROL.containsMatchIn(text)) problem(where, "enthält unzulässige Steuerzeichen")
        }

        fun checkDate(where: String, value: String?) {
            if (value == null) return
            try { LocalDate.parse(value) } catch (_: DateTimeParseException) {
                problem(where, "Datum „$value“ ist kein JJJJ-MM-TT")
            }
        }

        fun duplicates(kind: String, ids: List<String>) {
            ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { problem(kind, "ID „$it“ doppelt") }
        }

        if (!ID.matches(content.packageId)) problem("Paket", "ungültige packageId „${content.packageId}“")
        if (content.contentVersion < 1) problem("Paket", "contentVersion muss mindestens 1 sein")
        checkText("Paket", content.title)
        checkText("Paket", content.description, 1000, required = false)

        duplicates("Fächer", content.subjects.map { it.id })
        duplicates("Unterthemen", content.subjects.flatMap { it.subtopics }.map { it.id })
        duplicates("Filterfelder", content.facets.map { it.id })
        duplicates("Quellen", content.sources.map { it.id })
        duplicates("Artikel", content.articles.map { it.id })
        duplicates("Vergleiche", content.comparisons.map { it.id })
        duplicates("Zeitleisten", content.timelines.map { it.id })
        duplicates("Entfernte Artikel", content.removedArticles.map { it.id })

        content.subjects.forEach { s ->
            if (!ID.matches(s.id)) problem("Fach „${s.id}“", "ungültige ID")
            checkText("Fach „${s.id}“", s.title)
            s.subtopics.forEach {
                if (!ID.matches(it.id)) problem("Unterthema „${it.id}“", "ungültige ID")
                checkText("Unterthema „${it.id}“", it.title)
            }
        }
        content.facets.forEach {
            if (!ID.matches(it.id) || it.id in FilterFields.BUILT_IN) problem("Filterfeld „${it.id}“", "ungültige ID")
            checkText("Filterfeld „${it.id}“", it.label)
        }
        content.sources.forEach { s ->
            val where = "Quelle ${s.id}"
            if (!SOURCE_ID.matches(s.id)) problem(where, "ungültige ID")
            listOf(s.organization, s.title, s.shortLabel, s.language).forEach { checkText(where, it) }
            listOfNotNull(s.author, s.locator, s.published).forEach { checkText(where, it) }
            checkDate(where, s.retrieved)
            checkUrl(s.url)?.let { problem(where, it) }
        }

        val removedNow = content.removedArticles.map { it.id }.toSet()
        val articleIds = installed.articles.keys + content.articles.map { it.id } - removedNow
        val sourceIds = installed.sourceIds + content.sources.map { it.id }
        val facetIds = installed.facetIds + content.facets.map { it.id }
        val subjects = installed.subjects.toMutableMap()
        content.subjects.forEach { s ->
            subjects[s.id] = subjects[s.id].orEmpty() + s.subtopics.map { it.id }
        }

        fun checkSources(where: String, ids: List<String>, required: Boolean) {
            if (required && ids.isEmpty()) problem(where, "kein Beleg angegeben")
            ids.filterNot { it in sourceIds }.forEach { problem(where, "Quelle „$it“ fehlt") }
            if (ids.size != ids.toSet().size) problem(where, "Beleg doppelt genannt")
        }

        for (a in content.articles) {
            val where = "Artikel „${a.id}“"
            if (!ID.matches(a.id)) problem(where, "ungültige ID")
            if (a.id in removedNow) problem(where, "zugleich enthalten und entfernt")
            if (a.revision < 1) problem(where, "revision muss mindestens 1 sein")
            checkText(where, a.title, 120)
            checkText(where, a.question, 240)
            checkText(where, a.origin, 200)
            a.changeNote?.let { checkText(where, it) }
            val known = subjects[a.subject]
            if (known == null) {
                problem(where, "Fach „${a.subject}“ fehlt")
            } else {
                if (a.subtopics.isEmpty()) problem(where, "kein Unterthema")
                a.subtopics.filterNot { it in known }.forEach { problem(where, "Unterthema „$it“ gehört nicht zum Fach") }
            }
            if (a.summary.isEmpty()) problem(where, "Kernaussage fehlt")
            duplicates("$where Abschnitte", a.sections.map { it.id })
            a.sections.forEach { s ->
                checkText("$where, Abschnitt ${s.id}", s.heading, 200)
                if (s.paragraphs.isEmpty()) problem("$where, Abschnitt ${s.id}", "leer")
            }
            for ((i, p) in a.allParagraphs().withIndex()) {
                val at = "$where, Absatz ${i + 1}"
                checkText(at, p.text, MAX_PARAGRAPH)
                p.lead?.let { checkText(at, it) }
                checkSources(at, p.sources, required = p.kind != StatementKind.EXAMPLE)
                if (RichText.hasBrokenLink(p.text)) problem(at, "fehlerhafter Begriffslink")
                RichText.linkedIds(p.text).forEach {
                    if (it == a.id) problem(at, "Begriffslink auf sich selbst")
                    if (it !in articleIds) problem(at, "Begriffslink auf unbekannten Artikel „$it“")
                }
            }
            a.facets.forEach { (field, values) ->
                if (field !in facetIds) problem(where, "Filterfeld „$field“ ist nicht beschrieben")
                if (values.isEmpty() || values.any { it.isBlank() }) problem(where, "Filterfeld „$field“ ohne Wert")
                values.forEach { checkText(where, it, 80) }
            }
            (a.aliases + a.tags).forEach { checkText(where, it, 120) }
            a.periods.forEach { checkPeriod(where, it.start, it.end, ::problem) }
            a.related.forEach {
                if (it.articleId == a.id) problem(where, "Lesetipp auf sich selbst")
                if (it.articleId !in articleIds) problem(where, "Lesetipp auf unbekannten Artikel „${it.articleId}“")
                checkText(where, it.reason)
            }
            duplicates("$where Lesetipps", a.related.map { it.articleId })
            a.dataSeries.forEach {
                listOf(it.pageUrl, it.licenseUrl).forEach { u -> checkUrl(u)?.let { p -> problem(where, p) } }
            }
            checkDate(where, a.contentAsOf)
            checkDate(where, a.validUntil)
            checkDate(where, a.review?.date)
            val installedArticle = installed.articles[a.id]
            if (installedArticle != null && installedArticle.revision == a.revision &&
                installedArticle.fingerprint != a.fingerprint()
            ) {
                problem(where, "Inhalt geändert, aber revision ${a.revision} nicht erhöht")
            }
        }

        for (c in content.comparisons) {
            val where = "Vergleich „${c.id}“"
            if (!ID.matches(c.id)) problem(where, "ungültige ID")
            checkText(where, c.title); checkText(where, c.question)
            if (c.rows.isEmpty()) problem(where, "keine Zeilen")
            listOf(c.left, c.right).forEach { side ->
                checkText(where, side.label)
                side.articleId?.let { if (it !in articleIds) problem(where, "Artikel „$it“ fehlt") }
            }
            c.rows.forEach { row ->
                checkText(where, row.aspect)
                listOf(row.left, row.right).forEach {
                    checkText("$where, „${row.aspect}“", it.text, 800)
                    checkSources("$where, „${row.aspect}“", it.sources, required = true)
                }
            }
        }
        for (t in content.timelines) {
            val where = "Zeitleiste „${t.id}“"
            if (!ID.matches(t.id)) problem(where, "ungültige ID")
            checkText(where, t.title)
            if (t.events.isEmpty()) problem(where, "keine Ereignisse")
            t.events.forEach { e ->
                checkPeriod(where, e.date, e.end ?: e.date, ::problem)
                checkText(where, e.title); checkText(where, e.text, 1000)
                checkSources("$where, „${e.title}“", e.sources, required = true)
                e.articleId?.let { if (it !in articleIds) problem(where, "Artikel „$it“ fehlt") }
            }
            if (t.events.zipWithNext().any { (a, b) -> a.date > b.date }) problem(where, "nicht chronologisch geordnet")
        }
        content.removedArticles.forEach { r ->
            checkText("Entfernter Artikel „${r.id}“", r.reason)
            r.replacedBy?.let { if (it !in articleIds) problem("Entfernter Artikel „${r.id}“", "Ersatz „$it“ fehlt") }
        }
        return problems.distinct()
    }

    private fun checkPeriod(where: String, start: HistoricalDate, end: HistoricalDate, problem: (String, String) -> Unit) {
        if (!start.isValid || !end.isValid) problem(where, "ungültiges Datum (ein Jahr null gibt es nicht)")
        else if (start > end && start.ordinalYear != end.ordinalYear) problem(where, "Zeitraum endet vor seinem Beginn")
    }

    /** Verlangt HTTPS und eine konkrete Seite. */
    fun checkUrl(url: String): String? {
        val uri = try { URI(url) } catch (_: Exception) { return "Adresse „$url“ ist ungültig" }
        return when {
            uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null -> "Adresse „$url“ ist keine HTTPS-Adresse"
            uri.path.isNullOrBlank() || uri.path == "/" -> "Adresse „$url“ führt nur auf eine Startseite"
            else -> null
        }
    }
}
