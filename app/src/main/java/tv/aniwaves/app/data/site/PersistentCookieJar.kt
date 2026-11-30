package tv.aniwaves.app.data.site

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Keeps whatever cookies aniwaves.tv sets (visitor/session cookies) and replays them, so nothing
 * is hard-coded. Persistent cookies survive app restarts through [save]/[load] (SharedPreferences
 * in the app, a plain variable in tests); session cookies live in memory only.
 */
class PersistentCookieJar(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) : CookieJar {

    @Serializable
    private data class Stored(val url: String, val setCookie: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Stored.serializer())
    private val cookies = LinkedHashMap<String, Cookie>()

    init {
        val restored = runCatching { load()?.let { json.decodeFromString(serializer, it) } }.getOrNull().orEmpty()
        restored.forEach { s ->
            val url = s.url.toHttpUrlOrNull() ?: return@forEach
            Cookie.parse(url, s.setCookie)?.let { cookies[it.key] = it }
        }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        cookies.forEach { c ->
            // An already-expired cookie is how a server deletes one.
            if (c.expiresAt <= now()) this.cookies.remove(c.key) else this.cookies[c.key] = c
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val t = now()
        val expired = cookies.values.filter { it.expiresAt <= t }
        if (expired.isNotEmpty()) {
            expired.forEach { cookies.remove(it.key) }
            persist()
        }
        return cookies.values.filter { it.matches(url) }
    }

    private fun persist() {
        val stored = cookies.values.filter { it.persistent }.map { c ->
            Stored(url = "https://${c.domain}${c.path}", setCookie = c.toString())
        }
        runCatching { save(json.encodeToString(serializer, stored)) }
    }

    private val Cookie.key: String get() = "$name|$domain|$path"
}
