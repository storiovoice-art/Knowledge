package de.wissensatlas.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Sicherungsdatei der persönlichen Daten. Enthält keine Artikeltexte und keine Zugangsdaten. */
@Serializable
data class PersonalBackup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val bookmarks: List<BookmarkRow> = emptyList(),
    val refresh: List<RefreshRow> = emptyList(),
    val reading: List<ReadingRow> = emptyList(),
    val notes: List<NoteRow> = emptyList(),
    val collections: List<BackupCollection> = emptyList(),
    val links: List<WebLinkRow> = emptyList(),
) {
    val entryCount get() = bookmarks.size + refresh.size + reading.size + notes.size + collections.size + links.size

    companion object {
        const val FORMAT = "wissensatlas-persoenlich"
        const val VERSION = 1
    }
}

@Serializable
data class BackupCollection(val name: String, val createdAt: Long, val items: List<CollectionItemRow>)

class PersonalRepository(private val db: PersonalDatabase, private val now: () -> Long = System::currentTimeMillis) {
    val dao = db.personal()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    suspend fun opened(id: String, title: String) {
        val old = dao.readingOf(id)
        dao.put(old?.copy(title = title, openedAt = now()) ?: ReadingRow(id, title, now()))
    }

    suspend fun setBookmark(id: String, title: String, on: Boolean) =
        if (on) dao.put(BookmarkRow(id, title, now())) else dao.deleteBookmark(id)

    suspend fun setRefresh(id: String, title: String, on: Boolean) =
        if (on) dao.put(RefreshRow(id, title, now())) else dao.deleteRefresh(id)

    suspend fun saveNote(id: String, title: String, text: String) =
        if (text.isBlank()) dao.deleteNote(id) else dao.put(NoteRow(id, title, text.trim(), now()))

    /** Liefert die vorhandene Sammlung, falls der Name schon vergeben ist. */
    suspend fun createCollection(name: String): Long? {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return null
        val id = dao.add(CollectionRow(name = clean, createdAt = now()))
        return if (id > 0) id else dao.collectionNamed(clean)?.id
    }

    suspend fun setInCollection(collection: Long, id: String, title: String, on: Boolean) =
        if (on) dao.add(CollectionItemRow(collection, id, title, now())) else dao.deleteItem(collection, id)

    suspend fun saveLink(url: String, title: String, origin: String) = dao.put(WebLinkRow(url, title, origin, now()))

    suspend fun export(): String {
        val items = dao.items().first().groupBy { it.collectionId }
        val backup = PersonalBackup(
            bookmarks = dao.bookmarks().first(),
            refresh = dao.refresh().first(),
            reading = dao.reading().first(),
            notes = dao.notes().first(),
            collections = dao.collections().first().map { BackupCollection(it.name, it.createdAt, items[it.id].orEmpty()) },
            links = dao.links().first(),
        )
        return json.encodeToString(PersonalBackup.serializer(), backup)
    }

    /** Ergänzt die vorhandenen Daten; bei Notizen und Lesestellen gewinnt der neuere Eintrag. */
    suspend fun restore(text: String): Result<Int> {
        val backup = try {
            json.decodeFromString(PersonalBackup.serializer(), text)
        } catch (_: IllegalArgumentException) {
            return Result.failure(IllegalArgumentException("Die Datei ist keine Wissensatlas-Sicherung."))
        }
        if (backup.format != PersonalBackup.FORMAT) {
            return Result.failure(IllegalArgumentException("Die Datei ist keine Wissensatlas-Sicherung."))
        }
        if (backup.version > PersonalBackup.VERSION) {
            return Result.failure(IllegalArgumentException("Die Sicherung stammt aus einer neueren App-Version."))
        }
        db.withTransaction {
            backup.bookmarks.forEach { dao.put(it) }
            backup.refresh.forEach { dao.put(it) }
            backup.reading.forEach { r -> if ((dao.readingOf(r.articleId)?.openedAt ?: 0) < r.openedAt) dao.put(r) }
            backup.notes.forEach { n -> if ((dao.noteOf(n.articleId)?.updatedAt ?: 0) < n.updatedAt) dao.put(n) }
            backup.links.filter { it.url.startsWith("https://") }.forEach { dao.put(it) }
            backup.collections.forEach { c ->
                val id = createCollection(c.name) ?: return@forEach
                c.items.forEach { dao.add(it.copy(collectionId = id)) }
            }
        }
        return Result.success(backup.entryCount)
    }
}
