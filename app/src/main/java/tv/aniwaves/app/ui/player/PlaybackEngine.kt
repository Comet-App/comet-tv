package tv.aniwaves.app.ui.player

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * What the player screen's controls drive: the native [ExoPlayer] for direct streams, or the
 * `<video>` inside a server's web player (through [EmbedBridge]) for `embed` streams. Resume,
 * progress saving, the timeline, skip buttons, Up Next and the pickers work the same on both.
 */
interface PlaybackEngine {
    val positionMs: Long

    /** 0 while unknown. */
    val durationMs: Long
    val isPlaying: Boolean
    val isEnded: Boolean

    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setSpeed(speed: Float)

    fun togglePlay() {
        if (isPlaying) pause() else {
            if (isEnded) seekTo(0)
            play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val end = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        seekTo((positionMs + deltaMs).coerceIn(0L, end))
    }
}

class ExoEngine(val player: ExoPlayer) : PlaybackEngine {
    override val positionMs get() = player.currentPosition
    override val durationMs get() = player.duration.takeIf { it > 0 } ?: 0L
    override val isPlaying get() = player.isPlaying
    override val isEnded get() = player.playbackState == Player.STATE_ENDED
    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seekTo(ms: Long) = player.seekTo(ms)
    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)
}

class WebEngine(val bridge: EmbedBridge) : PlaybackEngine {
    override val positionMs get() = bridge.state.value.positionMs
    override val durationMs get() = bridge.state.value.durationMs
    override val isPlaying get() = bridge.state.value.playing
    override val isEnded get() = bridge.state.value.ended
    override fun play() = bridge.play()
    override fun pause() = bridge.pause()
    override fun seekTo(ms: Long) = bridge.seekTo(ms)
    override fun setSpeed(speed: Float) = bridge.setSpeed(speed)
}
