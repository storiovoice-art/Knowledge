package de.wissensatlas.core.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

enum class WikiLanguage(val code: String, val label: String) {
    DE("de", "Deutsch"),
    EN("en", "Englisch"),
    ;

    val host get() = "$code.wikipedia.org"
}

data class WikiHit(val language: WikiLanguage, val pageId: Long, val title: String) {
    val url: String get() = WikiLinks.page(language, title)
}

data class WikiPreview(
    val hit: WikiHit,
    /** Erster Absatz der Einleitung, unverändert; null bei Begriffsklärung oder fehlendem Auszug. */
    val excerpt: String?,
    val revisionId: Long?,
) {
    val versionUrl: String? get() = revisionId?.let { WikiLinks.version(hit.language, hit.title, it) }
    val authorsUrl: String get() = WikiLinks.history(hit.language, hit.title)
}

object WikiLinks {
    const val LICENSE_NAME = "CC BY-SA 4.0"
    const val LICENSE_URL = "https://creativecommons.org/licenses/by-sa/4.0/deed.de"

    private fun index(language: WikiLanguage) = "https://${language.host}/w/index.php".toHttpUrl().newBuilder()

    fun page(language: WikiLanguage, title: String): String =
        HttpUrl.Builder().scheme("https").host(language.host)
            .addPathSegment("wiki").addPathSegment(title.replace(' ', '_')).build().toString()

    fun version(language: WikiLanguage, title: String, revision: Long): String =
        index(language).addQueryParameter("title", title).addQueryParameter("oldid", "$revision").build().toString()

    fun history(language: WikiLanguage, title: String): String =
        index(language).addQueryParameter("title", title).addQueryParameter("action", "history").build().toString()

    /** Vorbereitete Suche im Browser; funktioniert ohne API und ohne Kontaktangabe. */
    fun browserSearch(language: WikiLanguage, query: String): String =
        index(language).addQueryParameter("search", query.trim()).build().toString()
}

/** Wikimedia verlangt eine Client-Kennung mit echtem Kontakt. Ohne Kontakt keine API-Anfrage. */
object WikiContact {
    private val EMAIL = Regex("[^\\s@()<>]+@[^\\s@()<>]+\\.[^\\s@()<>]{2,}")
    private val URL = Regex("https://[^\\s()<>]+\\.[^\\s()<>]+")

    fun isValid(contact: String): Boolean =
        contact.trim().let { it.all { c -> c.code in 33..126 } && (EMAIL.matches(it) || URL.matches(it)) }

    fun userAgent(appVersion: String, contact: String): String? =
        if (isValid(contact)) "Wissensatlas/$appVersion (${contact.trim()}) okhttp/4" else null
}

sealed interface WikiResult<out T> {
    data class Success<T>(val value: T) : WikiResult<T>
    data class Failed(val message: String, val retryable: Boolean) : WikiResult<Nothing>
}

class WikipediaClient(
    private val http: HttpFetcher,
    private val apiUrl: (WikiLanguage) -> HttpUrl = { "https://${it.host}/w/api.php".toHttpUrl() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class Cached(val body: String, val storedAt: Long)

    private val cache = object : LinkedHashMap<String, Cached>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>) = size > CACHE_ENTRIES
    }

    suspend fun search(language: WikiLanguage, query: String, userAgent: String): WikiResult<List<WikiHit>> {
        val url = request(language)
            .addQueryParameter("list", "search")
            .addQueryParameter("srsearch", query.trim().take(300))
            .addQueryParameter("srlimit", "15")
            .addQueryParameter("srprop", "")
            .build()
        return load(url, userAgent) { parseSearch(it, language) }
    }

    suspend fun preview(hit: WikiHit, userAgent: String): WikiResult<WikiPreview> {
        val url = request(hit.language)
            .addQueryParameter("prop", "extracts|info|pageprops")
            .addQueryParameter("ppprop", "disambiguation")
            .addQueryParameter("exintro", "1")
            .addQueryParameter("explaintext", "1")
            .addQueryParameter("pageids", "${hit.pageId}")
            .build()
        return load(url, userAgent) { parsePreview(it, hit) }
    }

    private fun request(language: WikiLanguage) = apiUrl(language).newBuilder()
        .addQueryParameter("action", "query")
        .addQueryParameter("format", "json")
        .addQueryParameter("formatversion", "2")
        .addQueryParameter("maxlag", "5")

    private suspend fun <T : Any> load(url: HttpUrl, userAgent: String, parse: (JsonObject) -> T?): WikiResult<T> {
        val key = url.toString()
        val cached = synchronized(cache) { cache[key]?.takeIf { now() - it.storedAt < CACHE_MILLIS } }
        val body = cached?.body ?: when (val r = http.get(key, MAX_BYTES, userAgent = userAgent)) {
            is FetchResult.Success -> r.bytes.toString(Charsets.UTF_8)
            is FetchResult.Failure -> return WikiResult.Failed(r.kind.message, r.kind.retryable)
            FetchResult.NotModified -> return invalid()
        }
        val root = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: return invalid()
        (root["error"] as? JsonObject)?.let { error ->
            val busy = error.string("code") in setOf("maxlag", "ratelimited")
            return WikiResult.Failed(if (busy) FailureKind.RATE_LIMITED.message else FailureKind.REFUSED.message, busy)
        }
        val value = parse(root) ?: return invalid()
        if (cached == null) synchronized(cache) { cache[key] = Cached(body, now()) }
        return WikiResult.Success(value)
    }

    private fun invalid() = WikiResult.Failed(FailureKind.INVALID_DATA.message, false)

    companion object {
        private const val MAX_BYTES = 512L * 1024
        private const val CACHE_ENTRIES = 60
        private const val CACHE_MILLIS = 60 * 60 * 1000L

        private fun JsonElement?.obj() = this as? JsonObject
        private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

        fun parseSearch(root: JsonObject, language: WikiLanguage): List<WikiHit>? {
            val rows = root["query"].obj()?.get("search") as? JsonArray ?: return null
            return rows.mapNotNull { row ->
                val o = row.obj() ?: return@mapNotNull null
                val id = (o["pageid"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                val title = o.string("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                WikiHit(language, id, title)
            }
        }

        /** Nur bei eindeutiger Zuordnung der Seiten-ID wird ein Auszug gezeigt. */
        fun parsePreview(root: JsonObject, hit: WikiHit): WikiPreview? {
            val pages = root["query"].obj()?.get("pages") as? JsonArray ?: return null
            val page = pages.firstOrNull { (it.obj()?.get("pageid") as? JsonPrimitive)?.longOrNull == hit.pageId }.obj()
                ?: return WikiPreview(hit, null, null)
            val title = page.string("title") ?: hit.title
            val ambiguous = page["pageprops"].obj()?.containsKey("disambiguation") == true
            val excerpt = page.string("extract")?.trim()?.split(Regex("\\n+"))
                ?.firstOrNull { it.isNotBlank() }?.trim()?.takeIf { it.length >= 40 && !ambiguous }
            val revision = (page["lastrevid"] as? JsonPrimitive)?.longOrNull
            // Ohne Versionslink ließe sich der Auszug nicht korrekt zuordnen.
            return WikiPreview(hit.copy(title = title), excerpt.takeIf { revision != null }, revision)
        }
    }
}
