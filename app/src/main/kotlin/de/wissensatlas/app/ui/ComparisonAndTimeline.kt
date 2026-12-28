package de.wissensatlas.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wissensatlas.core.ComparisonCell
import de.wissensatlas.core.ComparisonSide
import de.wissensatlas.core.TimelineEvent
import de.wissensatlas.core.keepEraTogether

@Composable
fun ComparisonScreen(id: String, nav: AppNav) {
    val comparison = LocalContent.current.comparisons.firstOrNull { it.id == id }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    DetailScaffold("Vergleich", nav.back) {
        if (comparison == null) {
            PageColumn { EmptyState("Vergleich nicht vorhanden", "Er ist im aktuellen Wissensbestand nicht enthalten.") }
            return@DetailScaffold
        }
        BoxWithConstraints {
            // Bei großer Schrift oder wenig Platz stehen die Seiten untereinander.
            val sideBySide = maxWidth / LocalDensity.current.fontScale >= 300.dp
            LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item("kopf") {
                    PageColumn {
                        Text(comparison.question, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                        if (sideBySide) {
                            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                SideTitle(comparison.left, Modifier.weight(1f))
                                SideTitle(comparison.right, Modifier.weight(1f))
                            }
                        }
                    }
                }
                items(comparison.rows, { it.aspect }) { row ->
                    PageColumn {
                        Hairline(Modifier.padding(top = 12.dp))
                        Text(
                            row.aspect, Modifier.padding(top = 12.dp, bottom = 6.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary,
                        )
                        if (sideBySide) {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Cell(row.left, comparison.left.label, false, Modifier.weight(1f)) { sourceId = it }
                                Cell(row.right, comparison.right.label, false, Modifier.weight(1f)) { sourceId = it }
                            }
                        } else {
                            Cell(row.left, comparison.left.label, true) { sourceId = it }
                            Cell(row.right, comparison.right.label, true, Modifier.padding(top = 8.dp)) { sourceId = it }
                        }
                    }
                }
                item("artikel") {
                    PageColumn {
                        val links = listOf(comparison.left, comparison.right).filter { it.articleId != null }.distinctBy { it.articleId }
                        if (links.isNotEmpty()) SectionTitle("Zum Nachlesen")
                        val content = LocalContent.current
                        links.forEach { side ->
                            content.head(side.articleId!!)?.let { head -> NavigationRow(head.title, { nav.article(head.id, false) }) }
                        }
                    }
                }
            }
        }
    }
    sourceId?.let { SourceSheet(it) { sourceId = null } }
}

@Composable
private fun SideTitle(side: ComparisonSide, modifier: Modifier) =
    Text(
        side.label, modifier.semantics { heading() },
        // Halbe Seitenbreite: „Misstrauensvotum“ soll ganz bleiben, längere Wörter bekommen einen Trennstrich.
        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 18.sp, lineHeight = 23.sp, hyphens = Hyphens.Auto),
    )

@Composable
private fun Cell(cell: ComparisonCell, label: String, showLabel: Boolean, modifier: Modifier = Modifier, onSource: (String) -> Unit) {
    Column(modifier) {
        if (showLabel) Text(label, style = MaterialTheme.typography.titleSmall)
        Text(cell.text, style = LocalReadingStyle.current.body(16))
        SourceRefs(cell.sources, onSource)
    }
}

/** Abstand in Worten, z. B. „14 Jahre später“. Über die Zeitenwende hinweg ohne Jahr null gerechnet. */
fun gapLabel(from: TimelineEvent, to: TimelineEvent): String? {
    val years = to.date.ordinalYear - (from.end ?: from.date).ordinalYear
    return when {
        years > 1 -> "$years Jahre später"
        years == 1 -> "1 Jahr später"
        else -> null
    }
}

@Composable
fun TimelineScreen(id: String, nav: AppNav) {
    val content = LocalContent.current
    val timeline = content.timelines.firstOrNull { it.id == id }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    DetailScaffold("Zeitleiste", nav.back) {
        if (timeline == null) {
            PageColumn { EmptyState("Zeitleiste nicht vorhanden", "Sie ist im aktuellen Wissensbestand nicht enthalten.") }
            return@DetailScaffold
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item("kopf") {
                PageColumn {
                    Text(timeline.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                    if (timeline.question.isNotBlank()) {
                        MutedText(timeline.question, Modifier.padding(top = 6.dp, bottom = 20.dp), MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            itemsIndexed(timeline.events) { index, event ->
                PageColumn {
                    EventView(
                        event,
                        gap = timeline.events.getOrNull(index + 1)?.let { gapLabel(event, it) },
                        first = index == 0,
                        last = index == timeline.events.lastIndex,
                        onSource = { sourceId = it },
                        onArticle = event.articleId?.takeIf { it in content.articles }?.let { { nav.article(it, false) } },
                    )
                }
            }
        }
    }
    sourceId?.let { SourceSheet(it) { sourceId = null } }
}

@Composable
private fun EventView(
    event: TimelineEvent,
    gap: String?,
    first: Boolean,
    last: Boolean,
    onSource: (String) -> Unit,
    onArticle: (() -> Unit)?,
) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val dot = MaterialTheme.colorScheme.primary
    Row(Modifier.height(IntrinsicSize.Min)) {
        Canvas(Modifier.width(24.dp).fillMaxHeight()) {
            val x = 6.dp.toPx()
            val y = 14.dp.toPx()
            if (!first) drawLine(line, Offset(x, 0f), Offset(x, y), 2.dp.toPx())
            if (!last) drawLine(line, Offset(x, y), Offset(x, size.height), 2.dp.toPx())
            drawCircle(dot, 6.dp.toPx(), Offset(x, y))
        }
        Column(Modifier.weight(1f).padding(bottom = if (last) 0.dp else 12.dp)) {
            Text(
                (event.date.format() + (event.end?.let { "–${it.format()}" } ?: "")).keepEraTogether(),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
            )
            Text(event.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(event.text, Modifier.padding(top = 4.dp), style = LocalReadingStyle.current.body(16))
            SourceRefs(event.sources, onSource)
            if (onArticle != null) {
                TextButton(onArticle, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp)) { Text("Dazu lesen") }
            }
            if (gap != null) Box(Modifier.padding(top = 4.dp)) { MutedText(gap) }
        }
    }
}
