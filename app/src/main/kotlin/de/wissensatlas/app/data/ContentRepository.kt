package de.wissensatlas.app.data

import androidx.room.withTransaction
import de.wissensatlas.core.Article
import de.wissensatlas.core.ArticleHead
import de.wissensatlas.core.ChannelManifest
import de.wissensatlas.core.Comparison
import de.wissensatlas.core.ContentJson
import de.wissensatlas.core.FacetDefinition
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.ImportPlan
import de.wissensatlas.core.InstalledArticle
import de.wissensatlas.core.InstalledContent
import de.wissensatlas.core.PackageReader
import de.wissensatlas.core.SearchEngine
import de.wissensatlas.core.Source
import de.wissensatlas.core.Subject
import de.wissensatlas.core.TextFold
import de.wissensatlas.core.Timeline
import de.wissensatlas.core.fingerprint
import de.wissensatlas.core.plainText
import de.wissensatlas.core.toHead
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Unveränderliche Momentaufnahme des Wissensbestands. */
data class ContentState(
    val loaded: Boolean = false,
    val articles: Map<String, Article> = emptyMap(),
    val heads: List<ArticleHead> = emptyList(),
    val changes: Map<String, ArticleChange> = emptyMap(),
    val removed: Map<String, RemovedArticleRow> = emptyMap(),
    val sources: Map<String, Source> = emptyMap(),
    val subjects: List<Subject> = emptyList(),
    val facets: List<FacetDefinition> = emptyList(),
    val comparisons: List<Comparison> = emptyList(),
    val timelines: List<Timeline> = emptyList(),
) {
    private val headsById = heads.associateBy { it.id }
    private val subjectsById = subjects.associateBy { it.id }
    private val subtopicTitles = subjects.flatMap { it.subtopics }.associate { it.id to it.title }

    fun head(id: String) = headsById[id]
    fun subjectTitle(id: String) = subjectsById[id]?.title ?: id
    fun subtopicTitle(id: String) = subtopicTitles[id] ?: id
    fun comparisonsOf(articleId: String) =
        comparisons.filter { it.left.articleId == articleId || it.right.articleId == articleId }
    fun timelinesOf(articleId: String) = timelines.filter { t -> t.events.any { it.articleId == articleId } }
}

data class ArticleChange(val at: Long, val isNew: Boolean, val note: String?)

enum class ImportOrigin(val key: String, val label: String) {
    APP("app", "mit der App geliefert"),
    FILE("datei", "aus Datei"),
    CHANNEL("kanal", "aus dem Artikelkanal"),
}

class ContentRepository(
    private val db: ContentDatabase,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val dao = db.content()
    private val importing = Mutex()

    /** Alle Tabellen werden in einer Transaktion gelesen, damit nie ein Artikel ohne seine Quellen erscheint. */
    val state: StateFlow<ContentState> =
        db.invalidationTracker.createFlow("article", "source", "document", "removed_article").conflate()
            .map { db.withTransaction { build(dao.articlesNow(), dao.sourcesNow(), dao.documentsNow(), dao.removedNow()) } }
            .flowOn(dispatcher).stateIn(scope, SharingStarted.Eagerly, ContentState())

    val packages = dao.packages()
    val changeLog = dao.changes()
    val search = SearchEngine { expression -> dao.match(expression).toSet() }

    /** Prüfung und Schreiben laufen in derselben Transaktion: ganz oder gar nicht. */
    suspend fun import(bytes: ByteArray, origin: ImportOrigin, manifest: ChannelManifest? = null): ImportCheck =
        importing.withLock {
            withContext(dispatcher) {
                db.withTransaction {
                    val packages = dao.packagesNow()
                    val check = PackageReader.check(bytes, installed(packages), manifest)
                    if (check is ImportCheck.Accepted) {
                        write(check.plan, origin, firstInstall = packages.isEmpty())
                    }
                    check
                }
            }
        }

    suspend fun packageVersion(id: String): Int? = dao.packagesNow().firstOrNull { it.id == id }?.version

    private suspend fun installed(packages: List<PackageRow>) = InstalledContent(
        packageVersions = packages.associate { it.id to it.version },
        articles = dao.articlesNow().associate { it.id to InstalledArticle(it.revision, it.fingerprint) },
        removed = dao.removedNow().associate { it.id to it.revision },
        sourceIds = dao.sourceIds().toSet(),
        subjects = dao.documentsNow(JsonRow.SUBJECT).map { decodeSubject(it) }
            .associate { s -> s.id to s.subtopics.map { it.id }.toSet() },
        facetIds = dao.documentsNow(JsonRow.FACET).map { it.id }.toSet(),
    )

    private suspend fun write(plan: ImportPlan, origin: ImportOrigin, firstInstall: Boolean) {
        val content = plan.content
        val at = now()
        val titles = dao.articlesNow().associate { it.id to it.title }
        val added = plan.added.map { it.id }.toSet()
        val written = plan.added + plan.changed
        val removedIds = plan.removed.map { it.id }

        dao.putDocuments(
            content.subjects.map { JsonRow(JsonRow.SUBJECT, it.id, encode(mergeSubject(it))) } +
                content.facets.map {
                    JsonRow(JsonRow.FACET, it.id, ContentJson.encodeToString(FacetDefinition.serializer(), it))
                } +
                content.comparisons.map {
                    JsonRow(JsonRow.COMPARISON, it.id, ContentJson.encodeToString(Comparison.serializer(), it))
                } +
                content.timelines.map {
                    JsonRow(JsonRow.TIMELINE, it.id, ContentJson.encodeToString(Timeline.serializer(), it))
                },
        )
        dao.putSources(
            content.sources.map {
                SourceRow(it.id, it.organization, it.title, it.url, ContentJson.encodeToString(Source.serializer(), it))
            },
        )
        dao.putArticles(
            written.map {
                ArticleRow(
                    id = it.id,
                    revision = it.revision,
                    title = it.title,
                    subject = it.subject,
                    json = ContentJson.encodeToString(Article.serializer(), it),
                    fingerprint = it.fingerprint(),
                    packageId = content.packageId,
                    changedAt = if (firstInstall) null else at,
                    isNew = it.id in added,
                )
            },
        )
        dao.deleteFts(written.map { it.id } + removedIds)
        dao.putFts(written.map(::ftsRow))
        dao.deleteRemoved(written.map { it.id })
        dao.deleteArticles(removedIds)
        dao.putRemoved(
            plan.removed.map { RemovedArticleRow(it.id, it.revision, titles[it.id] ?: it.id, it.reason, it.replacedBy, at) },
        )
        dao.putPackage(PackageRow(content.packageId, content.contentVersion, content.title, at, origin.key))
        val lines = plan.added.map { "Neu: ${it.title}" } +
            plan.changed.map { "Geändert: ${it.title}" + (it.changeNote?.let { n -> ". $n" } ?: "") } +
            plan.removed.map { "Entfernt: ${titles[it.id] ?: it.id}. ${it.reason}" } +
            plan.keptNewer.map { "Beibehalten, da lokal neuer: ${it.title}" }
        dao.addChange(
            ChangeRow(
                at = at, packageTitle = content.title, packageId = content.packageId, version = content.contentVersion,
                origin = origin.label,
                summary = if (firstInstall) "${plan.added.size} Artikel als Grundbestand" else lines.joinToString("\n"),
            ),
        )
    }

    /** Ein Zusatzpaket darf Unterthemen ergänzen, ohne vorhandene zu verdrängen. */
    private suspend fun mergeSubject(new: Subject): Subject {
        val old = dao.documentsNow(JsonRow.SUBJECT).firstOrNull { it.id == new.id }?.let(::decodeSubject) ?: return new
        val ids = new.subtopics.map { it.id }.toSet()
        return new.copy(subtopics = (new.subtopics + old.subtopics.filterNot { it.id in ids }).sortedBy { it.order })
    }

    private fun ftsRow(article: Article) = ArticleFts(
        articleId = article.id,
        title = TextFold.indexText(article.title),
        alias = TextFold.indexText((article.aliases + article.tags).joinToString(" ")),
        body = TextFold.indexText(
            (listOf(article.question) + article.sections.map { it.heading } + article.plainText() +
                article.facets.values.flatten()).joinToString(" "),
        ),
    )

    private fun build(
        articles: List<ArticleRow>,
        sources: List<SourceRow>,
        documents: List<JsonRow>,
        removed: List<RemovedArticleRow>,
    ): ContentState {
        val decoded = articles.map { it to ContentJson.decodeFromString(Article.serializer(), it.json) }
        fun <T> documents(kind: String, decode: (String) -> T) = documents.filter { it.kind == kind }.map { decode(it.json) }
        return ContentState(
            loaded = articles.isNotEmpty(),
            articles = decoded.associate { it.second.id to it.second },
            heads = decoded.map { it.second.toHead() }.sortedBy { TextFold.key(it.title) },
            changes = decoded.mapNotNull { (row, article) ->
                row.changedAt?.let { row.id to ArticleChange(it, row.isNew, article.changeNote) }
            }.toMap(),
            removed = removed.associateBy { it.id },
            sources = sources.associate { it.id to ContentJson.decodeFromString(Source.serializer(), it.json) },
            subjects = documents.filter { it.kind == JsonRow.SUBJECT }.map(::decodeSubject).sortedBy { it.order },
            facets = documents(JsonRow.FACET) { ContentJson.decodeFromString(FacetDefinition.serializer(), it) }
                .sortedBy { it.order },
            comparisons = documents(JsonRow.COMPARISON) { ContentJson.decodeFromString(Comparison.serializer(), it) }
                .sortedBy { it.title },
            timelines = documents(JsonRow.TIMELINE) { ContentJson.decodeFromString(Timeline.serializer(), it) }
                .sortedBy { it.title },
        )
    }

    private fun encode(subject: Subject) = ContentJson.encodeToString(Subject.serializer(), subject)
    private fun decodeSubject(row: JsonRow) = ContentJson.decodeFromString(Subject.serializer(), row.json)
}
