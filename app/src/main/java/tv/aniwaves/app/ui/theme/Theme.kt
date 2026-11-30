package tv.aniwaves.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.aniwaves.app.R

// Comet TV has two palettes. The design swaps roles in dark mode: "ink" becomes cream, "paper"
// becomes deep violet-black, and bars/panels sit on a slightly lifted surface.
@Immutable
class Palette(
    val ink: Color,
    val paper: Color,
    val red: Color,
    val grey: Color,
    val mist: Color,
    /** Background of header bars, the Home nav panel and the player title card. */
    val bar: Color,
    /** Text and icons on [bar]. */
    val onBar: Color,
    val dark: Boolean,
)

val LightPalette = Palette(
    ink = Color(0xFF111111), paper = Color(0xFFFAFAF7), red = Color(0xFFE8262B),
    grey = Color(0xFF4A4A46), mist = Color(0xFFC9C9C3),
    bar = Color(0xFF111111), onBar = Color(0xFFFAFAF7), dark = false,
)

val DarkPalette = Palette(
    ink = Color(0xFFEDE8DC), paper = Color(0xFF16151B), red = Color(0xFFFF4A4F),
    grey = Color(0xFFA8A49A), mist = Color(0xFFA8A49A),
    bar = Color(0xFF222029), onBar = Color(0xFFEDE8DC), dark = true,
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

val Ink: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.ink
val Paper: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.paper
val Red: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.red
val Grey: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.grey
val Mist: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.mist
val Bar: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bar
val OnBar: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.onBar

val Display = FontFamily(Font(R.font.dela_gothic_one))
val Body = FontFamily(
    Font(R.font.zen_kaku_gothic_new_bold, FontWeight.Medium),
    Font(R.font.zen_kaku_gothic_new_bold, FontWeight.Bold),
    Font(R.font.zen_kaku_gothic_new_black, FontWeight.Black),
)

/** dp per design pixel. The design is 1920 px wide; this keeps it identical at any TV density. */
val LocalU = compositionLocalOf { 0.5f }

/** Design pixels → dp. */
val Number.u: Dp
    @Composable @ReadOnlyComposable get() = (toFloat() * LocalU.current).dp

/** Design pixels → sp. */
val Number.su: TextUnit
    @Composable @ReadOnlyComposable get() = (toFloat() * LocalU.current).sp

/** Paper background plus the design-pixel scale for everything inside. */
@Composable
fun CometTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.paper)) {
        CompositionLocalProvider(
            LocalU provides maxWidth.value / 1920f,
            LocalPalette provides palette,
            content = content,
        )
    }
}
