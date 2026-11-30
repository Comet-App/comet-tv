package tv.aniwaves.app.ui.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import tv.aniwaves.app.data.SeasonLink
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.dashedOutline
import tv.aniwaves.app.ui.components.hardShadow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.aniwaves.app.AppContainer
import tv.aniwaves.app.data.AUDIO_DUB
import tv.aniwaves.app.data.AUDIO_SUB
import tv.aniwaves.app.data.AnimeDetail
import tv.aniwaves.app.data.Episode
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.data.Progress
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Chip
import tv.aniwaves.app.ui.components.ErrorView
import tv.aniwaves.app.ui.components.InkButton
import tv.aniwaves.app.ui.components.LoadingView
import tv.aniwaves.app.ui.components.MangaImage
import tv.aniwaves.app.ui.components.PanelTile
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.dotGradient
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.slantLeft
import tv.aniwaves.app.ui.components.slantRight
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

data class DetailsData(val anime: AnimeDetail, val episodes: List<Episode>)

data class PlayTarget(val episode: Episode, val label: String)

class DetailsViewModel(private val c: AppContainer, private val animeId: Int) : ViewModel() {
    private val _state = MutableStateFlow<Load<DetailsData>>(Load.Loading)
    val state = _state.asStateFlow()
    val audio = MutableStateFlow(c.settings.defaultAudio)
    val inList = c.library.inWatchlist(animeId)
    val progress = c.library.progressFor(animeId)

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = Load.Loading
            val result = c.load {
                coroutineScope {
                    val anime = async { anime(animeId) }
                    val episodes = async { episodes(animeId).episodes }
                    DetailsData(anime.await(), episodes.await().sortedBy { it.number })
                }
            }
            _state.value = result
            if (result is Load.Ok) {
                val a = result.value.anime
                if (audio.value == AUDIO_DUB && !a.hasDub) audio.value = AUDIO_SUB
                if (audio.value == AUDIO_SUB && !a.hasSub && a.hasDub) audio.value = AUDIO_DUB
            }
        }
    }

    fun toggleList(anime: AnimeDetail) {
        viewModelScope.launch { c.library.toggleWatchlist(anime.toCard()) }
    }
}

/** Resume the episode in progress, else the one after the last finished, else episode 1. */
fun playTarget(data: DetailsData, audio: String, progress: Map<String, Progress>): PlayTarget? {
    val eps = data.episodes.filter { it.availableIn(audio) }
    if (eps.isEmpty()) return null
    val last = progress.values.filter { p -> eps.any { it.id == p.episodeId } }.maxByOrNull { it.updatedAt }
    if (last != null) {
        val i = eps.indexOfFirst { it.id == last.episodeId }
        val ep = eps[i]
        if (!last.finished) return PlayTarget(ep, "RESUME EP ${ep.label}")
        eps.getOrNull(i + 1)?.let { return PlayTarget(it, "WATCH EP ${it.label}") }
        return PlayTarget(ep, "REWATCH EP ${ep.label}")
    }
    return PlayTarget(eps.first(), "WATCH EP ${eps.first().label}")
}

@Composable
fun DetailsScreen(
    animeId: Int,
    onBack: () -> Unit,
    onPlay: (episodeId: String, animeId: Int, audio: String) -> Unit,
    onRandom: () -> Unit,
    /** Opens another title in place of this one (season picker). */
    onOpenAnime: (animeId: Int) -> Unit,
) {
    val vm = appViewModel(key = "details:$animeId") { DetailsViewModel(it, animeId) }
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        Load.Loading -> LoadingView()
        is Load.Err -> ErrorView(s.message, onRetry = vm::load)
        is Load.Ok -> DetailsContent(s.value, vm, onBack, onPlay, onRandom, onOpenAnime)
    }
}

private enum class Overlay { Synopsis, Seasons }

private const val GRID_COLUMNS = 6

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DetailsContent(
    data: DetailsData,
    vm: DetailsViewModel,
    onBack: () -> Unit,
    onPlay: (String, Int, String) -> Unit,
    onRandom: () -> Unit,
    onOpenAnime: (Int) -> Unit,
) {
    val anime = data.anime
    val audio by vm.audio.collectAsStateWithLifecycle()
    val inList by vm.inList.collectAsStateWithLifecycle(initialValue = false)
    val progress by vm.progress.collectAsStateWithLifecycle(initialValue = emptyMap())
    val target = playTarget(data, audio, progress)
    val episodes = remember(data.episodes, audio) { data.episodes.filter { it.availableIn(audio) } }
    val episodesNotEmpty = episodes.isNotEmpty()
    val subCount = remember(data.episodes) { data.episodes.count { it.hasSub } }
    val dubCount = remember(data.episodes) { data.episodes.count { it.hasDub } }
    val watched = episodes.count { progress[it.id]?.finished == true }
    val synopsis = anime.synopsis?.takeIf { it.isNotBlank() }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val playFocus = remember { FocusRequester() }
    val audioFocus = remember { FocusRequester() }
    val synopsisFocus = remember { FocusRequester() }
    val seasonsFocus = remember { FocusRequester() }
    LaunchedEffect(anime.id) { playFocus.requestFocusSafely() }

    // Back closes an open overlay first; focus goes back to what opened it.
    BackHandler(enabled = overlay != null) { overlay = null }

    // D-pad: the action buttons go down to the audio chips, the chips up to the play button.
    val toChips = Modifier.focusProperties { down = audioFocus }
    val gridFocus = remember { FocusRequester() }
    val toPlay = Modifier.focusProperties { up = playFocus; if (episodesNotEmpty) down = gridFocus }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().focusProperties { canFocus = overlay == null }) {
            // ---- Art panel ----
            Box(Modifier.offset(48.u, 48.u).width(620.u).height(470.u).clip(slantRight(0.12f)).background(Ink)) {
                Box(Modifier.padding(6.u).fillMaxSize().clip(slantRight(0.12f))) {
                    // The key art stays in full colour; the manga filter is for tiles.
                    MangaImage(anime.cover?.url ?: anime.poster.url, Modifier.fillMaxSize(), color = true)
                }
            }
            // ---- Info panel ----
            Box(Modifier.offset(618.u, 48.u).width(1254.u).height(470.u).clip(slantLeft(0.059f)).background(Ink)) {
                Row(
                    Modifier.padding(6.u).fillMaxSize().clip(slantLeft(0.058f)).background(Paper)
                        .padding(start = 110.u, end = 44.u, top = 30.u, bottom = 34.u),
                    horizontalArrangement = Arrangement.spacedBy(40.u),
                ) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.u)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                            tv.aniwaves.app.ui.components.CometLogo(44.u)
                            CText("◀ BACK TO HOME", 20, color = Grey, letterSpacing = 2)
                        }
                        // Long titles shrink (down to about half size, up to 3 lines) before they're cut.
                        CText(
                            anime.title.uppercase(), 60, display = true, lineHeight = 64, maxLines = 3, minSize = 30,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 150.u),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.u), verticalAlignment = Alignment.CenterVertically) {
                            if (anime.status == "airing") CText("SIMULCAST", 20, color = Paper, modifier = Modifier.background(Red).padding(horizontal = 12.u, vertical = 6.u))
                            anime.episodes?.sub?.takeIf { it > 0 }?.let { Tag("$it EPS") }
                            Tag(if (anime.hasDub) "SUB + DUB" else "SUB")
                            anime.genres.firstOrNull()?.let { Tag(it.uppercase()) }
                            anime.rating?.let { Tag(it.uppercase()) }
                        }
                        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(26.u)) {
                            InkButton(
                                label = target?.label ?: "NO EPISODES YET",
                                onClick = { target?.let { onPlay(it.episode.id, anime.id, audio) } },
                                primary = true, size = 26,
                                modifier = toChips.focusRequester(playFocus),
                            )
                            InkButton(if (inList) "✓ IN MY LIST" else "+ MY LIST", onClick = { vm.toggleList(anime) }, size = 24, modifier = toChips)
                            InkButton("⚄ RANDOM", onClick = onRandom, dashed = true, size = 24, modifier = toChips)
                        }
                    }
                    Column(Modifier.width(440.u).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                        SynopsisBox(synopsis, Modifier.focusRequester(synopsisFocus).then(toChips), onOpen = { overlay = Overlay.Synopsis })
                    }
                }
            }

            // ---- Audio tabs, seasons + progress ----
            Row(
                Modifier.offset(48.u, 548.u).width(1824.u),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.u),
            ) {
                Chip(
                    "SUB · $subCount", selected = audio == AUDIO_SUB, size = 24,
                    onClick = { if (anime.hasSub || subCount > 0) vm.audio.value = AUDIO_SUB },
                    modifier = toPlay.focusRequester(audioFocus),
                )
                if (anime.hasDub || dubCount > 0) {
                    Chip("DUB · $dubCount", selected = audio == AUDIO_DUB, size = 24, onClick = { vm.audio.value = AUDIO_DUB }, modifier = toPlay)
                }
                if (anime.seasons.size > 1) {
                    val position = anime.seasons.indexOfFirst { it.current }.takeIf { it >= 0 }?.let { "${it + 1}/${anime.seasons.size}" }
                    Chip(
                        "SEASONS${position?.let { " · $it" } ?: " · ${anime.seasons.size}"} ▾", selected = false, size = 24, dashed = true,
                        onClick = { overlay = Overlay.Seasons },
                        modifier = toPlay.focusRequester(seasonsFocus).padding(start = 24.u),
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    CText("$watched of ${episodes.size} read… er, watched", 22)
                }
            }

            // ---- Episode grid ----
            if (episodes.isEmpty()) {
                CText(
                    "No ${if (audio == AUDIO_DUB) "dubbed" else "subbed"} episodes yet.", 28, color = Grey,
                    modifier = Modifier.offset(48.u, 640.u),
                )
            } else {
                val startIndex = remember(target?.episode?.id, episodes) {
                    episodes.indexOfFirst { it.id == target?.episode?.id }.coerceAtLeast(0) / GRID_COLUMNS * GRID_COLUMNS
                }
                val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = startIndex)
                // Down from the chips lands on the first tile on screen. (No focusRestorer: on this
                // grid it left focus on an invisible node when nothing had been focused yet.)
                val entryIndex by remember { derivedStateOf { gridState.firstVisibleItemIndex } }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(GRID_COLUMNS),
                    state = gridState,
                    modifier = Modifier.offset(48.u, 600.u).width(1824.u).height(440.u),
                    contentPadding = PaddingValues(top = 24.u, bottom = 24.u, start = 8.u, end = 8.u),
                    horizontalArrangement = Arrangement.spacedBy(22.u),
                    verticalArrangement = Arrangement.spacedBy(22.u),
                ) {
                    gridItemsIndexed(episodes, key = { _, ep -> ep.id }) { index, ep ->
                        val p = progress[ep.id]
                        PanelTile(
                            imageUrl = ep.thumbnail?.url ?: anime.cover?.url ?: anime.poster.url,
                            title = "EP ${ep.label}" + (ep.displayTitle?.let { " · $it" } ?: ""),
                            onClick = { onPlay(ep.id, anime.id, audio) },
                            badge = ep.label.padStart(2, '0'),
                            corner = when {
                                p?.finished == true -> "WATCHED"
                                ep.isFiller -> "FILLER"
                                ep.isRecap -> "RECAP"
                                else -> null
                            },
                            progress = p?.fraction ?: 0f,
                            // Up from any tile of the first row goes to the audio chips (from the
                            // right-hand columns it would otherwise jump past them to the buttons).
                            modifier = Modifier.fillMaxWidth().height(250.u)
                                .then(if (index == entryIndex) Modifier.focusRequester(gridFocus) else Modifier)
                                .then(if (index < GRID_COLUMNS) Modifier.focusProperties { up = audioFocus } else Modifier),
                        )
                    }
                }
            }
        }

        when (overlay) {
            Overlay.Synopsis -> SynopsisReader(anime.title, synopsis.orEmpty(), returnFocus = synopsisFocus, onClose = { overlay = null })
            Overlay.Seasons -> SeasonPicker(
                anime.seasons,
                returnFocus = seasonsFocus,
                onPick = { s ->
                    overlay = null
                    if (!s.current && s.id != anime.id) onOpenAnime(s.id)
                },
            )
            null -> Unit
        }
    }
}

/**
 * The synopsis, shrunk to fit its box. If it still doesn't fit, the box becomes focusable and
 * says so; OK opens the whole text in [SynopsisReader].
 */
@Composable
private fun SynopsisBox(text: String?, modifier: Modifier, onOpen: () -> Unit) {
    var overflow by remember(text) { mutableStateOf(false) }
    FocusBox(
        onClick = { if (overflow) onOpen() },
        modifier = modifier.fillMaxWidth().focusProperties { canFocus = overflow },
    ) { focused ->
        Column(
            Modifier.fillMaxWidth().dotGradient()
                .then(if (focused) Modifier.dashedOutline(3.u, 7.u, Red) else Modifier)
                .padding(horizontal = 36.u, vertical = 26.u),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CText(
                text ?: "No synopsis yet.", 22, weight = FontWeight.Bold, lineHeight = 30,
                maxLines = 10, minSize = 17, align = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().heightIn(max = 290.u),
                onTextLayout = { overflow = it.hasVisualOverflow },
            )
            if (overflow) {
                CText(
                    if (focused) "OK · READ MORE ▸" else "READ MORE ▸", 18, color = if (focused) Paper else Red, letterSpacing = 2,
                    modifier = Modifier.padding(top = 10.u).background(if (focused) Red else Paper).padding(horizontal = 10.u, vertical = 4.u),
                )
            }
        }
    }
}

/** The full synopsis over the page. ▲▼ scroll; OK or BACK closes. */
@Composable
private fun SynopsisReader(title: String, text: String, returnFocus: FocusRequester, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { focus.requestFocusSafely() }
    DisposableEffect(Unit) { onDispose { runCatching { returnFocus.requestFocus() } } }
    Box(Modifier.fillMaxSize().background(Paper.copy(alpha = 0.96f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(1300.u).heightIn(max = 900.u).hardShadow(10.u).background(Paper).innerBorder(6.u, Ink)
                .padding(horizontal = 64.u, vertical = 48.u),
            verticalArrangement = Arrangement.spacedBy(24.u),
        ) {
            CText(title.uppercase(), 44, display = true, lineHeight = 48, maxLines = 2, minSize = 28, modifier = Modifier.fillMaxWidth())
            Box(
                Modifier.weight(1f, fill = false)
                    .onKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(260f) }; true }
                            Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-260f) }; true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onClose(); true }
                            Key.Back, Key.Escape -> false // let BackHandler close it
                            else -> true // stay put; nothing else on the page should take focus
                        }
                    }
                    .focusRequester(focus)
                    .focusable()
                    .verticalScroll(scroll),
            ) {
                CText(text, 28, weight = FontWeight.Bold, lineHeight = 42)
            }
            CText("▲ ▼ scroll      OK / BACK close", 18, color = Grey, weight = FontWeight.Bold)
        }
    }
}

/** The franchise in watch order; the current title is marked. OK opens one, BACK closes. */
@Composable
private fun SeasonPicker(seasons: List<SeasonLink>, returnFocus: FocusRequester, onPick: (SeasonLink) -> Unit) {
    val current = seasons.indexOfFirst { it.current }.coerceAtLeast(0)
    val entry = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    LaunchedEffect(Unit) { entry.requestFocusSafely() }
    DisposableEffect(Unit) { onDispose { runCatching { returnFocus.requestFocus() } } }
    Box(Modifier.fillMaxSize().background(Paper.copy(alpha = 0.94f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(1200.u).heightIn(max = 920.u).hardShadow(10.u).background(Paper).innerBorder(6.u, Ink)
                .padding(horizontal = 48.u, vertical = 40.u),
            verticalArrangement = Arrangement.spacedBy(22.u),
        ) {
            Row {
                CText("シーズン ", 40, display = true)
                CText("SEASONS", 40, display = true, color = Red)
            }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(14.u),
                contentPadding = PaddingValues(8.u),
            ) {
                itemsIndexed(seasons, key = { _, s -> s.id }) { i, s ->
                    FocusBox(
                        onClick = { onPick(s) },
                        modifier = Modifier.fillMaxWidth().then(if (i == current) Modifier.focusRequester(entry) else Modifier),
                    ) { focused ->
                        val fg = if (focused || s.current) Paper else Ink
                        Row(
                            Modifier.fillMaxWidth()
                                .then(if (focused) Modifier.hardShadow(6.u) else Modifier)
                                .background(if (focused) Ink else if (s.current) Red else Paper)
                                .innerBorder(4.u, Ink)
                                .padding(horizontal = 24.u, vertical = 16.u),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.u),
                        ) {
                            CText(s.label.orEmpty(), 28, display = true, color = if (focused || s.current) Paper else Red, maxLines = 1, minSize = 16, modifier = Modifier.width(150.u))
                            CText(s.title, 26, color = fg, maxLines = 1, modifier = Modifier.weight(1f))
                            CText(listOfNotNull(s.type?.uppercase(), s.year?.toString()).joinToString(" · "), 20, color = fg, weight = FontWeight.Bold)
                            if (s.current) CText("NOW", 20, color = fg, letterSpacing = 2)
                        }
                    }
                }
            }
            CText("▲ ▼ choose      OK open      BACK close", 18, color = Grey, weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Tag(text: String) {
    CText(text, 20, modifier = Modifier.innerBorder(3.u, Ink).padding(horizontal = 12.u, vertical = 4.u))
}
