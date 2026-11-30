package tv.aniwaves.app.data.site.parse

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import tv.aniwaves.app.data.AnimeDetail
import tv.aniwaves.app.data.EpisodeCounts
import tv.aniwaves.app.data.Image
import tv.aniwaves.app.data.Premiered
import tv.aniwaves.app.data.SeasonLink

/** The show page, `/watch/<slug>-<id>` (`/watch/<id>` also works). */
object DetailParser {

    /** Null when the page isn't a show page (the site answers 200 for unknown ids). */
    fun parse(html: String, animeId: Int): AnimeDetail? {
        val doc = Jsoup.parse(html, SITE)
        val main = doc.selectFirst("#watch-main") ?: return null
        val pageId = main.attr("data-id").trim().toIntOrNull()
        if (pageId != null && pageId != animeId) return null
        val info = doc.selectFirst("#w-info") ?: throw ParseException("show page has no #w-info")
        val h1 = info.selectFirst("h1.title") ?: throw ParseException("show page has no title")
        val title = h1.text().trim().ifEmpty { throw ParseException("show page has an empty title") }
        val poster = info.selectFirst(".poster img")?.absUrl("src")?.takeIf { it.isNotBlank() }
            ?: throw ParseException("show page has no poster")

        val icons = info.selectFirst(".meta.icons")
        val hasSub = icons?.selectFirst("i.sub") != null
        val hasDub = icons?.selectFirst("i.dub") != null
        val meta = metaRows(info)
        val (released, total) = meta["episodes"]?.let(::episodeCounts) ?: (null to null)

        return AnimeDetail(
            id = animeId,
            title = title,
            poster = Image(poster, 200, 280),
            slug = slugOf(main.attr("data-url"), animeId),
            titleJp = h1.attr("data-jp").trim().ifEmpty { null },
            type = normalizeType(meta["type"]?.text()),
            episodes = EpisodeCounts(sub = released.takeIf { hasSub || !hasDub }, dub = null, total = total),
            genres = meta["genres"]?.select("a")?.map { it.text().trim() }.orEmpty(),
            rating = normalizeRating(icons?.selectFirst("i.rating")?.text()),
            score = meta["scores"]?.text()?.substringBefore('/')?.trim()?.toDoubleOrNull(),
            // The site lists alternative names as one comma-separated line, and titles contain
            // commas themselves, so it can't be split reliably. No screen shows them.
            altTitles = emptyList(),
            synopsis = info.selectFirst(".synopsis .content")?.text()?.trim()?.ifEmpty { null },
            quality = icons?.selectFirst("i.quality")?.text()?.trim()?.ifEmpty { null },
            // A page without the CC icon but with a dub has no sub; otherwise subs are assumed.
            hasSub = hasSub || !hasDub,
            hasDub = hasDub,
            country = normalizeCountry(meta["country"]?.text()),
            status = normalizeStatus(meta["status"]?.text()),
            premiered = meta["premiered"]?.text()?.let(::premiered),
            studios = meta["studios"]?.select("a")?.map { it.text().trim() }.orEmpty(),
            seasons = runCatching { seasons(doc, animeId, title) }.getOrDefault(emptyList()),
        )
    }

    /**
     * The franchise in watch order from the `#w-seasons` strip. Newer pages don't have the strip
     * yet; then the "Related" box's Prequel/Sequel links are used, around this title. Empty when
     * there's nothing besides this title.
     */
    private fun seasons(doc: Element, animeId: Int, title: String): List<SeasonLink> {
        val strip = doc.select("#w-seasons .swiper-slide.season").mapNotNull { slide ->
            val a = slide.selectFirst("a[href]") ?: return@mapNotNull null
            val id = idFromHref(a.attr("href")) ?: return@mapNotNull null
            SeasonLink(
                id = id,
                title = a.selectFirst(".title")?.text()?.trim()?.ifEmpty { null } ?: return@mapNotNull null,
                label = a.selectFirst(".name")?.ownText()?.trim()?.ifEmpty { null },
                type = normalizeType(a.selectFirst(".watchordty .wa_type")?.text()),
                year = a.selectFirst(".wa_year")?.text()?.trim()?.toIntOrNull(),
                current = slide.hasClass("active") || id == animeId,
            )
        }.distinctBy { it.id }
        if (strip.size > 1) return strip

        fun related(tab: String, label: String) =
            doc.select("#w-related .tab-content[data-name=$tab] a.item[href]").mapNotNull { a ->
                val id = idFromHref(a.attr("href")) ?: return@mapNotNull null
                val dots = a.select(".meta .dot").map { it.text().trim() }
                SeasonLink(
                    id = id,
                    title = a.selectFirst(".name")?.text()?.trim()?.ifEmpty { null } ?: return@mapNotNull null,
                    label = label,
                    type = normalizeType(dots.getOrNull(dots.size - 2)),
                    year = dots.lastOrNull()?.toIntOrNull(),
                )
            }
        val prequels = related("Prequel", "PREQUEL")
        val sequels = related("Sequel", "SEQUEL")
        if (prequels.isEmpty() && sequels.isEmpty()) return emptyList()
        return (prequels + SeasonLink(animeId, title, label = "THIS", current = true) + sequels).distinctBy { it.id }
    }


    /** "Type: <span>TV</span>" rows → lower-cased label to the value element. */
    private fun metaRows(info: Element): Map<String, Element> =
        info.select(".bmeta .meta > div").mapNotNull { row ->
            val label = row.ownText().substringBefore(':').trim().lowercase()
            val value = row.selectFirst("span") ?: return@mapNotNull null
            if (label.isEmpty()) null else label to value
        }.toMap()
}

/** `/watch/some-slug-74177` (optionally `/ep-3`) → 74177. */
internal fun idFromHref(href: String): Int? =
    href.substringAfter("/watch/", "").substringBefore('/').substringBefore('?')
        .substringAfterLast('-').toIntOrNull()

/** "8 / ?" → (8, null); "25 / 25" → (25, 25). */
internal fun episodeCounts(value: Element): Pair<Int?, Int?> {
    val parts = value.text().split('/')
    return parts.getOrNull(0)?.toCount() to parts.getOrNull(1)?.toCount()
}

/** "Fall 2026" → (fall, 2026). */
internal fun premiered(text: String): Premiered? {
    val words = text.trim().lowercase().split(Regex("\\s+"))
    val season = words.firstOrNull { it in setOf("winter", "spring", "summer", "fall") }
        ?: words.firstOrNull { it == "autumn" }?.let { "fall" }
    val year = words.firstNotNullOfOrNull { w -> w.toIntOrNull()?.takeIf { it in 1900..2100 } }
    return if (season == null && year == null) null else Premiered(season, year)
}

/** "Airing" / "Finished Airing" / "Not yet aired" → the contract's `AiringStatus`. */
internal fun normalizeStatus(text: String?): String? {
    val t = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        "not yet" in t || "upcoming" in t -> "upcoming"
        "finished" in t || "completed" in t -> "finished"
        "airing" in t || "ongoing" in t -> "airing"
        else -> null
    }
}

/** MAL-style ratings ("PG-13", "R - 17+", "R+") → the contract's `AgeRating`. */
internal fun normalizeRating(text: String?): String? {
    val t = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        t.startsWith("pg-13") || t.startsWith("pg13") -> "pg13"
        t.startsWith("pg") -> "pg"
        t.startsWith("g") -> "g"
        "17" in t -> "r17"
        t.startsWith("r") -> "r"
        else -> null
    }
}

private fun normalizeCountry(text: String?): String? = when (text?.trim()?.lowercase()) {
    null, "" -> null
    "japan" -> "jp"
    "china" -> "cn"
    "south korea", "korea" -> "kr"
    else -> text.trim().lowercase()
}
