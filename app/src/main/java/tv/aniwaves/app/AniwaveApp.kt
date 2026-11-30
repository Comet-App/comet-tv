package tv.aniwaves.app

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttpClient
import androidx.core.content.edit
import tv.aniwaves.app.data.site.LocalBackend
import tv.aniwaves.app.data.site.PersistentCookieJar
import tv.aniwaves.app.data.site.SiteClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import tv.aniwaves.app.data.ApiClient
import tv.aniwaves.app.data.AppConfig
import tv.aniwaves.app.data.Library
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.data.Settings
import tv.aniwaves.app.data.TvApi
import kotlin.coroutines.cancellation.CancellationException

class AniwaveApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * Images go through their own OkHttp client that sends the app's user agent: the image CDN
     * answers 403 to OkHttp's default `okhttp/x.y` agent. Coil keeps its own disk cache, so
     * images don't evict API responses from the HTTP cache.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val userAgent = container.userAgent
        val images = OkHttpClient.Builder()
            .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build()) }
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { images })) }
            .crossfade(true)
            .build()
    }
}

/** Hand-rolled DI: one instance per process. */
class AppContainer(context: Context) {
    val settings = Settings(context)
    val userAgent = "CometTV/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MANUFACTURER} ${Build.MODEL})"
    val client = ApiClient(
        baseUrl = BuildConfig.API_BASE_URL,
        userAgent = userAgent,
        debug = BuildConfig.DEBUG,
        cacheDir = context.cacheDir,
        localBackend = if (BuildConfig.LOCAL_BACKEND) { baseHttp, json ->
            val cookies = context.getSharedPreferences("site_cookies", Context.MODE_PRIVATE)
            LocalBackend(
                site = SiteClient(
                    base = baseHttp,
                    cookieJar = PersistentCookieJar(
                        load = { cookies.getString("jar", null) },
                        save = { cookies.edit { putString("jar", it) } },
                    ),
                    json = json,
                ),
                json = json,
                apiBaseUrl = BuildConfig.API_BASE_URL,
            )
        } else null,
    )
    val library = Library(context, client.json)
    val api: TvApi get() = client.api

    /** For work that must outlive a screen, e.g. the final progress save when the player closes. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var config: AppConfig? = null

    suspend fun config(): AppConfig = config ?: api.config().also { config = it }

    /** Runs an API call and maps failures to a user-facing [Load.Err]. */
    suspend fun <T> load(block: suspend TvApi.() -> T): Load<T> = try {
        Load.Ok(api.block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Load.Err(client.describe(e))
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
