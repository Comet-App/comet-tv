package tv.aniwaves.app.data.site.parse

import org.jsoup.Jsoup

/** One entry of the site's server list: [svId] is the stable server id, [linkId] the opaque token for `ajax/sources`. */
data class SiteServer(val svId: String, val name: String, val linkId: String)

/** `ajax/server/list?servers=<animeId>&eps=<number>`: the servers per audio ("sub" / "dub"), in the site's order. */
object ServerParser {

    fun parse(html: String): Map<String, List<SiteServer>> {
        val doc = Jsoup.parse(html, SITE)
        return doc.select(".servers .type[data-type]").associate { type ->
            type.attr("data-type").trim().lowercase() to type.select("li[data-sv-id][data-link-id]").mapNotNull { li ->
                val svId = li.attr("data-sv-id").trim().ifEmpty { return@mapNotNull null }
                val linkId = li.attr("data-link-id").trim().ifEmpty { return@mapNotNull null }
                SiteServer(svId, li.text().trim().ifEmpty { "Server $svId" }, linkId)
            }.distinctBy { it.svId }
        }.filterValues { it.isNotEmpty() }
    }
}
