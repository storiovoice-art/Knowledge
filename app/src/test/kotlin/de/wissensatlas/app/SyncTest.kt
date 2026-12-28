package de.wissensatlas.app

import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import de.wissensatlas.app.data.ContentDatabase
import de.wissensatlas.app.data.ContentRepository
import de.wissensatlas.app.data.ImportOrigin
import de.wissensatlas.app.data.PersonalDatabase
import de.wissensatlas.app.data.PersonalRepository
import de.wissensatlas.app.data.Settings
import de.wissensatlas.app.data.SettingsRepository
import de.wissensatlas.app.sync.ContentSync
import de.wissensatlas.app.sync.DataSeriesSync
import de.wissensatlas.app.sync.SyncSchedule
import de.wissensatlas.core.ChannelManifest
import de.wissensatlas.core.Checksums
import de.wissensatlas.core.ImportCheck
import de.wissensatlas.core.net.ChannelClient
import de.wissensatlas.core.net.HttpFetcher
import de.wissensatlas.core.net.WorldBankClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Abgleich, Kennzahlen und Zeitplanung. Alle Antworten kommen von einem lokalen Testserver. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlainApp::class, sdk = [35])
class SyncTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val server = MockWebServer()
    private val db = TestSupport.contentDb()
    private val content = ContentRepository(db, scope)
    private lateinit var http: HttpFetcher
    private lateinit var settings: SettingsRepository

    @Before fun start() = runBlocking {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.start()
        http = HttpFetcher(
            OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
                .retryOnConnectionFailure(false).build(),
            timeoutSeconds = 5,
        )
        settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("e.preferences_pb") })
        assertTrue(content.import(TestSupport.start, ImportOrigin.APP) is ImportCheck.Accepted)
        content.state.first { it.loaded }
        Unit
    }

    @After fun stop() {
        server.shutdown()
        scope.stopAndWait()
        db.close()
    }

    private fun manifest(bytes: ByteArray, sha: String = Checksums.sha256(bytes)) = MockResponse().setHeader("ETag", "\"a1\"").setBody(
        Json.encodeToString(
            ChannelManifest.serializer(), ChannelManifest(1, "beispiel-update", 1, "paket.json", bytes.size.toLong(), sha, "Beispiel"),
        ),
    )

    private suspend fun inflationRevision() = content.state.first { it.loaded }.articles.getValue("inflation").revision

    @Test fun `Kanal liefert Update, danach meldet er keinen neuen Stand`() = runBlocking {
        val sync = ContentSync(settings, content, ChannelClient(http)) { 42L }
        settings.setChannelUrl(server.url("/manifest.json").toString())
        server.enqueue(manifest(TestSupport.update))
        server.enqueue(MockResponse().setBody(Buffer().write(TestSupport.update)))
        val first = sync.run()
        assertTrue(first.message, first.ok)
        content.state.first { it.articles.getValue("inflation").revision == 2 }
        assertEquals(42L, settings.settings.first().sync.lastSuccess)

        server.enqueue(MockResponse().setResponseCode(304))
        assertEquals("Der Wissensbestand ist aktuell.", sync.run().message)
        repeat(2) { server.takeRequest() }
        assertEquals("\"a1\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test fun `Verfälschtes Paket und Ausfall lassen den Bestand unverändert`() = runBlocking {
        val sync = ContentSync(settings, content, ChannelClient(http))
        settings.setChannelUrl(server.url("/manifest.json").toString())
        server.enqueue(manifest(TestSupport.update, sha = "0".repeat(64)))
        server.enqueue(MockResponse().setBody(Buffer().write(TestSupport.update)))
        val tampered = sync.run()
        assertFalse(tampered.ok)
        assertFalse(tampered.retry)
        assertEquals(1, inflationRevision())
        assertEquals(tampered.message, settings.settings.first().sync.error)

        server.enqueue(MockResponse().setResponseCode(503))
        assertTrue(sync.run().retry)
        server.shutdown()
        assertTrue(sync.run().retry)
        assertEquals(1, inflationRevision())
        assertEquals(18, content.state.value.heads.size)
    }

    @Test fun `Fehler überschreibt den letzten gültigen Jahreswert nicht`() = runBlocking {
        val series = TestSupport.startPackage().articles.single { it.id == "inflation" }.dataSeries.single()
        val base = server.url("/").toString().trimEnd('/')
        val sync = DataSeriesSync(db.observations(), WorldBankClient(http, base)) { 7L }
        val row = """{"indicator":{"id":"${series.indicator}"},"countryiso3code":"${series.country}","date":"2024","value":2.5}"""
        server.enqueue(MockResponse().setBody("[{},[$row]]"))
        assertTrue(sync.refresh(series).ok)
        assertEquals(2.5, sync.observe(series).first()!!.value, 0.0)

        server.enqueue(MockResponse().setBody("[{},null]"))
        server.enqueue(MockResponse().setResponseCode(500))
        repeat(2) { assertFalse(sync.refresh(series).ok) }
        val kept = sync.observe(series).first()
        assertNotNull(kept)
        assertEquals(2024 to 2.5, kept!!.year to kept.value)
    }

    @Test fun `Zeitplan folgt den Einstellungen`() {
        val context = TestSupport.context
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setMinimumLoggingLevel(Log.ERROR).build())
        val manager = WorkManager.getInstance(context)
        fun active(name: String) = manager.getWorkInfosForUniqueWork(name).get().filter { it.state != WorkInfo.State.CANCELLED }

        SyncSchedule.apply(context, Settings())
        assertTrue(active(SyncSchedule.CHANNEL).isEmpty() && active(SyncSchedule.DATA).isEmpty())

        val on = Settings(channelUrl = "https://beispiel.example/manifest.json", refreshData = true)
        repeat(2) { SyncSchedule.apply(context, on) }
        assertEquals(NetworkType.UNMETERED, active(SyncSchedule.CHANNEL).single().constraints.requiredNetworkType)
        SyncSchedule.apply(context, on.copy(wifiOnly = false))
        assertEquals(NetworkType.CONNECTED, active(SyncSchedule.CHANNEL).single().constraints.requiredNetworkType)
        assertEquals(1, active(SyncSchedule.DATA).size)

        SyncSchedule.apply(context, on.copy(autoUpdate = false, refreshData = false))
        assertTrue(active(SyncSchedule.CHANNEL).isEmpty() && active(SyncSchedule.DATA).isEmpty())
    }

    @Test fun `Nach einem Neustart ohne Netz sind Artikel und Merkliste vorhanden`() = runBlocking {
        val context = TestSupport.context
        fun contentDb() = Room.databaseBuilder(context, ContentDatabase::class.java, "neustart-wissen.db").build()
        fun personalDb() = Room.databaseBuilder(context, PersonalDatabase::class.java, "neustart-persoenlich.db").build()
        val before = CoroutineScope(Dispatchers.Default)
        contentDb().let { file ->
            assertTrue(ContentRepository(file, before).import(TestSupport.start, ImportOrigin.APP) is ImportCheck.Accepted)
            before.stopAndWait()
            file.close()
        }
        personalDb().let { file -> PersonalRepository(file).setBookmark("hannibal", "Hannibal", true); file.close() }

        server.shutdown()
        val after = contentDb()
        val personal = personalDb()
        assertEquals(18, ContentRepository(after, scope).state.first { it.loaded }.articles.size)
        assertEquals("hannibal", personal.let(::PersonalRepository).dao.bookmarks().first().single().articleId)
        scope.stopAndWait()
        after.close()
        personal.close()
    }
}
