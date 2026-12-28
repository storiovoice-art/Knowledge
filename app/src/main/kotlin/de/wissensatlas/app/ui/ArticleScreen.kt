package de.wissensatlas.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.wissensatlas.app.AppContainer
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ContentState
import de.wissensatlas.app.data.ObservationRow
import de.wissensatlas.app.data.ReadingRow
import de.wissensatlas.core.Article
import de.wissensatlas.core.DataSeriesRef
import de.wissensatlas.core.Paragraph
import de.wissensatlas.core.readingMinutes
import de.wissensatlas.core.sourceIds
import de.wissensatlas.core.keepEraTogether
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

class ArticleViewModel(private val container: AppContainer, val id: String, resume: Boolean) : ViewModel() {
    private val dao = container.personal.dao

    /** Startposition; null, solange sie noch gelesen wird. */
    val start = MutableStateFlow<ReadingRow?>(null)

    data class Personal(
        val bookmarked: Boolean = false,
        val refresh: Boolean = false,
        val note: String? = null,
        val collections: List<CollectionChoice> = emptyList(),
    )

    data class CollectionChoice(val id: Long, val name: String, val contains: Boolean)

    val personal = combine(dao.bookmarks(), dao.refresh(), dao.notes(), dao.collections(), dao.items()) { b, r, n, c, i ->
        val containing = i.filter { it.articleId == id }.map { it.collectionId }.toSet()
        Personal(
            bookmarked = b.any { it.articleId == id },
            refresh = r.any { it.articleId == id },
            note = n.firstOrNull { it.articleId == id }?.text,
            collections = c.map { CollectionChoice(it.id, it.name, it.id in containing) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Personal())

    private val title get() = container.content.state.value.head(id)?.title ?: id

    init {
        viewModelScope.launch {
            val saved = if (resume) dao.readingOf(id) else null
            if (id in container.content.state.value.articles) container.personal.opened(id, title)
            start.value = saved ?: ReadingRow(id, title, 0)
        }
    }

    /** Läuft im App-Bereich weiter, damit die Lesestelle auch beim Verlassen gesichert wird. */
    fun savePosition(index: Int, offset: Int, finished: Boolean) {
        container.scope.launch { dao.savePosition(id, index, offset, finished) }
    }

    fun setBookmark(on: Boolean) = viewModelScope.launch { container.personal.setBookmark(id, title, on) }
    fun setRefresh(on: Boolean) = viewModelScope.launch { container.personal.setRefresh(id, title, on) }
    fun saveNote(text: String) = viewModelScope.launch { container.personal.saveNote(id, title, text) }
    fun setInCollection(collection: Long, on: Boolean) =
        viewModelScope.launch { container.personal.setInCollection(collection, id, title, on) }

    fun addToNewCollection(name: String) = viewModelScope.launch {
        container.personal.createCollection(name)?.let { container.personal.setInCollection(it, id, title, true) }
    }
}

@Composable
fun ArticleScreen(id: String, resume: Boolean, nav: AppNav) {
    val content = LocalContent.current
    val article = content.articles[id]
    if (article == null) {
        MissingArticle(id, content, nav)
        return
    }
    val model = appViewModel { c, _ -> ArticleViewModel(c, id, resume) }
    val start by model.start.collectAsStateWithLifecycle()
    val personal by model.personal.collectAsStateWithLifecycle()
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var termId by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf<ArticleSheet?>(null) }

    DetailScaffold(
        title = article.title,
        onBack = nav.back,
        actions = {
            AppIconButton(R.drawable.ic_textsize, "Darstellung anpassen", { sheet = ArticleSheet.READING })
            AppIconButton(
                if (personal.bookmarked) R.drawable.ic_bookmark_fill else R.drawable.ic_bookmark,
                if (personal.bookmarked) "Von der Merkliste nehmen" else "Merken",
                { model.setBookmark(!personal.bookmarked) },
            )
        },
    ) {
        start?.let { from ->
            // Beim Zurückkehren stellt rememberLazyListState die gespeicherte Stelle selbst wieder her.
            val list = rememberLazyListState(from.itemIndex, from.itemOffset)
            RememberPosition(list, model)
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(bottom = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                articleItems(
                    article, content, personal, nav,
                    onSource = { sourceId = it }, onTerm = { termId = it }, onSheet = { sheet = it }, model = model,
                )
            }
        }
    }

    sourceId?.let { SourceSheet(it) { sourceId = null } }
    termId?.let { TermSheet(it, onOpen = { termId = null; nav.article(it, false) }) { termId = null } }
    when (sheet) {
        ArticleSheet.READING -> BottomSheet({ sheet = null }) { ReadingSettings() }
        ArticleSheet.COLLECTIONS -> CollectionSheet(personal.collections, model) { sheet = null }
        ArticleSheet.NOTE -> NoteSheet(personal.note.orEmpty(), { model.saveNote(it); sheet = null }) { sheet = null }
        null -> Unit
    }
}

enum class ArticleSheet { READING, COLLECTIONS, NOTE }

@OptIn(FlowPreview::class)
@Composable
private fun RememberPosition(list: LazyListState, model: ArticleViewModel) {
    fun save() {
        val info = list.layoutInfo
        if (info.totalItemsCount == 0) return
        val finished = info.visibleItemsInfo.any { it.key == KEY_END }
        model.savePosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, finished)
    }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.debounce(600).collect { save() }
    }
    LifecycleResumeEffect(list) { onPauseOrDispose { save() } }
}

private const val KEY_END = "lesetipps"

private fun LazyListScope.articleItems(
    article: Article,
    content: ContentState,
    personal: ArticleViewModel.Personal,
    nav: AppNav,
    onSource: (String) -> Unit,
    onTerm: (String) -> Unit,
    onSheet: (ArticleSheet) -> Unit,
    model: ArticleViewModel,
) {
    item("kopf") {
        PageColumn {
            Text(
                content.subjectTitle(article.subject) + " · " + article.title,
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Fach öffnen") {
                    nav.topics(TopicsRoute(subject = article.subject))
                }.padding(vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary,
            )
            Text(article.question, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            val period = article.periods.firstOrNull()
            MutedText(
                listOfNotNull(
                    "${article.readingMinutes()} Min. Lesezeit",
                    period?.let { it.format() + if (it.label.isBlank()) "" else " (${it.label})" },
                ).joinToString(" · ").keepEraTogether(),
                Modifier.padding(top = 10.dp),
            )
            period?.uncertainty?.let { MutedText(it, Modifier.padding(top = 4.dp)) }
            if (article.isOutdated()) {
                Text(
                    "Diese Angaben galten bis ${formatIsoDate(article.validUntil!!)} und können überholt sein.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
    article.summary.forEachIndexed { i, paragraph ->
        item("kern-$i") { PageColumn(Modifier.padding(top = 16.dp)) { ParagraphView(paragraph, 20, onTerm, onSource) } }
    }
    item("aktionen") { PageColumn { Actions(article, content, personal, nav, onSheet, model) } }
    article.sections.forEachIndexed { index, section ->
        item("titel-${section.id}") {
            PageColumn {
                if (index == 0 || article.sections[index - 1].depth != section.depth) {
                    Text(
                        section.depth.label, Modifier.padding(top = 28.dp),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Text(
                    section.heading, Modifier.padding(top = 8.dp, bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
        section.paragraphs.forEachIndexed { i, paragraph ->
            item("${section.id}-$i") { PageColumn(Modifier.padding(top = 8.dp)) { ParagraphView(paragraph, 18, onTerm, onSource) } }
        }
    }
    article.dataSeries.forEach { series ->
        item("daten-${series.indicator}-${series.country}") { PageColumn { DataSeriesView(series) } }
    }
    item(KEY_END) {
        PageColumn {
            val related = article.related.mapNotNull { r -> content.head(r.articleId)?.let { it to r.reason } }
            if (related.isNotEmpty()) {
                SectionTitle("Von hier aus weiter")
                related.forEach { (head, reason) -> NavigationRow(head.title, { nav.article(head.id, false) }, detail = reason) }
            }
        }
    }
    item("quellen") {
        PageColumn {
            SectionTitle("Quellen")
            article.sourceIds().forEach { id ->
                val source = content.sources[id]
                NavigationRow(
                    source?.title ?: "Quelle $id", { onSource(id) },
                    detail = source?.let { "${it.organization}, ${languageName(it.language)} [$id]" },
                )
            }
            Provenance(article)
        }
    }
}

private fun Article.isOutdated() = validUntil?.let { LocalDate.parse(it) < LocalDate.now() } == true

@Composable
private fun ParagraphView(paragraph: Paragraph, size: Int, onTerm: (String) -> Unit, onSource: (String) -> Unit) {
    paragraph.kind.label?.let {
        MutedText(it, Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelMedium)
    }
    RichParagraph(paragraph.text, LocalReadingStyle.current.body(size), onTerm, lead = paragraph.lead)
    SourceRefs(paragraph.sources, onSource)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    article: Article,
    content: ContentState,
    personal: ArticleViewModel.Personal,
    nav: AppNav,
    onSheet: (ArticleSheet) -> Unit,
    model: ArticleViewModel,
) {
    Hairline(Modifier.padding(top = 4.dp))
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        content.comparisonsOf(article.id).forEach {
            Action(R.drawable.ic_compare, "Vergleichen") { nav.comparison(it.id) }
        }
        content.timelinesOf(article.id).forEach {
            Action(R.drawable.ic_timeline, "Zeitleiste") { nav.timeline(it.id) }
        }
        Action(if (personal.bookmarked) R.drawable.ic_bookmark_fill else R.drawable.ic_bookmark, "Merken", personal.bookmarked) {
            model.setBookmark(!personal.bookmarked)
        }
        Action(R.drawable.ic_collection, "Sammlung", personal.collections.any { it.contains }) { onSheet(ArticleSheet.COLLECTIONS) }
        Action(if (personal.refresh) R.drawable.ic_review_fill else R.drawable.ic_review, "Später auffrischen", personal.refresh) {
            model.setRefresh(!personal.refresh)
        }
        Action(R.drawable.ic_note, "Notiz", personal.note != null) { onSheet(ArticleSheet.NOTE) }
    }
    Hairline()
    personal.note?.let {
        Column(Modifier.padding(top = 12.dp)) {
            MutedText("Deine Notiz", style = MaterialTheme.typography.labelMedium)
            Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Action(@DrawableRes icon: Int, label: String, active: Boolean? = null, onClick: () -> Unit) {
    TextButton(
        onClick,
        Modifier.heightIn(min = 48.dp).then(
            if (active == null) Modifier else Modifier.semantics { stateDescription = if (active) "aktiv" else "nicht aktiv" },
        ),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
        Text(label, Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun Provenance(article: Article) {
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LabeledLine("Herkunft", article.origin)
        article.contentAsOf?.let { LabeledLine("Stand des Inhalts", formatIsoDate(it)) }
        val review = article.review
        if (review != null) {
            LabeledLine("Abgleich mit den Quellen", "${formatIsoDate(review.date)}, ${review.method}")
        } else {
            LabeledLine("Abgleich mit den Quellen", "steht noch aus")
        }
        LabeledLine("Fassung", "${article.revision}")
    }
}

@Composable
private fun DataSeriesView(series: DataSeriesRef) {
    val sync = LocalContainer.current.dataSeries
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val row by remember(series) { sync.observe(series).map<ObservationRow?, ObservationRow?> { it } }
        .collectAsStateWithLifecycle(null)
    var open by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth().padding(top = 28.dp)) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(open, role = Role.Button) { open = it }
                .semantics { stateDescription = if (open) "ausgeklappt" else "eingeklappt" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Echte Daten: ${series.countryLabel}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(if (open) "Schließen" else "Anzeigen", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        if (open) {
            row?.let { value ->
                MutedText("Letzter verfügbarer Jahreswert")
                Text(
                    "${NumberFormat.getNumberInstance(Locale.GERMANY).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }
                        .format(value.value)} ${series.unit}",
                    style = MaterialTheme.typography.displayMedium,
                )
                Text("${series.countryLabel}, Jahr ${value.year}", style = MaterialTheme.typography.titleSmall)
                MutedText("Abgerufen am ${formatDate(value.fetchedAt)}", Modifier.padding(top = 4.dp))
            } ?: Text("Noch kein Wert gespeichert. Der Abruf benötigt eine Verbindung.", style = MaterialTheme.typography.bodyMedium)
            problem?.let {
                Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            MutedText("${series.label}. ${series.caveat}", Modifier.padding(top = 8.dp))
            MutedText("${series.sourceNote}. Lizenz ${series.license}.", Modifier.padding(top = 4.dp))
            Row {
                TextButton(
                    {
                        busy = true
                        scope.launch {
                            val outcome = sync.refresh(series)
                            problem = if (outcome.ok) null else outcome.message
                            busy = false
                        }
                    },
                    Modifier.heightIn(min = 48.dp), enabled = !busy, contentPadding = PaddingValues(end = 16.dp),
                ) { Text(if (busy) "Wird abgerufen" else if (row == null) "Wert abrufen" else "Aktualisieren") }
                TextButton({ context.openUrl(series.pageUrl) }, Modifier.heightIn(min = 48.dp)) { Text("Reihe ansehen") }
                TextButton({ context.openUrl(series.licenseUrl) }, Modifier.heightIn(min = 48.dp)) { Text("Lizenz") }
            }
        }
        Hairline()
    }
}

@Composable
private fun CollectionSheet(choices: List<ArticleViewModel.CollectionChoice>, model: ArticleViewModel, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    BottomSheet(onDismiss) {
        Text("In Sammlung aufnehmen", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        choices.forEach { choice ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(choice.contains, role = Role.Checkbox) { model.setInCollection(choice.id, it) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(choice.contains, onCheckedChange = null, Modifier.padding(end = 12.dp))
                Text(choice.name, style = MaterialTheme.typography.bodyLarge)
            }
        }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Neue Sammlung") }, singleLine = true)
        Button({ model.addToNewCollection(name); name = "" }, Modifier.padding(top = 12.dp).heightIn(min = 48.dp), enabled = name.isNotBlank()) {
            Text("Anlegen und aufnehmen")
        }
    }
}

@Composable
private fun NoteSheet(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    BottomSheet(onDismiss) {
        Text("Notiz", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        MutedText("Bleibt auf diesem Gerät. Eine leere Notiz wird gelöscht.", Modifier.padding(top = 4.dp))
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 12.dp), minLines = 4, label = { Text("Text") })
        Button({ onSave(text) }, Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) { Text("Sichern") }
    }
}

@Composable
private fun MissingArticle(id: String, content: ContentState, nav: AppNav) {
    val removed = content.removed[id]
    DetailScaffold(removed?.title ?: "Artikel nicht vorhanden", nav.back) {
        PageColumn {
            EmptyState(
                "Dieser Artikel ist nicht mehr im Bestand",
                removed?.let { "Entfernt am ${formatDate(it.removedAt)}. Grund: ${it.reason}" }
                    ?: "Er gehört vielleicht zu einem Paket, das auf diesem Gerät nicht installiert ist.",
            ) {
                removed?.replacedBy?.let(content::head)?.let { head ->
                    NavigationRow(head.title, { nav.article(head.id, false) }, detail = "Nachfolger dieses Artikels")
                }
            }
        }
    }
}
