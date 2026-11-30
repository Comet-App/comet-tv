package tv.aniwaves.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import tv.aniwaves.app.BuildConfig
import tv.aniwaves.app.LocalAppContainer
import tv.aniwaves.app.data.AUDIO_DUB
import tv.aniwaves.app.data.AUDIO_SUB
import tv.aniwaves.app.ui.components.CText
import tv.aniwaves.app.ui.components.Dest
import tv.aniwaves.app.ui.components.FocusBox
import tv.aniwaves.app.ui.components.ScreenFrame
import tv.aniwaves.app.ui.components.hardShadow
import tv.aniwaves.app.ui.components.innerBorder
import tv.aniwaves.app.ui.components.requestFocusSafely
import tv.aniwaves.app.ui.components.skewX
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.Mist
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

/** Playback preferences, stored on this device. */
@Composable
fun SettingsScreen(onNavigate: (String) -> Unit) {
    val settings = LocalAppContainer.current.settings
    var autoNext by remember { mutableStateOf(settings.autoNext) }
    var autoSkip by remember { mutableStateOf(settings.autoSkipIntro) }
    var autoSkipEnd by remember { mutableStateOf(settings.autoSkipOutro) }
    var audio by remember { mutableStateOf(settings.defaultAudio) }
    var dark by remember { mutableStateOf(settings.darkMode) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    ScreenFrame(Dest.SETTINGS, onNavigate, hint = "▲ ▼ choose      OK change      BACK home") {
        Column(Modifier.fillMaxSize().padding(top = 32.u), verticalArrangement = Arrangement.spacedBy(22.u)) {
            Row {
                CText("設定 ", 52, display = true)
                CText("SETTINGS", 52, display = true, color = Red)
            }
            Column(Modifier.width(1000.u), verticalArrangement = Arrangement.spacedBy(18.u)) {
                SettingRow("THEME", if (dark) "DARK" else "LIGHT", Modifier.focusRequester(first)) {
                    dark = !dark; settings.darkMode = dark
                }
                SettingRow("AUTO-PLAY NEXT EPISODE", if (autoNext) "ON" else "OFF") {
                    autoNext = !autoNext; settings.autoNext = autoNext
                }
                SettingRow("SKIP OPENINGS AUTOMATICALLY", if (autoSkip) "ON" else "OFF") {
                    autoSkip = !autoSkip; settings.autoSkipIntro = autoSkip
                }
                SettingRow("SKIP ENDINGS AUTOMATICALLY", if (autoSkipEnd) "ON" else "OFF") {
                    autoSkipEnd = !autoSkipEnd; settings.autoSkipOutro = autoSkipEnd
                }
                SettingRow("PREFERRED AUDIO", if (audio == AUDIO_DUB) "DUB" else "SUB") {
                    audio = if (audio == AUDIO_DUB) AUDIO_SUB else AUDIO_DUB; settings.defaultAudio = audio
                }
            }
            CText(
                "Comet TV ${BuildConfig.VERSION_NAME} · your list and progress are saved on this TV only.",
                22, color = Grey, weight = FontWeight.Bold, modifier = Modifier.padding(top = 12.u),
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusBox(onClick, modifier.fillMaxWidth()) { focused ->
        Row(
            Modifier.fillMaxWidth().skewX(-4f)
                .then(if (focused) Modifier.hardShadow(7.u) else Modifier)
                .background(if (focused) Ink else Paper)
                .innerBorder(5.u, Ink)
                .padding(horizontal = 28.u, vertical = 20.u),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CText(title, 30, color = if (focused) Paper else Ink, modifier = Modifier.weight(1f))
            CText(value, 32, display = true, color = if (focused) Mist else Red)
        }
    }
}
