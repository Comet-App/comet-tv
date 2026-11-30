package tv.aniwaves.app.data.site

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import tv.aniwaves.app.data.ApiClient
import tv.aniwaves.app.data.decode
import java.nio.file.Files

/**
 * Smoke test against the real aniwaves.tv, to catch markup changes the fixtures can't.
 * Skipped unless `SITE_LIVE=1`:  SITE_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*LiveSiteTest'
 */
class LiveSiteTest {

    @Test fun `catalog endpoints parse the live site`() = runBlocking {
        assumeTrue("set SITE_LIVE=1 to run", System.getenv("SITE_LIVE") == "1")
        val apiBase = "http://local.invalid/api/tv/v1/"
        val client = ApiClient(
            baseUrl = apiBase,
            userAgent = "CometTV/test (Android 14; JVM)",
            debug = false,
            cacheDir = Files.createTempDirectory("http").toFile(),
            localBackend = { base, json ->
                LocalBackend(SiteClient(base, PersistentCookieJar({ null }, {}), json), json, apiBase)
            },
        )
        val api = client.api

        val rails = api.home().rails.map { it.decode(client.json) }
        assertTrue("home rails: ${rails.map { it.id to it.cards.size }}", rails.isNotEmpty() && rails.first().cards.size >= 6)

        val genres = api.config().filters.genres
        assertTrue("genres: ${genres.size}", genres.size > 20)

        val popular = api.search(sort = "popularity")
        assertTrue(popular.items.size == 24 && popular.hasMore)
        val latest = api.search(sort = "last_updated", lang = "dub")
        assertTrue(latest.items.isNotEmpty())
        val found = api.search(q = "one piece")
        assertTrue("search: ${found.items.take(3).map { it.title }}", found.items.any { "one piece" in it.title.lowercase() })
        val byGenre = api.search(sort = "popularity", genre = listOf(genres.first().id))
        assertTrue(byGenre.items.isNotEmpty())

        val pick = rails.first().cards.first()
        val detail = api.anime(pick.id)
        assertTrue(detail.title.isNotBlank() && detail.poster.url.startsWith("http"))
        val eps = api.episodes(pick.id).episodes
        assertTrue("episodes for ${pick.id}", eps.isNotEmpty() && eps.all { it.id.startsWith("${pick.id}-") })
        println("LIVE OK: ${rails.size} rails, ${genres.size} genres, '${detail.title}' with ${eps.size} episodes")
    }
}
