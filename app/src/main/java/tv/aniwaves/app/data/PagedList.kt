package tv.aniwaves.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** Page-number pagination for grids: call [reset] with a fetcher, then [loadMore] near the end. */
class PagedList<T>(
    private val scope: CoroutineScope,
    private val describe: (Throwable) -> String,
    private val keyOf: (T) -> Any,
) {
    data class State<T>(
        val items: List<T> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
        val endReached: Boolean = false,
        val loadedOnce: Boolean = false,
    )

    private val _state = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> = _state.asStateFlow()

    private var fetcher: (suspend (page: Int) -> Pair<List<T>, Boolean>)? = null
    private var page = 0
    private var job: Job? = null

    fun reset(fetch: suspend (page: Int) -> Pair<List<T>, Boolean>) {
        job?.cancel()
        fetcher = fetch
        page = 0
        _state.value = State(loading = true)
        launchPage()
    }

    fun loadMore() {
        val s = _state.value
        if (fetcher == null || s.loading || s.endReached || s.error != null) return
        _state.value = s.copy(loading = true)
        launchPage()
    }

    fun retry() {
        if (fetcher == null) return
        _state.value = _state.value.copy(error = null, loading = true)
        launchPage()
    }

    private fun launchPage() {
        val fetch = fetcher ?: return
        job = scope.launch {
            try {
                val (items, hasMore) = fetch(page + 1)
                page += 1
                val current = _state.value
                _state.value = current.copy(
                    items = (current.items + items).distinctBy(keyOf),
                    loading = false,
                    endReached = !hasMore,
                    loadedOnce = true,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = describe(e), loadedOnce = true)
            }
        }
    }
}
