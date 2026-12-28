package de.wissensatlas.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ContentState
import kotlinx.coroutines.launch

private enum class Shelf(val label: String) {
    BOOKMARKS("Merkliste"), COLLECTIONS("Sammlungen"), RECENT("Zuletzt gelesen"), REFRESH("Später auffrischen"),
    NOTES("Notizen"), LINKS("Online-Links"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(nav: AppNav) {
    val container = LocalContainer.current
    val content = LocalContent.current
    val dao = container.personal.dao
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val bookmarks by dao.bookmarks().collectAsStateWithLifecycle(emptyList())
    val refresh by dao.refresh().collectAsStateWithLifecycle(emptyList())
    val reading by dao.reading().collectAsStateWithLifecycle(emptyList())
    val notes by dao.notes().collectAsStateWithLifecycle(emptyList())
    val collections by dao.collections().collectAsStateWithLifecycle(emptyList())
    val items by dao.items().collectAsStateWithLifecycle(emptyList())
    val links by dao.links().collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var newCollection by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageColumn {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Bibliothek", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                AppIconButton(R.drawable.ic_settings, "Einstellungen", nav.settings)
            }
        }
        PrimaryScrollableTabRow(selected, edgePadding = 8.dp, containerColor = MaterialTheme.colorScheme.background) {
            Shelf.entries.forEachIndexed { i, shelf ->
                Tab(selected == i, { selected = i }, Modifier.heightIn(min = 48.dp), text = { Text(shelf.label) })
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (Shelf.entries[selected]) {
                Shelf.BOOKMARKS -> shelf(
                    bookmarks.map { Entry(it.articleId, it.title) }, content, nav,
                    "Noch nichts gemerkt", "Tippe in einem Artikel auf „Merken“.",
                    remove = "Von der Merkliste nehmen",
                ) { scope.launch { dao.deleteBookmark(it) } }
                Shelf.REFRESH -> shelf(
                    refresh.map { Entry(it.articleId, it.title) }, content, nav,
                    "Nichts vorgemerkt", "„Später auffrischen“ legt einen Artikel ohne Termin und ohne Erinnerung hier ab.",
                    remove = "Aus der Liste nehmen",
                ) { scope.launch { dao.deleteRefresh(it) } }
                Shelf.RECENT -> {
                    shelf(
                        reading.map { Entry(it.articleId, it.title, "Geöffnet am ${formatDate(it.openedAt)}") }, content, nav,
                        "Noch nichts gelesen", "Hier findest du geöffnete Artikel samt Lesestelle wieder.",
                        remove = "Aus dem Verlauf löschen", resume = true,
                    ) { scope.launch { dao.deleteReading(it) } }
                    if (reading.isNotEmpty()) {
                        item("leeren") {
                            PageColumn {
                                TextButton({ confirmClear = true }, Modifier.heightIn(min = 48.dp)) { Text("Gesamten Verlauf löschen") }
                            }
                        }
                    }
                }
                Shelf.NOTES -> shelf(
                    notes.map { Entry(it.articleId, it.title, it.text) }, content, nav,
                    "Noch keine Notizen", "Notizen schreibst du direkt im Artikel.", remove = "Notiz löschen",
                ) { scope.launch { dao.deleteNote(it) } }
                Shelf.COLLECTIONS -> {
                    item("neu") {
                        PageColumn {
                            Button({ newCollection = true }, Modifier.padding(vertical = 12.dp).heightIn(min = 48.dp)) { Text("Neue Sammlung") }
                            if (collections.isEmpty()) {
                                EmptyState("Noch keine Sammlungen", "Sammlungen bündeln Artikel zu einem Thema, etwa „Rom“ oder „Für den Urlaub“.")
                            }
                        }
                    }
                    items(collections, { it.id }) { c ->
                        PageColumn { NavigationRow(c.name, { nav.collection(c.id) }, count = items.count { it.collectionId == c.id }) }
                    }
                }
                Shelf.LINKS -> {
                    if (links.isEmpty()) {
                        item("leer") {
                            PageColumn { EmptyState("Keine externen Links", "Aus „Online nachschlagen“ gespeicherte Seiten erscheinen hier mit ihrer Herkunft.") }
                        }
                    }
                    items(links, { it.url }) { link ->
                        PageColumn {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NavigationRow(
                                    link.title, { context.openUrl(link.url) }, Modifier.weight(1f),
                                    detail = "Extern: ${link.origin}, gespeichert am ${formatDate(link.savedAt)}",
                                )
                                AppIconButton(R.drawable.ic_delete, "Link „${link.title}“ löschen", { scope.launch { dao.deleteLink(link.url) } })
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmClear) {
        ConfirmDialog("Verlauf löschen?", "Alle Einträge und Lesestellen werden entfernt. Merkliste und Sammlungen bleiben.", "Löschen",
            { scope.launch { dao.clearReading() }; confirmClear = false }) { confirmClear = false }
    }
    if (newCollection) {
        NameDialog({ name -> scope.launch { container.personal.createCollection(name) }; newCollection = false }) { newCollection = false }
    }
}

private class Entry(val id: String, val title: String, val note: String? = null)

private fun LazyListScope.shelf(
    entries: List<Entry>,
    content: ContentState,
    nav: AppNav,
    emptyTitle: String,
    emptyText: String,
    remove: String,
    resume: Boolean = false,
    onRemove: (String) -> Unit,
) {
    if (entries.isEmpty()) item("leer") { PageColumn { EmptyState(emptyTitle, emptyText) } }
    items(entries, { it.id }) { entry ->
        PageColumn { SavedArticle(entry, content, { nav.article(entry.id, resume) }, "$remove: ${entry.title}") { onRemove(entry.id) } }
    }
}

/** Entfernte Artikel bleiben sichtbar und erklären, was mit ihnen geschah. */
@Composable
private fun SavedArticle(entry: Entry, content: ContentState, onOpen: () -> Unit, removeLabel: String, onRemove: () -> Unit) {
    val head = content.head(entry.id)
    val delete: @Composable () -> Unit = { AppIconButton(R.drawable.ic_delete, removeLabel, onRemove) }
    if (head != null) {
        ArticleListItem(head, onOpen, note = entry.note, trailing = delete)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NavigationRow(entry.title, onOpen, Modifier.weight(1f), detail = "Nicht mehr im Wissensbestand. Antippen für den Grund.")
            delete()
        }
    }
}

@Composable
fun CollectionScreen(id: Long, nav: AppNav) {
    val container = LocalContainer.current
    val content = LocalContent.current
    val dao = container.personal.dao
    val scope = rememberCoroutineScope()
    val collections by dao.collections().collectAsStateWithLifecycle(emptyList())
    val items by dao.items().collectAsStateWithLifecycle(emptyList())
    var confirm by rememberSaveable { mutableStateOf(false) }
    val name = collections.firstOrNull { it.id == id }?.name.orEmpty()

    DetailScaffold(name, nav.back, actions = { AppIconButton(R.drawable.ic_delete, "Sammlung löschen", { confirm = true }) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            shelf(
                items.filter { it.collectionId == id }.map { Entry(it.articleId, it.title) }, content, nav,
                "Diese Sammlung ist leer", "Öffne einen Artikel und tippe auf „Sammlung“.", remove = "Aus der Sammlung nehmen",
            ) { scope.launch { dao.deleteItem(id, it) } }
        }
    }
    if (confirm) {
        ConfirmDialog("Sammlung löschen?", "Die Artikel selbst bleiben erhalten.", "Löschen",
            { confirm = false; scope.launch { dao.deleteCollection(id); nav.back() } }) { confirm = false }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
    text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = { TextButton(onConfirm, Modifier.heightIn(min = 48.dp)) { Text(action) } },
    dismissButton = { TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text("Abbrechen") } },
)

@Composable
private fun NameDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neue Sammlung", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ onCreate(name) }, Modifier.heightIn(min = 48.dp), enabled = name.isNotBlank()) { Text("Anlegen") } },
        dismissButton = { TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text("Abbrechen") } },
    )
}
