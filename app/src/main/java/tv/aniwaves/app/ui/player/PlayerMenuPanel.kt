package tv.aniwaves.app.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Chip
import tv.aniwaves.app.ui.components.CometLogo
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.dashedOutline
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.skewX
import tv.aniwaves.app.ui.components.slantLeft
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.Mist
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

/** Tabs of the settings panel (the cog in the player controls). */
enum class MenuTab(val label: String, val heading: String) {
    Speed("SPEED", "PLAYBACK SPEED"),
    Quality("QUALITY", "VIDEO QUALITY"),
    Subtitles("SUBTITLES", "SUBTITLE SETTINGS"),
}

class MenuOption(
    val label: String,
    val meta: String = "",
    val selected: Boolean,
    val enabled: Boolean = true,
    val onPick: () -> Unit,
)

/** What the settings panel shows, built by the player so the panel stays a plain view. */
class MenuModel(
    val speed: List<MenuOption>,
    val quality: List<MenuOption>,
    val subtitleSize: String,
    val onSubtitleSize: (String) -> Unit,
    val subtitleStyle: String,
    val onSubtitleStyle: (String) -> Unit,
    /** Tabs to show. Web players handle their own quality and subtitles, so they only get Speed. */
    val tabs: List<MenuTab> = MenuTab.entries,
)

/**
 * The player's settings panel: a slanted panel on the right with a tab column and the options of
 * the focused tab. Moving focus down the tab column switches tab; Right enters the options and Left
 * comes back. Picking an option applies it immediately and keeps the panel open.
 */
@Composable
fun PlayerMenuPanel(
    initialTab: MenuTab,
    model: MenuModel,
    onDismiss: () -> Unit,
    returnFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(initialTab.takeIf { it in model.tabs } ?: model.tabs.first()) }
    val tabFocus = remember { MenuTab.entries.associateWith { FocusRequester() } }
    val contentFocus = remember(tab) { FocusRequester() }
    LaunchedEffect(Unit) { tabFocus.getValue(tab).requestFocusSafely() }
    // Focus goes back to the button that opened the panel when it closes.
    DisposableEffect(Unit) { onDispose { runCatching { returnFocus.requestFocus() } } }

    Box(modifier.width(832.u).clip(slantLeft(0.072f)).background(Ink)) {
        Column(
            Modifier.padding(6.u).fillMaxSize().clip(slantLeft(0.071f)).background(Paper)
                .padding(start = 96.u, end = 40.u, top = 36.u, bottom = 30.u),
            verticalArrangement = Arrangement.spacedBy(26.u),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.u)) {
                CometLogo(52.u, tilt = -6f)
                CText("SETTINGS", 40, display = true)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Chip("✕ CLOSE", selected = false, onClick = onDismiss, size = 20)
                }
            }

            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.u)) {
                // ---- tabs ----
                Column(Modifier.width(250.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
                    model.tabs.forEachIndexed { i, t ->
                        FocusBox(
                            onClick = { tab = t },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(tabFocus.getValue(t))
                                .focusProperties { right = contentFocus }
                                .onFocusChanged { if (it.isFocused) tab = t },
                        ) { focused ->
                            val on = t == tab
                            Row(
                                Modifier.fillMaxWidth().skewX(-8f)
                                    .then(if (focused) Modifier.dashedOutline(3.u, 6.u, Red) else Modifier)
                                    .background(if (on) Ink else Paper)
                                    .innerBorder(4.u, Ink)
                                    .padding(horizontal = 16.u, vertical = 14.u),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(12.u),
                            ) {
                                CText("0${i + 1}", 16, display = true, color = Red)
                                CText(t.label, 22, color = if (on) Paper else Ink, maxLines = 1)
                            }
                        }
                    }
                }

                // ---- content ----
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.u)) {
                    CText(tab.heading, 18, color = Grey, letterSpacing = 2)
                    val toTabs = Modifier.focusProperties { left = tabFocus.getValue(tab) }
                    when (tab) {
                        MenuTab.Speed -> OptionList(model.speed, toTabs, contentFocus)
                        MenuTab.Quality -> OptionList(model.quality, toTabs, contentFocus)
                        MenuTab.Subtitles -> {
                            CText("SIZE", 18, color = Grey, letterSpacing = 2)
                            // Only the first chip of each row goes Left to the tabs; the others move
                            // to their neighbour.
                            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                                listOf("S", "M", "L").forEachIndexed { i, z ->
                                    Chip(
                                        z, selected = model.subtitleSize == z, onClick = { model.onSubtitleSize(z) }, size = 22,
                                        modifier = (if (i == 0) toTabs else Modifier)
                                            .then(if (model.subtitleSize == z) Modifier.focusRequester(contentFocus) else Modifier),
                                    )
                                }
                            }
                            CText("STYLE", 18, color = Grey, letterSpacing = 2, modifier = Modifier.padding(top = 10.u))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                                listOf("classic" to "Classic", "bubble" to "Manga bubble").forEachIndexed { i, (id, label) ->
                                    Chip(label, selected = model.subtitleStyle == id, onClick = { model.onSubtitleStyle(id) }, size = 20, modifier = if (i == 0) toTabs else Modifier)
                                }
                            }
                            // Live preview in the chosen style.
                            CText("PREVIEW", 18, color = Grey, letterSpacing = 2, modifier = Modifier.padding(top = 14.u))
                            SubtitlePreview(model.subtitleSize, model.subtitleStyle)
                        }
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(3.u).background(Grey.copy(alpha = 0.5f)))
            CText(
                if (model.tabs.size > 1) "▲ ▼ choose      ◀ ▶ switch tab      OK select      BACK close"
                else "▲ ▼ choose      OK select      BACK close · quality & subtitles are in the server's own player",
                18, color = Grey, weight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SubtitlePreview(size: String, style: String) {
    val px = when (size) { "S" -> 26; "L" -> 40; else -> 32 }
    Box(Modifier.fillMaxWidth().height(110.u).background(Ink), contentAlignment = Alignment.Center) {
        if (style == "bubble") {
            CText("Sign here. No, HERE.", px, color = androidx.compose.ui.graphics.Color(0xFF111111), modifier = Modifier.background(androidx.compose.ui.graphics.Color(0xFFFAFAF7)).padding(horizontal = 16.u, vertical = 6.u))
        } else {
            CText("Sign here. No, HERE.", px, color = androidx.compose.ui.graphics.Color.White)
        }
    }
}

/**
 * A small list opened from a control (Audio or Subtitles): only that control's choices. Picking one
 * applies it and closes the list; Back also closes it. Focus returns to the button that opened it.
 */
@Composable
fun PickerMenu(
    title: String,
    options: List<MenuOption>,
    note: String?,
    onDismiss: () -> Unit,
    returnFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val entry = remember { FocusRequester() }
    LaunchedEffect(Unit) { entry.requestFocusSafely() }
    DisposableEffect(Unit) { onDispose { runCatching { returnFocus.requestFocus() } } }
    Column(
        modifier.width(460.u).hardShadow(8.u).background(Paper).innerBorder(6.u, Ink).padding(20.u),
        verticalArrangement = Arrangement.spacedBy(12.u),
    ) {
        CText(title, 22, display = true, color = Red)
        OptionList(
            options.map { o -> MenuOption(o.label, o.meta, o.selected, o.enabled) { o.onPick(); onDismiss() } },
            Modifier, entry,
        )
        note?.let { CText(it, 18, color = Grey, weight = FontWeight.Bold) }
    }
}

@Composable
private fun OptionList(options: List<MenuOption>, toTabs: Modifier, contentFocus: FocusRequester) {
    // Focus enters on the current choice (or the first one).
    val entry = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(12.u)) {
        options.forEachIndexed { i, o ->
            FocusBox(
                onClick = { if (o.enabled) o.onPick() },
                modifier = Modifier.fillMaxWidth().then(toTabs).then(if (i == entry) Modifier.focusRequester(contentFocus) else Modifier),
            ) { focused ->
                val bg = when {
                    focused && o.enabled -> Ink
                    o.selected -> Red
                    else -> Paper
                }
                val fg = when {
                    !o.enabled -> Mist
                    focused || o.selected -> Paper
                    else -> Ink
                }
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (focused) Modifier.hardShadow(6.u).dashedOutline(3.u, 6.u, Red) else Modifier)
                        .background(bg)
                        .innerBorder(if (o.selected) 5.u else 4.u, if (o.enabled) Ink else Mist)
                        .padding(horizontal = 18.u, vertical = 14.u),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.u),
                ) {
                    Box(Modifier.size(26.u).clip(CircleShape).innerBorder(4.u, fg), contentAlignment = Alignment.Center) {
                        if (o.selected) Box(Modifier.size(10.u).clip(CircleShape).background(fg))
                    }
                    CText(o.label, 22, color = fg, modifier = Modifier.weight(1f), maxLines = 1)
                    if (o.meta.isNotEmpty()) CText(o.meta, 17, color = fg, weight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

/** A drawn settings cog (a glyph would depend on the font having it). */
@Composable
fun GearIcon(size: Dp, color: Color, hole: Color) {
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension / 2f
        repeat(8) { i ->
            rotate(i * 45f, pivot = c) {
                drawRect(color, topLeft = Offset(c.x - r * 0.15f, c.y - r), size = Size(r * 0.3f, r * 0.45f))
            }
        }
        drawCircle(color, r * 0.72f, c)
        drawCircle(hole, r * 0.3f, c)
    }
}
