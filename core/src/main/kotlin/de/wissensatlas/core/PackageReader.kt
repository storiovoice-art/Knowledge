package de.wissensatlas.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/** Streng: Unbekannte Felder sind ein Fehler, damit Tippfehler in Paketen auffallen. */
@OptIn(ExperimentalSerializationApi::class)
val ContentJson: Json = Json {
    ignoreUnknownKeys = false
    explicitNulls = false
    encodeDefaults = false
    prettyPrint = false
}

object Checksums {
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

fun Article.fingerprint(): String =
    Checksums.sha256(ContentJson.encodeToString(Article.serializer(), this).toByteArray())

/** Was lokal schon vorhanden ist. Personenbezogene Daten gehören nicht hierher. */
data class InstalledContent(
    val packageVersions: Map<String, Int> = emptyMap(),
    val articles: Map<String, InstalledArticle> = emptyMap(),
    /** Entfernte Artikel mit der Fassung, mit der sie entfernt wurden. */
    val removed: Map<String, Int> = emptyMap(),
    val sourceIds: Set<String> = emptySet(),
    val subjects: Map<String, Set<String>> = emptyMap(),
    val facetIds: Set<String> = emptySet(),
)

data class InstalledArticle(val revision: Int, val fingerprint: String)

data class ImportPlan(
    val content: ContentPackage,
    val added: List<Article>,
    val changed: List<Article>,
    /** Lokal liegt bereits eine neuere Fassung vor. */
    val keptNewer: List<Article>,
    val removed: List<RemovedArticle>,
)

sealed interface ImportCheck {
    data class Accepted(val plan: ImportPlan) : ImportCheck
    data class Rejected(val reason: Reason, val problems: List<String>) : ImportCheck

    enum class Reason(val message: String) {
        TOO_LARGE("Die Datei ist zu groß für ein Wissenspaket."),
        UNREADABLE("Die Datei ist kein lesbares Wissenspaket."),
        NEWER_SCHEMA("Das Paket verwendet ein neueres Format. Dafür ist eine neuere App nötig."),
        UNKNOWN_SCHEMA("Das Paketformat ist unbekannt."),
        CHECKSUM("Die Prüfsumme stimmt nicht. Die Datei ist unvollständig oder verändert."),
        OUTDATED("Dieses Paket ist nicht neuer als der vorhandene Stand."),
        INVALID("Das Paket enthält Fehler und wurde nicht übernommen."),
    }
}

object PackageReader {
    const val MAX_PACKAGE_BYTES = 10 * 1024 * 1024

    fun check(
        bytes: ByteArray,
        installed: InstalledContent,
        manifest: ChannelManifest? = null,
    ): ImportCheck {
        if (bytes.size > MAX_PACKAGE_BYTES) return rejected(ImportCheck.Reason.TOO_LARGE)
        if (manifest != null) {
            if (manifest.sizeBytes != bytes.size.toLong() ||
                !manifest.sha256.equals(Checksums.sha256(bytes), ignoreCase = true)
            ) {
                return rejected(ImportCheck.Reason.CHECKSUM)
            }
        }
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        // Zuerst nur die Schema-Version lesen, sonst scheitert ein neueres Format an unbekannten Feldern.
        val schema = try {
            (ContentJson.parseToJsonElement(text) as? JsonObject)
                ?.get("schemaVersion")?.jsonPrimitive?.intOrNull
        } catch (_: SerializationException) {
            return rejected(ImportCheck.Reason.UNREADABLE)
        } catch (_: IllegalArgumentException) {
            return rejected(ImportCheck.Reason.UNREADABLE)
        } ?: return rejected(ImportCheck.Reason.UNREADABLE, "Die Angabe schemaVersion fehlt.")
        if (schema > SUPPORTED_SCHEMA_VERSION) return rejected(ImportCheck.Reason.NEWER_SCHEMA)
        if (schema < 1) return rejected(ImportCheck.Reason.UNKNOWN_SCHEMA)

        val content = try {
            ContentJson.decodeFromString(ContentPackage.serializer(), text)
        } catch (e: IllegalArgumentException) {
            return rejected(ImportCheck.Reason.UNREADABLE, e.message.orEmpty().lineSequence().first().take(200))
        }
        if (manifest != null &&
            (manifest.packageId != content.packageId || manifest.contentVersion != content.contentVersion)
        ) {
            return rejected(ImportCheck.Reason.INVALID, "Manifest und Paket nennen verschiedene Kennungen oder Versionen.")
        }
        val current = installed.packageVersions[content.packageId]
        if (current != null && content.contentVersion <= current) {
            return rejected(
                ImportCheck.Reason.OUTDATED,
                "Vorhanden ist Version $current, das Paket enthält Version ${content.contentVersion}.",
            )
        }
        val problems = PackageValidator.validate(content, installed)
        if (problems.isNotEmpty()) return ImportCheck.Rejected(ImportCheck.Reason.INVALID, problems)
        return ImportCheck.Accepted(plan(content, installed))
    }

    private fun plan(content: ContentPackage, installed: InstalledContent): ImportPlan {
        val added = mutableListOf<Article>()
        val changed = mutableListOf<Article>()
        val kept = mutableListOf<Article>()
        for (article in content.articles) {
            val existing = installed.articles[article.id]
            val removedAt = installed.removed[article.id]
            when {
                removedAt != null && article.revision <= removedAt -> kept += article
                existing == null -> added += article
                article.revision > existing.revision -> changed += article
                article.revision < existing.revision -> kept += article
                // Gleiche Fassung, gleicher Inhalt: nichts zu tun.
            }
        }
        val removed = content.removedArticles.filter { r ->
            val existing = installed.articles[r.id]
            existing != null && r.revision > existing.revision
        }
        return ImportPlan(content, added, changed, kept, removed)
    }

    private fun rejected(reason: ImportCheck.Reason, vararg problems: String) =
        ImportCheck.Rejected(reason, problems.toList())
}
