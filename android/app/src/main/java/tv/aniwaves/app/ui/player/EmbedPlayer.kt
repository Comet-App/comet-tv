package tv.aniwaves.app.ui.player

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import tv.aniwaves.app.data.AUDIO_DUB
import tv.aniwaves.app.data.AUDIO_SUB
import tv.aniwaves.app.data.Playback
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Chip
import tv.aniwaves.app.ui.components.InkButton
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.theme.Bar
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.Mist
import tv.aniwaves.app.ui.theme.OnBar
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

/** The page the iframe sits in. It's served as if from the site, like the site's own watch page. */
private const val EMBED_BASE_URL = "https://aniwaves.tv/"

private fun embedPage(src: String): String {
    val safe = src.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    return """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;height:100%;background:transparent;overflow:hidden}iframe{border:0;width:100%;height:100%;display:block}</style>
        </head><body>
        <iframe src="$safe" allow="autoplay; fullscreen; encrypted-media; picture-in-picture" allowfullscreen referrerpolicy="origin"></iframe>
        </body></html>
    """.trimIndent()
}

/**
 * Fallback for web player pages (`stream.format == "embed"`) whose video the app can't control
 * (see [EmbedBridge]); controllable ones play in the normal player screen with our controls.
 * The page runs in an iframe inside a full-screen WebView, and the native player's features
 * (resume, skip, auto-next, quality, subtitle styling) aren't available here.
 *
 * Remote: keys go to the web player; OK taps the middle of the picture (play/pause on most
 * players). BACK opens a small menu (servers, audio, next episode, exit); BACK again exits.
 * Pop-ups and navigation away from the player are blocked.
 */
@Composable
fun EmbedPlayer(
    pb: Playback,
    title: String,
    kicker: String,
    onSwitchServer: (serverId: String) -> Unit,
    onSwitchAudio: (audio: String) -> Unit,
    onNext: (() -> Unit)?,
    onExit: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var hint by remember(pb.stream.url) { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var fullscreen by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    val menuFocus = remember { FocusRequester() }

    LaunchedEffect(pb.stream.url) { delay(6_000); hint = false }
    LaunchedEffect(menuOpen) {
        if (menuOpen) menuFocus.requestFocusSafely() else webView?.requestFocus()
    }

    BackHandler {
        when {
            fullscreen != null -> fullscreen?.second?.onCustomViewHidden()
            menuOpen -> onExit()
            else -> menuOpen = true
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val frame = FrameLayout(ctx).apply { setBackgroundColor(AndroidColor.TRANSPARENT) }
                val web = WebView(ctx).apply {
                    configureEmbedWebView(this)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    webChromeClient = object : PopupBlockingChromeClient() {
                        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                            frame.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                            fullscreen = view to callback
                        }

                        override fun onHideCustomView() {
                            fullscreen?.first?.let { frame.removeView(it) }
                            fullscreen = null
                            this@apply.requestFocus()
                        }
                    }
                    // OK is a tap in the middle of the picture, which plays/pauses most web players
                    // and gives the iframe focus so its own arrow-key shortcuts work.
                    setOnKeyListener { v, keyCode, event ->
                        val ok = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                        if (ok && event.action == KeyEvent.ACTION_UP) tapCenter(v)
                        ok
                    }
                }
                frame.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                webView = web
                frame
            },
        )

        LaunchedEffect(webView, pb.stream.url) {
            val web = webView ?: return@LaunchedEffect
            loadEmbed(web, pb.stream.url)
            web.requestFocus()
        }
        DisposableEffect(Unit) { onDispose { webView?.let(::destroyEmbedWebView) } }

        if (hint && !menuOpen) {
            CText(
                "OK  play / pause      BACK  servers & exit", 20, color = OnBar, weight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.u)
                    .background(Bar.copy(alpha = 0.85f)).padding(horizontal = 24.u, vertical = 12.u),
            )
        }

        if (menuOpen) {
            EmbedMenu(
                pb = pb, title = title, kicker = kicker, focus = menuFocus,
                onResume = { menuOpen = false },
                onSwitchServer = { menuOpen = false; onSwitchServer(it) },
                onSwitchAudio = { menuOpen = false; onSwitchAudio(it) },
                onNext = onNext?.let { next -> { menuOpen = false; next() } },
                onExit = onExit,
            )
        }
    }
}

// ---- Shared WebView setup ------------------------------------------------------------------

/** Refuses every pop-up window (with multiple windows enabled, so they're offered to us first). */
internal open class PopupBlockingChromeClient : WebChromeClient() {
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?) = false
}

/**
 * Settings shared by both embed modes. The WebView stays transparent: it plays hardware-decoded
 * video on a layer *behind* itself and leaves a see-through hole for it, so any opaque
 * background (here, in its parent or in the page) gives sound with a black picture.
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun configureEmbedWebView(web: WebView) = with(web) {
    setBackgroundColor(AndroidColor.TRANSPARENT)
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.javaScriptCanOpenWindowsAutomatically = false
    settings.setSupportMultipleWindows(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    webViewClient = object : WebViewClient() {
        // The top page is ours; anything trying to navigate it away is an ad or a redirect.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.isForMainFrame
    }
    webChromeClient = PopupBlockingChromeClient()
}

/** Shows the player page [src] in an iframe, served as if from the site (like its own watch page). */
internal fun loadEmbed(web: WebView, src: String) =
    web.loadDataWithBaseURL(EMBED_BASE_URL, embedPage(src), "text/html", "utf-8", null)

internal fun destroyEmbedWebView(web: WebView) = with(web) {
    stopLoading()
    loadUrl("about:blank")
    destroy()
}

@Composable
private fun EmbedMenu(
    pb: Playback,
    title: String,
    kicker: String,
    focus: FocusRequester,
    onResume: () -> Unit,
    onSwitchServer: (String) -> Unit,
    onSwitchAudio: (String) -> Unit,
    onNext: (() -> Unit)?,
    onExit: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 1300.u).hardShadow(10.u, Red).background(Paper).innerBorder(6.u, Ink)
                .padding(horizontal = 56.u, vertical = 44.u),
            verticalArrangement = Arrangement.spacedBy(26.u),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.u)) {
                if (kicker.isNotBlank()) CText(kicker, 20, color = Grey, letterSpacing = 3, maxLines = 1)
                CText(title, 44, display = true, maxLines = 2, minSize = 28)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.u)) {
                InkButton("▶ RESUME", onClick = onResume, primary = true, size = 26, modifier = Modifier.focusRequester(focus))
                onNext?.let { InkButton("NEXT EPISODE ▶▶", onClick = it, size = 24) }
                InkButton("EXIT PLAYER", onClick = onExit, size = 24)
            }
            if (pb.servers.size > 1) {
                CText("SERVER", 20, color = Red, letterSpacing = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                    pb.servers.forEach { sv ->
                        val current = sv.id == pb.server?.id
                        Chip(sv.name.uppercase(), selected = current, size = 22, onClick = { if (!current) onSwitchServer(sv.id) })
                    }
                }
            }
            val dubAvailable = pb.variants.any { it.audio == AUDIO_DUB && it.available }
            if (dubAvailable) {
                CText("AUDIO", 20, color = Red, letterSpacing = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                    listOf(AUDIO_SUB to "SUB", AUDIO_DUB to "DUB").forEach { (id, label) ->
                        Chip(label, selected = pb.audio == id, size = 22, onClick = { if (pb.audio != id) onSwitchAudio(id) })
                    }
                }
            }
            CText(
                "This server only offers its own web player, so resume, skip and auto-next aren't available. BACK again exits.",
                18, color = Mist, weight = FontWeight.Bold,
            )
        }
    }
}

/** Synthesises a tap in the middle of [v]. */
private fun tapCenter(v: View) {
    val t = SystemClock.uptimeMillis()
    val x = v.width / 2f
    val y = v.height / 2f
    listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEachIndexed { i, action ->
        val e = MotionEvent.obtain(t, t + i * 50L, action, x, y, 0)
        v.dispatchTouchEvent(e)
        e.recycle()
    }
}
