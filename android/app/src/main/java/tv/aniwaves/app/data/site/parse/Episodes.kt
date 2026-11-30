package tv.aniwaves.app.data.site.parse

import org.jsoup.Jsoup
import tv.aniwaves.app.data.Episode
import tv.aniwaves.app.data.formatEpisodeNumber

/** The episode list fragment from `ajax/episode/list/<animeId>`. */
object EpisodeParser {

    fun parse(html: String, animeId: Int): List<Episode> {
        val doc = Jsoup.parse(html, SITE)
        return doc.select("a[data-num]").mapNotNull { a ->
            val number = a.attr("data-num").trim().toDoubleOrNull() ?: return@mapNotNull null
            val name = a.selectFirst(".d-title")
            Episode(
                id = episodeId(animeId, number),
                number = number,
                title = name?.text()?.trim()?.ifEmpty { null },
                titleJp = name?.attr("data-jp")?.trim()?.ifEmpty { null },
                airedAt = a.attr("data-aired").trim().ifEmpty { null },
                durationSec = a.attr("data-duration").trim().toIntOrNull()?.takeIf { it > 0 },
                hasSub = a.attr("data-sub") == "1",
                hasDub = a.attr("data-dub") == "1",
                isFiller = a.attr("data-filler") == "1",
                isRecap = a.attr("data-recap") == "1",
            )
        }.distinctBy { it.id }
    }

    /**
     * Episode ids handed to the UI: `<animeId>-<number>`, e.g. `82785-1`. The UI treats them as
     * opaque; [parseEpisodeId] turns one back into the site's `data-ids` (`82785&eps=1`) for
     * playback later.
     */
    fun episodeId(animeId: Int, number: Double): String = "$animeId-${number.formatEpisodeNumber()}"

    fun parseEpisodeId(id: String): Pair<Int, String>? {
        val animeId = id.substringBefore('-').toIntOrNull() ?: return null
        val number = id.substringAfter('-', "").ifEmpty { return null }
        return animeId to number
    }
}
