package de.wissensatlas.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * Merkliste, Sammlungen, Verlauf und Notizen. Bleibt bei Inhaltsupdates unberührt.
 * Der Titel wird mitgespeichert, damit auch entfernte Artikel erkennbar bleiben.
 */
@Database(
    entities = [
        BookmarkRow::class, RefreshRow::class, ReadingRow::class, NoteRow::class,
        CollectionRow::class, CollectionItemRow::class, WebLinkRow::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PersonalDatabase : RoomDatabase() {
    abstract fun personal(): PersonalDao
}

@Serializable
@Entity(tableName = "bookmark")
data class BookmarkRow(@PrimaryKey val articleId: String, val title: String, val savedAt: Long)

/** „Später auffrischen“. */
@Serializable
@Entity(tableName = "refresh")
data class RefreshRow(@PrimaryKey val articleId: String, val title: String, val savedAt: Long)

@Serializable
@Entity(tableName = "reading")
data class ReadingRow(
    @PrimaryKey val articleId: String,
    val title: String,
    val openedAt: Long,
    val itemIndex: Int = 0,
    val itemOffset: Int = 0,
    val finished: Boolean = false,
)

@Serializable
@Entity(tableName = "note")
data class NoteRow(@PrimaryKey val articleId: String, val title: String, val text: String, val updatedAt: Long)

@Serializable
@Entity(tableName = "collection", indices = [Index("name", unique = true)])
data class CollectionRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdAt: Long)

@Serializable
@Entity(
    tableName = "collection_item",
    primaryKeys = ["collectionId", "articleId"],
    foreignKeys = [
        ForeignKey(
            entity = CollectionRow::class, parentColumns = ["id"], childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CollectionItemRow(val collectionId: Long, val articleId: String, val title: String, val addedAt: Long)

/** Gespeicherte externe Links mit sichtbarer Herkunft. */
@Serializable
@Entity(tableName = "web_link")
data class WebLinkRow(@PrimaryKey val url: String, val title: String, val origin: String, val savedAt: Long)

@Dao
interface PersonalDao {
    @Query("SELECT * FROM bookmark ORDER BY savedAt DESC") fun bookmarks(): Flow<List<BookmarkRow>>
    @Query("SELECT * FROM refresh ORDER BY savedAt DESC") fun refresh(): Flow<List<RefreshRow>>
    @Query("SELECT * FROM reading ORDER BY openedAt DESC") fun reading(): Flow<List<ReadingRow>>
    @Query("SELECT * FROM note ORDER BY updatedAt DESC") fun notes(): Flow<List<NoteRow>>
    @Query("SELECT * FROM collection ORDER BY name COLLATE NOCASE") fun collections(): Flow<List<CollectionRow>>
    @Query("SELECT * FROM collection_item ORDER BY addedAt DESC") fun items(): Flow<List<CollectionItemRow>>
    @Query("SELECT * FROM web_link ORDER BY savedAt DESC") fun links(): Flow<List<WebLinkRow>>
    @Query("SELECT * FROM reading WHERE articleId = :id") suspend fun readingOf(id: String): ReadingRow?
    @Query("SELECT * FROM note WHERE articleId = :id") suspend fun noteOf(id: String): NoteRow?
    @Query("SELECT * FROM collection WHERE name = :name") suspend fun collectionNamed(name: String): CollectionRow?

    @Upsert suspend fun put(row: BookmarkRow)
    @Upsert suspend fun put(row: RefreshRow)
    @Upsert suspend fun put(row: ReadingRow)
    @Upsert suspend fun put(row: NoteRow)
    @Upsert suspend fun put(row: WebLinkRow)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(row: CollectionRow): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(row: CollectionItemRow)

    @Query("UPDATE reading SET itemIndex = :index, itemOffset = :offset, finished = :finished WHERE articleId = :id")
    suspend fun savePosition(id: String, index: Int, offset: Int, finished: Boolean)

    @Query("DELETE FROM bookmark WHERE articleId = :id") suspend fun deleteBookmark(id: String)
    @Query("DELETE FROM refresh WHERE articleId = :id") suspend fun deleteRefresh(id: String)
    @Query("DELETE FROM reading WHERE articleId = :id") suspend fun deleteReading(id: String)
    @Query("DELETE FROM reading") suspend fun clearReading()
    @Query("DELETE FROM note WHERE articleId = :id") suspend fun deleteNote(id: String)
    @Query("DELETE FROM collection WHERE id = :id") suspend fun deleteCollection(id: Long)
    @Query("DELETE FROM collection_item WHERE collectionId = :collection AND articleId = :article")
    suspend fun deleteItem(collection: Long, article: String)
    @Query("DELETE FROM web_link WHERE url = :url") suspend fun deleteLink(url: String)

    @Transaction
    suspend fun toggleBookmark(id: String, title: String, now: Long, present: Boolean) =
        if (present) deleteBookmark(id) else put(BookmarkRow(id, title, now))
}
