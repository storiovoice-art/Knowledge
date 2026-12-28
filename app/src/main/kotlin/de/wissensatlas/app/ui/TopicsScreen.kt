package de.wissensatlas.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ContentState
import de.wissensatlas.core.ArticleHead
import de.wissensatlas.core.ArticleType
import de.wissensatlas.core.YearRange

private class Era(val label: String, val range: YearRange)

private val Eras = listOf(
    Era("Vor unserer Zeitrechnung", YearRange(-10000, -1)),
    Era("1 bis 500 n. Chr.", YearRange(1, 500)),
    Era("500 bis 1500", YearRange(501, 1500)),
    Era("1500 bis 1789", YearRange(1501, 1788)),
    Era("1789 bis 1914", YearRange(1789, 1913)),
    Era("1914 bis 1945", YearRange(1914, 1944)),
    Era("Seit 1945", YearRange(1945, 9999)),
)

private const val LANDS = "laender"
private const val ERAS = "zeiten"
private const val COMPARISONS = "vergleiche"
private const val TIMELINES = "zeitleisten"

fun TopicsRoute.matches(head: ArticleHead): Boolean =
    (subject == null || head.subject == subject) &&
        (subtopic == null || subtopic in head.subtopics) &&
        (type == null || head.type.name == type) &&
        (land == null || land in head.values("land")) &&
        (fromYear == null || toYear == null || head.periods.any { it.range.overlaps(YearRange(fromYear, toYear)) })

/** Weg zum aktuellen Knoten; jeder Schritt ist wieder ein vollständiges Ziel. */
fun TopicsRoute.trail(content: ContentState): List<Pair<String, TopicsRoute>> = buildList {
    add("Themen" to TopicsRoute())
    if (subject != null) add(content.subjectTitle(subject) to TopicsRoute(subject = subject))
    if (subtopic != null) add(content.subtopicTitle(subtopic) to TopicsRoute(subject = subject, subtopic = subtopic))
    if (land != null || list == LANDS) add("Länder" to TopicsRoute(list = LANDS))
    if (land != null) add(land to TopicsRoute(land = land))
    if (fromYear != null || list == ERAS) add("Zeiträume" to TopicsRoute(list = ERAS))
    if (fromYear != null) {
        add((Eras.firstOrNull { it.range.from == fromYear }?.label ?: "Zeitraum") to TopicsRoute(fromYear = fromYear, toYear = toYear))
    }
    if (list == COMPARISONS) add("Vergleiche" to this@trail)
    if (list == TIMELINES) add("Zeitleisten" to this@trail)
    if (type != null) add(ArticleType.valueOf(type).plural to this@trail)
}

@Composable
fun TopicsScreen(route: TopicsRoute, nav: AppNav) {
    val content = LocalContent.current
    val trail = route.trail(content)
    val heads = content.heads.filter(route::matches)
    val isRoot = route == TopicsRoute()

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item("kopf") {
            PageColumn {
                if (isRoot) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Themen", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        AppIconButton(R.drawable.ic_settings, "Einstellungen", nav.settings)
                    }
                } else {
                    Breadcrumb(trail, nav)
                    Text(
                        trail.last().first, Modifier.padding(top = 4.dp, bottom = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.displaySmall,
                    )
                }
            }
        }
        when {
            isRoot -> rootItems(content, nav)
            route.list == LANDS -> {
                val lands = heads.flatMap { it.values("land") }.groupingBy { it }.eachCount().toList().sortedBy { it.first }
                items(lands) { (land, count) ->
                    PageColumn { NavigationRow(land, { nav.topics(TopicsRoute(land = land)) }, count = count) }
                }
            }
            route.list == ERAS -> items(Eras) { era ->
                val count = heads.count { h -> h.periods.any { it.range.overlaps(era.range) } }
                if (count > 0) {
                    PageColumn {
                        NavigationRow(
                            era.label, { nav.topics(TopicsRoute(fromYear = era.range.from, toYear = era.range.to)) }, count = count,
                        )
                    }
                }
            }
            route.list == COMPARISONS -> items(content.comparisons, { it.id }) {
                PageColumn { NavigationRow(it.title, { nav.comparison(it.id) }, detail = it.question) }
            }
            route.list == TIMELINES -> items(content.timelines, { it.id }) {
                PageColumn { NavigationRow(it.title, { nav.timeline(it.id) }, detail = it.question.ifBlank { null }) }
            }
            else -> {
                val subject = content.subjects.firstOrNull { it.id == route.subject }
                if (subject != null && route.subtopic == null && route.type == null) {
                    items(subject.subtopics, { "u-" + it.id }) { sub ->
                        val count = heads.count { sub.id in it.subtopics }
                        if (count > 0) {
                            PageColumn { NavigationRow(sub.title, { nav.topics(route.copy(subtopic = sub.id)) }, count = count) }
                        }
                    }
                }
                val types = heads.groupingBy { it.type }.eachCount().toList().sortedBy { it.first.ordinal }
                if (route.type == null && types.size > 1) {
                    item("arten") {
                        PageColumn {
                            SectionTitle("Einstieg über")
                            types.forEach { (type, count) ->
                                NavigationRow(type.plural, { nav.topics(route.copy(type = type.name)) }, count = count)
                            }
                        }
                    }
                }
                item("beitraege") {
                    PageColumn { SectionTitle(if (heads.size == 1) "1 Beitrag" else "${heads.size} Beiträge") }
                }
                items(heads, { "a-" + it.id }) { head ->
                    PageColumn { ArticleListItem(head, { nav.article(head.id, false) }) }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.rootItems(content: ContentState, nav: AppNav) {
    val counts = content.heads.groupingBy { it.subject }.eachCount()
    // Fächer ohne Beiträge erscheinen erst, sobald Inhalte vorliegen.
    items(content.subjects.filter { it.id in counts }, { it.id }) { subject ->
        PageColumn {
            NavigationRow(
                subject.title, { nav.topics(TopicsRoute(subject = subject.id)) },
                detail = subject.description, count = counts[subject.id],
            )
        }
    }
    item("zugaenge") {
        PageColumn {
            SectionTitle("Quer einsteigen")
            val types = content.heads.groupingBy { it.type }.eachCount()
            listOf(ArticleType.PERSON, ArticleType.EVENT, ArticleType.CONCEPT, ArticleType.WORD).forEach { type ->
                types[type]?.let { NavigationRow(type.plural, { nav.topics(TopicsRoute(type = type.name)) }, count = it) }
            }
            if (content.heads.any { it.periods.isNotEmpty() }) {
                NavigationRow("Zeiträume", { nav.topics(TopicsRoute(list = ERAS)) })
            }
            if (content.heads.any { it.values("land").isNotEmpty() }) {
                NavigationRow("Länder", { nav.topics(TopicsRoute(list = LANDS)) })
            }
            if (content.comparisons.isNotEmpty()) {
                NavigationRow("Vergleiche", { nav.topics(TopicsRoute(list = COMPARISONS)) }, count = content.comparisons.size)
            }
            if (content.timelines.isNotEmpty()) {
                NavigationRow("Zeitleisten", { nav.topics(TopicsRoute(list = TIMELINES)) }, count = content.timelines.size)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Breadcrumb(trail: List<Pair<String, TopicsRoute>>, nav: AppNav) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        trail.dropLast(1).forEach { (label, target) ->
            Row(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { nav.topics(target) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(
                    painterResource(R.drawable.ic_chevron), contentDescription = null,
                    Modifier.padding(horizontal = 4.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MutedText(trail.last().first, style = MaterialTheme.typography.labelLarge)
    }
}
