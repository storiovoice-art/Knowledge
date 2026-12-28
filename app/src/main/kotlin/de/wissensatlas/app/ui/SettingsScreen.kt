package de.wissensatlas.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.wissensatlas.app.AppContainer
import de.wissensatlas.app.BuildConfig
import de.wissensatlas.app.data.ImportOrigin
import de.wissensatlas.app.data.Settings
import de.wissensatlas.app.data.ThemeMode
import de.wissensatlas.app.sync.describe
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.PackageReader
import de.wissensatlas.core.PackageValidator
import de.wissensatlas.core.net.WikiContact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import kotlin.math.roundToInt

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    private fun work(block: suspend () -> String) {
        if (!busy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            message.value = try {
                block()
            } catch (_: IOException) {
                "Die Datei konnte nicht gelesen oder geschrieben werden."
            } catch (_: SecurityException) {
                "Kein Zugriff auf die gewählte Datei."
            } finally {
                busy.value = false
            }
        }
    }

    fun sync() = work { container.contentSync.run().message }

    fun importPackage(context: Context, uri: Uri) = work {
        val bytes = context.read(uri, PackageReader.MAX_PACKAGE_BYTES)
            ?: return@work ImportCheck.Reason.TOO_LARGE.message
        when (val check = container.content.import(bytes, ImportOrigin.FILE)) {
            is ImportCheck.Accepted -> check.describe()
            is ImportCheck.Rejected ->
                (listOf(check.reason.message) + check.problems.take(5) + "Der bisherige Bestand ist unverändert.").joinToString("\n")
        }
    }

    fun exportPersonal(context: Context, uri: Uri) = work {
        val text = container.personal.export()
        withContext(Dispatchers.IO) {
            (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(text.toByteArray()) }
        }
        "Persönliche Daten gesichert."
    }

    fun importPersonal(context: Context, uri: Uri) = work {
        val bytes = context.read(uri, PackageReader.MAX_PACKAGE_BYTES) ?: return@work "Die Datei ist zu groß."
        container.personal.restore(bytes.toString(Charsets.UTF_8))
            .fold({ "Sicherung eingelesen: $it Einträge." }, { it.message.orEmpty() })
    }

    /** Liest höchstens [limit] Bytes; null bei größeren Dateien. */
    private suspend fun Context.read(uri: Uri, limit: Int): ByteArray? = withContext(Dispatchers.IO) {
        (contentResolver.openInputStream(uri) ?: throw IOException()).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) return@use out.toByteArray()
                out.write(buffer, 0, n)
                if (out.size() > limit) return@use null
            }
            @Suppress("UNREACHABLE_CODE") null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(nav: AppNav) {
    val container = LocalContainer.current
    val content = LocalContent.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model = appViewModel { c, _ -> SettingsViewModel(c) }
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val packages by container.content.packages.collectAsStateWithLifecycle(emptyList())
    val changes by container.content.changeLog.collectAsStateWithLifecycle(emptyList())
    val message by model.message.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val repo = container.settings

    val openPackage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { model.importPackage(context.applicationContext, it) }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { model.importPersonal(context.applicationContext, it) }
    }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { model.exportPersonal(context.applicationContext, it) }
    }

    DetailScaffold("Einstellungen", nav.back) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
            PageColumn(Modifier.padding(bottom = 48.dp)) {
                SectionTitle("Darstellung")
                ReadingSettings()

                SectionTitle("Deine Themen")
                MutedText("Freiwillig. Die Auswahl ordnet nur die Startseite, alle Fächer bleiben offen.")
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val used = content.heads.map { it.subject }.toSet()
                    content.subjects.filter { it.id in used }.forEach { subject ->
                        val on = subject.id in settings.interests
                        FilterChip(on, {
                            scope.launch { repo.setInterests(if (on) settings.interests - subject.id else settings.interests + subject.id) }
                        }, { Text(subject.title) })
                    }
                }

                SectionTitle("Wissensbestand")
                Text("${content.heads.size} Artikel, ${content.sources.size} Quellen", style = MaterialTheme.typography.bodyLarge)
                packages.forEach {
                    LabeledLine(it.title, "Inhaltsversion ${it.version}, übernommen am ${formatDate(it.installedAt)}", Modifier.padding(top = 4.dp))
                }
                OutlinedButton(
                    { openPackage.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                    Modifier.padding(top = 12.dp).heightIn(min = 48.dp), enabled = !busy,
                ) { Text("Wissenspaket aus Datei öffnen") }
                message?.let {
                    Text(
                        it, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary,
                    )
                }

                SectionTitle("Artikelkanal")
                ChannelSettings(settings, busy, model::sync)
                if (changes.isNotEmpty()) {
                    SectionTitle("Änderungsübersicht")
                    changes.take(10).forEach { change ->
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text("${change.packageTitle}, Version ${change.version}", style = MaterialTheme.typography.titleSmall)
                            MutedText("${formatDateTime(change.at)}, ${change.origin}")
                            if (change.summary.isNotBlank()) Text(change.summary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                SectionTitle("Datierte Kennzahlen")
                MutedText("Der Beitrag „Inflation“ kann einen Jahreswert der Weltbank anzeigen. Abrufen geht dort jederzeit von Hand.")
                SwitchRow("Wöchentlich im Hintergrund auffrischen", settings.refreshData) { scope.launch { repo.setRefreshData(it) } }

                SectionTitle("Online nachschlagen")
                WikiSettings(settings)

                SectionTitle("Persönliche Daten")
                MutedText(
                    "Merkliste, Sammlungen, Verlauf und Notizen liegen nur auf diesem Gerät. " +
                        "Sichere sie, bevor du die Testversion wechselst oder deinstallierst.",
                )
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ saveBackup.launch("wissensatlas-sicherung-${LocalDate.now()}.json") }, Modifier.heightIn(min = 48.dp), enabled = !busy) {
                        Text("Sichern")
                    }
                    OutlinedButton(
                        { openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        Modifier.heightIn(min = 48.dp), enabled = !busy,
                    ) { Text("Sicherung einlesen") }
                }

                SectionTitle("Verbindungen nach außen")
                listOf(
                    "Artikelkanal" to "nur mit der von dir eingetragenen Adresse",
                    "Weltbank (api.worldbank.org)" to "beim Abruf eines Jahreswerts, wöchentlich nur wenn eingeschaltet",
                    "Wikipedia (de/en.wikipedia.org)" to "erst nach dem Antippen von „In der Wikipedia suchen“",
                    "Browser" to "beim Öffnen eines Quellenlinks",
                ).forEach { (name, whenUsed) -> LabeledLine(name, whenUsed, Modifier.padding(top = 4.dp)) }
                MutedText("Keine Werbung, keine Analyse, kein Konto.", Modifier.padding(top = 8.dp))

                SectionTitle("Über die App")
                LabeledLine("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                LabeledLine("Schriften", "Newsreader und Source Sans 3, SIL Open Font License 1.1")
                LabeledLine("Symbole", "Material Symbols, Apache License 2.0")
            }
        }
    }
}

@Composable
private fun ChannelSettings(settings: Settings, busy: Boolean, onSync: () -> Unit) {
    val repo = LocalContainer.current.settings
    val scope = rememberCoroutineScope()
    var url by rememberSaveable(settings.channelUrl) { mutableStateOf(settings.channelUrl) }
    val clean = url.trim()
    val problem = if (clean.isEmpty()) null else PackageValidator.checkUrl(clean)

    if (settings.channelUrl.isBlank()) {
        Text("Kein Artikelkanal eingerichtet", style = MaterialTheme.typography.bodyLarge)
        MutedText("Die App ist ohne Kanal vollständig nutzbar. Neue Artikel kannst du auch als Datei öffnen.")
    } else {
        settings.sync.lastSuccess?.let { LabeledLine("Letzter erfolgreicher Abgleich", formatDateTime(it)) }
            ?: MutedText("Noch kein erfolgreicher Abgleich.")
        settings.sync.error?.let {
            Text("Letzter Versuch: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
        }
    }
    OutlinedTextField(
        url, { url = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("HTTPS-Adresse der manifest.json") },
        singleLine = true, isError = problem != null, supportingText = problem?.let { { Text(it) } },
    )
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (clean != settings.channelUrl) {
            Button({ scope.launch { repo.setChannelUrl(clean) } }, Modifier.heightIn(min = 48.dp), enabled = problem == null) {
                Text(if (clean.isEmpty()) "Kanal entfernen" else "Adresse übernehmen")
            }
        } else if (settings.channelUrl.isNotBlank()) {
            Button(onSync, Modifier.heightIn(min = 48.dp), enabled = !busy) { Text(if (busy) "Wird abgeglichen" else "Jetzt aktualisieren") }
        }
    }
    if (settings.channelUrl.isNotBlank()) {
        SwitchRow("Täglich automatisch prüfen", settings.autoUpdate) { scope.launch { repo.setAutoUpdate(it) } }
    }
    SwitchRow("Hintergrundabruf nur im WLAN", settings.wifiOnly) { scope.launch { repo.setWifiOnly(it) } }
}

@Composable
private fun WikiSettings(settings: Settings) {
    val repo = LocalContainer.current.settings
    val scope = rememberCoroutineScope()
    var contact by rememberSaveable(settings.wikiContact) { mutableStateOf(settings.wikiContact) }
    val valid = contact.isBlank() || WikiContact.isValid(contact)
    MutedText(
        "Wikimedia verlangt, dass sich Apps mit einer Kontaktangabe des Projekts melden. Sie wird bei jeder Suche mitgesendet. " +
            "Trage eine Projektseite oder eine Adresse ein, die du dafür freigibst. Ohne Angabe öffnet die Suche den Browser.",
    )
    OutlinedTextField(
        contact, { contact = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Projektkontakt (https://… oder E-Mail)") },
        singleLine = true, isError = !valid, supportingText = if (valid) null else ({ Text("Bitte eine vollständige HTTPS- oder E-Mail-Adresse.") }),
    )
    if (contact.trim() != settings.wikiContact) {
        Button({ scope.launch { repo.setWikiContact(contact) } }, Modifier.padding(top = 8.dp).heightIn(min = 48.dp), enabled = valid) {
            Text("Kontakt übernehmen")
        }
    }
    SwitchRow("Auch englische Wikipedia anbieten", settings.wikiEnglish) { scope.launch { repo.setWikiEnglish(it) } }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null)
    }
}

/** Schriftgröße, Zeilenabstand und Farbmodus; in den Einstellungen und direkt im Artikel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingSettings() {
    val repo = LocalContainer.current.settings
    val settings by repo.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    ChoiceRow(ThemeMode.entries.map { it to it.label }, settings.theme) { scope.launch { repo.setTheme(it) } }
    val percent = (settings.textScale * 100).roundToInt()
    ValueSlider("Schriftgröße", settings.textScale, 0.85f..1.6f, 14, { "$percent %" }) { scope.launch { repo.setTextScale(it) } }
    ValueSlider("Zeilenabstand", settings.lineSpacing, 1.3f..2f, 6, { "%.1f".format(java.util.Locale.GERMANY, settings.lineSpacing) }) {
        scope.launch { repo.setLineSpacing(it) }
    }
    Text(
        "So liest sich ein Absatz: Der Großteil der Verbündeten hielt zu Rom.",
        Modifier.padding(top = 8.dp), style = LocalReadingStyle.current.body(),
    )
}

@Composable
private fun ValueSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    display: () -> String,
    onChange: (Float) -> Unit,
) {
    // Während des Ziehens zählt der lokale Wert, gespeichert wird beim Loslassen.
    var dragging by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(top = 12.dp)) {
        Text("$label: ${display()}", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        Slider(
            dragging, { dragging = it }, onValueChangeFinished = { onChange(dragging) }, valueRange = range, steps = steps,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = display() },
        )
    }
}
