package tv.aniwaves.app.data.site

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.AnimeDetail
import tv.aniwaves.app.data.AnimePage
import tv.aniwaves.app.data.AUDIO_DUB
import tv.aniwaves.app.data.AUDIO_SUB
import tv.aniwaves.app.data.AppConfig
import tv.aniwaves.app.data.NextEpisode
import tv.aniwaves.app.data.Playback
import tv.aniwaves.app.data.SkipTimes
import tv.aniwaves.app.data.Stream
import tv.aniwaves.app.data.StreamServer
import tv.aniwaves.app.data.TimeRange
import tv.aniwaves.app.data.Variant
import tv.aniwaves.app.data.site.parse.ServerParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import tv.aniwaves.app.data.Episode
import tv.aniwaves.app.data.TvApi
import tv.aniwaves.app.data.site.parse.CardParser
import tv.aniwaves.app.data.site.parse.ConfigParser
import tv.aniwaves.app.data.site.parse.DetailParser
import tv.aniwaves.app.data.site.parse.EpisodeParser
import tv.aniwaves.app.data.site.parse.ParseException
import tv.aniwaves.app.data.site.parse.hasNextPage
import tv.aniwaves.app.data.site.parse.slugFromTooltip
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Serves the catalog half of api/tv-api.openapi.yaml on the device, by reading aniwaves.tv's
 * HTML through [site]. It sits first in the API client's interceptors, so `TvApi`, the models and
 * the screens don't know the difference. Delete it (or build with -PlocalBackend=false) once the
 * backend ships `/api/tv/v1`.
 *
 * Handled: `config`, `home`, `search`, `anime/{id}`, `anime/{id}/episodes`, and
 * `episodes/{id}/playback` for this site's episode ids (`<animeId>-<number>`). Everything else
 * goes on to the network unchanged. Failures come back as the contract's `Error`
 * JSON, so `ApiClient.describe()` shows a friendly message; this never throws anything but the
 * IOExceptions OkHttp expects. Upstream HTML is cached for 90 s by the shared HTTP cache.
 */
class LocalBackend(
    private val site: SiteClient,
    private val json: Json,
    apiBaseUrl: String,
) : Interceptor {

    private val base: HttpUrl = apiBaseUrl.toHttpUrl()

    /** Filled from every parsed card, so a show page can be opened by its canonical URL. */
    private val slugs = ConcurrentHashMap<Int, String>()

    @Volatile private var config: Pair<Long, AppConfig>? = null

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = relativePath(request.url) ?: return chain.proceed(request)
        if (request.method != "GET") return chain.proceed(request)
        val handler = route(path.split('/').filter { it.isNotEmpty() }, request.url)
            ?: return chain.proceed(request)

        return try {
            respond(request, 200, handler())
        } catch (e: SiteException) {
            respond(request, e.status, error(e.code, e.message.orEmpty()))
        } catch (e: ParseException) {
            respond(request, 502, error("bad_upstream", "The catalogue sent something unexpected. Try again in a moment."))
        } catch (e: IOException) {
            if (chain.call().isCanceled()) throw e
            respond(request, 502, error("unreachable", "Can't reach the catalogue. Check your connection."))
        } catch (e: Exception) {
            respond(request, 500, error("internal", "Something went wrong. Try again in a moment."))
        }
    }

    /** The handler for an API path (relative to the base URL), or null to pass it through. */
    private fun route(s: List<String>, url: HttpUrl): (() -> String)? {
        val animeId by lazy { s.getOrNull(1)?.toIntOrNull() ?: throw notFound() }
        return when {
            s == listOf("config") -> { -> encode(AppConfig.serializer(), config()) }
            s == listOf("home") -> { -> home() }
            s == listOf("search") -> { -> encode(AnimePage.serializer(), search(url)) }
            s.size == 2 && s[0] == "anime" -> { -> encode(AnimeDetail.serializer(), anime(animeId)) }
            s.size == 3 && s[0] == "anime" && s[2] == "episodes" -> { -> episodes(animeId) }
            s.size == 3 && s[0] == "episodes" && s[2] == "playback" && SITE_EPISODE_ID.matches(s[1]) ->
                { -> encode(Playback.serializer(), playback(s[1], url)) }
            else -> null
        }
    }

    // ---- Handlers ---------------------------------------------------------------------------

    private fun config(): AppConfig {
        config?.let { (at, value) -> if (System.currentTimeMillis() - at < CONFIG_TTL_MS) return value }
        val html = site.page("filter") ?: throw SiteException(502, "upstream_error", "The catalogue is having trouble. Try again in a moment.")
        return ConfigParser.parse(html).also { config = System.currentTimeMillis() to it }
    }

    /** Rails from the home page's widgets, fetched in parallel. A failed or empty rail is left out. */
    private fun home(): String {
        val rails = runBlocking(Dispatchers.IO) {
            HOME_RAILS.map { (id, title) ->
                async {
                    val cards = runCatching { site.ajax("ajax/home/widget/$id", listOf("page" to "1")) }
                        .getOrNull()?.let(CardParser::parse).orEmpty().take(MAX_RAIL_ITEMS)
                    Triple(id, title, cards)
                }
            }.awaitAll()
        }.filter { it.third.isNotEmpty() }
        if (rails.isEmpty()) throw SiteException(502, "upstream_error", "The catalogue is having trouble. Try again in a moment.")
        rails.forEach { remember(it.third) }

        val out = buildJsonObject {
            putJsonArray("rails") {
                rails.forEach { (id, title, cards) ->
                    add(buildJsonObject {
                        put("id", id)
                        put("title", title)
                        put("items", buildJsonArray { cards.forEach { add(json.encodeToJsonElement(AnimeCard.serializer(), it)) } })
                        put("hasMore", false)
                    })
                }
            }
        }
        return out.toString()
    }

    /**
     * `/search` → the site's `/filter` page. Its parameter names and `sort_by` values are the
     * contract's (`popularity`, `last_updated`, `most_relevant`, …), and it pages by 24.
     * `limit` below 24 just trims the first page (Top asks for 10, the Home poll for 4).
     */
    private fun search(url: HttpUrl): AnimePage {
        val page = url.queryParameter("page")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val limit = url.queryParameter("limit")?.toIntOrNull()?.coerceIn(1, 60) ?: TvApi.PAGE_SIZE
        val q = url.queryParameter("q")?.trim()?.takeIf { it.isNotEmpty() }
        val sort = url.queryParameter("sort")?.takeIf { it.isNotBlank() } ?: if (q != null) "most_relevant" else null

        val query = buildList {
            q?.let { add("keyword" to it) }
            url.queryParameterValues("genre").filterNotNull().forEach { add("genre[]" to it) }
            url.queryParameterValues("type").filterNotNull().forEach { add("type[]" to it) }
            url.queryParameter("lang")?.takeIf { it.isNotBlank() }?.let { add("lang" to it) }
            sort?.let { add("sort_by" to it) }
            add("page" to "$page")
        }
        val html = site.page("filter", query) ?: return AnimePage(page = page, hasMore = false, items = emptyList())
        val items = CardParser.parse(html).also(::remember)
        val more = hasNextPage(html, page)
        return AnimePage(
            page = page,
            hasMore = more || items.size > limit,
            items = items.take(limit),
        )
    }

    /**
     * The show page only resolves at its canonical `watch/<slug>-<id>` URL (bare ids and made-up
     * slugs get the "not found" page). The slug comes from any card seen before, else from the
     * site's hover tooltip for that id; a cached slug that no longer works is looked up again.
     */
    private fun anime(id: Int): AnimeDetail {
        val cached = slugs[id]
        cached?.let { showPage(id, it)?.let { detail -> return detail } }
        val fresh = lookUpSlug(id)?.takeIf { it != cached } ?: throw notFound()
        return showPage(id, fresh) ?: throw notFound()
    }

    private fun showPage(id: Int, slug: String): AnimeDetail? {
        val html = site.page("watch/$slug-$id") ?: return null
        return DetailParser.parse(html, id)?.also { slugs[id] = it.slug ?: slug }
    }

    private fun lookUpSlug(id: Int): String? =
        site.page("ajax/anime/tooltip/$id")?.let { slugFromTooltip(it, id) }?.also { slugs[id] = it }

    private fun episodes(id: Int): String {
        val html = site.ajax("ajax/episode/list/$id") ?: throw notFound()
        val episodes = EpisodeParser.parse(html, id)
        val out = buildJsonObject {
            put("animeId", id)
            put("episodes", buildJsonArray { episodes.forEach { add(json.encodeToJsonElement(Episode.serializer(), it)) } })
        }
        return out.toString()
    }

    /**
     * Playback from the site's own player endpoints: `ajax/server/list` gives the servers per
     * audio, `ajax/sources` the chosen server's player. Today every server answers with a web
     * player page (format `embed`, shown in a WebView); if `sources` ever carries a direct
     * HLS/MP4 file, that is used instead and the native player takes over.
     */
    private fun playback(episodeId: String, url: HttpUrl): Playback {
        val (animeId, number) = EpisodeParser.parseEpisodeId(episodeId) ?: throw notFound()
        val listHtml = site.ajax("ajax/server/list", listOf("servers" to "$animeId", "eps" to number)) ?: throw notFound()
        val byAudio = ServerParser.parse(listHtml)
        if (byAudio.isEmpty()) throw SiteException(404, "no_servers", "No server has this episode yet.")

        val asked = url.queryParameter("audio")?.takeIf { it == AUDIO_SUB || it == AUDIO_DUB } ?: AUDIO_SUB
        val audio = if (!byAudio[asked].isNullOrEmpty()) asked else byAudio.keys.first()
        val servers = byAudio.getValue(audio)
        val chosen = servers.firstOrNull { it.svId == url.queryParameter("server") } ?: servers.first()

        val unavailable = SiteException(502, "server_down", "${chosen.name} isn't answering. Try another server.")
        val src = site.ajaxObject("ajax/sources", listOf("id" to chosen.linkId, "asi" to "0", "autoPlay" to "0")) ?: throw unavailable
        val direct = (src["sources"] as? JsonArray).orEmpty().firstNotNullOfOrNull { el ->
            val o = el as? JsonObject ?: return@firstNotNullOfOrNull null
            ((o["file"] ?: o["url"]) as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("http") }
        }
        val embed = (src["url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("http") }
        val stream = when {
            direct != null -> Stream(direct, if (".m3u8" in direct) "hls" else "mp4")
            embed != null -> Stream(embed, "embed")
            else -> throw unavailable
        }

        val current = number.toDoubleOrNull()
        val next = current?.let {
            runCatching { site.ajax("ajax/episode/list/$animeId")?.let { h -> EpisodeParser.parse(h, animeId) } }.getOrNull()
                ?.filter { e -> e.number > current && e.availableIn(audio) }?.minByOrNull { e -> e.number }
        }
        return Playback(
            episodeId = episodeId,
            stream = stream,
            expiresAt = isoUtc(System.currentTimeMillis() + 10 * 60_000L),
            audio = audio,
            server = StreamServer(chosen.svId, chosen.name),
            servers = servers.map { StreamServer(it.svId, it.name) },
            variants = listOf(AUDIO_SUB, AUDIO_DUB).map { Variant(it, !byAudio[it].isNullOrEmpty()) },
            skipTimes = skipTimes(src["skip_data"] as? JsonObject),
            nextEpisode = next?.let { NextEpisode(it.id, it.number, it.displayTitle) },
        )
    }

    /** `{"intro":[start,end],"outro":[start,end]}` in seconds; `[0,0]` means unknown. */
    private fun skipTimes(data: JsonObject?): SkipTimes? {
        fun range(key: String): TimeRange? {
            val a = (data?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } ?: return null
            return if (a.size >= 2 && a[1] > a[0]) TimeRange(a[0], a[1]) else null
        }
        val intro = range("intro")
        val outro = range("outro")
        return if (intro == null && outro == null) null else SkipTimes(intro, outro)
    }

    private fun isoUtc(ms: Long): String =
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ms))

    // ---- Plumbing ---------------------------------------------------------------------------

    /** The path below the API base URL, or null when [url] isn't an API request. */
    private fun relativePath(url: HttpUrl): String? {
        if (url.host != base.host || url.port != base.port) return null
        val basePath = base.encodedPath
        val path = url.encodedPath
        return if (path.startsWith(basePath)) path.removePrefix(basePath) else null
    }

    private fun remember(cards: List<AnimeCard>) = cards.forEach { c -> c.slug?.let { slugs[c.id] = it } }

    private fun notFound() = SiteException(404, "not_found", "This title isn't available.")

    private fun <T> encode(serializer: KSerializer<T>, value: T): String = json.encodeToString(serializer, value)

    private fun error(code: String, message: String): String = buildJsonObject {
        putJsonObject("error") {
            put("code", code)
            put("message", message)
        }
    }.toString()

    private fun respond(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 200) "OK" else "Error")
        .header("Content-Type", "application/json; charset=utf-8")
        .header("X-Served-By", "comet-local-backend")
        .body(body.toResponseBody(JSON))
        .build()

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()

        /** `ajax/home/widget/<id>` tabs that return data, in Home order. The first one is the hero. */
        val HOME_RAILS = listOf(
            "trending" to "Trending",
            "updated" to "Recent Update",
            "subbed" to "Subbed",
            "dubbed" to "Dubbed",
        )
        const val MAX_RAIL_ITEMS = 20
        /** Episode ids this backend hands out (see EpisodeParser.episodeId); others pass through. */
        val SITE_EPISODE_ID = Regex("""\d+-\d+(\.\d+)?""")
        const val CONFIG_TTL_MS = 24 * 60 * 60 * 1000L
    }
}
