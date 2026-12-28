package de.wissensatlas.tools

import de.wissensatlas.core.ChannelManifest
import de.wissensatlas.core.Checksums
import de.wissensatlas.core.ContentJson
import de.wissensatlas.core.ContentPackage
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.ImportPlan
import de.wissensatlas.core.InstalledArticle
import de.wissensatlas.core.InstalledContent
import de.wissensatlas.core.PackageReader
import de.wissensatlas.core.SUPPORTED_SCHEMA_VERSION
import de.wissensatlas.core.fingerprint
import de.wissensatlas.core.wordCount
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.system.exitProcess

private const val USAGE = """Wissensatlas-Werkzeug

  pruefen <paket.json> [--auf <basis.json> ...]   Paket prüfen; --auf nennt Pakete, die schon installiert sind
  pruefen-alles <content-ordner>                  Startbestand, Updates und Ausbaupakete prüfen
  paket <entwurf.json> <zielordner> [--auf ...]   geprüftes Paket und Manifest für einen Artikelkanal erzeugen
"""

fun main(args: Array<String>) {
    System.setOut(java.io.PrintStream(java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8"))
    val ok = when (args.firstOrNull()) {
        "pruefen" -> args.size >= 2 && check(File(args[1]), installedFrom(bases(args))) != null
        "pruefen-alles" -> args.size == 2 && checkAll(File(args[1]))
        "paket" -> args.size >= 3 && build(File(args[1]), File(args[2]), installedFrom(bases(args)))
        else -> { println(USAGE); false }
    }
    if (!ok) exitProcess(1)
}

private fun bases(args: Array<String>): List<File> =
    args.dropWhile { it != "--auf" }.drop(1).map(::File)

private fun installedFrom(files: List<File>): InstalledContent =
    files.fold(InstalledContent()) { state, file ->
        check(file, state)?.let { state.plus(it) } ?: error("Basis ${file.name} ist ungültig")
    }

private fun check(file: File, installed: InstalledContent): ImportPlan? =
    when (val result = PackageReader.check(file.readBytes(), installed)) {
        is ImportCheck.Accepted -> result.plan.also {
            println(
                "OK      ${file.name}: ${it.content.packageId} v${it.content.contentVersion}, " +
                    "${it.added.size} neu, ${it.changed.size} geändert, ${it.removed.size} entfernt, " +
                    "${it.content.sources.size} Quellen, ${it.content.articles.sumOf { a -> a.wordCount() }} Wörter",
            )
        }
        is ImportCheck.Rejected -> {
            println("FEHLER  ${file.name}: ${result.reason.message}")
            result.problems.forEach { println("        - $it") }
            null
        }
    }

private fun InstalledContent.plus(plan: ImportPlan): InstalledContent {
    val c = plan.content
    val current = plan.added + plan.changed
    return copy(
        packageVersions = packageVersions + (c.packageId to c.contentVersion),
        articles = articles - plan.removed.map { it.id }.toSet() +
            current.associate { it.id to InstalledArticle(it.revision, it.fingerprint()) },
        removed = removed - current.map { it.id }.toSet() + plan.removed.associate { it.id to it.revision },
        sourceIds = sourceIds + c.sources.map { it.id },
        subjects = subjects + c.subjects.associate { s ->
            s.id to subjects[s.id].orEmpty() + s.subtopics.map { it.id }
        },
        facetIds = facetIds + c.facets.map { it.id },
    )
}

/** Jedes Zusatzpaket muss für sich allein auf den Startbestand passen, die Reihenfolge darf keine Rolle spielen. */
private fun checkAll(content: File): Boolean {
    val start = File(content, "start/wissensatlas-start.json")
    val base = check(start, InstalledContent())?.let { InstalledContent().plus(it) } ?: return false
    val extra = listOf("updates", "pakete").flatMap { dir ->
        File(content, dir).walkTopDown().filter { it.isFile && it.extension == "json" && !it.name.startsWith("manifest") }
    }.sortedBy { it.name }
    return extra.map { check(it, base) != null }.all { it }
}

private fun build(draft: File, target: File, installed: InstalledContent): Boolean {
    val plan = check(draft, installed) ?: return false
    val content: ContentPackage = plan.content
    val bytes = ContentJson.encodeToString(ContentPackage.serializer(), content).toByteArray()
    target.mkdirs()
    val name = "${content.packageId}-v${content.contentVersion}.json"
    File(target, name).writeBytes(bytes)
    val manifest = ChannelManifest(
        schemaVersion = SUPPORTED_SCHEMA_VERSION,
        packageId = content.packageId,
        contentVersion = content.contentVersion,
        packagePath = name,
        sizeBytes = bytes.size.toLong(),
        sha256 = Checksums.sha256(bytes),
        title = content.title,
    )
    val pretty = Json { prettyPrint = true }
    File(target, "manifest.json").writeText(pretty.encodeToString(ChannelManifest.serializer(), manifest) + "\n")
    println("Erzeugt ${File(target, name).path} und manifest.json. Veröffentlicht wurde nichts.")
    return true
}
