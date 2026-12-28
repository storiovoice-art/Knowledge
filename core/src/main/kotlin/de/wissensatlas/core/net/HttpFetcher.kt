package de.wissensatlas.core.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed interface FetchResult {
    data class Success(val bytes: ByteArray, val etag: String?, val lastModified: String?) : FetchResult
    data object NotModified : FetchResult
    data class Failure(val kind: FailureKind, val detail: String = "", val retryAfterSeconds: Long? = null) : FetchResult
}

enum class FailureKind(val message: String, val retryable: Boolean) {
    OFFLINE("Keine Verbindung. Der gespeicherte Stand bleibt erhalten.", true),
    TIMEOUT("Der Dienst hat nicht rechtzeitig geantwortet.", true),
    RATE_LIMITED("Der Dienst nimmt gerade keine weiteren Anfragen an. Bitte später erneut versuchen.", true),
    SERVER("Der Dienst ist vorübergehend gestört.", true),
    NOT_FOUND("Unter dieser Adresse wurde nichts gefunden.", false),
    REFUSED("Der Dienst hat die Anfrage abgelehnt.", false),
    REDIRECT("Die Adresse leitet an eine fremde Stelle weiter und wurde deshalb nicht geöffnet.", false),
    TOO_LARGE("Die Antwort ist zu groß und wurde abgebrochen.", false),
    INSECURE("Nur HTTPS-Adressen sind erlaubt.", false),
    INVALID_DATA("Die Antwort hatte nicht die erwartete Form.", false),
}

/** Schmale HTTP-Schicht: nur HTTPS, feste Herkunft, begrenzte Größe und Zeit. */
class HttpFetcher(
    client: OkHttpClient = OkHttpClient(),
    private val userAgent: String = "Wissensatlas (Android)",
    timeoutSeconds: Long = 30,
) {
    private val client = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .build()

    suspend fun get(
        url: String,
        maxBytes: Long,
        etag: String? = null,
        lastModified: String? = null,
        userAgent: String = this.userAgent,
    ): FetchResult {
        var target = url.toHttpUrlOrNull() ?: return FetchResult.Failure(FailureKind.INSECURE)
        val origin = target
        repeat(MAX_REDIRECTS + 1) {
            if (!target.isHttps) return FetchResult.Failure(FailureKind.INSECURE)
            val request = Request.Builder().url(target).header("User-Agent", userAgent).apply {
                etag?.let { header("If-None-Match", it) }
                lastModified?.let { header("If-Modified-Since", it) }
            }.build()
            when (val step = execute(request, maxBytes)) {
                is Step.Done -> return step.result
                is Step.Redirect -> {
                    val next = step.location?.let(target::resolve)
                    if (next == null || !sameOrigin(origin, next)) return FetchResult.Failure(FailureKind.REDIRECT)
                    target = next
                }
            }
        }
        return FetchResult.Failure(FailureKind.REDIRECT)
    }

    private sealed interface Step {
        data class Done(val result: FetchResult) : Step
        data class Redirect(val location: String?) : Step
    }

    private suspend fun execute(request: Request, maxBytes: Long): Step = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resume(Step.Done(e.toFailure()))
            }

            override fun onResponse(call: Call, response: Response) {
                val step = try {
                    response.use { read(it, maxBytes) }
                } catch (e: IOException) {
                    Step.Done(e.toFailure())
                }
                if (cont.isActive) cont.resume(step)
            }
        })
    }

    private fun read(response: Response, maxBytes: Long): Step {
        val code = response.code
        fun fail(kind: FailureKind) =
            Step.Done(FetchResult.Failure(kind, "HTTP $code", response.header("Retry-After")?.trim()?.toLongOrNull()))
        return when {
            code == 304 -> Step.Done(FetchResult.NotModified)
            code in 300..399 -> Step.Redirect(response.header("Location"))
            code == 429 -> fail(FailureKind.RATE_LIMITED)
            code == 404 || code == 410 -> fail(FailureKind.NOT_FOUND)
            code == 408 || code >= 500 -> fail(FailureKind.SERVER)
            code !in 200..299 -> fail(FailureKind.REFUSED)
            else -> {
                val body = response.body ?: return fail(FailureKind.INVALID_DATA)
                if (body.contentLength() > maxBytes) return fail(FailureKind.TOO_LARGE)
                val sink = Buffer()
                val source = body.source()
                while (true) {
                    val read = source.read(sink, 8192)
                    if (read == -1L) break
                    if (sink.size > maxBytes) return fail(FailureKind.TOO_LARGE)
                }
                Step.Done(
                    FetchResult.Success(sink.readByteArray(), response.header("ETag"), response.header("Last-Modified")),
                )
            }
        }
    }

    private fun IOException.toFailure() = FetchResult.Failure(
        if (this is InterruptedIOException) FailureKind.TIMEOUT else FailureKind.OFFLINE,
        this::class.simpleName.orEmpty(),
    )

    companion object {
        private const val MAX_REDIRECTS = 3
        fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.isHttps && b.isHttps && a.host == b.host && a.port == b.port
    }
}
