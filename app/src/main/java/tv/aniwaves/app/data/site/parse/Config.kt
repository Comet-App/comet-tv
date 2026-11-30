package tv.aniwaves.app.data.site.parse

import org.jsoup.Jsoup
import tv.aniwaves.app.data.AppConfig
import tv.aniwaves.app.data.Filters
import tv.aniwaves.app.data.NamedOption

/** Filter vocabularies from the `/filter` page's form. Genre ids are the site's numeric ids. */
object ConfigParser {

    fun parse(html: String): AppConfig {
        val doc = Jsoup.parse(html, SITE)
        val genres = doc.select("input[name=\"genre[]\"]").mapNotNull { input ->
            val id = input.attr("value").trim().ifEmpty { return@mapNotNull null }
            val name = doc.selectFirst("label[for=\"${input.id()}\"]")?.text()?.trim()
                ?: input.nextElementSibling()?.takeIf { it.tagName() == "label" }?.text()?.trim()
            if (name.isNullOrEmpty()) null else NamedOption(id, name)
        }.distinctBy { it.id }
        if (genres.isEmpty()) throw ParseException("filter page has no genre list")
        return AppConfig(Filters(genres))
    }
}
