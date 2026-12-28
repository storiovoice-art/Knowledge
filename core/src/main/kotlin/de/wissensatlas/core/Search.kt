package de.wissensatlas.core

data class SearchResult(
    val hits: List<ArticleHead>,
    /** Treffer der Texteingabe vor dem Filtern, Grundlage der Filterzahlen. */
    val textMatches: List<ArticleHead>,
    /** Aus der Eingabe erkannter Zeitraum, z. B. bei „216 v. Chr.“. */
    val recognisedYears: YearRange?,
    /** Gesetzt, wenn statt der Eingabe die korrigierte Schreibweise gesucht wurde. */
    val correction: Correction?,
    val relaxations: List<Relaxation>,
) {
    data class Correction(val original: String, val corrected: String)
}

/**
 * Verbindet Volltexttreffer (aus SQLite FTS) mit Rangfolge, Zeitangaben, Filtern und Korrektur.
 * [fullText] liefert zu einem FTS-Ausdruck die IDs der passenden Artikel.
 */
class SearchEngine(private val fullText: suspend (String) -> Set<String>) {

    suspend fun search(
        heads: List<ArticleHead>,
        query: String,
        filter: ArticleFilter,
        allowCorrection: Boolean = true,
    ): SearchResult {
        val trimmed = query.trim()
        var matches = match(heads, trimmed)
        var correction: SearchResult.Correction? = null
        if (matches.isEmpty() && allowCorrection && trimmed.isNotEmpty()) {
            Spelling.correct(trimmed, heads)?.let { corrected ->
                val better = match(heads, corrected)
                if (better.isNotEmpty()) {
                    matches = better
                    correction = SearchResult.Correction(trimmed, corrected)
                }
            }
        }
        val hits = matches.filter(filter::matches)
        return SearchResult(
            hits = hits,
            textMatches = matches,
            recognisedYears = YearParser.find(trimmed)?.range,
            correction = correction,
            relaxations = if (hits.isEmpty()) {
                Filters.relaxations(matches, heads, filter, trimmed.isNotEmpty())
            } else {
                emptyList()
            },
        )
    }

    private suspend fun match(heads: List<ArticleHead>, query: String): List<ArticleHead> {
        if (query.isBlank()) return heads.sortedBy { TextFold.key(it.title) }
        val years = YearParser.find(query)
        val text = if (years != null) query.replace(years.matched, " ") else query
        val inPeriod =
            if (years == null) heads else heads.filter { h -> h.periods.any { it.range.overlaps(years.range) } }
        val expression = TextFold.ftsMatch(text)
        if (expression == null) {
            if (years == null) return emptyList()
            // Reine Jahressuche: Was am engsten auf den Zeitraum passt, steht oben.
            return inPeriod.sortedWith(compareBy({ it.shortestSpan }, { TextFold.key(it.title) }))
        }
        val ids = fullText(expression)
        return inPeriod
            .map { it to Ranking.score(it, text, it.id in ids) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<ArticleHead, Int>> { it.second }.thenBy { TextFold.key(it.first.title) })
            .map { it.first }
    }
}

object Ranking {
    /** Exakte Titel und Aliasnamen vor Wortanfängen, diese vor reinen Texttreffern. 0 = kein Treffer. */
    fun score(head: ArticleHead, query: String, inFullText: Boolean): Int {
        val q = TextFold.key(query)
        if (q.isEmpty()) return 0
        val title = TextFold.key(head.title)
        val aliases = head.aliases.map(TextFold::key)
        val words = q.split(' ')
        fun allPrefix(target: String): Boolean {
            val tokens = target.split(' ')
            return words.all { w -> tokens.any { it.startsWith(w) } }
        }
        return when {
            title == q -> 1000
            q in aliases -> 900
            title.startsWith(q) -> 800
            aliases.any { it.startsWith(q) } -> 700
            allPrefix(title) -> 600
            aliases.any(::allPrefix) -> 500
            allPrefix(TextFold.key(head.question)) && inFullText -> 300
            // Wortteile wie „votum“ in „Misstrauensvotum“.
            q.length >= 4 && (q in title || aliases.any { q in it }) -> 200
            inFullText -> 100
            else -> 0
        }
    }
}

/** Vorschlag für vertippte Suchwörter anhand der vorhandenen Titel, Aliasnamen und Schlagwörter. */
object Spelling {
    fun correct(query: String, heads: List<ArticleHead>): String? {
        val vocabulary = LinkedHashMap<String, String>()
        for (head in heads) {
            for (name in listOf(head.title) + head.aliases + head.tags) {
                name.split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 4 }
                    .forEach { vocabulary.putIfAbsent(TextFold.fold(it), it) }
            }
        }
        var changed = false
        val words = query.trim().split(Regex("\\s+")).map { word ->
            val folded = TextFold.fold(word)
            if (folded.length < 4 || vocabulary.keys.any { it.startsWith(folded) }) return@map word
            val limit = if (folded.length >= 8) 2 else 1
            val best = vocabulary.entries
                .map { it to distance(folded, it.key, limit) }
                .filter { it.second <= limit }
                .minWithOrNull(compareBy({ it.second }, { it.first.key }))
                ?: return@map word
            changed = true
            best.first.value
        }
        return if (changed) words.joinToString(" ") else null
    }

    /** Damerau-Levenshtein (benachbarte Vertauschung zählt einmal), bricht oberhalb von [limit] ab. */
    fun distance(a: String, b: String, limit: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        var beforePrevious = IntArray(b.length + 1)
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    current[j] = minOf(current[j], beforePrevious[j - 2] + 1)
                }
            }
            if (current.min() > limit) return limit + 1
            beforePrevious = previous
            previous = current
        }
        return previous[b.length]
    }
}
