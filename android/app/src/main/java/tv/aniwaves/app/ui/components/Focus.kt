package tv.aniwaves.app.ui.components

import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay

/**
 * Requests focus, retrying until it actually lands. A request made while the target is still being
 * composed or laid out (lazy lists, AnimatedVisibility, a menu that just opened) throws or returns
 * false, and on TV losing focus leaves the remote with nothing to act on.
 */
suspend fun FocusRequester.requestFocusSafely(attempts: Int = 25) {
    repeat(attempts) {
        if (runCatching { requestFocus() }.getOrDefault(false)) return
        delay(40)
    }
}
