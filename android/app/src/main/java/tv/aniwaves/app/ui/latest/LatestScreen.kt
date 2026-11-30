package tv.aniwaves.app.ui.latest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import tv.aniwaves.app.AppContainer
import tv.aniwaves.app.data.AUDIO_DUB
import tv.aniwaves.app.data.AUDIO_SUB
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.PagedList
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Chip
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.components.PanelGrid
import tv.aniwaves.app.ui.components.ScreenFrame
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

enum class LatestFilter(val label: String, val lang: String?) {
    All("ALL", null), Sub("SUB", AUDIO_SUB), Dub("DUB", AUDIO_DUB)
}

class LatestViewModel(private val c: AppContainer) : ViewModel() {
    val filter = MutableStateFlow(LatestFilter.All)
    val list = PagedList<AnimeCard>(viewModelScope, c.client::describe, keyOf = { it.id })

    init {
        viewModelScope.launch {
            filter.collect { f ->
                list.reset { page -> c.api.search(sort = "last_updated", lang = f.lang, page = page).let { it.items to it.hasMore } }
            }
        }
    }
}

@Composable
fun LatestScreen(onNavigate: (String) -> Unit, onOpen: (Int) -> Unit) {
    val vm = appViewModel { LatestViewModel(it) }
    val filter by vm.filter.collectAsStateWithLifecycle()
    val state by vm.list.state.collectAsStateWithLifecycle()
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(state.items.isNotEmpty()) { if (state.items.isNotEmpty()) firstFocus.requestFocusSafely() }

    ScreenFrame(Dest.LATEST, onNavigate, hint = "◀ ▶ ▲ ▼ browse      OK open      BACK home") {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(top = 32.u), verticalAlignment = Alignment.CenterVertically) {
                Row {
                    CText("最新話 ", 52, display = true)
                    CText("LATEST UPDATES", 52, display = true, color = Red)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                        LatestFilter.entries.forEach { f ->
                            Chip(f.label, selected = f == filter, onClick = { vm.filter.value = f })
                        }
                    }
                }
            }
            PanelGrid(
                state = state,
                onOpen = { onOpen(it.id) },
                onLoadMore = vm.list::loadMore,
                onRetry = vm.list::retry,
                firstItemFocus = firstFocus,
                emptyText = "Nothing new here. Check back soon.",
                bubbleFirst = "HOT OFF THE PRESS!",
            )
        }
    }
}
