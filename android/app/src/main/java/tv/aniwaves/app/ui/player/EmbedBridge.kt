package tv.aniwaves.app.ui.player

import android.util.Log
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Lets the app's own controls drive the `<video>` inside an embedded web player.
 *
 * A small script is added to every frame of the WebView (including the player's cross-origin
 * iframe) through androidx.webkit. It finds the page's video element, reports its position,
 * duration and play state, and applies play / pause / seek / speed commands sent back from the
 * app. It only controls the video the page already shows; it doesn't read or reuse the stream.
 */
class EmbedBridge {

    data class State(
        /** A video element has been found and is reporting. */
        val connected: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val playing: Boolean = false,
        val ended: Boolean = false,
        val buffering: Boolean = false,
        /** The page's video reported a media error (its stream failed). */
        val failed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Frames that have a video, with their latest report. Ads can have videos too. */
    private val frames = LinkedHashMap<JavaScriptReplyProxy, State>()
    private var active: JavaScriptReplyProxy? = null
    private val sized = mutableSetOf<JavaScriptReplyProxy>()

    /** Adds the script and message channel to [web]. Call before loading the page. False if unsupported. */
    fun attach(web: WebView): Boolean {
        val supported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        if (!supported) {
            Log.w(TAG, "WebView can't inject into frames; embed players keep their own controls")
            return false
        }
        WebViewCompat.addDocumentStartJavaScript(web, SCRIPT, ALL_ORIGINS)
        WebViewCompat.addWebMessageListener(web, OBJECT_NAME, ALL_ORIGINS) { _, message, origin, _, reply ->
            val json = runCatching { JSONObject(message.data ?: return@addWebMessageListener) }.getOrNull()
                ?: return@addWebMessageListener
            val s = State(
                connected = true,
                positionMs = (json.optDouble("pos", 0.0) * 1000).toLong(),
                durationMs = (json.optDouble("dur", 0.0) * 1000).toLong(),
                playing = !json.optBoolean("paused", true),
                ended = json.optBoolean("ended", false),
                buffering = json.optBoolean("buffering", false),
                failed = json.optInt("err", 0) != 0,
            )
            if (s.failed && frames[reply]?.failed != true) {
                Log.w(TAG, "video error ${json.optInt("err")} in $origin at ${s.positionMs} ms (dur ${s.durationMs})")
            }
            val w = json.optInt("w", 0)
            if (w > 0 && reply !in sized) {
                sized += reply
                Log.i(TAG, "video ${w}x${json.optInt("h")} in $origin")
            }
            frames[reply] = s
            // The main feature is the longest video on the page (an ad is seconds long).
            active = frames.maxByOrNull { it.value.durationMs }?.key
            if (reply == active) {
                if (!_state.value.connected) Log.i(TAG, "video found in $origin")
                _state.value = s
            }
        }
        return true
    }

    /** Forgets the previous page's video, e.g. after switching server. */
    fun reset() {
        frames.clear()
        sized.clear()
        active = null
        _state.value = State()
    }

    fun play() = send("play")
    fun pause() = send("pause")
    fun toggle() = if (_state.value.playing) pause() else play()
    fun seekTo(ms: Long) {
        val to = ms.coerceAtLeast(0)
        // Update right away so repeated presses add up before the page reports back.
        _state.value = _state.value.copy(positionMs = to, ended = false)
        send("seek", "to" to to / 1000.0)
    }
    fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)
    fun setSpeed(rate: Float) = send("rate", "rate" to rate.toDouble())

    private fun send(cmd: String, vararg args: Pair<String, Any>) {
        val proxy = active ?: return
        val msg = JSONObject().put("cmd", cmd).apply { args.forEach { (k, v) -> put(k, v) } }
        runCatching { proxy.postMessage(msg.toString()) }
    }

    private companion object {
        const val TAG = "CometEmbed"
        const val OBJECT_NAME = "cometBridge"
        val ALL_ORIGINS = setOf("*")

        /** Runs at document start in every frame; does nothing in frames without a video. */
        val SCRIPT = """
            (function () {
              if (window.__cometBridge || typeof cometBridge === 'undefined') return;
              window.__cometBridge = true;
              var video = null;
              function findVideo(root) {
                var v = root.querySelector && root.querySelector('video');
                if (v) return v;
                var all = root.querySelectorAll ? root.querySelectorAll('*') : [];
                for (var i = 0; i < all.length; i++) {
                  if (all[i].shadowRoot) { v = findVideo(all[i].shadowRoot); if (v) return v; }
                }
                return null;
              }
              function report() {
                if (!video) return;
                cometBridge.postMessage(JSON.stringify({
                  pos: video.currentTime || 0,
                  dur: isFinite(video.duration) ? video.duration : 0,
                  paused: video.paused, ended: video.ended,
                  buffering: video.readyState < 3 && !video.paused,
                  err: video.error ? video.error.code : 0,
                  w: video.videoWidth || 0, h: video.videoHeight || 0
                }));
              }
              function hook(v) {
                video = v;
                ['play', 'pause', 'ended', 'seeked', 'waiting', 'playing', 'durationchange', 'loadedmetadata', 'error']
                  .forEach(function (e) { v.addEventListener(e, report); });
                report();
              }
              setInterval(function () {
                var v = findVideo(document);
                if (v && v !== video) hook(v);
                report();
              }, 500);
              cometBridge.onmessage = function (e) {
                if (!video) return;
                var m = JSON.parse(e.data);
                if (m.cmd === 'play') { var p = video.play(); if (p && p.catch) p.catch(function () {}); }
                else if (m.cmd === 'pause') video.pause();
                else if (m.cmd === 'seek') video.currentTime = Math.max(0, m.to);
                else if (m.cmd === 'rate') video.playbackRate = m.rate;
                report();
              };
            })();
        """.trimIndent()
    }
}
