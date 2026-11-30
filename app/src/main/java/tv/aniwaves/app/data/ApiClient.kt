package tv.aniwaves.app.data

import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Anonymous API client: Comet TV has no accounts, so there is no auth handling.
 *
 * [localBackend], when given, builds an interceptor that answers API requests on the device
 * instead of the network (see data/site/LocalBackend.kt). It receives [baseHttp], which has the
 * cache, user agent and logging but not the interceptor itself, so its own requests can't loop.
 */
class ApiClient(
    baseUrl: String,
    userAgent: String,
    debug: Boolean,
    cacheDir: File,
    localBackend: ((baseHttp: OkHttpClient, json: Json) -> Interceptor)? = null,
) {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    /** Shared HTTP stack (cache, headers, logging) without the local backend. */
    val baseHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .cache(Cache(File(cacheDir, "http"), 10L * 1024 * 1024))
        // Browse/detail JSON is safe to reuse briefly, so revisiting a screen is instant.
        // Playback URLs (and the site's per-request player links) expire, so they're never cached.
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val path = chain.request().url.encodedPath
            if (chain.request().method == "GET" && !path.contains("/playback") && !path.contains("/ajax/sources")) {
                response.newBuilder().header("Cache-Control", "public, max-age=90").removeHeader("Pragma").build()
            } else response
        }
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json")
                    .build()
            )
        }
        .apply {
            if (debug) addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
        }
        .build()

    /** What [api] calls: [baseHttp] with the local backend (if any) in front of everything else. */
    val http: OkHttpClient = localBackend?.let { factory ->
        baseHttp.newBuilder().apply { interceptors().add(0, factory(baseHttp, json)) }.build()
    } ?: baseHttp

    val api: TvApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(http)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TvApi::class.java)

    /** User-facing message for any failure from [api]. */
    fun describe(t: Throwable): String = when (t) {
        is HttpException -> {
            val body = runCatching { t.response()?.errorBody()?.string() }.getOrNull()
            val parsed = body?.let { runCatching { json.decodeFromString<ApiError>(it) }.getOrNull() }
            parsed?.error?.message?.takeIf { it.isNotBlank() } ?: when (t.code()) {
                404 -> "This title isn't available."
                451 -> "Not available in your region."
                in 500..599 -> "The server is having trouble. Try again in a moment."
                else -> "Request failed (${t.code()})."
            }
        }
        is IOException -> "Can't reach the server. Check your connection."
        else -> t.message ?: "Something went wrong."
    }
}
