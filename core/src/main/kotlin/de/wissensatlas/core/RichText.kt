package de.wissensatlas.core

/** Zerlegt Absatztext in reinen Text und Begriffslinks der Form `[[artikel-id|Text]]`. */
object RichText {
    private val LINK = Regex("\\[\\[([a-z0-9-]+)\\|([^\\[\\]|]+)]]")

    sealed interface Span {
        val text: String
    }

    data class Plain(override val text: String) : Span
    data class TermLink(val articleId: String, override val text: String) : Span

    fun parse(raw: String): List<Span> {
        val spans = mutableListOf<Span>()
        var position = 0
        for (match in LINK.findAll(raw)) {
            if (match.range.first > position) spans += Plain(raw.substring(position, match.range.first))
            spans += TermLink(match.groupValues[1], match.groupValues[2])
            position = match.range.last + 1
        }
        if (position < raw.length) spans += Plain(raw.substring(position))
        return spans
    }

    fun plain(raw: String): String = parse(raw).joinToString("") { it.text }

    fun linkedIds(raw: String): List<String> = parse(raw).filterIsInstance<TermLink>().map { it.articleId }

    /** Übrig gebliebene Klammern deuten auf einen kaputten Link hin. */
    fun hasBrokenLink(raw: String): Boolean = plain(raw).let { "[[" in it || "]]" in it }
}

private val EraSuffix = Regex("""(?:(\d) )?\b([vn])\. Chr\.""")

/** Hält „218 v. Chr.“ auf einer Zeile zusammen. Nur für die Anzeige, nicht für Suche oder Speicherung. */
fun String.keepEraTogether(): String =
    replace(EraSuffix) { m -> (m.groupValues[1].takeIf(String::isNotEmpty)?.plus("\u00A0") ?: "") + "${m.groupValues[2]}.\u00A0Chr." }
