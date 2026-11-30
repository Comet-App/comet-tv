package tv.aniwaves.app.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.aniwaves.app.AppContainer
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.Load
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.components.ErrorView
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.LoadingView
import tv.aniwaves.app.ui.components.MangaImage
import tv.aniwaves.app.ui.components.OutlinedDisplay
import tv.aniwaves.app.ui.components.ScreenFrame
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.skewX
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u
import tv.aniwaves.app.ui.theme.Ink

class TopViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<Load<List<AnimeCard>>>(Load.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = Load.Loading
            _state.value = when (val r = c.load { search(sort = "popularity", limit = 10) }) {
                is Load.Ok -> Load.Ok(r.value.items.take(10))
                is Load.Err -> Load.Err(r.message)
                Load.Loading -> Load.Loading
            }
        }
    }
}

private fun meta(a: AnimeCard) = listOfNotNull(
    a.epTag, if (a.hasDub) "SUB + DUB" else "SUB", a.genres.firstOrNull()?.uppercase(),
).joinToString(" · ")

@Composable
fun TopScreen(onNavigate: (String) -> Unit, onOpen: (Int) -> Unit) {
    val vm = appViewModel { TopViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()

    ScreenFrame(Dest.TOP, onNavigate, hint = "◀ ▶ ▲ ▼ browse      OK open      BACK home") {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(top = 32.u, bottom = 26.u)) {
                CText("人気投票 ", 52, display = true)
                CText("TOP ANIME", 52, display = true, color = Red)
            }
            when (val s = state) {
                Load.Loading -> LoadingView()
                is Load.Err -> ErrorView(s.message, onRetry = vm::load)
                is Load.Ok -> Ranking(s.value, onOpen)
            }
        }
    }
}

@Composable
private fun Ranking(items: List<AnimeCard>, onOpen: (Int) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(items) { first.requestFocusSafely() }
    val top = items.firstOrNull() ?: return
    val podium = items.drop(1).take(2)
    val rest = items.drop(3)

    Row(Modifier.fillMaxSize().padding(bottom = 8.u), horizontalArrangement = Arrangement.spacedBy(32.u)) {
        // #1
        FocusBox({ onOpen(top.id) }, Modifier.width(720.u).fillMaxHeight().focusRequester(first)) { focused ->
            Box(Modifier.fillMaxSize().hardShadow(if (focused) 10.u else 0.u).background(Paper).innerBorder(10.u, Red)) {
                MangaImage(top.art, Modifier.fillMaxSize().padding(10.u), color = focused)
                OutlinedDisplay("1", 360, fill = Red, modifier = Modifier.align(Alignment.TopStart).padding(start = 28.u, top = 6.u), strokeWidth = 10)
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper).padding(horizontal = 30.u, vertical = 22.u),
                    verticalArrangement = Arrangement.spacedBy(10.u),
                ) {
                    CText(top.title.uppercase(), 46, display = true, maxLines = 2, lineHeight = 50)
                    CText(meta(top), 22)
                    CText(
                        "▶ OPEN SHOW", 24, color = Paper,
                        modifier = Modifier.padding(top = 6.u).skewX(-8f).hardShadow(6.u).background(Red).innerBorder(5.u, Ink).padding(horizontal = 24.u, vertical = 12.u),
                    )
                }
            }
        }
        // #2, #3
        Column(Modifier.width(500.u).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(26.u)) {
            podium.forEachIndexed { i, a ->
                FocusBox({ onOpen(a.id) }, Modifier.weight(1f).fillMaxWidth()) { focused ->
                    Box(Modifier.fillMaxSize().hardShadow(if (focused) 8.u else 0.u).background(Paper).innerBorder(if (focused) 10.u else 6.u, if (focused) Red else Ink)) {
                        MangaImage(a.art, Modifier.fillMaxSize().padding(if (focused) 10.u else 6.u), color = focused)
                        OutlinedDisplay("${i + 2}", 180, fill = Paper, modifier = Modifier.align(Alignment.TopStart).padding(start = 18.u, top = 4.u))
                        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Paper).padding(horizontal = 20.u, vertical = 12.u)) {
                            CText(a.title, 28, maxLines = 1)
                            CText(meta(a), 19, color = Grey, weight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
        // #4–10
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            rest.forEachIndexed { i, a ->
                FocusBox({ onOpen(a.id) }, Modifier.fillMaxWidth()) { focused ->
                    Row(
                        Modifier.fillMaxWidth().skewX(-6f)
                            .background(if (focused) Ink else Paper)
                            .innerBorder(4.u, Ink)
                            .padding(horizontal = 16.u, vertical = 10.u),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.u),
                    ) {
                        CText((i + 4).toString().padStart(2, '0'), 40, display = true, color = if (focused) Paper else Red, modifier = Modifier.width(64.u))
                        Column(Modifier.weight(1f)) {
                            CText(a.title, 23, color = if (focused) Paper else Ink, maxLines = 1)
                            CText(meta(a), 17, color = if (focused) Paper else Grey, weight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
