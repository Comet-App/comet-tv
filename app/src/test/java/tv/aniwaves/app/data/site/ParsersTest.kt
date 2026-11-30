package tv.aniwaves.app.data.site

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.aniwaves.app.data.NamedOption
import tv.aniwaves.app.data.Premiered
import tv.aniwaves.app.data.SeasonLink
import tv.aniwaves.app.data.site.parse.CardParser
import tv.aniwaves.app.data.site.parse.ConfigParser
import tv.aniwaves.app.data.site.parse.DetailParser
import tv.aniwaves.app.data.site.parse.EpisodeParser
import tv.aniwaves.app.data.site.parse.ServerParser
import tv.aniwaves.app.data.site.parse.hasNextPage
import tv.aniwaves.app.data.site.parse.normalizeRating
import tv.aniwaves.app.data.site.parse.normalizeStatus
import tv.aniwaves.app.data.site.parse.normalizeType
import tv.aniwaves.app.data.site.parse.premiered
import tv.aniwaves.app.data.site.parse.slugFromTooltip
import tv.aniwaves.app.data.site.parse.slugOf

/** Parsers against real aniwaves.tv pages saved in src/test/resources/site/. */
class ParsersTest {

    @Test fun `home widget cards`() {
        val cards = CardParser.parse(ajaxResult("widget_trending.json"))
        assertTrue("expected a full rail, got ${cards.size}", cards.size >= 10)
        val op = cards.first()
        assertEquals(81553, op.id)
        assertEquals("One Piece", op.title)
        assertEquals("one-piece", op.slug)
        assertEquals("One Piece", op.titleJp)
        assertEquals("tv", op.type)
        assertEquals(1180, op.episodes?.sub)
        assertEquals(1161, op.episodes?.dub)
        assertNull("'?' total means unknown", op.episodes?.total)
        assertTrue(op.poster.url.startsWith("https://static.aniwaves.tv/"))
        assertTrue("Action" in op.genres)
        assertTrue(cards.all { it.title.isNotBlank() && it.poster.url.isNotBlank() })
        assertEquals(cards.size, cards.map { it.id }.toSet().size)
    }

    @Test fun `filter page cards and pagination`() {
        val html = fixture("filter_popularity_p2.html")
        val cards = CardParser.parse(html)
        assertEquals(24, cards.size)
        assertEquals(75445, cards.first().id)
        assertEquals("Re:ZERO -Starting Life in Another World-", cards.first().title)
        assertEquals(8.0, cards.first().score!!, 0.0)
        assertEquals(25, cards.first().episodes?.total)
        assertTrue(hasNextPage(html, 2))
        assertFalse(hasNextPage(html, 406))

        val single = fixture("filter_keyword_single_page.html")
        assertFalse(hasNextPage(single, 1))
        val results = CardParser.parse(single)
        // The site's search is fuzzy (it also matches alternative names, e.g. "Dominion" for
        // "tank"), so only the top hit is checked.
        assertTrue(results.size > 10)
        assertTrue("tank" in results.first().title.lowercase())
        assertTrue(results.any { it.title == "Tank Chair" })
    }

    @Test fun `sidebar tiles are not mistaken for results`() {
        val ids = CardParser.parse(fixture("filter_popularity_p2.html")).map { it.id }
        assertFalse("82054 is only in the 'Top rated' sidebar", 82054 in ids)
    }

    @Test fun `a broken tile is skipped, not fatal`() {
        val html = """
            <div class="ani items">
              <div class="item"><div class="ani poster" data-tip="">no id</div></div>
              <div class="item"><div class="ani poster" data-tip="7"><a href="/watch/ok-7"><img src="https://x/y.jpg"></a></div>
                <div class="info"><a class="name" href="/watch/ok-7">Okay</a></div></div>
            </div>""".trimIndent()
        val cards = CardParser.parse(html)
        assertEquals(listOf(7), cards.map { it.id })
        assertEquals("ok", cards.single().slug)
    }

    @Test fun `show page, subbed only`() {
        val d = DetailParser.parse(fixture("show_horemajo_82785.html"), 82785)
        assertNotNull(d); d!!
        assertEquals("Hello, I Am a Witch and My Crush Wants Me to Make a Love Potion!", d.title)
        assertEquals("Doumo, Suki na Hito ni Horegusuri wo Irai sareta Majo desu.", d.titleJp)
        assertEquals("doumo-suki-na-hito-ni-horegusuri-wo-irai-sareta-majo-desu", d.slug)
        assertTrue(d.hasSub); assertFalse(d.hasDub)
        assertEquals("tv", d.type)
        assertEquals("airing", d.status)
        assertEquals(Premiered("fall", 2026), d.premiered)
        assertEquals(listOf("Fantasy", "Romance", "Josei"), d.genres)
        assertEquals(listOf("Diomedéa"), d.studios)
        assertEquals(8, d.episodes?.sub)
        assertNull(d.episodes?.total)
        assertEquals("jp", d.country)
        assertEquals("HD", d.quality)
        assertTrue(d.synopsis!!.startsWith("Deep within the forest"))
    }

    @Test fun `show page, sub and dub with rating and score`() {
        val d = DetailParser.parse(fixture("show_one_piece_81553.html"), 81553)!!
        assertEquals("One Piece", d.title)
        assertTrue(d.hasSub); assertTrue(d.hasDub)
        assertEquals("pg13", d.rating)
        assertEquals(9.0, d.score!!, 0.0)
        assertEquals(Premiered("fall", 1999), d.premiered)
    }

    @Test fun `seasons from the watch-order strip`() {
        val s = DetailParser.parse(fixture("show_tensura_s3_81506.html"), 81506)!!.seasons
        assertEquals(10, s.size)
        assertEquals(SeasonLink(74177, "That Time I Got Reincarnated as a Slime", "#1", "tv", 2018), s.first())
        assertEquals("ova", s[1].type)
        assertEquals(listOf(81506), s.filter { it.current }.map { it.id })
        assertEquals("#16", s.last().label)
    }

    @Test fun `seasons fall back to prequel and sequel links`() {
        val s = DetailParser.parse(fixture("show_tensura_s4_82540.html"), 82540)!!.seasons
        assertEquals(listOf(81506, 82540), s.map { it.id })
        assertEquals("PREQUEL", s.first().label)
        assertEquals("That Time I Got Reincarnated as a Slime Season 3", s.first().title)
        assertEquals(2024, s.first().year)
        assertTrue(s.last().current)
    }

    @Test fun `no seasons when a title stands alone`() {
        assertTrue(DetailParser.parse(fixture("show_horemajo_82785.html"), 82785)!!.seasons.isEmpty())
    }

    @Test fun `server list per audio`() {
        val byAudio = ServerParser.parse(ajaxResult("servers_82737_ep1.json"))
        assertEquals(listOf("DatSaV", "Vidplay", "BYFMS", "DGHG"), byAudio.getValue("sub").map { it.name })
        assertEquals(listOf("Vidplay", "BYFMS", "DGHG"), byAudio.getValue("dub").map { it.name })
        assertEquals("14", byAudio.getValue("sub").first().svId)
        assertTrue(byAudio.values.flatten().all { it.linkId.length > 40 })
    }

    @Test fun `slug from the hover tooltip`() {
        assertEquals("tensei-shitara-slime-datta-ken-3rd-season", slugFromTooltip(fixture("tooltip_81506.html"), 81506))
        assertNull(slugFromTooltip("404", 81506))
        assertNull("a link to another title doesn't count", slugFromTooltip(fixture("tooltip_81506.html"), 1))
    }

    @Test fun `unknown or mismatched show is null`() {
        assertNull(DetailParser.parse(fixture("show_unknown.html"), 999999999))
        assertNull(DetailParser.parse(fixture("show_horemajo_82785.html"), 1))
    }

    @Test fun `episode list`() {
        val eps = EpisodeParser.parse(ajaxResult("episodes_82785.json"), 82785)
        assertTrue(eps.isNotEmpty())
        val first = eps.first()
        assertEquals("82785-1", first.id)
        assertEquals(1.0, first.number, 0.0)
        assertEquals("The Witch and the Love Potion of Unrequited Love", first.title)
        assertEquals("2026-10-05T00:00:00+09:00", first.airedAt)
        assertNull("data-duration=0 means unknown", first.durationSec)
        assertTrue(first.hasSub); assertFalse(first.hasDub)
        assertFalse(first.isFiller); assertFalse(first.isRecap)
        assertEquals(eps.sortedBy { it.number }, eps)
        assertEquals(82785 to "1", EpisodeParser.parseEpisodeId(first.id))
        assertEquals("82785-12.5", EpisodeParser.episodeId(82785, 12.5))
    }

    @Test fun `genre vocabulary`() {
        val genres = ConfigParser.parse(fixture("filter_keyword_single_page.html")).filters.genres
        assertTrue(NamedOption("1", "Action") in genres)
        assertTrue(NamedOption("12", "Isekai") in genres)
        assertTrue(genres.size > 40)
    }

    @Test fun normalizers() {
        assertEquals("tv-special", normalizeType("TV Special"))
        assertEquals("movie", normalizeType(" Movie "))
        assertEquals("r17", normalizeRating("R - 17+"))
        assertEquals("r", normalizeRating("R+"))
        assertEquals("g", normalizeRating("G"))
        assertEquals("pg", normalizeRating("PG"))
        assertEquals("finished", normalizeStatus("Finished Airing"))
        assertEquals("upcoming", normalizeStatus("Not yet aired"))
        assertEquals(Premiered("spring", 2024), premiered("Spring 2024"))
        assertEquals("one-piece", slugOf("/watch/one-piece-81553/ep-3", 81553))
        assertNull(slugOf("/watch/81553", 81553))
    }

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource("site/$name")!!.readText()

    /** The HTML inside an ajax `{status, result}` envelope. */
    private fun ajaxResult(name: String): String =
        Json.parseToJsonElement(fixture(name)).jsonObject["result"]!!.jsonPrimitive.content
}
