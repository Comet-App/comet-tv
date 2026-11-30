package tv.aniwaves.app.ui.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.aniwaves.app.AppContainer
import tv.aniwaves.app.data.AnimeDetail
import tv.aniwaves.app.data.Episode
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.data.Playback
import tv.aniwaves.app.data.StreamServer
import tv.aniwaves.app.util.DeviceCaps

data class PlayerData(
    val playback: Playback,
    val anime: AnimeDetail?,
    val episode: Episode?,
    /** The episode before this one in the same audio, for the PREV button. */
    val prev: Episode?,
    /** All episodes in this audio, in order, for the menu's Episodes tab. */
    val episodes: List<Episode>,
    val startPositionMs: Long,
)

class PlayerViewModel(
    private val c: AppContainer,
    private val animeId: Int,
    private val episodeId: String,
    initialAudio: String,
) : ViewModel() {
    private val _state = MutableStateFlow<Load<PlayerData>>(Load.Loading)
    val state = _state.asStateFlow()

    val audio = MutableStateFlow(initialAudio.ifBlank { c.settings.defaultAudio })
    val settings get() = c.settings

    /** Saved positions for this title, so the menu can mark watched episodes. */
    val progress = c.library.progressFor(animeId)

    /** Server to ask for; null lets the backend choose. Starts from the viewer's last pick. */
    val server = MutableStateFlow(c.settings.preferredServer)

    /** A short message about an automatic server switch, for the player to show briefly. */
    val notice = MutableStateFlow<String?>(null)

    /**
     * True when no server's web player could be controlled: the current one is then shown as is
     * ([EmbedPlayer]), with its own controls.
     */
    val simpleWebPlayer = MutableStateFlow(false)

    private var anime: AnimeDetail? = null
    private var episodes: List<Episode>? = null
    private var job: Job? = null

    // Automatic recovery after a playback error: one retry on the same server (a fresh signed
    // URL), then each other available server once. Reset once playback is running again.
    private var retriedSameServer = false
    private val triedServers = mutableSetOf<String>()

    init {
        load(startPositionMs = null)
    }

    /** [startPositionMs] null = resume from the position saved on this device. */
    fun load(startPositionMs: Long?) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = Load.Loading
            val saved = if (startPositionMs == null) c.library.progress(episodeId) else null
            val result = c.load {
                coroutineScope {
                    val playback = async { playback(episodeId, audio.value, DeviceCaps.header, server.value) }
                    if (anime == null && animeId > 0) {
                        // Title/episode metadata is only for the overlay; failures are fine.
                        val meta = async { runCatching { anime(animeId) to episodes(animeId).episodes }.getOrNull() }
                        meta.await()?.let { (a, e) -> anime = a; episodes = e }
                    }
                    playback.await()
                }
            }
            _state.value = when (result) {
                is Load.Err -> Load.Err(result.message)
                Load.Loading -> Load.Loading
                is Load.Ok -> Load.Ok(
                    PlayerData(
                        playback = result.value,
                        anime = anime,
                        episode = episodes?.firstOrNull { it.id == episodeId },
                        episodes = episodes?.sortedBy { it.number }?.filter { it.availableIn(audio.value) || it.id == episodeId }.orEmpty(),
                        prev = episodes?.sortedBy { it.number }?.filter { it.availableIn(audio.value) || it.id == episodeId }
                            ?.let { list -> list.indexOfFirst { it.id == episodeId }.takeIf { it > 0 }?.let { list[it - 1] } },
                        startPositionMs = startPositionMs
                            ?: saved?.takeIf { !it.finished && it.positionSec > 5 }?.positionSec?.times(1000L)
                            ?: 0L,
                    )
                )
            }
        }
    }

    fun switchAudio(to: String, positionMs: Long) {
        if (to == audio.value) return
        audio.value = to
        resetRecovery()
        load(positionMs)
    }

    /** The viewer picked a server: remember it for next time and reload from the same spot. */
    fun switchServer(id: String, positionMs: Long) {
        c.settings.preferredServer = id
        server.value = id
        simpleWebPlayer.value = false
        resetRecovery()
        load(positionMs)
    }

    /**
     * A server's web player turned out controllable on this TV: start there next time, so the
     * servers that can't be controlled (or don't play here) aren't tried first on every episode.
     */
    fun onWebPlayerConnected(serverId: String?) {
        resetRecovery()
        if (serverId != null) c.settings.preferredServer = serverId
    }

    /** No server could be controlled: show the current one's own web player instead. */
    fun useSimpleWebPlayer() {
        notice.value = "Couldn't attach the remote to any server · using the server's own player"
        simpleWebPlayer.value = true
    }

    /** Playback is running, so a later failure gets the full recovery sequence again. */
    fun onPlaying() = resetRecovery()

    /** TRY AGAIN on the error screen: start the recovery sequence over. */
    fun retryFromScratch(positionMs: Long?) {
        resetRecovery()
        load(positionMs)
    }

    sealed interface Recovery {
        /** Re-resolving the same server (signed URLs expire, CDNs blip). */
        data object SameServer : Recovery
        data class Switched(val to: StreamServer) : Recovery
        data object GaveUp : Recovery
    }

    /**
     * After a playback error: first re-resolve the same server, then try each other available
     * server once, in the backend's order, always resuming from [positionMs].
     */
    fun recoverFromError(positionMs: Long, current: Playback, retrySameServer: Boolean = true): Recovery {
        current.server?.id?.let { triedServers += it }
        if (retrySameServer && !retriedSameServer) {
            retriedSameServer = true
            load(positionMs)
            return Recovery.SameServer
        }
        val next = current.servers.firstOrNull { it.available && it.id !in triedServers } ?: return Recovery.GaveUp
        triedServers += next.id
        // A preferred server that just failed shouldn't be tried first on every later episode;
        // forget it and let the backend's order decide again. The fallback isn't saved either.
        if (current.server?.id != null && current.server.id == c.settings.preferredServer) c.settings.preferredServer = null
        server.value = next.id
        notice.value = "${current.server?.name ?: "That server"} isn't working · switched to ${next.name}"
        load(positionMs)
        return Recovery.Switched(next)
    }

    private fun resetRecovery() {
        retriedSameServer = false
        triedServers.clear()
    }

    /** Saves the resume point to the on-device library. Safe to call while the screen closes. */
    fun saveProgress(positionMs: Long, durationMs: Long) {
        if (durationMs <= 0 || positionMs < 0) return
        val card = anime?.toCard()
        val number = episodes?.firstOrNull { it.id == episodeId }?.number
        // App scope: the final save fires while the screen is being torn down.
        c.appScope.launch {
            runCatching {
                c.library.saveProgress(card, animeId, episodeId, number, (positionMs / 1000).toInt(), (durationMs / 1000).toInt())
            }
        }
    }
}

fun Playback.toMediaItem(): MediaItem {
    val subtitleConfigs = subtitles.map { s ->
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.url))
            .setMimeType(
                when (s.format) {
                    "srt" -> MimeTypes.APPLICATION_SUBRIP
                    "ass" -> MimeTypes.TEXT_SSA
                    else -> MimeTypes.TEXT_VTT
                }
            )
            .setLanguage(s.lang)
            .setLabel(s.label)
            .setSelectionFlags(if (s.default) C.SELECTION_FLAG_DEFAULT else 0)
            .build()
    }
    return MediaItem.Builder()
        .setUri(stream.url)
        .setMediaId(episodeId)
        .apply {
            when (stream.format) {
                "hls" -> setMimeType(MimeTypes.APPLICATION_M3U8)
                "dash" -> setMimeType(MimeTypes.APPLICATION_MPD)
            }
            stream.drm?.let { drm ->
                setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                        .setLicenseUri(drm.licenseUrl)
                        .build()
                )
            }
        }
        .setSubtitleConfigurations(subtitleConfigs)
        .build()
}
