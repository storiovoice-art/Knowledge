package de.wissensatlas.core

import kotlinx.serialization.Serializable

/**
 * Historisches Datum. [year] ist negativ für Jahre v. Chr. (-216 = 216 v. Chr.).
 * Ein Jahr null gibt es nicht; der Prüfer weist es zurück.
 */
@Serializable
data class HistoricalDate(
    val year: Int,
    val month: Int? = null,
    val day: Int? = null,
    val circa: Boolean = false,
) : Comparable<HistoricalDate> {

    val isValid: Boolean
        get() = year != 0 &&
            (month == null || month in 1..12) &&
            (day == null || (month != null && day in 1..DAYS[month - 1]))

    /** Lückenlose Zählung: 1 v. Chr. → 0, 2 v. Chr. → -1. Nur für Rechnung und Sortierung. */
    val ordinalYear: Int get() = toOrdinal(year)

    override fun compareTo(other: HistoricalDate): Int =
        compareValuesBy(this, other, { it.ordinalYear }, { it.month ?: 0 }, { it.day ?: 0 })

    fun format(withEra: Boolean = true): String {
        val y = if (withEra) formatYear(year) else kotlin.math.abs(year).toString()
        val base = when {
            month != null && day != null -> "$day. ${MONTHS[month - 1]} $y"
            month != null -> "${MONTHS[month - 1]} $y"
            else -> y
        }
        return if (circa) "um $base" else base
    }

    companion object {
        private val DAYS = intArrayOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        private val MONTHS = listOf(
            "Januar", "Februar", "März", "April", "Mai", "Juni",
            "Juli", "August", "September", "Oktober", "November", "Dezember",
        )

        fun toOrdinal(year: Int): Int = if (year < 0) year + 1 else year

        fun formatYear(year: Int): String = when {
            year < 0 -> "${-year} v. Chr."
            year < 1000 -> "$year n. Chr."
            else -> year.toString()
        }
    }
}

/** Zeitraum mit eigener Bedeutung, etwa „Wirken“ oder „Regierungszeit“. */
@Serializable
data class Period(
    val start: HistoricalDate,
    val end: HistoricalDate,
    val label: String = "",
    /** Begründung, falls die Datierung unsicher oder umstritten ist. */
    val uncertainty: String? = null,
) {
    fun format(): String = when {
        start == end -> start.format()
        start.year < 0 && end.year < 0 -> "${start.format(withEra = false)}–${end.format()}"
        else -> "${start.format()}–${end.format()}"
    }

    val range: YearRange get() = YearRange(start.year, end.year)
}

/** Jahresbereich, Grenzen eingeschlossen. */
@Serializable
data class YearRange(val from: Int, val to: Int) {
    private val low get() = minOf(HistoricalDate.toOrdinal(from), HistoricalDate.toOrdinal(to))
    private val high get() = maxOf(HistoricalDate.toOrdinal(from), HistoricalDate.toOrdinal(to))

    val span: Int get() = high - low

    fun overlaps(other: YearRange): Boolean = low <= other.high && other.low <= high

    fun format(): String = when {
        from == to -> HistoricalDate.formatYear(from)
        from < 0 && to < 0 -> "${-from}–${HistoricalDate.formatYear(to)}"
        else -> "${HistoricalDate.formatYear(from)}–${HistoricalDate.formatYear(to)}"
    }
}

/** Erkennt Jahresangaben in Suchtexten. */
object YearParser {
    private const val ERA = "(v\\.?\\s*(?:chr\\.?|u\\.?\\s*z\\.?)|n\\.?\\s*(?:chr\\.?|u\\.?\\s*z\\.?)|bce?|ce|ad)"
    private val RANGE = Regex(
        "\\b(\\d{1,4})\\s*$ERA?\\s*(?:-|–|—|bis)\\s*(\\d{1,4})(?:\\s*$ERA)?(?![\\p{L}\\d])",
        RegexOption.IGNORE_CASE,
    )
    private val SINGLE_ERA = Regex("\\b(\\d{1,4})\\s*$ERA(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    private val SINGLE_PLAIN = Regex("(?<![\\p{L}\\d])([1-9]\\d{2,3})(?![\\p{L}\\d])")

    data class Found(val range: YearRange, val matched: String)

    fun find(text: String): Found? {
        RANGE.find(text)?.let { m ->
            val era1 = m.groupValues[2]
            val era2 = m.groupValues[4]
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[3].toInt()
            // „218–201 v. Chr.“: Die Angabe am Ende gilt für beide Jahre.
            val from = signed(a, era1.ifEmpty { if (isBc(era2) && a >= b) era2 else "" })
            val to = signed(b, era2)
            if (from != 0 && to != 0) return Found(YearRange(from, to), m.value)
        }
        SINGLE_ERA.find(text)?.let { m ->
            val year = signed(m.groupValues[1].toInt(), m.groupValues[2])
            if (year != 0) return Found(YearRange(year, year), m.value)
        }
        SINGLE_PLAIN.find(text)?.let { m ->
            val year = m.groupValues[1].toInt()
            return Found(YearRange(year, year), m.value)
        }
        return null
    }

    /** Eingabefeld im Filter: „218 v. Chr.“, „-218“ oder „1804“. */
    fun parseSingle(text: String): Int? {
        val t = text.trim()
        Regex("^-\\s*(\\d{1,4})$").find(t)?.let { return (-it.groupValues[1].toInt()).takeIf { y -> y != 0 } }
        Regex("^(\\d{1,4})\\s*$ERA?$", RegexOption.IGNORE_CASE).find(t)?.let {
            return signed(it.groupValues[1].toInt(), it.groupValues[2]).takeIf { y -> y != 0 }
        }
        return null
    }

    private fun isBc(era: String) = era.lowercase().let { it.startsWith("v") || it.startsWith("b") }
    private fun signed(year: Int, era: String) = if (isBc(era)) -year else year
}
