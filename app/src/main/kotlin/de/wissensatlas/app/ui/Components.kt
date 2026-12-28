package de.wissensatlas.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ContentState
import de.wissensatlas.core.ArticleHead
import de.wissensatlas.core.RichText
import de.wissensatlas.core.Source
import de.wissensatlas.core.keepEraTogether
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

val PagePadding: Dp = 20.dp
val ReadingWidth: Dp = 680.dp

fun formatDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.GERMANY).format(Date(millis))
fun formatDateTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.GERMANY).format(Date(millis))
fun formatIsoDate(iso: String): String =
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY))

fun languageName(code: String): String = when (code) {
    "de" -> "Deutsch"
    "en" -> "Englisch"
    "fr" -> "Französisch"
    "la" -> "Latein"
    else -> code
}

/** Öffnet eine Adresse im Browser. Die App selbst lädt fremde Seiten nicht. */
fun Context.openUrl(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Keine App zum Öffnen von Links gefunden.", Toast.LENGTH_LONG).show()
    }
}

/** Zentriert Inhalte auf großen Displays auf eine lesbare Breite. */
@Composable
fun PageColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(modifier.widthIn(max = ReadingWidth).fillMaxWidth().padding(horizontal = PagePadding), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { AppIconButton(R.drawable.ic_back, "Zurück", onBack) },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
}

@Composable
fun AppIconButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) { Icon(painterResource(icon), contentDescription = label) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 28.dp, bottom = 4.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        action?.invoke()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) =
    HorizontalDivider(modifier, thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun MutedText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodySmall) =
    Text(text, modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)

fun ArticleHead.meta(content: ContentState): String =
    listOf(content.subjectTitle(subject), type.label, "$readingMinutes Min.").joinToString(" · ")

/** Listenzeile im Stil eines Inhaltsverzeichnisses. */
@Composable
fun ArticleListItem(
    head: ArticleHead,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val content = LocalContent.current
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 14.dp),
            ) {
                Text(head.title, style = MaterialTheme.typography.titleLarge)
                Text(head.question, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyMedium)
                MutedText(note ?: head.meta(content), Modifier.padding(top = 6.dp))
            }
            trailing?.invoke()
        }
        Hairline()
    }
}

/** Zeile für Unterthemen, Zugänge und ähnliche Ziele. */
@Composable
fun NavigationRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null, count: Int? = null) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail != null) MutedText(detail, Modifier.padding(top = 2.dp))
            }
            if (count != null) {
                MutedText("$count", Modifier.semantics { contentDescription = if (count == 1) "1 Beitrag" else "$count Beiträge" })
            }
            Icon(
                painterResource(R.drawable.ic_chevron), contentDescription = null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Hairline()
    }
}

@Composable
fun EmptyState(title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        MutedText(text, style = MaterialTheme.typography.bodyMedium)
        action?.invoke()
    }
}

/** Absatz mit anklickbaren Fachbegriffen. Verweise auf fehlende Artikel erscheinen als normaler Text. */
@Composable
fun RichParagraph(raw: String, style: TextStyle, onTerm: (String) -> Unit, modifier: Modifier = Modifier, lead: String? = null) {
    val content = LocalContent.current
    val linkStyle = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    val text = buildAnnotatedString {
        if (lead != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("$lead ") }
        RichText.parse(raw).forEach { span ->
            if (span is RichText.TermLink && span.articleId in content.articles) {
                withLink(LinkAnnotation.Clickable(span.articleId, TextLinkStyles(linkStyle)) { onTerm(span.articleId) }) {
                    append(span.text.keepEraTogether())
                }
            } else {
                append(span.text.keepEraTogether())
            }
        }
    }
    Text(text, modifier, style = style, color = MaterialTheme.colorScheme.onBackground)
}

/** Belege eines Absatzes als einzeln antippbare Kurzverweise. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceRefs(ids: List<String>, onSource: (String) -> Unit, modifier: Modifier = Modifier) {
    val sources = LocalContent.current.sources
    if (ids.isEmpty()) return
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ids.forEach { id ->
            val label = sources[id]?.shortLabel ?: id
            Box(
                Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Quelle anzeigen") { onSource(id) }
                    .semantics { contentDescription = "Beleg: $label" },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("$label [$id]", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)
                .navigationBarsPadding(),
            content = content,
        )
    }
}

@Composable
fun SourceSheet(sourceId: String, onDismiss: () -> Unit) {
    val source = LocalContent.current.sources[sourceId]
    val context = LocalContext.current
    BottomSheet(onDismiss) {
        if (source == null) {
            Text("Diese Quelle ist im aktuellen Bestand nicht vorhanden.", style = MaterialTheme.typography.bodyLarge)
        } else {
            SourceDetails(source)
            Spacer(Modifier.size(20.dp))
            Button(onClick = { context.openUrl(source.url) }, Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_external), contentDescription = null, Modifier.size(20.dp))
                Text("Originalseite öffnen", Modifier.padding(start = 8.dp))
            }
            MutedText("Öffnet den Browser und benötigt eine Verbindung.", Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun SourceDetails(source: Source) {
    Text(source.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text(
        listOfNotNull(source.author, source.organization).joinToString(", "),
        Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        source.locator?.let { LabeledLine("Fundstelle", it) }
        LabeledLine("Sprache", languageName(source.language))
        source.published?.let { LabeledLine("Veröffentlicht", it) }
        source.retrieved?.let { LabeledLine("Zuletzt abgerufen", formatIsoDate(it)) }
        LabeledLine("Kennung", source.id)
        LabeledLine("Adresse", source.url)
    }
}

@Composable
fun LabeledLine(label: String, value: String, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("$label: ") }
            append(value)
        },
        modifier,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Kurzerklärung eines Begriffs mit Sprung zum Artikel. */
@Composable
fun TermSheet(articleId: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val head = LocalContent.current.head(articleId) ?: return
    BottomSheet(onDismiss) {
        Text(head.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text(head.question, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
        Text(head.teaser, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpen, Modifier.heightIn(min = 48.dp)) { Text("Artikel öffnen") }
            TextButton(onClick = onDismiss, Modifier.heightIn(min = 48.dp)) { Text("Weiterlesen") }
        }
    }
}

/** Auswahl aus wenigen Möglichkeiten. Bei sehr großer Schrift untereinander, damit kein Wort zerbricht. */
@Composable
fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    if (LocalDensity.current.fontScale <= 1.3f) {
        SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (value, label) ->
                SegmentedButton(
                    selected = value == selected, onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size), modifier = Modifier.heightIn(min = 48.dp), icon = {},
                ) { Text(label) }
            }
        }
    } else {
        Column(modifier.fillMaxWidth().selectableGroup()) {
            options.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(value == selected, role = Role.RadioButton) { onSelect(value) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = value == selected, onClick = null)
                    Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
