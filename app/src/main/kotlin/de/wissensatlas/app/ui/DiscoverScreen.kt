package de.wissensatlas.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ReadingRow
import de.wissensatlas.app.data.Settings
import de.wissensatlas.core.ArticleHead
import de.wissensatlas.core.keepEraTogether
import java.time.LocalDate
import kotlin.random.Random

/** Auswahl der Startseite. Alles wird lokal berechnet. */
object DiscoverPicks {
    /** Eine Leitfrage pro Tag, in einer festen, aber gemischten Reihenfolge. */
    fun lead(heads: List<ArticleHead>, day: Long): ArticleHead? {
        if (heads.isEmpty()) return null
        val order = heads.sortedBy { it.id }.shuffled(Random(LEAD_SEED))
        return order[Math.floorMod(day, order.size)]
    }

    /** Gewählte Fächer; ohne Auswahl zählt, worin zuletzt gelesen wurde. */
    fun ownSubjects(settings: Settings, reading: List<ReadingRow>, heads: List<ArticleHead>): Set<String> {
        if (settings.interests.isNotEmpty()) return settings.interests
        val byId = heads.associateBy { it.id }
        return reading.take(8).mapNotNull { byId[it.articleId]?.subject }.toSet()
    }

    fun fromOwn(heads: List<ArticleHead>, own: Set<String>, read: Set<String>, exclude: Set<String>, seed: Int) =
        heads.filter { it.subject in own && it.id !in exclude }.shuffled(Random(seed)).sortedBy { it.id in read }.take(3)

    /** Höchstens ein Vorschlag je Fach, damit die Mischung breit bleibt. */
    fun outside(heads: List<ArticleHead>, own: Set<String>, exclude: Set<String>, seed: Int): List<ArticleHead> {
        val shuffled = heads.filter { it.id !in exclude }.shuffled(Random(seed))
        val outside = shuffled.filter { it.subject !in own }.ifEmpty { shuffled }
        return outside.distinctBy { it.subject }.take(3)
    }

    private const val LEAD_SEED = 1874
}

@Composable
fun DiscoverScreen(nav: AppNav) {
    val container = LocalContainer.current
    val content = LocalContent.current
    val reading by container.personal.dao.reading().collectAsStateWithLifecycle(emptyList())
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val today = LocalDate.now().toEpochDay()
    var shuffle by rememberSaveable { mutableIntStateOf(0) }

    val lead = remember(content.heads, today) { DiscoverPicks.lead(content.heads, today) }
    val unfinished = reading.filter { !it.finished && it.itemIndex > 0 && it.articleId in content.articles }.take(2)
    val own = remember(settings.interests, reading, content.heads) {
        DiscoverPicks.ownSubjects(settings, reading, content.heads)
    }
    val exclude = setOfNotNull(lead?.id)
    val fromOwn = remember(own, content.heads, today) {
        DiscoverPicks.fromOwn(content.heads, own, reading.map { it.articleId }.toSet(), exclude, today.toInt())
    }
    val outside = remember(own, content.heads, today, shuffle) {
        DiscoverPicks.outside(content.heads, own, exclude, today.toInt() * 31 + shuffle)
    }
    val changed = content.changes.entries.sortedByDescending { it.value.at }
        .mapNotNull { (id, change) -> content.head(id)?.let { it to change } }.take(5)

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item("kopf") {
            PageColumn {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Wissensatlas", Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary,
                    )
                    AppIconButton(R.drawable.ic_settings, "Einstellungen", nav.settings)
                }
                SearchEntry(nav.search)
            }
        }
        if (lead != null) {
            item("leitfrage") { PageColumn { LeadStory(lead) { nav.article(lead.id, false) } } }
        }
        if (unfinished.isNotEmpty()) {
            item("weiterlesen") {
                PageColumn {
                    SectionTitle("Weiterlesen")
                    unfinished.forEach { row ->
                        content.head(row.articleId)?.let { head ->
                            ArticleListItem(head, { nav.article(head.id, true) }, note = "Zuletzt geöffnet am ${formatDate(row.openedAt)}")
                        }
                    }
                }
            }
        }
        if (fromOwn.isNotEmpty()) {
            item("eigene") {
                PageColumn {
                    SectionTitle("Aus deinen Themen") {
                        TextButton(nav.settings, Modifier.heightIn(min = 48.dp)) { Text("Auswählen") }
                    }
                    fromOwn.forEach { ArticleListItem(it, { nav.article(it.id, false) }) }
                }
            }
        }
        if (outside.isNotEmpty()) {
            item("ausserhalb") {
                PageColumn {
                    SectionTitle("Außerhalb deiner Themen") {
                        AppIconButton(R.drawable.ic_swap, "Andere Vorschläge zeigen", { shuffle++ })
                    }
                    outside.forEach { ArticleListItem(it, { nav.article(it.id, false) }) }
                }
            }
        }
        if (changed.isNotEmpty()) {
            item("neu") {
                PageColumn {
                    SectionTitle("Neu und geändert")
                    changed.forEach { (head, change) ->
                        val kind = if (change.isNew) "Neu" else "Geändert"
                        ArticleListItem(
                            head, { nav.article(head.id, false) },
                            note = listOfNotNull("$kind am ${formatDate(change.at)}", change.note).joinToString(". "),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchEntry(onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(22.dp))
            MutedText("Thema, Person oder Jahr suchen", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LeadStory(head: ArticleHead, onClick: () -> Unit) {
    val content = LocalContent.current
    Column(Modifier.fillMaxWidth().padding(top = 28.dp).clickable(role = Role.Button, onClick = onClick)) {
        Text(
            "${content.subjectTitle(head.subject)} · ${head.title}",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary,
        )
        Text(head.question, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displayMedium)
        Text(head.teaser.keepEraTogether(), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 8,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Artikel lesen, ${head.readingMinutes} Min.",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
        Hairline()
    }
}
