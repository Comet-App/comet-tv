package tv.aniwaves.app.data.site.parse

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.EpisodeCounts
import tv.aniwaves.app.data.Image

/** A page or fragment the site sent that we can't read at all (markup changed). */
class ParseException(message: String) : Exception(message)

/** The site's base for relative links and images. */
internal const val SITE = "https://aniwaves.tv/"

/**
 * Anime tiles: the `.ani.items > .item` grid used by the home widgets
 * (`ajax/home/widget/<name>`) and the `/filter` results page.
 */
object CardParser {

    /** Every tile in [html]. A tile that can't be read is skipped, never the whole list. */
    fun parse(html: String): List<AnimeCard> {
        val doc = Jsoup.parse(html, SITE)
        return doc.select(".ani.items > .item")
            .mapNotNull { runCatching { card(it) }.getOrNull() }
            .distinctBy { it.id }
    }

    private fun card(item: Element): AnimeCard? {
        val poster = item.selectFirst(".ani.poster") ?: return null
        val id = poster.attr("data-tip").trim().toIntOrNull() ?: return null
        val name = item.selectFirst(".info .name")
        val img = poster.selectFirst("img")
        val title = name?.text()?.trim().orEmpty()
            .ifEmpty { img?.attr("alt")?.removeSuffix(" Japanese english subbed")?.trim().orEmpty() }
            .ifEmpty { return null }
        val imageUrl = img?.absUrl("src")?.takeIf { it.isNotBlank() } ?: return null
        val href = (poster.selectFirst("a[href]") ?: name)?.attr("href").orEmpty()
        return AnimeCard(
            id = id,
            title = title,
            poster = Image(imageUrl, 200, 280),
            slug = slugOf(href, id),
            titleJp = name?.attr("data-jp")?.trim()?.ifEmpty { null },
            type = normalizeType(item.selectFirst(".meta .right")?.text()),
            episodes = EpisodeCounts(
                sub = poster.selectFirst(".ep-status.sub")?.text()?.toCount(),
                dub = poster.selectFirst(".ep-status.dub")?.text()?.toCount(),
                total = poster.selectFirst(".ep-status.total")?.text()?.toCount(),
            ),
            genres = item.select(".genre a").map { it.text().trim() }.filter { it.isNotEmpty() },
            score = item.selectFirst(".m-item.rated span")?.text()?.trim()?.toDoubleOrNull(),
        )
    }
}

/** `/watch/one-piece-81553/ep-3` → `one-piece`. */
internal fun slugOf(href: String, id: Int): String? =
    href.substringAfter("/watch/", "").substringBefore('/').substringBefore('?')
        .removeSuffix("-$id").takeIf { it.isNotBlank() && it != "$id" }

/** The slug from `ajax/anime/tooltip/<id>` (a raw HTML card that links to the show), or null. */
fun slugFromTooltip(html: String, id: Int): String? =
    Jsoup.parse(html, SITE).select("a[href*=\"/watch/\"]")
        .map { it.attr("href") }
        .firstOrNull { idFromHref(it) == id }
        ?.let { slugOf(it, id) }

/** "1180" → 1180, "?" / "" → null. */
internal fun String.toCount(): Int? = trim().replace(",", "").toIntOrNull()

/** Site labels ("TV", "TV Special", "Movie") → the contract's `AnimeType` values. */
internal fun normalizeType(label: String?): String? {
    val t = label?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when (t) {
        "tv", "tv series" -> "tv"
        "tv special", "tv-special" -> "tv-special"
        else -> t.replace(' ', '-')
    }
}

/**
 * Page-number pagination on `/filter`: true when any page link points past [current].
 */
internal fun hasNextPage(html: String, current: Int): Boolean {
    val doc = Jsoup.parse(html, SITE)
    return doc.select("ul.pagination a.page-link[href]").any { a ->
        val page = a.attr("href").substringAfter("page=", "").takeWhile { it.isDigit() }.toIntOrNull()
        page != null && page > current
    }
}
