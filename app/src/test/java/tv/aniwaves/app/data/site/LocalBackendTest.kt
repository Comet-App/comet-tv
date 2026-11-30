package tv.aniwaves.app.data.site

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import tv.aniwaves.app.data.ApiClient
import tv.aniwaves.app.data.decode
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/**
 * End to end through the real [ApiClient] + Retrofit [tv.aniwaves.app.data.TvApi]:
 * one MockWebServer plays aniwaves.tv (serving the saved fixtures), another plays the API so
 * pass-through (playback) can be observed.
 */
class LocalBackendTest {

    private val site = MockWebServer()
    private val api = MockWebServer()
    private val siteRequests = CopyOnWriteArrayList<RecordedRequest>()
    private var siteOverride: ((RecordedRequest) -> MockResponse?)? = null
    private var cookieStore: String? = null
    private lateinit var client: ApiClient

    @Before fun setUp() {
        site.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                siteRequests += request
                siteOverride?.invoke(request)?.let { return it }
                val path = request.requestUrl!!.encodedPath
                return when {
                    path == "/ajax/home/widget/trending" -> ok(fixture("widget_trending.json"))
                    path.startsWith("/ajax/home/widget/") -> ok("{}")
                    path == "/filter" && request.requestUrl!!.queryParameter("keyword") != null -> ok(fixture("filter_keyword_single_page.html"))
                    path == "/filter" -> ok(fixture("filter_popularity_p2.html"))
                    path == "/watch/one-piece-81553" -> ok(fixture("show_one_piece_81553.html"))
                    path == "/ajax/anime/tooltip/81553" -> ok("""<div class="poster"><a href="/watch/one-piece-81553"><img src="x.jpg"></a></div>""")
                    path.startsWith("/ajax/anime/tooltip/") -> ok("404")
                    path.startsWith("/watch/") -> ok(fixture("show_unknown.html"))
                    path == "/ajax/episode/list/82785" -> ok(fixture("episodes_82785.json"))
                    path == "/ajax/server/list" && request.requestUrl!!.queryParameter("servers") == "82785" -> ok(fixture("servers_82737_ep1.json"))
                    path == "/ajax/server/list" -> ok("""{"status":false}""")
                    path == "/ajax/sources" -> ok(fixture("sources_82737_ep1.json").replace("play.vhscdn.to", "player.test/" + request.requestUrl!!.queryParameter("id")!!.take(6)))
                    path.startsWith("/ajax/episode/list/") -> ok("""{"status":false}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        api.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                ok("""{"episodeId":"e1","stream":{"url":"https://x/m.m3u8","format":"hls"},"expiresAt":"2030-01-01T00:00:00Z"}""")
        }
        site.start(); api.start()
        client = newClient()
    }

    @After fun tearDown() {
        site.shutdown(); api.shutdown()
    }

    private fun newClient(): ApiClient {
        val apiBase = api.url("/api/tv/v1/").toString()
        return ApiClient(
            baseUrl = apiBase,
            userAgent = "CometTV/test (Android 14; JVM)",
            debug = false,
            cacheDir = Files.createTempDirectory("http").toFile(),
            localBackend = { base, json ->
                LocalBackend(
                    site = SiteClient(
                        base = base,
                        cookieJar = PersistentCookieJar(load = { cookieStore }, save = { cookieStore = it }),
                        json = json,
                        origin = site.url("/"),
                        retryDelayMs = 0,
                    ),
                    json = json,
                    apiBaseUrl = apiBase,
                )
            },
        )
    }

    @Test fun `home builds rails from widgets and drops empty ones`() = runBlocking {
        val rails = client.api.home().rails.map { it.decode(client.json) }
        assertEquals(listOf("trending"), rails.map { it.id })
        assertEquals("Trending", rails.first().title)
        assertEquals(81553, rails.first().cards.first().id)
        assertTrue(rails.first().cards.size <= 20)
        assertEquals("nothing should reach the API server", 0, api.requestCount)
    }

    @Test fun `search maps contract params to the filter page`() = runBlocking {
        val page = client.api.search(q = "tank", genre = listOf("1", "12"), type = listOf("tv"), lang = "dub", page = 1)
        val url = siteRequests.last { it.requestUrl!!.encodedPath == "/filter" }.requestUrl!!
        assertEquals("tank", url.queryParameter("keyword"))
        assertEquals(listOf("1", "12"), url.queryParameterValues("genre[]"))
        assertEquals(listOf("tv"), url.queryParameterValues("type[]"))
        assertEquals("dub", url.queryParameter("lang"))
        assertEquals("a keyword without a sort is ranked by relevance", "most_relevant", url.queryParameter("sort_by"))
        assertFalse(page.hasMore)
        assertTrue(page.items.isNotEmpty())
    }

    @Test fun `browse pages and small limits`() = runBlocking {
        val p2 = client.api.search(sort = "popularity", page = 2)
        assertEquals(2, p2.page)
        assertEquals(24, p2.items.size)
        assertTrue(p2.hasMore)
        assertEquals("popularity", siteRequests.last().requestUrl!!.queryParameter("sort_by"))

        val poll = client.api.search(sort = "popularity", limit = 4)
        assertEquals(4, poll.items.size)
        assertTrue(poll.hasMore)
    }

    @Test fun `anime details and episodes`() = runBlocking {
        val d = client.api.anime(81553)
        assertEquals("One Piece", d.title)
        assertTrue(d.hasDub)
        val eps = client.api.episodes(82785)
        assertEquals(82785, eps.animeId)
        assertEquals("82785-1", eps.episodes.first().id)
    }

    @Test fun `show page uses the slug learned from cards`() = runBlocking {
        client.api.home()
        client.api.anime(81553)
        assertTrue(siteRequests.any { it.requestUrl!!.encodedPath == "/watch/one-piece-81553" })
        assertFalse("no tooltip lookup needed", siteRequests.any { it.requestUrl!!.encodedPath.startsWith("/ajax/anime/tooltip/") })
    }

    @Test fun `unseen title's slug is looked up from its tooltip`() = runBlocking {
        val d = client.api.anime(81553) // e.g. opened from My List right after a restart
        assertEquals("One Piece", d.title)
        assertEquals(
            listOf("/ajax/anime/tooltip/81553", "/watch/one-piece-81553"),
            siteRequests.map { it.requestUrl!!.encodedPath },
        )
    }

    @Test fun `a stale cached slug is looked up again`() = runBlocking {
        siteOverride = { r ->
            if (r.requestUrl!!.encodedPath == "/ajax/home/widget/trending") {
                ok(fixture("widget_trending.json").replace("one-piece-81553", "old-name-81553"))
            } else null
        }
        client.api.home() // caches the outdated slug "old-name"
        assertEquals("One Piece", client.api.anime(81553).title)
        assertEquals(
            listOf("/watch/old-name-81553", "/ajax/anime/tooltip/81553", "/watch/one-piece-81553"),
            siteRequests.map { it.requestUrl!!.encodedPath }.filter { it.startsWith("/watch/") || "tooltip" in it },
        )
    }

    @Test fun `unknown title is a 404 with the contract's message`() = runBlocking {
        expectHttp(404, "This title isn't available.") { client.api.anime(999) }
        expectHttp(404, "This title isn't available.") { client.api.episodes(999) }
    }

    @Test fun `upstream 5xx is retried once, then a friendly 502`() = runBlocking {
        siteOverride = { MockResponse().setResponseCode(500) }
        expectHttp(502, "The catalogue is having trouble. Try again in a moment.") { client.api.anime(81553) }
        assertEquals(2, siteRequests.size)
    }

    @Test fun `cloudflare challenge is reported, not parsed`() = runBlocking {
        siteOverride = { MockResponse().setResponseCode(403).setBody("<html><title>Just a moment...</title></html>") }
        expectHttp(503, "The catalogue can't be reached from this TV right now. Try again later.") { client.api.anime(81553) }
    }

    @Test fun `site episodes play from the site's servers as an embed`() = runBlocking {
        val pb = client.api.playback("82785-1", "sub", "hls")
        assertEquals("embed", pb.stream.format)
        assertEquals("DatSaV", pb.server?.name)
        assertEquals(listOf("DatSaV", "Vidplay", "BYFMS", "DGHG"), pb.servers.map { it.name })
        assertEquals(listOf(true, true), pb.variants.map { it.available })
        assertNull("skip_data of [0,0] means unknown", pb.skipTimes)
        assertEquals("82785-2", pb.nextEpisode?.id)
        val list = siteRequests.first { it.requestUrl!!.encodedPath == "/ajax/server/list" }.requestUrl!!
        assertEquals("82785", list.queryParameter("servers"))
        assertEquals("1", list.queryParameter("eps"))
        assertEquals(0, api.requestCount)
    }

    @Test fun `asking for a server and audio picks that server's player`() = runBlocking {
        val vidplayDub = client.api.playback("82785-1", "dub", "hls", server = "4")
        assertEquals("dub", vidplayDub.audio)
        assertEquals("Vidplay", vidplayDub.server?.name)
        assertEquals(3, vidplayDub.servers.size)
        val sourcesId = siteRequests.last { it.requestUrl!!.encodedPath == "/ajax/sources" }.requestUrl!!.queryParameter("id")!!
        assertTrue(vidplayDub.stream.url.contains(sourcesId.take(6)))
        // An unknown server falls back to the first one rather than failing.
        assertEquals("DatSaV", client.api.playback("82785-1", "sub", "hls", server = "999").server?.name)
    }

    @Test fun `episode without servers is a 404`() = runBlocking {
        expectHttp(404, "This title isn't available.") { client.api.playback("999-1", "sub", "hls") }
    }

    @Test fun `playback passes through to the API`() = runBlocking {
        val pb = client.api.playback("e1", "sub", "hls")
        assertEquals("e1", pb.episodeId)
        assertEquals("/api/tv/v1/episodes/e1/playback", api.takeRequest().requestUrl!!.encodedPath)
        assertTrue(siteRequests.isEmpty())
    }

    @Test fun `honest headers, and site cookies are kept and replayed`() = runBlocking {
        siteOverride = { r ->
            if (r.requestUrl!!.encodedPath == "/ajax/episode/list/82785" && r.getHeader("Cookie") == null) {
                ok(fixture("episodes_82785.json")).addHeader("Set-Cookie", "session=abc; Path=/; Max-Age=3600")
            } else null
        }
        client.api.episodes(82785)
        val first = siteRequests.last()
        assertEquals("CometTV/test (Android 14; JVM)", first.getHeader("User-Agent"))
        assertEquals("XMLHttpRequest", first.getHeader("X-Requested-With"))
        assertTrue(first.getHeader("Referer")!!.endsWith("/home"))
        assertNull(first.getHeader("Cookie"))

        client.api.anime(81553) // a different URL, so the HTTP cache doesn't answer it
        assertEquals("session=abc", siteRequests.last().getHeader("Cookie"))
        assertTrue("persistent cookie saved", cookieStore!!.contains("session=abc"))

        // A fresh client (app restart) restores the jar.
        client = newClient()
        client.api.search(sort = "popularity", page = 3)
        assertEquals("session=abc", siteRequests.last().getHeader("Cookie"))
        assertFalse(siteRequests.any { it.getHeader("Cookie")?.contains("cf_clearance") == true })
    }

    private suspend fun expectHttp(code: Int, message: String, block: suspend () -> Unit) {
        try {
            block()
            fail("expected HTTP $code")
        } catch (e: HttpException) {
            assertEquals(code, e.code())
            assertEquals(message, client.describe(e))
        }
    }

    private fun ok(body: String) = MockResponse().setResponseCode(200).setBody(body)

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource("site/$name")!!.readText()
}
