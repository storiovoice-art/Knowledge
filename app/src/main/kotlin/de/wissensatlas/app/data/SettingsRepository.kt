package de.wissensatlas.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Hell"), DARK("Dunkel") }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val textScale: Float = 1f,
    val lineSpacing: Float = 1.5f,
    val interests: Set<String> = emptySet(),
    val channelUrl: String = "",
    val autoUpdate: Boolean = true,
    val wifiOnly: Boolean = true,
    val refreshData: Boolean = false,
    val wikiContact: String = "",
    val wikiEnglish: Boolean = false,
    val sync: SyncStatus = SyncStatus(),
)

data class SyncStatus(
    val lastSuccess: Long? = null,
    val error: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
)

class SettingsRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<Settings> = store.data.map(::read).distinctUntilChanged()

    suspend fun setTheme(value: ThemeMode) = store.edit { it[THEME] = value.name }.let {}
    suspend fun setTextScale(value: Float) = store.edit { it[TEXT_SCALE] = value.coerceIn(0.85f, 1.6f) }.let {}
    suspend fun setLineSpacing(value: Float) = store.edit { it[LINE_SPACING] = value.coerceIn(1.3f, 2f) }.let {}
    suspend fun setInterests(value: Set<String>) = store.edit { it[INTERESTS] = value }.let {}
    suspend fun setAutoUpdate(value: Boolean) = store.edit { it[AUTO_UPDATE] = value }.let {}
    suspend fun setWifiOnly(value: Boolean) = store.edit { it[WIFI_ONLY] = value }.let {}
    suspend fun setRefreshData(value: Boolean) = store.edit { it[REFRESH_DATA] = value }.let {}
    suspend fun setWikiContact(value: String) = store.edit { it[WIKI_CONTACT] = value.trim() }.let {}
    suspend fun setWikiEnglish(value: Boolean) = store.edit { it[WIKI_ENGLISH] = value }.let {}

    /** Ein anderer Kanal beginnt ohne die Merkmale des vorherigen. */
    suspend fun setChannelUrl(value: String) = store.edit {
        it[CHANNEL_URL] = value.trim()
        listOf(SYNC_ERROR, SYNC_ETAG, SYNC_MODIFIED).forEach { key -> it.remove(key) }
        it.remove(SYNC_SUCCESS)
    }.let {}

    suspend fun recordSync(at: Long, etag: String?, lastModified: String?) = store.edit {
        it[SYNC_SUCCESS] = at
        it.remove(SYNC_ERROR)
        if (etag != null) it[SYNC_ETAG] = etag
        if (lastModified != null) it[SYNC_MODIFIED] = lastModified
    }.let {}

    suspend fun recordSyncError(message: String) = store.edit { it[SYNC_ERROR] = message }.let {}

    private fun read(p: Preferences) = Settings(
        theme = p[THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM,
        textScale = p[TEXT_SCALE] ?: 1f,
        lineSpacing = p[LINE_SPACING] ?: 1.5f,
        interests = p[INTERESTS].orEmpty(),
        channelUrl = p[CHANNEL_URL].orEmpty(),
        autoUpdate = p[AUTO_UPDATE] ?: true,
        wifiOnly = p[WIFI_ONLY] ?: true,
        refreshData = p[REFRESH_DATA] ?: false,
        wikiContact = p[WIKI_CONTACT].orEmpty(),
        wikiEnglish = p[WIKI_ENGLISH] ?: false,
        sync = SyncStatus(p[SYNC_SUCCESS], p[SYNC_ERROR], p[SYNC_ETAG], p[SYNC_MODIFIED]),
    )

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val TEXT_SCALE = floatPreferencesKey("text_scale")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val INTERESTS = stringSetPreferencesKey("interests")
        val CHANNEL_URL = stringPreferencesKey("channel_url")
        val AUTO_UPDATE = booleanPreferencesKey("auto_update")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val REFRESH_DATA = booleanPreferencesKey("refresh_data")
        val WIKI_CONTACT = stringPreferencesKey("wiki_contact")
        val WIKI_ENGLISH = booleanPreferencesKey("wiki_english")
        val SYNC_SUCCESS = longPreferencesKey("sync_success")
        val SYNC_ERROR = stringPreferencesKey("sync_error")
        val SYNC_ETAG = stringPreferencesKey("sync_etag")
        val SYNC_MODIFIED = stringPreferencesKey("sync_modified")
    }
}
