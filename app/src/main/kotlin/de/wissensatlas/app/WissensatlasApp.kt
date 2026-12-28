package de.wissensatlas.app

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.work.Configuration
import de.wissensatlas.app.data.ContentDatabase
import de.wissensatlas.app.data.ContentRepository
import de.wissensatlas.app.data.ImportOrigin
import de.wissensatlas.app.data.PersonalDatabase
import de.wissensatlas.app.data.PersonalRepository
import de.wissensatlas.app.data.SettingsRepository
import de.wissensatlas.app.sync.ContentSync
import de.wissensatlas.app.sync.DataSeriesSync
import de.wissensatlas.app.sync.SyncSchedule
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.net.ChannelClient
import de.wissensatlas.core.net.HttpFetcher
import de.wissensatlas.core.net.WikipediaClient
import de.wissensatlas.core.net.WorldBankClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Context.settingsStore by preferencesDataStore("einstellungen")

class WissensatlasApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    override val workManagerConfiguration = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
    }
}

/** Von Hand verdrahtete Abhängigkeiten; für diese App genügt das. */
class AppContainer(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val contentDb = Room.databaseBuilder(app, ContentDatabase::class.java, "wissen.db").build()
    private val personalDb = Room.databaseBuilder(app, PersonalDatabase::class.java, "persoenlich.db").build()
    private val http = HttpFetcher(userAgent = "Wissensatlas/${BuildConfig.VERSION_NAME} (Android)")

    val settings = SettingsRepository(app.settingsStore)
    val content = ContentRepository(contentDb, scope)
    val personal = PersonalRepository(personalDb)
    val contentSync = ContentSync(settings, content, ChannelClient(http))
    val dataSeries = DataSeriesSync(contentDb.observations(), WorldBankClient(http))
    val wikipedia = WikipediaClient(http)

    /** Fehler beim Einlesen des mitgelieferten Bestands, falls es einen gab. */
    val startError = MutableStateFlow<String?>(null)

    fun start() {
        scope.launch { startError.value = installBundled() }
        scope.launch {
            settings.settings
                .distinctUntilChanged { a, b ->
                    a.channelUrl == b.channelUrl && a.autoUpdate == b.autoUpdate &&
                        a.wifiOnly == b.wifiOnly && a.refreshData == b.refreshData
                }
                .collect { SyncSchedule.apply(app, it) }
        }
    }

    /** Ein bereits vorhandener gleicher oder neuerer Stand wird nicht überschrieben. */
    private suspend fun installBundled(): String? {
        val bytes = withContext(Dispatchers.IO) { app.assets.open(BUNDLED).use { it.readBytes() } }
        val result = content.import(bytes, ImportOrigin.APP)
        return (result as? ImportCheck.Rejected)
            ?.takeIf { it.reason != ImportCheck.Reason.OUTDATED }
            ?.let { it.reason.message + it.problems.firstOrNull()?.let { p -> " ($p)" }.orEmpty() }
    }

    private companion object {
        const val BUNDLED = "wissensatlas-start.json"
    }
}
