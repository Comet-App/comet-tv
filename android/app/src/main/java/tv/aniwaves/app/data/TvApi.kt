package tv.aniwaves.app.data

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit binding of api/tv-api.openapi.yaml (paths relative to …/api/tv/v1/). This interface and the
 * contract list exactly the same endpoints; keep them in sync.
 */
interface TvApi {

    @GET("config")
    suspend fun config(): AppConfig

    @GET("home")
    suspend fun home(): HomeResponse

    @GET("search")
    suspend fun search(
        @Query("q") q: String? = null,
        @Query("genre") genre: List<String>? = null,
        @Query("type") type: List<String>? = null,
        @Query("lang") lang: String? = null,
        @Query("sort") sort: String? = null,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = PAGE_SIZE,
    ): AnimePage

    @GET("anime/{animeId}")
    suspend fun anime(@Path("animeId") animeId: Int): AnimeDetail

    @GET("anime/{animeId}/episodes")
    suspend fun episodes(@Path("animeId") animeId: Int, @Query("lang") lang: String? = null): EpisodesResponse

    @GET("episodes/{episodeId}/playback")
    suspend fun playback(
        @Path("episodeId") episodeId: String,
        @Query("audio") audio: String,
        @Header("X-Device-Caps") deviceCaps: String,
        /** A `servers[].id` from an earlier response; null lets the backend choose. */
        @Query("server") server: String? = null,
    ): Playback

    companion object {
        const val PAGE_SIZE = 24
    }
}
