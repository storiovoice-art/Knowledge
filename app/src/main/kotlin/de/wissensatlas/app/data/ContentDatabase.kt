package de.wissensatlas.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Austauschbarer Wissensbestand. Persönliche Daten liegen in einer eigenen Datenbank. */
@Database(
    entities = [
        ArticleRow::class, ArticleFts::class, RemovedArticleRow::class, SourceRow::class, JsonRow::class,
        PackageRow::class, ChangeRow::class, ObservationRow::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ContentDatabase : RoomDatabase() {
    abstract fun content(): ContentDao
    abstract fun observations(): ObservationDao
}

@Entity(tableName = "article")
data class ArticleRow(
    @PrimaryKey val id: String,
    val revision: Int,
    val title: String,
    val subject: String,
    /** Vollständiger Artikel als geprüftes JSON. */
    val json: String,
    val fingerprint: String,
    val packageId: String,
    /** Nur gesetzt, wenn der Artikel nach der Erstinstallation hinzukam oder geändert wurde. */
    val changedAt: Long?,
    val isNew: Boolean,
)

@Fts4(notIndexed = ["articleId"])
@Entity(tableName = "article_fts")
data class ArticleFts(val articleId: String, val title: String, val alias: String, val body: String)

@Entity(tableName = "removed_article")
data class RemovedArticleRow(
    @PrimaryKey val id: String,
    val revision: Int,
    val title: String,
    val reason: String,
    val replacedBy: String?,
    val removedAt: Long,
)

@Entity(tableName = "source")
data class SourceRow(@PrimaryKey val id: String, val organization: String, val title: String, val url: String, val json: String)

/** Fächer, Filterfelder, Vergleiche und Zeitleisten. */
@Entity(tableName = "document", primaryKeys = ["kind", "id"])
data class JsonRow(val kind: String, val id: String, val json: String) {
    companion object {
        const val SUBJECT = "fach"
        const val FACET = "filterfeld"
        const val COMPARISON = "vergleich"
        const val TIMELINE = "zeitleiste"
    }
}

@Entity(tableName = "package")
data class PackageRow(
    @PrimaryKey val id: String,
    val version: Int,
    val title: String,
    val installedAt: Long,
    /** „app“, „datei“ oder „kanal“. */
    val origin: String,
)

@Entity(tableName = "change_log")
data class ChangeRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val packageTitle: String,
    val packageId: String,
    val version: Int,
    val origin: String,
    /** Lesbare Zeilen, eine Änderung je Zeile. */
    val summary: String,
)

@Entity(tableName = "observation", primaryKeys = ["indicator", "country"])
data class ObservationRow(
    val indicator: String,
    val country: String,
    val year: Int,
    val value: Double,
    val fetchedAt: Long,
)

@Dao
interface ContentDao {
    @Query("SELECT * FROM article") suspend fun articlesNow(): List<ArticleRow>
    @Query("SELECT * FROM source") suspend fun sourcesNow(): List<SourceRow>
    @Query("SELECT id FROM source") suspend fun sourceIds(): List<String>
    @Query("SELECT * FROM document") suspend fun documentsNow(): List<JsonRow>
    @Query("SELECT * FROM document WHERE kind = :kind") suspend fun documentsNow(kind: String): List<JsonRow>
    @Query("SELECT * FROM removed_article") suspend fun removedNow(): List<RemovedArticleRow>
    @Query("SELECT * FROM package ORDER BY title") fun packages(): Flow<List<PackageRow>>
    @Query("SELECT * FROM package") suspend fun packagesNow(): List<PackageRow>
    @Query("SELECT * FROM change_log ORDER BY at DESC, id DESC LIMIT 50") fun changes(): Flow<List<ChangeRow>>

    @Query("SELECT articleId FROM article_fts WHERE article_fts MATCH :expression")
    suspend fun match(expression: String): List<String>

    @Upsert suspend fun putArticles(rows: List<ArticleRow>)
    @Insert suspend fun putFts(rows: List<ArticleFts>)
    @Upsert suspend fun putSources(rows: List<SourceRow>)
    @Upsert suspend fun putDocuments(rows: List<JsonRow>)
    @Upsert suspend fun putRemoved(rows: List<RemovedArticleRow>)
    @Upsert suspend fun putPackage(row: PackageRow)
    @Insert suspend fun addChange(row: ChangeRow)

    @Query("DELETE FROM article_fts WHERE articleId IN (:ids)") suspend fun deleteFts(ids: List<String>)
    @Query("DELETE FROM article WHERE id IN (:ids)") suspend fun deleteArticles(ids: List<String>)
    @Query("DELETE FROM removed_article WHERE id IN (:ids)") suspend fun deleteRemoved(ids: List<String>)
}

@Dao
interface ObservationDao {
    @Query("SELECT * FROM observation WHERE indicator = :indicator AND country = :country")
    fun observe(indicator: String, country: String): Flow<ObservationRow?>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(row: ObservationRow)
}
