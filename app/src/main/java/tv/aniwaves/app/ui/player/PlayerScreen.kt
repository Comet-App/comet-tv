package tv.aniwaves.app.ui.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding as pad
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import tv.aniwaves.app.BuildConfig
import tv.aniwaves.app.data.AUDIO_DUB
import tv.aniwaves.app.data.AUDIO_SUB
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.data.NextEpisode
import tv.aniwaves.app.data.SkipTimes
import tv.aniwaves.app.data.formatEpisodeNumber
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Chip
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.InkButton
import tv.aniwaves.app.ui.components.LoadingView
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.dashedOutline
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.skewX
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.OnBar
import tv.aniwaves.app.ui.theme.Bar
import tv.aniwaves.app.ui.theme.Mist
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u
import tv.aniwaves.app.util.formatDuration
import java.util.Locale

private const val SEEK_STEP_MS = 10_000L
private const val CONTROLS_TIMEOUT_MS = 5_000L
private const val SAVE_EVERY_MS = 15_000L
private const val UP_NEXT_COUNTDOWN_SEC = 10
private const val WEB_CONNECT_TIMEOUT_MS = 15_000L

private class TextTrack(val group: Tracks.Group, val label: String)

/** A named stretch of the episode, drawn as one block of the chapter timeline. */
private class Segment(val label: String, val startSec: Double, val endSec: Double)

private fun segmentsOf(skip: SkipTimes?, durationSec: Double): List<Segment> {
    if (durationSec <= 0) return listOf(Segment("EPISODE", 0.0, 1.0))
    val intro = skip?.intro
    val outro = skip?.outro
    if (intro == null && outro == null) return listOf(Segment("EPISODE", 0.0, durationSec))
    val out = mutableListOf<Segment>()
    var cursor = 0.0
    if (intro != null) {
        if (intro.startSec - cursor > 2) out += Segment("PART A", cursor, intro.startSec)
        out += Segment("OPENING", intro.startSec, intro.endSec)
        cursor = intro.endSec
    }
    val endBody = outro?.startSec ?: durationSec
    if (endBody - cursor > 2) out += Segment(if (intro != null) "PART B" else "EPISODE", cursor, endBody)
    if (outro != null) {
        val outroEnd = outro.endSec.coerceAtMost(durationSec)
        out += Segment("ENDING", outro.startSec, outroEnd)
        if (durationSec - outroEnd > 2) out += Segment("NEXT TIME", outroEnd, durationSec)
    }
    return out
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    animeId: Int,
    episodeId: String,
    audio: String,
    onExit: () -> Unit,
    onPlayEpisode: (episodeId: String, audio: String) -> Unit,
) {
    val vm = appViewModel(key = "player:$episodeId") { PlayerViewModel(it, animeId, episodeId, audio) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val httpFactory = remember {
        DefaultHttpDataSource.Factory()
            .setUserAgent("CometTV/${BuildConfig.VERSION_NAME}")
            .setAllowCrossProtocolRedirects(true)
    }
    val player = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setPreferredTextLanguage(Locale.getDefault().language)
                    .build()
            }
    }
    // Progress is saved by PlayerContent (for both engines) as it leaves; this only frees the player.
    DisposableEffect(player) { onDispose { player.release() } }
    val simpleWeb by vm.simpleWebPlayer.collectAsStateWithLifecycle()

    // Stop the old stream while switching audio or re-resolving after an error.
    LaunchedEffect(state is Load.Loading) {
        if (state is Load.Loading) player.pause()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = state) {
            Load.Loading -> Box(Modifier.fillMaxSize().background(Paper)) { LoadingView() }
            is Load.Err -> PlayerMessage(
                title = "CAN'T PLAY THIS EPISODE",
                message = s.message,
                primary = "TRY AGAIN" to { vm.load(player.currentPosition.takeIf { it > 0 }) },
                secondary = "BACK" to onExit,
            )
            // A web player page whose video can't be controlled is shown as is, with its own controls.
            is Load.Ok -> if (s.value.playback.stream.format == "embed" && simpleWeb) {
                val data = s.value
                val ep = data.episode
                EmbedPlayer(
                    pb = data.playback,
                    title = ep?.let { e -> e.displayTitle ?: "Episode ${e.label}" } ?: (data.anime?.title ?: "Now playing"),
                    kicker = listOfNotNull(data.anime?.title?.uppercase(), ep?.let { "EP ${it.label}" }).joinToString(" · "),
                    onSwitchServer = { vm.switchServer(it, 0L) },
                    onSwitchAudio = { vm.switchAudio(it, 0L) },
                    onNext = data.playback.nextEpisode?.let { next -> { onPlayEpisode(next.id, data.playback.audio) } },
                    onExit = onExit,
                )
            } else {
                PlayerContent(player, httpFactory, s.value, vm, onExit, onPlayEpisode)
            }
        }
        // Above everything, so it also shows over the loading screen and the simple web player.
        ServerNotice(vm, Modifier.align(Alignment.TopCenter).padding(top = 48.u))
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerContent(
    player: ExoPlayer,
    httpFactory: DefaultHttpDataSource.Factory,
    data: PlayerData,
    vm: PlayerViewModel,
    onExit: () -> Unit,
    onPlayEpisode: (String, String) -> Unit,
) {
    val pb = data.playback
    val currentAudio by vm.audio.collectAsStateWithLifecycle()

    // Direct streams play in ExoPlayer; web player pages ("embed") in a WebView whose <video> the
    // bridge drives. Everything below talks to [engine] and works the same for both.
    val isWeb = pb.stream.format == "embed"
    val bridge = remember { EmbedBridge() }
    val engine: PlaybackEngine = remember(isWeb) { if (isWeb) WebEngine(bridge) else ExoEngine(player) }
    var webView by remember { mutableStateOf<android.webkit.WebView?>(null) }

    LaunchedEffect(pb, webView) {
        if (isWeb) {
            val web = webView ?: return@LaunchedEffect
            bridge.reset()
            loadEmbed(web, pb.stream.url)
        } else {
            httpFactory.setDefaultRequestProperties(pb.stream.headers)
            player.setMediaItem(pb.toMediaItem(), data.startPositionMs)
            player.prepare()
            player.playWhenReady = true
        }
    }
    DisposableEffect(engine) { onDispose { vm.saveProgress(engine.positionMs, engine.durationMs) } }

    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var ended by remember(pb) { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var textTracks by remember { mutableStateOf<List<TextTrack>>(emptyList()) }
    var selectedText by remember { mutableIntStateOf(-1) }
    var fatalError by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<MenuTab?>(null) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    val menuFocus = remember { FocusRequester() }
    var menuReturn by remember { mutableStateOf(menuFocus) }
    var videoHeights by remember { mutableStateOf<List<Int>>(emptyList()) }
    var qualityCap by remember { mutableIntStateOf(0) } // 0 = auto
    var speed by remember { mutableFloatStateOf(1f) }
    var subSize by remember { mutableStateOf(vm.settings.subtitleSize) }
    var subStyle by remember { mutableStateOf(vm.settings.subtitleStyle) }
    var autoIntro by remember { mutableStateOf(vm.settings.autoSkipIntro) }
    var autoOutro by remember { mutableStateOf(vm.settings.autoSkipOutro) }
    var autoNext by remember { mutableStateOf(vm.settings.autoNext) }

    // The listener outlives recompositions; read the current playback through this.
    val latestPb by rememberUpdatedState(pb)
    DisposableEffect(player, isWeb) {
        if (isWeb) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) vm.onPlaying()
                if (!playing) vm.saveProgress(player.currentPosition, player.duration)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED) {
                    ended = true
                    vm.saveProgress(player.duration, player.duration)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
                textTracks = groups.map { g ->
                    val f = g.getTrackFormat(0)
                    TextTrack(g, f.label ?: f.language?.let { Locale.forLanguageTag(it).displayLanguage } ?: "Track")
                }
                selectedText = groups.indexOfFirst { it.isSelected }
                videoHeights = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).height } }
                    .filter { it > 0 }.distinct().sortedDescending()
            }

            override fun onPlayerError(error: PlaybackException) {
                val pbNow = latestPb
                if (vm.recoverFromError(player.currentPosition, pbNow) == PlayerViewModel.Recovery.GaveUp) {
                    val reason = error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
                    fatalError = if (pbNow.servers.count { it.available } > 1) "$reason\nEvery server was tried." else reason
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // ---- Web player: connection, resume, failures ------------------------------------------
    var webConnected by remember(pb) { mutableStateOf(false) }
    var webGivenUp by remember(pb) { mutableStateOf(false) }
    fun webFailed(reason: String) {
        if (webGivenUp) return
        webGivenUp = true
        android.util.Log.w("CometEmbed", "giving up on ${pb.server?.name}: $reason")
        // No same-server retry: a web player that didn't show a video won't on a fresh link either.
        val resumeAt = if (webConnected) engine.positionMs else data.startPositionMs
        if (vm.recoverFromError(resumeAt, pb, retrySameServer = false) == PlayerViewModel.Recovery.GaveUp) vm.useSimpleWebPlayer()
    }
    if (isWeb) {
        LaunchedEffect(pb) {
            var wasPlaying = false
            // Resume point. Some web players restore their own last position once they start, so
            // the seek waits until the video is playing, is checked 3 s later and retried if lost.
            var resumeTo: Long? = data.startPositionMs.takeIf { it > 5_000 }
            var resumeTries = 0
            var lastResumeAt = 0L
            bridge.state.collect { st ->
                isPlaying = st.playing
                buffering = !st.connected || st.buffering
                if (st.connected && !webConnected) {
                    webConnected = true
                    vm.onWebPlayerConnected(pb.server?.id)
                    bridge.play()
                }
                resumeTo?.let { target ->
                    val now = android.os.SystemClock.uptimeMillis()
                    if (st.playing && st.durationMs > 0 && now - lastResumeAt > 3_000) {
                        when {
                            resumeTries > 0 && kotlin.math.abs(st.positionMs - target) < 8_000 -> resumeTo = null
                            resumeTries >= 3 -> resumeTo = null
                            else -> {
                                bridge.seekTo(target)
                                resumeTries++
                                lastResumeAt = now
                            }
                        }
                    }
                }
                if (st.playing && !wasPlaying) vm.onPlaying()
                if (!st.playing && wasPlaying) vm.saveProgress(st.positionMs, st.durationMs)
                wasPlaying = st.playing
                if (st.ended && !ended) {
                    ended = true
                    vm.saveProgress(st.durationMs, st.durationMs)
                }
                if (st.failed) webFailed("video error")
            }
        }
        // A page that never shows a controllable video (broken player, video we can't reach).
        LaunchedEffect(pb) {
            delay(WEB_CONNECT_TIMEOUT_MS)
            if (!bridge.state.value.connected) webFailed("no video after ${WEB_CONNECT_TIMEOUT_MS / 1000} s")
        }
    }

    LaunchedEffect(engine) {
        while (true) {
            positionMs = engine.positionMs
            durationMs = engine.durationMs
            delay(250)
        }
    }
    LaunchedEffect(engine) {
        while (true) {
            delay(SAVE_EVERY_MS)
            if (engine.isPlaying) vm.saveProgress(engine.positionMs, engine.durationMs)
        }
    }

    val next = pb.nextEpisode
    val goNext: () -> Unit = {
        if (next != null) {
            vm.saveProgress(engine.positionMs, engine.durationMs)
            onPlayEpisode(next.id, currentAudio)
        }
    }

    val prev = data.prev
    val goPrev: () -> Unit = {
        if (prev != null) {
            vm.saveProgress(engine.positionMs, engine.durationMs)
            onPlayEpisode(prev.id, currentAudio)
        }
    }

    // ---- Skip opening / ending ------------------------------------------------------------
    LaunchedEffect(speed, webConnected) { engine.setSpeed(speed) }
    LaunchedEffect(qualityCap) {
        if (isWeb) return@LaunchedEffect
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply {
            if (qualityCap > 0) setMaxVideoSize(Int.MAX_VALUE, qualityCap) else clearVideoSizeConstraints()
        }.build()
    }

    val posSec = positionMs / 1000.0
    val intro = pb.skipTimes?.intro
    val outro = pb.skipTimes?.outro
    val inIntro = intro != null && posSec >= intro.startSec && posSec < intro.endSec - 1
    val inOutro = outro != null && posSec >= outro.startSec && posSec < outro.endSec - 1
    var autoSkipped by remember(pb) { mutableStateOf(false) }
    LaunchedEffect(inIntro) {
        if (inIntro && intro != null && autoIntro && !autoSkipped) {
            autoSkipped = true
            engine.seekTo((intro.endSec * 1000).toLong())
        }
    }
    LaunchedEffect(inOutro) {
        if (inOutro && outro != null && autoOutro) {
            if (next != null) goNext() else engine.seekTo((outro.endSec * 1000).toLong())
        }
    }
    val skipAction: Pair<String, () -> Unit>? = when {
        inIntro && intro != null -> "SKIP OPENING ▶▶" to { engine.seekTo((intro.endSec * 1000).toLong()) }
        inOutro && next != null -> "NEXT EPISODE ▶▶" to goNext
        inOutro && outro != null -> "SKIP ENDING ▶▶" to { engine.seekTo((outro.endSec * 1000).toLong()) }
        else -> null
    }

    // ---- Up next --------------------------------------------------------------------------
    val showUpNext = ended && next != null
    var countdown by remember(pb) { mutableStateOf<Int?>(null) }
    val latestExit by rememberUpdatedState(onExit)
    LaunchedEffect(ended) {
        if (!ended) return@LaunchedEffect
        when {
            next == null -> latestExit()
            autoNext -> {
                for (i in UP_NEXT_COUNTDOWN_SEC downTo 1) {
                    countdown = i
                    delay(1000)
                }
                goNext()
            }
        }
    }

    // ---- Controls visibility & focus ------------------------------------------------------
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteraction by remember { mutableIntStateOf(0) }
    fun showControls() {
        controlsVisible = true
        lastInteraction++
    }
    LaunchedEffect(controlsVisible, lastInteraction, isPlaying, menu, picker) {
        // Never hide the controls out from under an open dropdown.
        if (controlsVisible && isPlaying && menu == null && picker == null) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }
    val timelineFocus = remember { FocusRequester() }
    val upNextFocus = remember { FocusRequester() }
    val episodesFocus = remember { FocusRequester() }
    val audioFocus = remember { FocusRequester() }
    val subsFocus = remember { FocusRequester() }
    val serverFocus = remember { FocusRequester() }
    val skipLabel = skipAction?.first
    LaunchedEffect(controlsVisible, skipLabel, showUpNext, fatalError) {
        when {
            fatalError != null -> Unit // The error panel focuses itself.
            showUpNext -> upNextFocus.requestFocusSafely()
            // While a skip prompt is showing it is the main action, so OK skips straight away.
            skipLabel != null -> skipFocus.requestFocusSafely()
            // The timeline is focused first, so left/right seek straight away.
            controlsVisible -> timelineFocus.requestFocusSafely()
            else -> rootFocus.requestFocusSafely()
        }
    }

    fun seekBy(deltaMs: Long) = engine.seekBy(deltaMs)
    fun togglePlay() = engine.togglePlay()
    fun selectText(index: Int) {
        val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (index < 0) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(textTracks[index].group.mediaTrackGroup, 0))
        }
        player.trackSelectionParameters = builder.build()
    }

    BackHandler {
        when {
            picker != null -> picker = null
            menu != null -> menu = null
            showUpNext || fatalError != null -> onExit()
            controlsVisible && isPlaying -> controlsVisible = false
            else -> onExit()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && controlsVisible) lastInteraction++
                false
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    // Remote media keys work in every state.
                    Key.MediaPlayPause -> { togglePlay(); showControls(); true }
                    Key.MediaPlay -> { engine.play(); true }
                    Key.MediaPause -> { engine.pause(); showControls(); true }
                    Key.MediaFastForward -> { seekBy(SEEK_STEP_MS); showControls(); true }
                    Key.MediaRewind -> { seekBy(-SEEK_STEP_MS); showControls(); true }
                    else -> if (controlsVisible || showUpNext || fatalError != null) false else when (event.key) {
                        // Controls hidden: OK toggles, left/right scrub, up/down reveal controls.
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); showControls(); true }
                        Key.DirectionLeft -> { seekBy(-SEEK_STEP_MS); showControls(); true }
                        Key.DirectionRight -> { seekBy(SEEK_STEP_MS); showControls(); true }
                        Key.DirectionUp, Key.DirectionDown -> { showControls(); true }
                        else -> false
                    }
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        if (isWeb) {
            AndroidView(
                factory = { ctx ->
                    val frame = android.widget.FrameLayout(ctx).apply { setBackgroundColor(android.graphics.Color.TRANSPARENT) }
                    val web = android.webkit.WebView(ctx).apply {
                        configureEmbedWebView(this)
                        keepScreenOn = true
                        bridge.attach(this)
                    }
                    frame.addView(web, android.widget.FrameLayout.LayoutParams(-1, -1))
                    webView = web
                    frame
                },
                modifier = Modifier.fillMaxSize(),
            )
            DisposableEffect(Unit) { onDispose { webView?.let(::destroyEmbedWebView) } }
        } else AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    this.player = player
                }
            },
            update = { view ->
                view.player = player
                view.subtitleView?.apply {
                    setApplyEmbeddedStyles(false)
                    setFractionalTextSize(when (subSize) { "S" -> 0.042f; "L" -> 0.07f; else -> 0.0533f })
                    setStyle(
                        if (subStyle == "bubble") {
                            // Manga speech bubble: dark text on a paper-coloured box.
                            CaptionStyleCompat(android.graphics.Color.parseColor("#111111"), android.graphics.Color.parseColor("#FAFAF7"), android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, android.graphics.Color.BLACK, null)
                        } else {
                            CaptionStyleCompat(android.graphics.Color.WHITE, android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null)
                        }
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering && fatalError == null) LoadingView()

        AnimatedVisibility(
            visible = controlsVisible && !showUpNext && fatalError == null,
            enter = fadeIn(), exit = fadeOut(),
            // While a dropdown is open nothing underneath it can take focus.
            modifier = Modifier.focusProperties { canFocus = menu == null && picker == null },
        ) {
            val ep = data.episode
            ControlsOverlay(
                title = ep?.let { e -> e.displayTitle ?: "Episode ${e.label}" } ?: (data.anime?.title ?: "Now playing"),
                kicker = listOfNotNull(data.anime?.title?.uppercase(), ep?.let { "EP ${it.label}" }).joinToString(" · "),
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                segments = segmentsOf(pb.skipTimes, durationMs / 1000.0),
                playFocus = playFocus,
                onTogglePlay = { togglePlay(); showControls() },
                onSeekBy = { seekBy(it); showControls() },
                onEpisodes = onExit,
                onHide = { controlsVisible = false },
                hasPrev = prev != null,
                onPrev = goPrev,
                hasNext = next != null,
                onNext = goNext,
                timelineFocus = timelineFocus,
                episodesFocus = episodesFocus,
                skipFocus = if (skipAction != null) skipFocus else null,
                audioFocus = audioFocus,
                subsFocus = subsFocus,
                audioLabel = "AUDIO: ${if (currentAudio == AUDIO_DUB) "EN" else "JP"} ▾",
                menuFocus = menuFocus,
                onMenu = { menuReturn = menuFocus; menu = MenuTab.Speed },
                onAudio = { menuReturn = audioFocus; picker = Picker.Audio },
                // Web players handle their own subtitles.
                subtitlesLabel = if (isWeb) null else "SUBS: " + (textTracks.getOrNull(selectedText)?.label?.uppercase()?.take(10) ?: if (textTracks.isEmpty()) "NONE" else "OFF") + " ▾",
                onSubtitles = { menuReturn = subsFocus; picker = Picker.Subtitles },
                // Only worth a control when there's a choice.
                serverLabel = if (pb.servers.size > 1) "SERVER: ${(pb.server?.name ?: "AUTO").uppercase().take(12)} ▾" else null,
                serverFocus = serverFocus,
                onServer = { menuReturn = serverFocus; picker = Picker.Server },
            )
        }

        // Settings cog: playback speed, video quality and subtitle appearance only.
        menu?.let { tab ->
            val model = MenuModel(
                speed = listOf(0.75f to "savour it", 1f to "normal", 1.25f to "", 1.5f to "binge mode", 2f to "are you ok?").map { (v, meta) ->
                    MenuOption("${v.toString().removeSuffix(".0")}×", meta, selected = speed == v, onPick = { speed = v })
                },
                quality = buildList {
                    add(MenuOption("Auto", if (isWeb) "set by the server's player" else "adjusts to your wifi", selected = qualityCap == 0, onPick = { qualityCap = 0 }))
                    videoHeights.forEachIndexed { i, h ->
                        add(MenuOption("${h}p", if (h >= 1080) "HD" else if (i == videoHeights.lastIndex && videoHeights.size > 1) "data saver" else "", selected = qualityCap == h, onPick = { qualityCap = h }))
                    }
                },
                subtitleSize = subSize,
                onSubtitleSize = { subSize = it; vm.settings.subtitleSize = it },
                subtitleStyle = subStyle,
                onSubtitleStyle = { subStyle = it; vm.settings.subtitleStyle = it },
                tabs = if (isWeb) listOf(MenuTab.Speed) else MenuTab.entries,
            )
            PlayerMenuPanel(
                initialTab = tab,
                model = model,
                onDismiss = { menu = null; showControls() },
                returnFocus = menuReturn,
                modifier = Modifier.align(Alignment.CenterEnd).padding(top = 48.u, bottom = 48.u, end = 48.u).fillMaxHeight(),
            )
        }

        // Audio / Subtitles: a small picker with only that control's choices.
        picker?.let { kind ->
            val options = when (kind) {
                Picker.Audio -> listOf(AUDIO_SUB to "original", AUDIO_DUB to "dub").map { (id, meta) ->
                    MenuOption(
                        label = if (id == AUDIO_DUB) "English" else "Japanese", meta = meta,
                        selected = currentAudio == id,
                        enabled = currentAudio == id || pb.variants.any { it.audio == id && it.available },
                        onPick = { vm.switchAudio(id, engine.positionMs) },
                    )
                }
                Picker.Subtitles -> buildList {
                    add(MenuOption("Off", selected = selectedText < 0, onPick = { selectText(-1); selectedText = -1 }))
                    textTracks.forEachIndexed { i, t ->
                        add(MenuOption(t.label, selected = selectedText == i, onPick = { selectText(i); selectedText = i }))
                    }
                }
                Picker.Server -> pb.servers.map { sv ->
                    val current = sv.id == pb.server?.id
                    MenuOption(
                        label = sv.name,
                        meta = when { current -> "playing"; !sv.available -> "not for this audio"; else -> "" },
                        selected = current,
                        enabled = current || sv.available,
                        onPick = { if (!current) vm.switchServer(sv.id, engine.positionMs) },
                    )
                }
            }
            PickerMenu(
                title = when (kind) { Picker.Audio -> "AUDIO"; Picker.Subtitles -> "SUBTITLES"; Picker.Server -> "SERVER" },
                options = options,
                note = if (kind == Picker.Subtitles && textTracks.isEmpty()) "No subtitle tracks for this episode." else null,
                onDismiss = { picker = null; showControls() },
                returnFocus = menuReturn,
                modifier = Modifier.align(Alignment.BottomEnd).pad(end = 48.u, bottom = 300.u),
            )
        }

        if (skipAction != null && !showUpNext && fatalError == null) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .focusProperties { canFocus = menu == null && picker == null }
                    .padding(start = 48.u, bottom = if (controlsVisible) 300.u else 90.u),
            ) {
                FocusBox(
                    skipAction.second,
                    Modifier.focusRequester(skipFocus).focusProperties { down = timelineFocus; up = episodesFocus },
                ) { focused ->
                    CText(
                        skipAction.first, 30, color = Paper,
                        modifier = Modifier
                            .hardShadow(8.u)
                            .background(Red, RoundedCornerShape(50))
                            .border(if (focused) 9.u else 6.u, if (focused) Paper else Ink, RoundedCornerShape(50))
                            .padding(horizontal = 48.u, vertical = 26.u),
                    )
                }
            }
        }

        if (showUpNext && next != null && fatalError == null) {
            UpNext(next, countdown, upNextFocus, onPlay = goNext, onBack = onExit)
        }

        fatalError?.let { msg ->
            PlayerMessage(
                title = "PLAYBACK STOPPED",
                message = msg,
                primary = "TRY AGAIN" to {
                    fatalError = null
                    vm.retryFromScratch(engine.positionMs.takeIf { it > 0 })
                },
                secondary = "BACK" to onExit,
            )
        }
    }
}

@Composable
private fun ControlsOverlay(
    title: String,
    kicker: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    segments: List<Segment>,
    playFocus: FocusRequester,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onEpisodes: () -> Unit,
    onHide: () -> Unit,
    hasPrev: Boolean,
    onPrev: () -> Unit,
    hasNext: Boolean,
    onNext: () -> Unit,
    timelineFocus: FocusRequester,
    episodesFocus: FocusRequester,
    skipFocus: FocusRequester?,
    audioFocus: FocusRequester,
    subsFocus: FocusRequester,
    menuFocus: FocusRequester,
    onMenu: () -> Unit,
    audioLabel: String,
    onAudio: () -> Unit,
    subtitlesLabel: String?,
    onSubtitles: () -> Unit,
    serverLabel: String?,
    serverFocus: FocusRequester,
    onServer: () -> Unit,
) {
    // D-pad up from the buttons goes to the timeline; from the timeline to the skip prompt (if showing) or the top bar.
    val toTimeline = Modifier.focusProperties { up = timelineFocus }
    Box(Modifier.fillMaxSize()) {
        // Title card, top left: black box with a red hard shadow.
        Column(
            Modifier.align(Alignment.TopStart).padding(48.u)
                .hardShadow(8.u, Red).background(Bar).padding(horizontal = 30.u, vertical = 22.u),
            verticalArrangement = Arrangement.spacedBy(6.u),
        ) {
            CText(kicker, 20, color = Mist, letterSpacing = 3, maxLines = 1, modifier = Modifier.widthIn(max = 900.u))
            CText(title, 40, display = true, color = OnBar, maxLines = 1, modifier = Modifier.widthIn(max = 900.u))
        }
        Row(Modifier.align(Alignment.TopEnd).padding(48.u), horizontalArrangement = Arrangement.spacedBy(14.u)) {
            // Clears the interface for an unobstructed picture. OK/up/down on the remote brings it back.
            Chip("HIDE", selected = false, onClick = onHide, size = 22, onDark = true, modifier = Modifier.focusProperties { down = timelineFocus })
            Chip(
                "◀ EPISODES", selected = false, onClick = onEpisodes, size = 22, onDark = true,
                modifier = Modifier.focusRequester(episodesFocus).focusProperties { down = timelineFocus },
            )
        }

        // Control panel.
        Column(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 48.u, vertical = 48.u)
                .fillMaxWidth().hardShadow(10.u).background(Paper).innerBorder(6.u, Ink)
                .padding(horizontal = 36.u, vertical = 26.u),
            verticalArrangement = Arrangement.spacedBy(22.u),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.u)) {
                CText(formatDuration(positionMs), 26, display = true)
                ChapterTimeline(
                    segments, positionMs / 1000.0,
                    fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                    onSeekBy = onSeekBy,
                    modifier = Modifier.weight(1f).focusRequester(timelineFocus)
                        .focusProperties { up = skipFocus ?: episodesFocus; down = playFocus },
                )
                CText(if (durationMs > 0) formatDuration(durationMs) else "--:--", 26, display = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.u)) {
                ControlKey("◀◀ PREV", "Previous episode", toTimeline, enabled = hasPrev, onClick = onPrev)
                ControlKey(if (isPlaying) "❚❚" else "▶", if (isPlaying) "Pause" else "Play", toTimeline.focusRequester(playFocus), primary = true, onClick = onTogglePlay)
                ControlKey("NEXT ▶▶", "Next episode", toTimeline, enabled = hasNext, onClick = onNext)
                Box(Modifier.weight(1f))
                Chip(audioLabel, selected = false, onClick = onAudio, size = 20, modifier = toTimeline.focusRequester(audioFocus))
                subtitlesLabel?.let { Chip(it, selected = false, onClick = onSubtitles, size = 20, modifier = toTimeline.focusRequester(subsFocus)) }
                serverLabel?.let { Chip(it, selected = false, onClick = onServer, size = 20, modifier = toTimeline.focusRequester(serverFocus)) }
                GearKey(onClick = onMenu, modifier = toTimeline.focusRequester(menuFocus))
            }
        }
    }
}

/**
 * The episode as labelled chapter blocks (opening, parts, ending), filled red as it plays. It is
 * focusable: while focused, left/right scrub (10 s a press, 30 s while the key is held).
 */
@Composable
private fun ChapterTimeline(
    segments: List<Segment>,
    posSec: Double,
    fraction: Float,
    onSeekBy: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val barHeight = if (focused) 68.u else 56.u
    Box(
        modifier
            .height(barHeight)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = if (it.nativeKeyEvent.repeatCount >= 4) SEEK_STEP_MS * 3 else SEEK_STEP_MS
                when (it.key) {
                    Key.DirectionLeft -> { onSeekBy(-step); true }
                    Key.DirectionRight -> { onSeekBy(step); true }
                    else -> false
                }
            }
            .focusable()
            .then(if (focused) Modifier.dashedOutline(3.u, 7.u, Red) else Modifier),
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.u)) {
            segments.forEach { g ->
                val span = (g.endSec - g.startSec).coerceAtLeast(0.1)
                val fill = ((posSec - g.startSec) / span).toFloat().coerceIn(0f, 1f)
                Box(Modifier.weight(span.toFloat()).fillMaxHeight().background(Paper).innerBorder(if (focused) 5.u else 4.u, Ink)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(Red))
                    CText(
                        g.label, 16, maxLines = 1,
                        modifier = Modifier.align(Alignment.BottomStart).background(Paper).padding(horizontal = 8.u, vertical = 2.u),
                    )
                }
            }
        }
        if (focused) {
            // Playhead marker so you can see where you are scrubbing.
            Box(Modifier.fillMaxSize(fraction.coerceIn(0.001f, 1f)).align(Alignment.CenterStart), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.width(10.u).fillMaxHeight().background(Ink))
            }
        }
    }
}

@Composable
private fun ControlKey(
    label: String,
    description: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE") val unused = description
    FocusBox({ if (enabled) onClick() }, modifier) { focused ->
        Box(
            Modifier
                .height(if (primary) 80.u else 72.u).widthIn(min = if (primary) 96.u else 150.u)
                .skewX(-8f)
                .then(if (focused) Modifier.hardShadow(6.u) else Modifier)
                .background(if (focused) Ink else if (primary) Red else Paper)
                .then(if (focused) Modifier.dashedOutline(4.u, 7.u, Red) else Modifier)
                .innerBorder(if (primary) 6.u else 5.u, if (enabled) Ink else Mist)
                .padding(horizontal = 18.u),
            contentAlignment = Alignment.Center,
        ) {
            CText(label, if (primary) 30 else 22, color = if (!enabled) Mist else if (focused || primary) Paper else Ink)
        }
    }
}

@Composable
private fun UpNext(
    next: NextEpisode,
    countdown: Int?,
    focus: FocusRequester,
    onPlay: () -> Unit,
    onBack: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Paper.copy(alpha = 0.94f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.u)) {
            CText("UP NEXT", 26, color = Grey, letterSpacing = 4)
            CText(
                listOfNotNull(next.number?.let { "EPISODE ${it.formatEpisodeNumber()}" }, next.title).joinToString(" · "),
                54, display = true, align = TextAlign.Center, modifier = Modifier.widthIn(max = 1300.u),
            )
            countdown?.let { CText("STARTING IN ${it}s", 28, color = Red) }
            Row(horizontalArrangement = Arrangement.spacedBy(28.u), modifier = Modifier.padding(top = 12.u)) {
                InkButton("PLAY NOW", onPlay, primary = true, modifier = Modifier.focusRequester(focus))
                InkButton("BACK", onBack)
            }
        }
    }
}

@Composable
private fun PlayerMessage(
    title: String,
    message: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(message) { focus.requestFocusSafely() }
    Box(Modifier.fillMaxSize().background(Paper), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.u)) {
            CText(title, 52, display = true, color = Red, align = TextAlign.Center)
            CText(message, 28, color = Ink, align = TextAlign.Center, modifier = Modifier.widthIn(max = 1000.u))
            Row(horizontalArrangement = Arrangement.spacedBy(28.u), modifier = Modifier.padding(top = 12.u)) {
                InkButton(primary.first, primary.second, primary = true, modifier = Modifier.focusRequester(focus))
                InkButton(secondary.first, secondary.second)
            }
        }
    }
}

private enum class Picker { Audio, Subtitles, Server }

/** Settings cog button for the control row. */
@Composable
private fun GearKey(modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusBox(onClick, modifier) { focused ->
        Box(
            Modifier.size(72.u).skewX(-8f)
                .then(if (focused) Modifier.hardShadow(6.u).dashedOutline(4.u, 7.u, Red) else Modifier)
                .background(if (focused) Ink else Paper)
                .innerBorder(5.u, Ink),
            contentAlignment = Alignment.Center,
        ) {
            GearIcon(38.u, color = if (focused) Paper else Ink, hole = if (focused) Ink else Paper)
        }
    }
}

/** "HD-3 isn't working · switched to HD-1", shown for a few seconds after an automatic switch. */
@Composable
private fun ServerNotice(vm: PlayerViewModel, modifier: Modifier) {
    val notice by vm.notice.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(5_000)
            vm.notice.value = null
        }
    }
    notice?.let {
        CText(
            it.uppercase(), 22, color = Paper, letterSpacing = 1,
            modifier = modifier.hardShadow(6.u).background(Red).innerBorder(4.u, Ink).padding(horizontal = 28.u, vertical = 14.u),
        )
    }
}
