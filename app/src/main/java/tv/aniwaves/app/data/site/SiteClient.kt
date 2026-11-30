package tv.aniwaves.app.data.site

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * A failure talking to aniwaves.tv, already phrased for the viewer. [status] is the HTTP status
 * the local backend answers with (404, 502 or 503).
 */
class SiteException(val status: Int, val code: String, message: String) : IOException(message)

/**
 * Fetches pages and `/ajax/` fragments from aniwaves.tv.
 *
 * It identifies itself honestly: the app's own `CometTV/…` user agent (set by [base]) plus the
 * two headers the site's ajax handlers expect. It sends no browser fingerprint or Cloudflare
 * clearance cookie; cookies the site sets come and go through [cookieJar]. If Cloudflare ever
 * challenges the TV, that is reported as [SiteException] 503; the fix is a WAF rule on the server.
 *
 * Calls are blocking; they run on OkHttp's threads inside the local backend interceptor.
 */
class SiteClient(
    base: OkHttpClient,
    cookieJar: CookieJar,
    private val json: Json,
    val origin: HttpUrl = DEFAULT_ORIGIN.toHttpUrl(),
    private val retryDelayMs: Long = 400,
) {
    private val http: OkHttpClient = base.newBuilder()
        .cookieJar(cookieJar)
        .addInterceptor { chain ->
            val req = chain.request()
            val ajax = req.url.encodedPath.startsWith("/ajax/")
            chain.proceed(
                req.newBuilder()
                    .header("Referer", origin.resolve("/home").toString())
                    .header("Accept", if (ajax) "application/json, text/javascript, */*; q=0.01" else "text/html,application/xhtml+xml,*/*;q=0.8")
                    .apply { if (ajax) header("X-Requested-With", "XMLHttpRequest") }
                    .build()
            )
        }
        .build()

    /** An HTML page, e.g. `watch/<slug>-<id>` or `filter?…`. Null when the site answers 404. */
    fun page(path: String, query: List<Pair<String, String>> = emptyList()): String? =
        get(url(path, query), notFoundIsNull = true)

    /**
     * An `/ajax/` endpoint. Returns the HTML inside the `{status, result}` envelope: `result`
     * itself when it's a string, or `result.html`. Null when the site reports the item doesn't
     * exist (`status: false` / 404). An empty envelope (`{}`) is an empty fragment.
     */
    fun ajax(path: String, query: List<Pair<String, String>> = emptyList()): String? {
        val obj = envelope(path, query) ?: return null
        return when (val result = obj["result"]) {
            null -> ""
            is JsonPrimitive -> result.contentOrNull.orEmpty()
            is JsonObject -> (result["html"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            else -> ""
        }
    }

    /** Like [ajax], for endpoints whose `result` is a JSON object (e.g. `ajax/sources`). */
    fun ajaxObject(path: String, query: List<Pair<String, String>> = emptyList()): JsonObject? =
        envelope(path, query)?.get("result") as? JsonObject

    /** The checked `{status, result, message}` envelope, or null when the item doesn't exist. */
    private fun envelope(path: String, query: List<Pair<String, String>>): JsonObject? {
        val body = get(url(path, query), notFoundIsNull = true) ?: return null
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrElse {
            throw SiteException(502, "bad_upstream", "The catalogue sent something unexpected. Try again in a moment.")
        }
        val status = obj["status"] as? JsonPrimitive
        if (status != null) {
            if (status.booleanOrNull == false || status.intOrNull == 404) return null
            val code = status.intOrNull
            if (code != null && code != 200) {
                val msg = (obj["message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                throw SiteException(502, "upstream_error", msg ?: "The catalogue is having trouble. Try again in a moment.")
            }
        }
        return obj
    }

    private fun url(path: String, query: List<Pair<String, String>>): HttpUrl =
        origin.resolve(path.removePrefix("/"))!!.newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()

    private fun get(url: HttpUrl, notFoundIsNull: Boolean): String? {
        var attempt = 0
        while (true) {
            attempt++
            try {
                http.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
                    if (res.isChallenge()) {
                        throw SiteException(503, "blocked", "The catalogue can't be reached from this TV right now. Try again later.")
                    }
                    if (res.code == 404 && notFoundIsNull) return null
                    if (res.code in 500..599 && attempt < MAX_ATTEMPTS) {
                        // fall through to the retry below
                    } else if (!res.isSuccessful) {
                        throw SiteException(502, "upstream_error", "The catalogue is having trouble. Try again in a moment.")
                    } else {
                        return res.body?.string().orEmpty()
                    }
                }
            } catch (e: SiteException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= MAX_ATTEMPTS) throw e
            }
            Thread.sleep(retryDelayMs)
        }
    }

    private fun Response.isChallenge(): Boolean {
        if (header("cf-mitigated") == "challenge") return true
        if (code != 403 && code != 503) return false
        val head = runCatching { peekBody(16_384).string() }.getOrDefault("")
        return "challenge-platform" in head || "Just a moment" in head
    }

    companion object {
        const val DEFAULT_ORIGIN = "https://aniwaves.tv/"
        private const val MAX_ATTEMPTS = 2
    }
}
