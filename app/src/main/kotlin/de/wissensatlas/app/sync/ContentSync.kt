package de.wissensatlas.app.sync

import de.wissensatlas.app.data.ContentRepository
import de.wissensatlas.app.data.ImportOrigin
import de.wissensatlas.app.data.ObservationDao
import de.wissensatlas.app.data.ObservationRow
import de.wissensatlas.app.data.SettingsRepository
import de.wissensatlas.core.DataSeriesRef
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.net.ChannelClient
import de.wissensatlas.core.net.ChannelResult
import de.wissensatlas.core.net.ObservationResult
import de.wissensatlas.core.net.WorldBankClient
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncOutcome(val message: String, val ok: Boolean, val retry: Boolean = false)

/** Gleicht den eingerichteten Artikelkanal ab. Bei jedem Fehler bleibt der alte Bestand. */
class ContentSync(
    private val settings: SettingsRepository,
    private val content: ContentRepository,
    private val channel: ChannelClient,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val running = Mutex()

    suspend fun run(): SyncOutcome = running.withLock {
        val current = settings.settings.first()
        if (current.channelUrl.isBlank()) return@withLock SyncOutcome("Kein Artikelkanal eingerichtet.", ok = false)
        val versions = mutableMapOf<String, Int?>()
        content.packages.first().forEach { versions[it.id] = it.version }
        when (val result = channel.check(current.channelUrl, current.sync.etag, current.sync.lastModified) { versions[it] }) {
            ChannelResult.UpToDate -> {
                settings.recordSync(now(), null, null)
                SyncOutcome("Der Wissensbestand ist aktuell.", ok = true)
            }
            is ChannelResult.Failed -> failed(result.message, result.retryable)
            is ChannelResult.Update -> when (
                val check = content.import(result.bytes, ImportOrigin.CHANNEL, result.manifest)
            ) {
                is ImportCheck.Accepted -> {
                    settings.recordSync(now(), result.etag, result.lastModified)
                    SyncOutcome(check.describe(), ok = true)
                }
                is ImportCheck.Rejected -> failed(check.reason.message, retry = false)
            }
        }
    }

    private suspend fun failed(message: String, retry: Boolean): SyncOutcome {
        settings.recordSyncError(message)
        return SyncOutcome(message, ok = false, retry = retry)
    }
}

fun ImportCheck.Accepted.describe(): String {
    val parts = listOfNotNull(
        plan.added.size.takeIf { it > 0 }?.let { if (it == 1) "1 neuer Artikel" else "$it neue Artikel" },
        plan.changed.size.takeIf { it > 0 }?.let { if (it == 1) "1 geänderter Artikel" else "$it geänderte Artikel" },
        plan.removed.size.takeIf { it > 0 }?.let { if (it == 1) "1 entfernter Artikel" else "$it entfernte Artikel" },
    )
    return "„${plan.content.title}“ übernommen: " + parts.ifEmpty { listOf("keine Änderung an Artikeln") }.joinToString(", ") + "."
}

/** Datierte Jahreswerte. Ein Fehler überschreibt nie den letzten gültigen Stand. */
class DataSeriesSync(
    private val dao: ObservationDao,
    private val worldBank: WorldBankClient,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun observe(series: DataSeriesRef) = dao.observe(series.indicator, series.country)

    suspend fun refresh(series: DataSeriesRef): SyncOutcome = when (val r = worldBank.latest(series)) {
        is ObservationResult.Success -> {
            val o = r.observation
            dao.put(ObservationRow(o.indicator, o.country, o.year, o.value, now()))
            SyncOutcome("Jahreswert abgerufen.", ok = true)
        }
        ObservationResult.NoValue -> SyncOutcome("Der Dienst führt derzeit keinen Wert für diese Reihe.", ok = false)
        is ObservationResult.Failed -> SyncOutcome(r.message, ok = false, retry = r.retryable)
    }
}
