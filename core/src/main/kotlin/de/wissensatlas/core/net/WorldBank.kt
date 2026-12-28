package de.wissensatlas.core.net

import de.wissensatlas.core.DataSeriesRef
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.LocalDate

/** Ein datierter Jahreswert. Fehlende Werte werden nie als null oder 0 dargestellt. */
data class Observation(val indicator: String, val country: String, val year: Int, val value: Double)

sealed interface ObservationResult {
    data class Success(val observation: Observation) : ObservationResult
    /** Der Dienst antwortet gültig, führt aber keinen Wert. */
    data object NoValue : ObservationResult
    data class Failed(val message: String, val retryable: Boolean) : ObservationResult
}

class WorldBankClient(
    private val http: HttpFetcher,
    private val baseUrl: String = "https://api.worldbank.org",
) {
    suspend fun latest(series: DataSeriesRef): ObservationResult {
        if (series.provider != PROVIDER || !INDICATOR.matches(series.indicator) || !COUNTRY.matches(series.country)) {
            return ObservationResult.Failed("Diese Datenreihe wird von der App nicht unterstützt.", false)
        }
        val url = "$baseUrl/v2/country/${series.country}/indicator/${series.indicator}?format=json&mrnev=1"
        return when (val r = http.get(url, MAX_BYTES)) {
            is FetchResult.Success -> parse(r.bytes.toString(Charsets.UTF_8), series.country, series.indicator)
            is FetchResult.Failure -> ObservationResult.Failed(r.kind.message, r.kind.retryable)
            FetchResult.NotModified -> invalid()
        }
    }

    companion object {
        const val PROVIDER = "worldbank"
        private const val MAX_BYTES = 256L * 1024
        private val INDICATOR = Regex("[A-Z0-9]+(\\.[A-Z0-9]+)+")
        private val COUNTRY = Regex("[A-Z]{3}")

        private fun invalid() = ObservationResult.Failed(FailureKind.INVALID_DATA.message, false)

        /** Erwartet `[Kopfdaten, [Werte…]]` und prüft Land, Kennzahl, Jahr und Zahl. */
        fun parse(
            text: String,
            country: String,
            indicator: String,
            currentYear: Int = LocalDate.now().year,
        ): ObservationResult {
            val root = try { Json.parseToJsonElement(text) } catch (_: IllegalArgumentException) { return invalid() }
            val rows = when (val second = (root as? JsonArray)?.getOrNull(1)) {
                null -> return invalid()
                is JsonNull -> return ObservationResult.NoValue
                is JsonArray -> second
                else -> return invalid()
            }
            var best: Observation? = null
            for (element in rows) {
                val row = element as? JsonObject ?: return invalid()
                fun string(key: String) = (row[key] as? JsonPrimitive)?.contentOrNull
                val rowIndicator = ((row["indicator"] as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull
                if (string("countryiso3code") != country || rowIndicator != indicator) return invalid()
                val year = string("date")?.takeIf { Regex("\\d{4}").matches(it) }?.toInt() ?: return invalid()
                if (year !in 1900..currentYear) return invalid()
                val raw = row["value"]
                if (raw == null || raw is JsonNull) continue
                val value = (raw as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: return invalid()
                if (!value.isFinite()) return invalid()
                if (best == null || year > best.year) best = Observation(indicator, country, year, value)
            }
            return best?.let { ObservationResult.Success(it) } ?: ObservationResult.NoValue
        }
    }
}
