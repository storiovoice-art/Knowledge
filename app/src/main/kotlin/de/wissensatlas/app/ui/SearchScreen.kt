package de.wissensatlas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ContentRepository
import de.wissensatlas.app.data.ContentState
import de.wissensatlas.core.ArticleFilter
import de.wissensatlas.core.ArticleType
import de.wissensatlas.core.Comparison
import de.wissensatlas.core.FilterFields
import de.wissensatlas.core.FilterGroup
import de.wissensatlas.core.Filters
import de.wissensatlas.core.HistoricalDate
import de.wissensatlas.core.Relaxation
import de.wissensatlas.core.SearchResult
import de.wissensatlas.core.TextFold
import de.wissensatlas.core.Timeline
import de.wissensatlas.core.YearParser
import de.wissensatlas.core.YearRange
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json

/** Eingabe und Filter liegen im SavedStateHandle und überstehen Drehung, Tabwechsel und Prozessende. */
class SearchViewModel(content: ContentRepository, private val saved: SavedStateHandle) : ViewModel() {
    val query = saved.getStateFlow(QUERY, "")
    private val filterJson = saved.getStateFlow(FILTER, "")
    private val literal = saved.getStateFlow(LITERAL, false)
    val filter = filterJson.map(::decode).stateIn(viewModelScope, SharingStarted.Eagerly, decode(filterJson.value))

    data class State(
        val content: ContentState,
        val filter: ArticleFilter,
        val query: String,
        val result: SearchResult,
        val groups: List<FilterGroup>,
        val comparisons: List<Comparison>,
        val timelines: List<Timeline>,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val state = combine(content.state, query, filterJson, literal) { c, q, f, l -> Input(c, q, decode(f), l) }
        .mapLatest { (c, q, f, l) ->
            val result = content.search.search(c.heads, q, f, allowCorrection = !l)
            val fields = listOf(FilterFields.SUBJECT, FilterFields.SUBTOPIC, FilterFields.TYPE) + c.facets.map { it.id }
            val words = TextFold.tokens(result.correction?.corrected ?: q)
            fun matches(text: String) = words.isNotEmpty() && f.isEmpty && TextFold.key(text).let { t ->
                words.all { w -> w in t }
            }
            State(
                c, f, q, result,
                groups = Filters.groups(result.textMatches, f, fields),
                comparisons = c.comparisons.filter { matches("${it.title} ${it.left.label} ${it.right.label}") },
                timelines = c.timelines.filter { t -> matches(t.title + " " + t.events.joinToString(" ") { it.title }) },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setQuery(value: String) {
        saved[LITERAL] = false
        saved[QUERY] = value
    }

    /** Sucht genau die Eingabe, ohne Korrektur. */
    fun searchLiterally() { saved[LITERAL] = true }

    fun setFilter(value: ArticleFilter) { saved[FILTER] = Json.encodeToString(ArticleFilter.serializer(), value) }

    fun relax(relaxation: Relaxation) {
        if (relaxation.dropsText) setQuery("") else setFilter(relaxation.filter)
    }

    fun reset() { setQuery(""); setFilter(ArticleFilter()) }

    private data class Input(val content: ContentState, val query: String, val filter: ArticleFilter, val literal: Boolean)

    private companion object {
        const val QUERY = "query"
        const val FILTER = "filter"
        const val LITERAL = "literal"
        fun decode(json: String) =
            if (json.isEmpty()) ArticleFilter() else Json.decodeFromString(ArticleFilter.serializer(), json)
    }
}

fun ContentState.fieldLabel(field: String): String = when (field) {
    FilterFields.SUBJECT -> "Fach"
    FilterFields.SUBTOPIC -> "Unterthema"
    FilterFields.TYPE -> "Art"
    else -> facets.firstOrNull { it.id == field }?.label ?: field
}

fun ContentState.valueLabel(field: String, value: String): String = when (field) {
    FilterFields.SUBJECT -> subjectTitle(value)
    FilterFields.SUBTOPIC -> subtopicTitle(value)
    FilterFields.TYPE -> ArticleType.entries.firstOrNull { it.name == value }?.label ?: value
    else -> value
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(nav: AppNav, requestFocus: Boolean, onFocused: () -> Unit) {
    val model = appViewModel { c, saved -> SearchViewModel(c.content, saved) }
    val query by model.query.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    var online by rememberSaveable { mutableStateOf(false) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    // Das Textfeld führt seinen eigenen Zustand, damit schnelle Eingaben nicht verloren gehen.
    var text by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) { if (query != text) text = query }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focus.requestFocus()
            onFocused()
        }
    }
    val onlineModel = appViewModel(key = "online") { c, saved -> OnlineViewModel(c, saved) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        state = rememberLazyListState(),
        contentPadding = PaddingValues(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item("eingabe") {
            PageColumn {
                Text("Suche", Modifier.padding(top = 12.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; model.setQuery(it) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Suchbegriff" },
                    placeholder = { Text("Hannibal, Misstrauensvotum, 216 v. Chr.") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    trailingIcon = {
                        if (text.isNotEmpty()) {
                            AppIconButton(R.drawable.ic_close, "Eingabe löschen", { text = ""; model.setQuery("") })
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        keyboard?.hide()
                        if (online) onlineModel.search(text)
                    }),
                )
                ChoiceRow(
                    listOf(false to "Eigene Artikel", true to "Online nachschlagen"), online,
                    Modifier.padding(top = 12.dp),
                ) { online = it }
            }
        }
        if (online) {
            item("online") { PageColumn { OnlineSection(onlineModel, text) { keyboard?.hide() } } }
        } else {
            state?.let { s -> localResults(s, model, nav, onFilter = { showFilter = true }, onOnline = { online = true }) }
        }
    }
    if (showFilter) state?.let { FilterSheet(it, model::setFilter) { showFilter = false } }
}

private fun androidx.compose.foundation.lazy.LazyListScope.localResults(
    state: SearchViewModel.State,
    model: SearchViewModel,
    nav: AppNav,
    onFilter: () -> Unit,
    onOnline: () -> Unit,
) {
    val result = state.result
    item("filter") {
        PageColumn { FilterBar(state, model, onFilter) }
    }
    result.correction?.let { correction ->
        item("korrektur") {
            PageColumn {
                Text(
                    "Keine Treffer für „${correction.original}“. Gezeigt wird „${correction.corrected}“.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(model::searchLiterally, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) {
                    Text("Trotzdem nach „${correction.original}“ suchen")
                }
            }
        }
    }
    items(state.comparisons, { "v-" + it.id }) {
        PageColumn { NavigationRow("Vergleich: ${it.title}", { nav.comparison(it.id) }, detail = it.question) }
    }
    items(state.timelines, { "z-" + it.id }) {
        PageColumn { NavigationRow("Zeitleiste: ${it.title}", { nav.timeline(it.id) }, detail = it.question.ifBlank { null }) }
    }
    items(result.hits, { it.id }) { head ->
        PageColumn { ArticleListItem(head, { nav.article(head.id, false) }) }
    }
    if (result.hits.isEmpty()) {
        item("leer") {
            PageColumn {
                EmptyState(
                    "Keine Treffer in den eigenen Artikeln",
                    if (result.relaxations.isEmpty()) "Versuche einen anderen Begriff oder schlage online nach."
                    else "Mit einer Lockerung gibt es Treffer:",
                ) {
                    result.relaxations.forEach { r ->
                        val name = when (r.kind) {
                            Relaxation.Kind.FIELD -> "Filter „${state.content.fieldLabel(r.field!!)}“ aufheben"
                            Relaxation.Kind.YEARS -> "Zeitraum aufheben"
                            Relaxation.Kind.TEXT -> "Suchbegriff entfernen"
                        }
                        NavigationRow(name, { model.relax(r) }, count = r.count)
                    }
                    if (state.query.isNotBlank()) {
                        Button(onOnline, Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text("Online nachschlagen") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterBar(state: SearchViewModel.State, model: SearchViewModel, onFilter: () -> Unit) {
    val filter = state.filter
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val hits = state.result.hits.size
        Text(
            if (hits == 1) "1 Artikel" else "$hits Artikel",
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
        )
        TextButton(onFilter, Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_filter), contentDescription = null, Modifier.size(20.dp))
            Text(if (filter.isEmpty) "Filtern" else "Filter (${filter.activeCount})", Modifier.padding(start = 8.dp))
        }
    }
    state.result.recognisedYears?.let { MutedText("Zeitangabe erkannt: ${it.format()}") }
    if (!filter.isEmpty) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            filter.selected.forEach { (field, values) ->
                values.forEach { value ->
                    RemovableChip(state.content.valueLabel(field, value)) { model.setFilter(filter.toggle(field, value)) }
                }
            }
            filter.years?.let { RemovableChip(it.format()) { model.setFilter(filter.copy(years = null)) } }
            TextButton(model::reset, Modifier.heightIn(min = 48.dp)) { Text("Alle zurücksetzen") }
        }
    }
}

@Composable
private fun RemovableChip(label: String, onRemove: () -> Unit) {
    InputChip(
        selected = true, onClick = onRemove, label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = "Filter $label entfernen" },
        trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, Modifier.size(18.dp)) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(state: SearchViewModel.State, onChange: (ArticleFilter) -> Unit, onDismiss: () -> Unit) {
    val filter = state.filter
    BottomSheet(onDismiss) {
        Text("Filter", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        MutedText("Mehrere Werte in einem Feld erweitern die Auswahl, verschiedene Felder engen sie ein.", Modifier.padding(top = 4.dp))
        YearFields(filter, onChange)
        state.groups.forEach { group ->
            Text(
                state.content.fieldLabel(group.field),
                Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall,
            )
            state.content.facets.firstOrNull { it.id == group.field }?.hint?.let { MutedText(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.options.forEach { option ->
                    FilterChip(
                        selected = option.selected,
                        onClick = { onChange(filter.toggle(group.field, option.value)) },
                        label = { Text("${state.content.valueLabel(group.field, option.value)} (${option.count})") },
                        leadingIcon = if (option.selected) {
                            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val hits = state.result.hits.size
            Button(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(if (hits == 1) "1 Artikel zeigen" else "$hits Artikel zeigen") }
            TextButton({ onChange(ArticleFilter()) }, Modifier.heightIn(min = 48.dp), enabled = !filter.isEmpty) {
                Text("Alle zurücksetzen")
            }
        }
    }
}

@Composable
private fun YearFields(filter: ArticleFilter, onChange: (ArticleFilter) -> Unit) {
    var from by rememberSaveable { mutableStateOf(filter.years?.let { HistoricalDate.formatYear(it.from) }.orEmpty()) }
    var to by rememberSaveable { mutableStateOf(filter.years?.let { HistoricalDate.formatYear(it.to) }.orEmpty()) }
    LaunchedEffect(filter.years) { if (filter.years == null && from.isNotBlank() && to.isNotBlank()) { from = ""; to = "" } }
    val start = YearParser.parseSingle(from)
    val end = YearParser.parseSingle(to)
    val range = when {
        start != null && end != null -> YearRange(start, end)
        start != null && to.isBlank() -> YearRange(start, start)
        else -> null
    }
    val invalid = (from.isNotBlank() && start == null) || (to.isNotBlank() && end == null)

    Text("Zeitraum", Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("Von", from) { v: String -> from = v }, Triple("Bis", to) { v: String -> to = v }).forEach { (label, value, set) ->
            OutlinedTextField(
                value, set, Modifier.weight(1f), label = { Text(label) },
                placeholder = { Text(if (label == "Von") "218 v. Chr." else "201 v. Chr.") }, singleLine = true,
                isError = value.isNotBlank() && YearParser.parseSingle(value) == null,
            )
        }
    }
    if (invalid) MutedText("Bitte ein Jahr wie „1804“ oder „218 v. Chr.“ eingeben. Ein Jahr null gibt es nicht.")
    TextButton({ onChange(filter.copy(years = range)) }, Modifier.heightIn(min = 48.dp), enabled = range != null && range != filter.years) {
        Text("Zeitraum anwenden")
    }
}
