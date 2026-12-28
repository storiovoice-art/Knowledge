package de.wissensatlas.core

import kotlinx.serialization.Serializable

/** Felder werden mit UND verknüpft, mehrere Werte eines Felds mit ODER. Zeiträume müssen sich überlappen. */
@Serializable
data class ArticleFilter(
    val selected: Map<String, Set<String>> = emptyMap(),
    val years: YearRange? = null,
) {
    val isEmpty: Boolean get() = selected.values.all { it.isEmpty() } && years == null
    val activeCount: Int get() = selected.values.sumOf { it.size } + if (years != null) 1 else 0

    fun toggle(field: String, value: String): ArticleFilter {
        val current = selected[field].orEmpty()
        val next = if (value in current) current - value else current + value
        return copy(selected = if (next.isEmpty()) selected - field else selected + (field to next))
    }

    fun without(field: String): ArticleFilter = copy(selected = selected - field)

    fun matches(head: ArticleHead): Boolean = matchesExcept(head, null)

    /** Prüfung ohne ein bestimmtes Feld; Grundlage für die Trefferzahlen der Filterwerte. */
    fun matchesExcept(head: ArticleHead, ignoredField: String?): Boolean =
        selected.all { (field, wanted) ->
            field == ignoredField || wanted.isEmpty() || head.values(field).any { it in wanted }
        } && (years == null || head.periods.any { it.range.overlaps(years) })
}

data class FilterOption(val value: String, val count: Int, val selected: Boolean)

data class FilterGroup(val field: String, val options: List<FilterOption>)

/** Vorschlag bei null Treffern: Welche einzelne Lockerung führt zu wie vielen Treffern? */
data class Relaxation(val kind: Kind, val field: String?, val filter: ArticleFilter, val dropsText: Boolean, val count: Int) {
    enum class Kind { FIELD, YEARS, TEXT }
}

object Filters {
    /** Nur Werte mit Treffern unter den übrigen Filtern; ausgewählte Werte bleiben immer sichtbar. */
    fun groups(candidates: List<ArticleHead>, filter: ArticleFilter, fields: List<String>): List<FilterGroup> =
        fields.mapNotNull { field ->
            val wanted = filter.selected[field].orEmpty()
            val counts = candidates.filter { filter.matchesExcept(it, field) }
                .flatMap { it.values(field).distinct() }
                .groupingBy { it }.eachCount()
            val options = (counts.keys + wanted).map { FilterOption(it, counts[it] ?: 0, it in wanted) }
                .sortedWith(compareByDescending<FilterOption> { it.count }.thenBy { TextFold.key(it.value) })
            if (options.isEmpty()) null else FilterGroup(field, options)
        }

    fun relaxations(
        textMatches: List<ArticleHead>,
        all: List<ArticleHead>,
        filter: ArticleFilter,
        hasText: Boolean,
    ): List<Relaxation> {
        val result = mutableListOf<Relaxation>()
        for (field in filter.selected.keys) {
            val relaxed = filter.without(field)
            result += Relaxation(Relaxation.Kind.FIELD, field, relaxed, false, textMatches.count(relaxed::matches))
        }
        if (filter.years != null) {
            val relaxed = filter.copy(years = null)
            result += Relaxation(Relaxation.Kind.YEARS, null, relaxed, false, textMatches.count(relaxed::matches))
        }
        if (hasText && !filter.isEmpty) {
            result += Relaxation(Relaxation.Kind.TEXT, null, filter, true, all.count(filter::matches))
        }
        return result.filter { it.count > 0 }.sortedByDescending { it.count }
    }
}
