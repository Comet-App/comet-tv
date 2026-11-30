package tv.aniwaves.app.ui.list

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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusRestorer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.components.EmptyView
import tv.aniwaves.app.ui.components.PanelTile
import tv.aniwaves.app.ui.components.ScreenFrame
import tv.aniwaves.app.ui.components.appViewModel
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

/** "My List": titles saved on this TV (SQLite), no account needed. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MyListScreen(onNavigate: (String) -> Unit, onOpen: (Int) -> Unit) {
    val library = tv.aniwaves.app.LocalAppContainer.current.library
    val items by remember { library.watchlist() }.collectAsStateWithLifecycle(initialValue = emptyList<AnimeCard>())
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(items.isNotEmpty()) { if (items.isNotEmpty()) firstFocus.requestFocusSafely() }

    ScreenFrame(Dest.LIST, onNavigate, hint = "◀ ▶ ▲ ▼ browse      OK open      BACK home") {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(top = 32.u), verticalAlignment = Alignment.CenterVertically) {
                CText("マイリスト ", 52, display = true)
                CText("MY LIST", 52, display = true, color = Red)
                CText(
                    "   saved on this TV · ${items.size} title${if (items.size == 1) "" else "s"}",
                    24, color = Grey, weight = FontWeight.Bold,
                )
            }
            if (items.isEmpty()) {
                EmptyView("Your list is empty. Open any show and choose “+ MY LIST”.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.focusRestorer(),
                    contentPadding = PaddingValues(top = 40.u, bottom = 40.u, start = 10.u, end = 10.u),
                    horizontalArrangement = Arrangement.spacedBy(26.u),
                    verticalArrangement = Arrangement.spacedBy(30.u),
                ) {
                    items(items, key = { it.id }) { anime ->
                        PanelTile(
                            imageUrl = anime.art,
                            title = anime.title,
                            onClick = { onOpen(anime.id) },
                            badge = anime.epTag,
                            tags = buildList { add("SUB"); if (anime.hasDub) add("DUB") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.96f)
                                .then(if (anime.id == items.first().id) Modifier.focusRequester(firstFocus) else Modifier),
                        )
                    }
                }
            }
        }
    }
}
