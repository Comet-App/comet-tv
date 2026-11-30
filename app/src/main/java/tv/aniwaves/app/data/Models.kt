package tv.aniwaves.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

// Wire models for api/tv-api.openapi.yaml. Unknown fields are ignored and most fields are
// optional, so the backend can add fields without breaking shipped builds.

@Serializable
data class Image(val url: String, val width: Int? = null, val height: Int? = null)

@Serializable
data class EpisodeCounts(val sub: Int? = null, val dub: Int? = null, val total: Int? = null)

@Serializable
data class AnimeCard(
    val id: Int,
    val title: String,
    val poster: Image,
    val slug: String? = null,
    val titleJp: String? = null,
    val cover: Image? = null,
    val type: String? = null,
    val episodes: EpisodeCounts? = null,
    val genres: List<String> = emptyList(),
    val rating: String? = null,
    val score: Double? = null,
) {
    /** Best image for a landscape tile. */
    val art: String get() = (cover ?: poster).url

    val hasDub: Boolean get() = (episodes?.dub ?: 0) > 0

    /** "EP 12" from the newest known episode count, or null. */
    val epTag: String?
        get() = if (type == "movie") "MOVIE" else (episodes?.sub ?: episodes?.total)?.takeIf { it > 0 }?.let { "EP $it" }
}

@Serializable
data class Premiered(val season: String? = null, val year: Int? = null)

@Serializable
data class AnimeDetail(
    val id: Int,
    val title: String,
    val poster: Image,
    val slug: String? = null,
    val titleJp: String? = null,
    val cover: Image? = null,
    val type: String? = null,
    val episodes: EpisodeCounts? = null,
    val genres: List<String> = emptyList(),
    val rating: String? = null,
    val score: Double? = null,
    val altTitles: List<String> = emptyList(),
    val synopsis: String? = null,
    val quality: String? = null,
    val hasSub: Boolean = true,
    val hasDub: Boolean = false,
    val country: String? = null,
    val status: String? = null,
    val premiered: Premiered? = null,
    val studios: List<String> = emptyList(),
    /** Other seasons/entries of the same franchise, in watch order, including this one. */
    val seasons: List<SeasonLink> = emptyList(),
) {
    fun toCard() = AnimeCard(id, title, poster, slug, titleJp, cover, type, episodes, genres, rating, score)
}

/** One entry of a franchise's season list (`AnimeDetail.seasons`). */
@Serializable
data class SeasonLink(
    val id: Int,
    val title: String,
    /** Short tag shown before the title: watch-order number ("#3") or "PREQUEL" / "SEQUEL". */
    val label: String? = null,
    val type: String? = null,
    val year: Int? = null,
    /** True for the title this list was read from. */
    val current: Boolean = false,
)

@Serializable
data class Episode(
    val id: String,
    val number: Double,
    val title: String? = null,
    val titleJp: String? = null,
    val airedAt: String? = null,
    val durationSec: Int? = null,
    val thumbnail: Image? = null,
    val hasSub: Boolean = true,
    val hasDub: Boolean = false,
    val isFiller: Boolean = false,
    val isRecap: Boolean = false,
) {
    /** "12" for whole numbers, "12.5" for specials. */
    val label: String get() = number.formatEpisodeNumber()

    /** Title only when it says more than "Episode N". */
    val displayTitle: String? get() = title?.takeIf { it.isNotBlank() && it != "Episode $label" }

    fun availableIn(audio: String): Boolean = if (audio == AUDIO_DUB) hasDub else hasSub
}

fun Double.formatEpisodeNumber(): String =
    if (this % 1.0 == 0.0) toLong().toString() else toString()

const val AUDIO_SUB = "sub"
const val AUDIO_DUB = "dub"

@Serializable
data class EpisodesResponse(val animeId: Int, val episodes: List<Episode> = emptyList())

@Serializable
data class TimeRange(val startSec: Double, val endSec: Double)

@Serializable
data class SkipTimes(val intro: TimeRange? = null, val outro: TimeRange? = null)

@Serializable
data class Drm(val scheme: String, val licenseUrl: String)

@Serializable
data class Stream(
    val url: String,
    val format: String,
    val headers: Map<String, String> = emptyMap(),
    val drm: Drm? = null,
)

@Serializable
data class Subtitle(
    val lang: String,
    val label: String,
    val url: String,
    val format: String,
    val default: Boolean = false,
)

@Serializable
data class Variant(val audio: String, val available: Boolean = true)

@Serializable
data class NextEpisode(val id: String, val number: Double? = null, val title: String? = null)

/** A source the backend can stream an episode from, for the player's SERVER picker. */
@Serializable
data class StreamServer(val id: String, val name: String, val available: Boolean = true)

@Serializable
data class Playback(
    val episodeId: String,
    val stream: Stream,
    val expiresAt: String,
    val audio: String = AUDIO_SUB,
    /** The server this stream comes from; may differ from the one asked for. */
    val server: StreamServer? = null,
    /** Every server for this episode and audio, in the backend's preferred order. */
    val servers: List<StreamServer> = emptyList(),
    val subtitles: List<Subtitle> = emptyList(),
    val variants: List<Variant> = emptyList(),
    val skipTimes: SkipTimes? = null,
    val nextEpisode: NextEpisode? = null,
)

@Serializable
data class AnimePage(
    val page: Int = 1,
    val hasMore: Boolean = false,
    val total: Int? = null,
    val items: List<AnimeCard> = emptyList(),
)

// ---- Home rails -------------------------------------------------------------------------

/** Raw rail: `items` holds AnimeCard objects (continue_watching rails are server-side only and ignored). */
@Serializable
data class RailDto(
    val id: String,
    val title: String,
    /** Optional in the contract; the client ignores it. */
    val style: String? = null,
    val items: List<JsonObject> = emptyList(),
    val hasMore: Boolean = false,
)

@Serializable
data class HomeResponse(val rails: List<RailDto> = emptyList())

data class Rail(val id: String, val title: String, val cards: List<AnimeCard>, val hasMore: Boolean)

/** Decodes a rail. Items that fail to decode are dropped instead of failing the whole screen. */
fun RailDto.decode(json: Json): Rail = Rail(
    id, title,
    items.mapNotNull { runCatching { json.decodeFromJsonElement<AnimeCard>(it) }.getOrNull() }.distinctBy { it.id },
    hasMore,
)

@Serializable
data class ApiError(val error: ErrorBody) {
    @Serializable
    data class ErrorBody(val code: String, val message: String = "")
}

// ---- Config -----------------------------------------------------------------------------

@Serializable
data class NamedOption(val id: String, val name: String)

@Serializable
data class Filters(val genres: List<NamedOption> = emptyList())

@Serializable
data class AppConfig(val filters: Filters = Filters())

// ---- Local library (SQLite) -------------------------------------------------------------

/** A resume point saved on this device. */
data class Progress(
    val episodeId: String,
    val animeId: Int,
    val episodeNumber: Double?,
    val positionSec: Int,
    val durationSec: Int,
    val finished: Boolean,
    val updatedAt: Long,
) {
    val fraction: Float
        get() = if (finished) 1f else if (durationSec > 0) (positionSec.toFloat() / durationSec).coerceIn(0f, 1f) else 0f
}

data class ContinueItem(val anime: AnimeCard, val progress: Progress)
