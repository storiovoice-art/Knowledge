package de.wissensatlas.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.wissensatlas.app.data.ContentDatabase
import de.wissensatlas.app.data.PersonalDatabase
import de.wissensatlas.core.Article
import de.wissensatlas.core.ContentJson
import de.wissensatlas.core.ContentPackage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

object TestSupport {
    val context: Context get() = ApplicationProvider.getApplicationContext()
    fun contentDb() = Room.inMemoryDatabaseBuilder(context, ContentDatabase::class.java).build()
    fun personalDb() = Room.inMemoryDatabaseBuilder(context, PersonalDatabase::class.java).build()

    private fun file(path: String) = File(System.getProperty("wissensatlas.content"), path).readBytes()
    val start get() = file("start/wissensatlas-start.json")
    val update get() = file("updates/beispiel-update.json")

    val expansion get() = file("pakete/erweiterung-1.json")

    fun startPackage() = ContentJson.decodeFromString(ContentPackage.serializer(), start.toString(Charsets.UTF_8))
    fun encode(value: ContentPackage) = ContentJson.encodeToString(ContentPackage.serializer(), value).toByteArray()
    fun update(vararg articles: Article, version: Int = 1) = ContentPackage(1, "test", version, "Test", articles = articles.toList())
}

/** Ersetzt die echte App-Klasse, wenn ein Test nur Datenbanken braucht. */
class PlainApp : android.app.Application()

/** Beendet alle Leser, bevor die Datenbank geschlossen wird. Room öffnet sie sonst mitten in einer Transaktion erneut. */
fun CoroutineScope.stopAndWait() = runBlocking { withTimeout(20_000) { this@stopAndWait.coroutineContext.job.cancelAndJoin() } }
