package de.wissensatlas.core.net

import de.wissensatlas.core.ChannelManifest
import de.wissensatlas.core.Checksums
import de.wissensatlas.core.TestContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Alle Antworten stammen von einem lokalen Testserver, nicht von den echten Diensten. */
class NetworkTest {
    private val server = MockWebServer()
    private lateinit var http: HttpFetcher
    private val series = TestContent.start.articles.single { it.id == "inflation" }.dataSeries.single()

    @Before fun start() {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server.useHttps(serverCerts.sslSocketFactory(), false)
        server.start()
        http = HttpFetcher(
            OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
                .retryOnConnectionFailure(false).build(),
            timeoutSeconds = 2,
        )
    }

    @After fun stop() = server.shutdown()

    private fun url(path: String) = server.url(path).toString()
    private fun json(body: String) = MockResponse().setBody(body)
    private suspend fun fail(response: MockResponse): FetchResult.Failure {
        server.enqueue(response)
        return http.get(url("/x"), 1000) as FetchResult.Failure
    }

    @Test fun `Fehlerarten`() = runTest {
        val limited = fail(MockResponse().setResponseCode(429).setHeader("Retry-After", "120"))
        assertEquals(FailureKind.RATE_LIMITED, limited.kind)
        assertEquals(120L, limited.retryAfterSeconds)
        assertEquals(FailureKind.SERVER, fail(MockResponse().setResponseCode(503)).kind)
        assertEquals(FailureKind.NOT_FOUND, fail(MockResponse().setResponseCode(404)).kind)
        assertEquals(FailureKind.TOO_LARGE, fail(MockResponse().setBody("x".repeat(1001))).kind)
        assertEquals(FailureKind.TOO_LARGE, fail(MockResponse().setChunkedBody("x".repeat(5000), 100)).kind)
        assertEquals(FailureKind.TIMEOUT, fail(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)).kind)
        assertEquals(
            FailureKind.OFFLINE,
            fail(MockResponse().setBody("x".repeat(900)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)).kind,
        )
    }

    @Test fun `fremde Weiterleitung und Klartext-HTTP werden abgelehnt`() = runTest {
        val foreign = MockResponse().setResponseCode(302).setHeader("Location", "https://fremd.example/x")
        assertEquals(FailureKind.REDIRECT, fail(foreign).kind)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/y"))
        server.enqueue(json("ok"))
        assertTrue(http.get(url("/x"), 1000) is FetchResult.Success)
        assertEquals(FailureKind.INSECURE, (http.get("http://localhost/x", 10) as FetchResult.Failure).kind)
    }

    private fun manifest(bytes: ByteArray, path: String = "paket.json", version: Int = 1) = Json.encodeToString(
        ChannelManifest.serializer(),
        ChannelManifest(1, "beispiel-update", version, path, bytes.size.toLong(), Checksums.sha256(bytes)),
    )

    @Test fun `Kanal liefert Paket, danach bedingte Anfrage`() = runTest {
        val bytes = TestContent.updateBytes
        val client = ChannelClient(http)
        server.enqueue(json(manifest(bytes)).setHeader("ETag", "\"v1\""))
        server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
        val update = client.check(url("/kanal/manifest.json"), null, null) { null } as ChannelResult.Update
        assertTrue(bytes.contentEquals(update.bytes))
        server.takeRequest()
        assertEquals("/kanal/paket.json", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(304))
        assertEquals(ChannelResult.UpToDate, client.check(url("/kanal/manifest.json"), update.etag, null) { 1 })
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test fun `Kanal lehnt fremde Pakete, kaputtes Manifest und alte Version ab`() = runTest {
        val client = ChannelClient(http)
        for (path in listOf("https://fremd.example/p.json", "//fremd.example/p.json")) {
            server.enqueue(json(manifest(ByteArray(3), path)))
            assertTrue(client.check(url("/m.json"), null, null) { null } is ChannelResult.Failed)
        }
        server.enqueue(json("<html>"))
        assertTrue(client.check(url("/m.json"), null, null) { null } is ChannelResult.Failed)
        server.enqueue(json(manifest(ByteArray(3), version = 2)))
        assertEquals(ChannelResult.UpToDate, client.check(url("/m.json"), null, null) { 2 })
        assertTrue(client.check("http://localhost/m.json", null, null) { null } is ChannelResult.Failed)
    }

    private fun row(date: String = "2024", value: String = "2.5", iso: String = "DEU", id: String = series.indicator) =
        """{"indicator":{"id":"$id","value":"x"},"country":{"id":"DE","value":"Germany"},"countryiso3code":"$iso","date":"$date","value":$value}"""

    private fun parse(rows: String) = WorldBankClient.parse("""[{"page":1},$rows]""", "DEU", series.indicator, 2026)

    @Test fun `Weltbank gültig, fehlend, falsch`() {
        val ok = parse("[${row()}]") as ObservationResult.Success
        assertEquals(Observation(series.indicator, "DEU", 2024, 2.5), ok.observation)
        // Ein fehlender Jahreswert ist kein Nullwert; der jüngste vorhandene zählt.
        val gap = parse("[${row("2025", "null")},${row("2023", "5.9")}]") as ObservationResult.Success
        assertEquals(2023, gap.observation.year)
        assertEquals(ObservationResult.NoValue, parse("[${row(value = "null")}]"))
        assertEquals(ObservationResult.NoValue, parse("null"))
        listOf(
            "[${row(iso = "FRA")}]", "[${row(id = "NY.GDP")}]", "[${row(date = "2024M01")}]", "[${row(date = "2099")}]",
            "[${row(value = "\"2.5\"")}]", "[${row(value = "1e999")}]", "{}", "[1]",
        ).forEach { assertTrue(it, parse(it) is ObservationResult.Failed) }
        assertTrue(WorldBankClient.parse("nicht json", "DEU", "X", 2026) is ObservationResult.Failed)
        val error = """[{"message":[{"id":"120","value":"Invalid value"}]}]"""
        assertTrue(WorldBankClient.parse(error, "DEU", "X", 2026) is ObservationResult.Failed)
    }

    @Test fun `Weltbank über HTTP`() = runTest {
        val client = WorldBankClient(http, url("").trimEnd('/'))
        server.enqueue(json("""[{"page":1},[${row()}]]"""))
        assertTrue(client.latest(series) is ObservationResult.Success)
        assertEquals("/v2/country/DEU/indicator/FP.CPI.TOTL.ZG?format=json&mrnev=1", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(429))
        assertTrue((client.latest(series) as ObservationResult.Failed).retryable)
        assertTrue(client.latest(series.copy(country = "../x")) is ObservationResult.Failed)
        assertEquals(2, server.requestCount)
    }

    private val agent = "Wissensatlas/test (https://example.org/kontakt)"

    @Test fun `Wikipedia-Suche mit Kennung und Zwischenspeicher`() = runTest {
        val client = WikipediaClient(http, { server.url("/w/api.php") })
        server.enqueue(json("""{"query":{"search":[{"ns":0,"title":"Hannibal","pageid":42},{"title":"ohne ID"}]}}"""))
        val hits = (client.search(WikiLanguage.DE, "Hannibal", agent) as WikiResult.Success).value
        assertEquals(listOf(WikiHit(WikiLanguage.DE, 42, "Hannibal")), hits)
        val request = server.takeRequest()
        assertEquals(agent, request.getHeader("User-Agent"))
        assertEquals("Hannibal", request.requestUrl!!.queryParameter("srsearch"))
        client.search(WikiLanguage.DE, "Hannibal", agent)
        assertEquals(1, server.requestCount)
        server.enqueue(json("""{"error":{"code":"maxlag","info":"x"}}"""))
        assertTrue((client.search(WikiLanguage.DE, "Rom", agent) as WikiResult.Failed).retryable)
        server.enqueue(json("""{"query":{"search":[]}}"""))
        assertEquals(emptyList<WikiHit>(), (client.search(WikiLanguage.DE, "Rom", agent) as WikiResult.Success).value)
    }

    @Test fun `Wikipedia-Vorschau nur bei sicherer Zuordnung`() {
        val hit = WikiHit(WikiLanguage.DE, 42, "Hannibal")
        fun preview(page: String) =
            WikipediaClient.parsePreview(Json.parseToJsonElement("""{"query":{"pages":[$page]}}""") as kotlinx.serialization.json.JsonObject, hit)!!
        val long = "Hannibal war ein karthagischer Feldherr und gilt als bedeutend."
        val ok = preview("""{"pageid":42,"title":"Hannibal","lastrevid":7,"extract":"$long\nZweiter Absatz."}""")
        assertEquals(long, ok.excerpt)
        assertTrue(ok.versionUrl!!.contains("oldid=7"))
        assertNull(preview("""{"pageid":42,"title":"Hannibal","extract":"$long"}""").excerpt)
        assertNull(preview("""{"pageid":42,"lastrevid":7,"extract":"$long","pageprops":{"disambiguation":""}}""").excerpt)
        assertNull(preview("""{"pageid":1,"lastrevid":7,"extract":"$long"}""").excerpt)
    }

    @Test fun `Kontakt ist Pflicht und Links sind korrekt maskiert`() {
        assertNull(WikiContact.userAgent("1", ""))
        assertNull(WikiContact.userAgent("1", "kein kontakt"))
        assertNull(WikiContact.userAgent("1", "https://a.de/\r\nX: y"))
        assertTrue(WikiContact.userAgent("1", "https://example.org/x")!!.contains("https://example.org/x"))
        assertEquals("https://de.wikipedia.org/wiki/Rom_(Stadt)%3F", WikiLinks.page(WikiLanguage.DE, "Rom (Stadt)?"))
        assertTrue(WikiLinks.browserSearch(WikiLanguage.EN, "a&b").endsWith("search=a%26b"))
    }
}
