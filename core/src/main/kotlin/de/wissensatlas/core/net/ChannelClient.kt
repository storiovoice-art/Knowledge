package de.wissensatlas.core.net

import de.wissensatlas.core.ChannelManifest
import de.wissensatlas.core.PackageReader
import de.wissensatlas.core.SUPPORTED_SCHEMA_VERSION
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface ChannelResult {
    data object UpToDate : ChannelResult
    data class Update(
        val manifest: ChannelManifest,
        val bytes: ByteArray,
        val etag: String?,
        val lastModified: String?,
    ) : ChannelResult
    data class Failed(val message: String, val retryable: Boolean, val retryAfterSeconds: Long? = null) : ChannelResult
}

/** Holt Manifest und Paket eines vom Nutzer eingerichteten Kanals. Geschrieben wird hier nichts. */
class ChannelClient(private val http: HttpFetcher) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun check(
        manifestUrl: String,
        etag: String?,
        lastModified: String?,
        installedVersion: (packageId: String) -> Int?,
    ): ChannelResult {
        val base = manifestUrl.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return failed(FailureKind.INSECURE)
        val response = when (val r = http.get(manifestUrl, MAX_MANIFEST_BYTES, etag, lastModified)) {
            is FetchResult.NotModified -> return ChannelResult.UpToDate
            is FetchResult.Failure -> return r.toChannel()
            is FetchResult.Success -> r
        }
        val manifest = try {
            json.decodeFromString(ChannelManifest.serializer(), response.bytes.toString(Charsets.UTF_8))
        } catch (_: IllegalArgumentException) {
            return ChannelResult.Failed("Das Manifest des Kanals ist nicht lesbar.", retryable = false)
        }
        if (manifest.schemaVersion > SUPPORTED_SCHEMA_VERSION) {
            return ChannelResult.Failed("Der Kanal verwendet ein neueres Format. Dafür ist eine neuere App nötig.", false)
        }
        val current = installedVersion(manifest.packageId)
        if (current != null && manifest.contentVersion <= current) return ChannelResult.UpToDate
        if (manifest.sizeBytes !in 1..PackageReader.MAX_PACKAGE_BYTES.toLong()) return failed(FailureKind.TOO_LARGE)
        if ("://" in manifest.packagePath || manifest.packagePath.startsWith("//")) return failed(FailureKind.REDIRECT)
        val packageUrl = base.resolve(manifest.packagePath)
        if (packageUrl == null || !HttpFetcher.sameOrigin(base, packageUrl)) return failed(FailureKind.REDIRECT)

        return when (val r = http.get(packageUrl.toString(), manifest.sizeBytes)) {
            is FetchResult.Success -> ChannelResult.Update(manifest, r.bytes, response.etag, response.lastModified)
            is FetchResult.Failure -> r.toChannel()
            is FetchResult.NotModified -> failed(FailureKind.INVALID_DATA)
        }
    }

    private fun failed(kind: FailureKind) = ChannelResult.Failed(kind.message, kind.retryable)
    private fun FetchResult.Failure.toChannel() = ChannelResult.Failed(kind.message, kind.retryable, retryAfterSeconds)

    private companion object {
        const val MAX_MANIFEST_BYTES = 64L * 1024
    }
}
