package tv.aniwaves.app.ui.search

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tv.aniwaves.app.AppContainer
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.NamedOption
import tv.aniwaves.app.data.PagedList
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Chip
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.components.EmptyView
import tv.aniwaves.app.ui.components.ErrorView
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.LoadingView
import tv.aniwaves.app.ui.components.MangaImage
import tv.aniwaves.app.ui.components.ScreenFrame
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.skewX
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

@OptIn(FlowPreview::class)
class SearchViewModel(private val c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val genre = MutableStateFlow<String?>(null)
    val genres = MutableStateFlow<List<NamedOption>>(emptyList())
    val results = PagedList<AnimeCard>(viewModelScope, c.client::describe, keyOf = { it.id })

    init {
        viewModelScope.launch {
            runCatching { c.config() }.onSuccess { genres.value = it.filters.genres }
        }
        viewModelScope.launch {
            combine(query.debounce(350).map { it.trim() }.distinctUntilChanged(), genre) { q, g -> q to g }
                .distinctUntilChanged()
                .collect { (q, g) ->
                    results.reset { page ->
                        c.api.search(
                            q = q.ifBlank { null },
                            genre = g?.let(::listOf),
                            // With no keyword, show what's popular instead of an empty screen.
                            sort = if (q.isBlank()) "popularity" else null,
                            page = page,
                        ).let { it.items to it.hasMore }
                    }
                }
        }
    }

    fun type(ch: String) { query.value = (query.value + ch).take(40) }
    fun backspace() { query.value = query.value.dropLast(1) }
    fun clear() { query.value = "" }
}

private val keyRows = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".chunked(9)

@Composable
fun SearchScreen(onNavigate: (String) -> Unit, onOpen: (Int) -> Unit, onRandom: () -> Unit) {
    val vm = appViewModel { SearchViewModel(it) }
    val query by vm.query.collectAsStateWithLifecycle()
    val genre by vm.genre.collectAsStateWithLifecycle()
    val genres by vm.genres.collectAsStateWithLifecycle()
    val results by vm.results.state.collectAsStateWithLifecycle()
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstKey.requestFocusSafely() }

    ScreenFrame(Dest.SEARCH, onNavigate, hint = "◀ ▶ ▲ ▼ type      OK select      ▶▶ jump to results      BACK home") {
        Row(Modifier.fillMaxSize().padding(top = 36.u), horizontalArrangement = Arrangement.spacedBy(52.u)) {
            // ---- Left: field + on-screen keyboard + genres ----
            Column(Modifier.width(960.u).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(22.u)) {
                CText("What are we watching?", 30, display = true)
                Row(
                    Modifier.fillMaxWidth()
                        .background(Paper, RoundedCornerShape(60.u))
                        .border(6.u, Ink, RoundedCornerShape(60.u))
                        .padding(horizontal = 40.u, vertical = 16.u),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CText(
                        query.uppercase().ifEmpty { "TYPE A TITLE" }, 48, display = true, letterSpacing = 4,
                        color = if (query.isEmpty()) Grey.copy(alpha = 0.5f) else Ink, maxLines = 1,
                    )
                }
                keyRows.forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.u)) {
                        row.forEachIndexed { i, ch ->
                            Key(ch.toString(), Modifier.weight(1f).then(if (r == 0 && i == 0) Modifier.focusRequester(firstKey) else Modifier)) { vm.type(ch.toString()) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.u)) {
                    Key("SPACE", Modifier.weight(1f), small = true) { vm.type(" ") }
                    Key("⌫ DELETE", Modifier.weight(1f), small = true) { vm.backspace() }
                    Key("CLEAR", Modifier.weight(1f), small = true) { vm.clear() }
                }
                if (genres.isNotEmpty()) {
                    CText("OR PICK A VIBE", 20, letterSpacing = 2)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                        items(genres, key = { it.id }) { g ->
                            Chip(g.name.uppercase(), selected = genre == g.id, size = 20, onClick = { vm.genre.value = if (genre == g.id) null else g.id })
                        }
                    }
                }
            }
            // ---- Right: results ----
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(18.u)) {
                Row {
                    CText(if (query.isBlank()) "Popular right now" else "Results for “${query.trim().uppercase()}”", 30, display = true, maxLines = 1)
                    if (results.loadedOnce && query.isNotBlank()) {
                        CText("  · ${results.items.size}${if (results.endReached) "" else "+"} found", 30, display = true, color = Red)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        results.error != null -> ErrorView(results.error!!, onRetry = vm.results::retry)
                        results.items.isEmpty() && results.loading -> LoadingView()
                        results.items.isEmpty() && results.loadedOnce -> EmptyView("No matches. Try a different title or vibe.")
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(20.u), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.u, horizontal = 6.u)) {
                            items(results.items, key = { it.id }) { a ->
                                if (a == results.items.last()) LaunchedEffect(results.items.size) { vm.results.loadMore() }
                                ResultRow(a, query.trim(), onClick = { onOpen(a.id) })
                            }
                        }
                    }
                }
                Chip("Can't decide? ⚄ LET FATE PICK", selected = false, onClick = onRandom, size = 24, dashed = true)
            }
        }
    }
}

@Composable
private fun Key(label: String, modifier: Modifier, small: Boolean = false, onClick: () -> Unit) {
    FocusBox(onClick, modifier) { focused ->
        Box(
            Modifier.fillMaxWidth().height(if (small) 66.u else 70.u).skewX(-6f)
                .graphicsLayer { val s = if (focused) 1.08f else 1f; scaleX = s; scaleY = s }
                .then(if (focused) Modifier.hardShadow(5.u) else Modifier)
                .background(if (focused) Ink else Paper)
                .innerBorder(if (focused) 5.u else 4.u, Ink),
            contentAlignment = Alignment.Center,
        ) {
            CText(label, if (small) 22 else 30, display = !small, color = if (focused) Paper else Ink)
        }
    }
}

@Composable
private fun ResultRow(a: AnimeCard, query: String, onClick: () -> Unit) {
    FocusBox(onClick, Modifier.fillMaxWidth()) { focused ->
        Row(
            Modifier.fillMaxWidth().height(150.u)
                .then(if (focused) Modifier.hardShadow(7.u) else Modifier)
                .background(Paper).innerBorder(if (focused) 9.u else 5.u, if (focused) Red else Ink),
        ) {
            MangaImage(a.art, Modifier.width(200.u).fillMaxHeight().padding(5.u), color = focused)
            Box(Modifier.width(5.u).fillMaxHeight().background(Ink))
            Column(Modifier.weight(1f).padding(horizontal = 22.u), verticalArrangement = Arrangement.Center) {
                val hit = if (query.isNotEmpty() && a.title.startsWith(query, ignoreCase = true)) a.title.take(query.length) else ""
                Row {
                    if (hit.isNotEmpty()) CText(hit, 30, color = Paper, modifier = Modifier.background(Ink).padding(horizontal = 4.u))
                    CText(a.title.drop(hit.length), 30, maxLines = 1)
                }
                CText(
                    listOfNotNull(a.type?.uppercase(), a.epTag, a.genres.firstOrNull(), if (a.hasDub) "SUB + DUB" else "SUB").joinToString(" · "),
                    20, color = Grey, weight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.padding(top = 8.u),
                )
            }
        }
    }
}
