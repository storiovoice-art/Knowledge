package de.wissensatlas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.wissensatlas.app.AppContainer
import de.wissensatlas.app.BuildConfig
import de.wissensatlas.app.data.Settings
import de.wissensatlas.core.net.WikiContact
import de.wissensatlas.core.net.WikiHit
import de.wissensatlas.core.net.WikiLanguage
import de.wissensatlas.core.net.WikiLinks
import de.wissensatlas.core.net.WikiPreview
import de.wissensatlas.core.net.WikiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Suchbegriffe verlassen das Gerät ausschließlich über [search] und [open]. */
class OnlineViewModel(private val container: AppContainer, private val saved: SavedStateHandle) : ViewModel() {
    sealed interface Results {
        data object Idle : Results
        data object Loading : Results
        data class Found(val query: String, val hits: List<WikiHit>) : Results
        data class Failed(val message: String) : Results
    }

    sealed interface Preview {
        data class Loading(val hit: WikiHit) : Preview
        data class Ready(val value: WikiPreview, val problem: String? = null) : Preview
    }

    val settings: StateFlow<Settings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val results = MutableStateFlow<Results>(Results.Idle)
    val preview = MutableStateFlow<Preview?>(null)
    val language = saved.getStateFlow("sprache", WikiLanguage.DE.name)
    private var job: Job? = null

    fun setLanguage(value: WikiLanguage) {
        saved["sprache"] = value.name
        job?.cancel()
        results.value = Results.Idle
    }

    fun search(query: String) {
        if (query.isBlank()) return
        job?.cancel()
        job = viewModelScope.launch {
            val agent = userAgent() ?: return@launch
            results.value = Results.Loading
            results.value = when (val r = container.wikipedia.search(WikiLanguage.valueOf(language.value), query, agent)) {
                is WikiResult.Success -> Results.Found(query.trim(), r.value)
                is WikiResult.Failed -> Results.Failed(r.message)
            }
        }
    }

    fun open(hit: WikiHit) {
        preview.value = Preview.Loading(hit)
        viewModelScope.launch {
            val agent = userAgent() ?: return@launch
            val result = when (val r = container.wikipedia.preview(hit, agent)) {
                is WikiResult.Success -> Preview.Ready(r.value)
                is WikiResult.Failed -> Preview.Ready(WikiPreview(hit, null, null), r.message)
            }
            // Eine inzwischen geschlossene oder ersetzte Vorschau bleibt geschlossen.
            if ((preview.value as? Preview.Loading)?.hit == hit) preview.value = result
        }
    }

    fun closePreview() { preview.value = null }

    fun save(hit: WikiHit) = viewModelScope.launch {
        container.personal.saveLink(hit.url, hit.title, "Wikipedia (${hit.language.label})")
        closePreview()
    }

    private suspend fun userAgent() =
        WikiContact.userAgent(BuildConfig.VERSION_NAME, container.settings.settings.first().wikiContact)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineSection(model: OnlineViewModel, query: String, onSubmit: () -> Unit) {
    val context = LocalContext.current
    val settings by model.settings.collectAsStateWithLifecycle()
    val results by model.results.collectAsStateWithLifecycle()
    val preview by model.preview.collectAsStateWithLifecycle()
    val languageName by model.language.collectAsStateWithLifecycle()
    val language = WikiLanguage.valueOf(languageName)
    val ready = WikiContact.isValid(settings.wikiContact)

    MutedText(
        "Fremde Inhalte aus der Wikipedia. Sie sind nicht Teil der eigenen, belegten Artikel. " +
            "Dein Suchbegriff wird erst beim Antippen übertragen.",
        Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyMedium,
    )
    if (settings.wikiEnglish) {
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WikiLanguage.entries.forEach {
                FilterChip(selected = it == language, onClick = { model.setLanguage(it) }, label = { Text(it.label) })
            }
        }
    }
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ready) {
            Button({ onSubmit(); model.search(query) }, Modifier.heightIn(min = 48.dp), enabled = query.isNotBlank()) {
                Text("In der Wikipedia suchen")
            }
        }
        OutlinedButton(
            { context.openUrl(WikiLinks.browserSearch(language, query)) }, Modifier.heightIn(min = 48.dp), enabled = query.isNotBlank(),
        ) { Text("Im Browser suchen") }
    }
    if (!ready) {
        MutedText(
            "Die Trefferliste in der App ist noch nicht eingerichtet: Wikimedia verlangt eine Kontaktangabe des Projekts. " +
                "Du kannst sie in den Einstellungen unter „Online nachschlagen“ eintragen. Die Suche im Browser geht auch ohne.",
            Modifier.padding(top = 12.dp),
        )
    }
    when (val r = results) {
        OnlineViewModel.Results.Idle -> Unit
        OnlineViewModel.Results.Loading -> CircularProgressIndicator(Modifier.padding(top = 24.dp).size(32.dp))
        is OnlineViewModel.Results.Failed -> EmptyState("Abruf nicht möglich", r.message + " Die Suche im Browser steht weiterhin bereit.")
        is OnlineViewModel.Results.Found -> Column {
            SectionTitle(if (r.hits.isEmpty()) "Keine Treffer für „${r.query}“" else "Wikipedia zu „${r.query}“")
            r.hits.forEach { NavigationRow(it.title, { model.open(it) }, detail = "Wikipedia, ${it.language.label}") }
        }
    }
    preview?.let { PreviewSheet(it, model) }
}

@Composable
private fun PreviewSheet(preview: OnlineViewModel.Preview, model: OnlineViewModel) {
    val context = LocalContext.current
    val hit = when (preview) {
        is OnlineViewModel.Preview.Loading -> preview.hit
        is OnlineViewModel.Preview.Ready -> preview.value.hit
    }
    BottomSheet(model::closePreview) {
        MutedText("Externer Inhalt · Wikipedia, ${hit.language.label}")
        Text(hit.title, Modifier.padding(top = 4.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        when (preview) {
            is OnlineViewModel.Preview.Loading -> CircularProgressIndicator(Modifier.padding(vertical = 20.dp).size(32.dp))
            is OnlineViewModel.Preview.Ready -> {
                val value = preview.value
                val excerpt = value.excerpt
                if (excerpt != null) {
                    Text(excerpt, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    MutedText(
                        "Auswahl: erster Absatz der Einleitung, unverändert. Text der Wikipedia-Autorinnen und -Autoren, " +
                            "Lizenz ${WikiLinks.LICENSE_NAME}.",
                        Modifier.padding(top = 12.dp),
                    )
                    TextButton({ context.openUrl(value.authorsUrl) }, Modifier.heightIn(min = 48.dp)) { Text("Autorinnen und Autoren") }
                    value.versionUrl?.let { url ->
                        TextButton({ context.openUrl(url) }, Modifier.heightIn(min = 48.dp)) { Text("Verwendete Version ansehen") }
                    }
                    TextButton({ context.openUrl(WikiLinks.LICENSE_URL) }, Modifier.heightIn(min = 48.dp)) { Text("Lizenztext") }
                } else {
                    MutedText(
                        preview.problem ?: "Für diesen Eintrag gibt es keinen eindeutig zuordenbaren Auszug.",
                        Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        Button({ context.openUrl(hit.url) }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) { Text("Original öffnen") }
        OutlinedButton({ model.save(hit) }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) {
            Text("Link in der Bibliothek speichern")
        }
    }
}
