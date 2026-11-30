package tv.aniwaves.app.ui.home

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.aniwaves.app.AppContainer
import tv.aniwaves.app.LocalAppContainer
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.ContinueItem
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.data.Rail
import tv.aniwaves.app.data.decode
import tv.aniwaves.app.data.formatEpisodeNumber
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.CometLogo
import tv.aniwaves.app.ui.components.Clock
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.components.ErrorView
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.InkButton
import tv.aniwaves.app.ui.components.LoadingView
import tv.aniwaves.app.ui.components.MangaImage
import tv.aniwaves.app.ui.components.PanelTile
import tv.aniwaves.app.ui.components.Wordmark
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.skewX
import tv.aniwaves.app.ui.components.slantLeft
import tv.aniwaves.app.ui.components.slantRight
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.OnBar
import tv.aniwaves.app.ui.theme.Bar
import tv.aniwaves.app.ui.theme.Mist
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

data class HomeData(val rails: List<Rail>, val popular: List<AnimeCard>) {
    /** Hero: the first title of the first rail that has any. */
    val hero: AnimeCard? get() = rails.firstOrNull { it.cards.isNotEmpty() }?.cards?.first()
    val heroRail: Rail? get() = rails.firstOrNull { it.cards.isNotEmpty() }
}

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<Load<HomeData>>(Load.Loading)
    val state = _state.asStateFlow()
    val library = c.library

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = Load.Loading
            _state.value = c.load {
                coroutineScope {
                    val rails = async { home().rails.map { it.decode(c.client.json) }.filter { it.cards.isNotEmpty() } }
                    // The poll panel is a nice-to-have.
                    val popular = async { runCatching { search(sort = "popularity", limit = 4).items }.getOrDefault(emptyList()) }
                    HomeData(rails.await(), popular.await())
                }
            }
        }
    }

    /** Resume the saved episode, else the first one in the preferred audio. Falls back to the details page. */
    fun play(anime: AnimeCard, resume: ContinueItem?, onPlay: (String, Int) -> Unit, onOpen: (Int) -> Unit) {
        if (resume != null) {
            onPlay(resume.progress.episodeId, anime.id)
            return
        }
        viewModelScope.launch {
            val audio = c.settings.defaultAudio
            val eps = (c.load { episodes(anime.id).episodes } as? Load.Ok)?.value?.sortedBy { it.number }
            val ep = eps?.firstOrNull { it.availableIn(audio) } ?: eps?.firstOrNull()
            if (ep != null) onPlay(ep.id, anime.id) else onOpen(anime.id)
        }
    }
}

@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit,
    onOpen: (Int) -> Unit,
    onPlay: (episodeId: String, animeId: Int) -> Unit,
) {
    val vm = appViewModel { HomeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmQuit by remember { mutableStateOf(false) }
    val activity = LocalContext.current.findActivity()

    // Home is the root: Back asks before leaving the app (Back again, or STAY, cancels).
    BackHandler { confirmQuit = !confirmQuit }

    Box(Modifier.fillMaxSize()) {
        // While the prompt is up, nothing underneath can take focus.
        Box(Modifier.fillMaxSize().focusProperties { canFocus = !confirmQuit }) {
            when (val s = state) {
                Load.Loading -> LoadingView()
                is Load.Err -> ErrorView(s.message, onRetry = vm::load)
                is Load.Ok -> HomeContent(s.value, vm, onNavigate, onOpen, onPlay, restoreFocus = !confirmQuit)
            }
        }
        if (confirmQuit) {
            QuitDialog(onStay = { confirmQuit = false }, onQuit = { activity?.finish() })
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun QuitDialog(onStay: () -> Unit, onQuit: () -> Unit) {
    val stayFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { stayFocus.requestFocusSafely() }
    Box(Modifier.fillMaxSize().background(Paper.copy(alpha = 0.94f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.hardShadow(10.u).background(Paper).innerBorder(6.u, Ink).padding(horizontal = 80.u, vertical = 56.u),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.u),
        ) {
            CometLogo(120.u, tilt = -6f)
            CText("QUIT COMET TV?", 52, display = true)
            CText("Your list and progress are saved on this TV.", 24, color = Grey, weight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(36.u), modifier = Modifier.padding(top = 16.u)) {
                InkButton("STAY", onClick = onStay, primary = true, modifier = Modifier.focusRequester(stayFocus))
                InkButton("QUIT", onClick = onQuit)
            }
        }
    }
}

private val chapters = listOf(
    Triple(Dest.HOME, "第1話", "HOME"),
    Triple(Dest.LATEST, "第2話", "LATEST UPDATES"),
    Triple(Dest.TOP, "第3話", "TOP ANIME"),
    Triple(Dest.SEARCH, "第4話", "SEARCH"),
    Triple(Dest.LIST, "第5話", "MY LIST"),
    Triple(Dest.SETTINGS, "第6話", "SETTINGS"),
    Triple(Dest.RANDOM, "⚄", "RANDOM!"),
)

@Composable
private fun HomeContent(
    data: HomeData,
    vm: HomeViewModel,
    onNavigate: (String) -> Unit,
    onOpen: (Int) -> Unit,
    onPlay: (String, Int) -> Unit,
    restoreFocus: Boolean = true,
) {
    val hero = data.hero ?: return
    val continuing by remember { vm.library.continueWatching() }.collectAsStateWithLifecycle(initialValue = emptyList<ContinueItem>())
    val resume = continuing.firstOrNull { it.anime.id == hero.id }
    val playFocus = remember { FocusRequester() }
    // On first show, and again when the quit prompt is dismissed.
    LaunchedEffect(restoreFocus) { if (restoreFocus) playFocus.requestFocusSafely() }

    Box(Modifier.fillMaxSize()) {
        // ---- Hero panel ----
        Box(Modifier.offset(48.u, 48.u).width(1220.u).height(620.u).clip(slantRight(0.06f)).background(Ink)) {
            Box(Modifier.padding(6.u).fillMaxSize().clip(slantRight(0.06f)).background(Paper)) {
                // key art on the right, run through the manga filter
                MangaImage(hero.art, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(620.u).clip(slantLeft(0.18f)))
                Column(Modifier.padding(start = 56.u, top = 48.u).width(700.u), verticalArrangement = Arrangement.spacedBy(22.u)) {
                    CText(
                        "${data.heroRail?.title?.uppercase() ?: "NEW"} · ${resume?.progress?.episodeNumber?.let { "EP ${it.formatEpisodeNumber()}" } ?: hero.epTag ?: "NEW TODAY"}",
                        22, color = Paper, letterSpacing = 3,
                        modifier = Modifier.background(Ink).padding(horizontal = 16.u, vertical = 8.u),
                    )
                    CText(hero.title.uppercase(), 84, display = true, lineHeight = 88, maxLines = 3, minSize = 44, modifier = Modifier.background(Paper))
                    CText(
                        if (resume != null) "Pick up where you left off!!" else "Your next obsession!!", 30,
                        modifier = Modifier.background(Paper, RoundedCornerShape(50)).border(5.u, Ink, RoundedCornerShape(50)).padding(horizontal = 46.u, vertical = 24.u),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(28.u)) {
                        InkButton(
                            label = when {
                                resume != null -> "RESUME EP ${resume.progress.episodeNumber?.formatEpisodeNumber() ?: ""}".trim()
                                hero.type == "movie" -> "WATCH MOVIE"
                                else -> "WATCH EP 1"
                            },
                            onClick = { vm.play(hero, resume, onPlay, onOpen) },
                            primary = true,
                            size = 30,
                            modifier = Modifier.focusRequester(playFocus),
                        )
                        InkButton("ALL EPISODES ▸", onClick = { onOpen(hero.id) }, size = 28)
                    }
                }
            }
        }

        // ---- Nav panel ----
        Box(Modifier.offset(1219.u, 48.u).width(653.u).height(620.u).clip(slantLeft(0.112f)).background(Ink)) {
            Column(Modifier.padding(6.u).fillMaxSize().clip(slantLeft(0.11f)).background(Bar).padding(start = 110.u, end = 48.u, top = 34.u, bottom = 26.u)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 24.u), verticalAlignment = Alignment.Bottom) {
                    Wordmark(44, onDark = true)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Clock(22) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.u)) {
                    chapters.forEach { (route, num, label) ->
                        ChapterRow(num, label, selected = route == Dest.HOME) { onNavigate(route) }
                    }
                }
            }
        }

        // ---- Strip ----
        val stripTitle = if (continuing.isNotEmpty()) "PREVIOUSLY ON YOUR COUCH" else "FRESH PICKS"
        Row(Modifier.offset(48.u, 688.u), verticalAlignment = Alignment.Bottom) {
            CText(if (continuing.isNotEmpty()) "前回までの… " else "新着… ", 30, display = true)
            CText(stripTitle, 30)
            if (continuing.isNotEmpty()) {
                CText("  · saved on this TV, no account needed", 20, color = Grey, weight = FontWeight.Bold)
            }
        }
        Row(
            Modifier.offset(48.u, 744.u).width(1352.u).height(270.u),
            horizontalArrangement = Arrangement.spacedBy(24.u),
        ) {
            if (continuing.isNotEmpty()) {
                continuing.take(5).forEachIndexed { i, item ->
                    PanelTile(
                        imageUrl = item.anime.art,
                        title = item.anime.title,
                        onClick = { onPlay(item.progress.episodeId, item.anime.id) },
                        badge = item.progress.episodeNumber?.let { "EP ${it.formatEpisodeNumber()}" },
                        progress = item.progress.fraction,
                        tilt = if (i % 2 == 0) -1f else 0.8f,
                        focusBubble = if (i == 0) "YOU ARE HERE!" else null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                repeat(5 - continuing.take(5).size) { Box(Modifier.weight(1f)) }
            } else {
                data.rails.first().cards.drop(1).take(5).forEachIndexed { i, a ->
                    PanelTile(
                        imageUrl = a.art, title = a.title, onClick = { onOpen(a.id) }, badge = a.epTag,
                        tilt = if (i % 2 == 0) -1f else 0.8f,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }

        // ---- Poll panel ----
        Column(
            Modifier.offset(1424.u, 692.u).width(448.u).height(340.u).background(Paper).innerBorder(6.u, Ink).padding(horizontal = 26.u, vertical = 14.u),
            verticalArrangement = Arrangement.spacedBy(5.u),
        ) {
            Row {
                CText("人気投票 ", 26, display = true)
                CText("THIS WEEK", 26, display = true, color = Red)
            }
            val widths = listOf(1f, 0.82f, 0.61f, 0.44f)
            data.popular.take(4).forEachIndexed { i, a ->
                FocusBox({ onOpen(a.id) }, Modifier.fillMaxWidth()) { focused ->
                    Row(
                        Modifier.fillMaxWidth().background(if (focused) Ink else Paper).padding(horizontal = 4.u),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.u),
                    ) {
                        CText("${i + 1}", 28, display = true, color = if (focused) Paper else Ink, modifier = Modifier.width(34.u))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.u)) {
                            CText(a.title, 20, color = if (focused) Paper else Ink, maxLines = 1)
                            Box(Modifier.fillMaxWidth(widths[i]).height(9.u).background(if (focused) Paper else Ink))
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomEnd) {
                FocusBox({ onNavigate(Dest.TOP) }) { focused ->
                    CText("FULL RANKING ▶", 18, color = if (focused) Paper else Ink, modifier = Modifier.background(if (focused) Ink else Paper).padding(4.u))
                }
            }
        }

        CText(
            "◀ ▶ flip panels      OK watch      ▲ chapters",
            18, color = Grey, weight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 48.u, bottom = 12.u),
        )
    }
}

@Composable
private fun ChapterRow(num: String, label: String, selected: Boolean, onClick: () -> Unit) {
    FocusBox(onClick, Modifier.fillMaxWidth()) { focused ->
        Row(
            Modifier.fillMaxWidth()
                .background(if (focused) OnBar else if (selected) Red else Bar)
                .padding(horizontal = 20.u, vertical = 8.u),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(20.u),
        ) {
            CText(num, 20, display = true, color = if (focused) Red else if (selected) Ink else Red)
            CText(label, 26, color = if (focused) Bar else OnBar)
        }
    }
}
