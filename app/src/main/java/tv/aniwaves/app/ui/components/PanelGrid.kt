package tv.aniwaves.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import tv.aniwaves.app.data.AnimeCard
import tv.aniwaves.app.data.PagedList
import tv.aniwaves.app.ui.theme.u

/** Five-column grid of manga tiles with infinite scroll (loads when focus nears the end). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PanelGrid(
    state: PagedList.State<AnimeCard>,
    onOpen: (AnimeCard) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 5,
    firstItemFocus: FocusRequester? = null,
    emptyText: String = "Nothing here yet.",
    cornerOf: (AnimeCard) -> String? = { null },
    bubbleFirst: String? = null,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = rememberLazyGridState(),
        modifier = modifier.focusRestorer(),
        contentPadding = PaddingValues(top = 56.u, bottom = 40.u, start = 10.u, end = 10.u),
        horizontalArrangement = Arrangement.spacedBy(26.u),
        verticalArrangement = Arrangement.spacedBy(30.u),
    ) {
        itemsIndexed(state.items, key = { _, a -> a.id }) { index, anime ->
            if (index >= state.items.size - columns * 2) {
                LaunchedEffect(state.items.size) { onLoadMore() }
            }
            PanelTile(
                imageUrl = anime.art,
                title = anime.title,
                onClick = { onOpen(anime) },
                badge = anime.epTag,
                corner = cornerOf(anime),
                tags = buildList { add("SUB"); if (anime.hasDub) add("DUB") },
                tilt = if (index % 2 == 0) -0.4f else 0.5f,
                focusBubble = if (index == 0) bubbleFirst else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.96f)
                    .then(if (index == 0 && firstItemFocus != null) Modifier.focusRequester(firstItemFocus) else Modifier),
            )
        }
        val fullSpan: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        when {
            state.error != null -> item(key = "__error", span = fullSpan) {
                ErrorView(state.error, onRetry = onRetry, modifier = Modifier.fillMaxWidth().height(320.u))
            }
            state.loading -> item(key = "__loading", span = fullSpan) {
                LoadingView(Modifier.fillMaxWidth().height(200.u))
            }
            state.loadedOnce && state.items.isEmpty() -> item(key = "__empty", span = fullSpan) {
                EmptyView(emptyText, Modifier.fillMaxWidth().height(320.u))
            }
        }
    }
}
