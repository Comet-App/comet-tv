package tv.aniwaves.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.aniwaves.app.ui.theme.Body
import tv.aniwaves.app.ui.theme.Display
import tv.aniwaves.app.ui.theme.Grey
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.OnBar
import tv.aniwaves.app.ui.theme.Bar
import tv.aniwaves.app.ui.theme.LocalU
import tv.aniwaves.app.ui.theme.Mist
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.su
import tv.aniwaves.app.ui.theme.u
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.tan

// ---- Text ---------------------------------------------------------------------------------

/** Comet text. [size] is in design pixels (1920-wide); [display] picks the heavy headline face. */
@Composable
fun CText(
    text: String,
    size: Number,
    modifier: Modifier = Modifier,
    color: Color = Ink,
    display: Boolean = false,
    weight: FontWeight = FontWeight.Black,
    letterSpacing: Number = 0,
    lineHeight: Number? = null,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    /**
     * Shrink-to-fit: when set, the text steps down from [size] to this size (design pixels) until
     * it fits [maxLines] and the height it's given, before falling back to an ellipsis.
     */
    minSize: Number? = null,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val scale = LocalU.current
    BasicText(
        text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = onTextLayout,
        autoSize = minSize?.let {
            TextAutoSize.StepBased(
                minFontSize = (it.toFloat() * scale).sp,
                maxFontSize = (size.toFloat() * scale).sp,
                stepSize = (2f * scale).coerceAtLeast(0.5f).sp,
            )
        },
        style = TextStyle(
            color = color,
            fontSize = (size.toFloat() * scale).sp,
            fontFamily = if (display) Display else Body,
            fontWeight = if (display) FontWeight.Normal else weight,
            letterSpacing = (letterSpacing.toFloat() * scale).sp,
            // A shrinking text keeps its line spacing in proportion to the font size.
            lineHeight = when {
                minSize != null -> ((lineHeight?.toFloat() ?: (size.toFloat() * 1.15f)) / size.toFloat()).em
                lineHeight != null -> (lineHeight.toFloat() * scale).sp
                else -> androidx.compose.ui.unit.TextUnit.Unspecified
            },
            textAlign = align ?: TextAlign.Unspecified,
        ),
    )
}

// ---- Drawing helpers ----------------------------------------------------------------------

/** CSS-style `skewX(deg)`: slants content around its vertical centre (draw only, layout unchanged). */
fun Modifier.skewX(deg: Float): Modifier = drawWithContent {
    val m = Matrix().apply { this[0, 1] = tan(Math.toRadians(deg.toDouble())).toFloat() }
    withTransform({
        translate(0f, size.height / 2)
        transform(m)
        translate(0f, -size.height / 2)
    }) { this@drawWithContent.drawContent() }
}

/** Hard, un-blurred comic drop shadow. */
@Composable
fun Modifier.hardShadow(offset: Dp, color: Color = Ink): Modifier = drawBehind {
    val o = offset.toPx()
    drawRect(color, topLeft = Offset(o, o), size = size)
}

/** Dashed focus ring drawn outside the bounds. */
@Composable
fun Modifier.dashedOutline(width: Dp, gap: Dp, color: Color = Ink): Modifier = drawBehind {
    val w = width.toPx()
    val g = gap.toPx()
    drawRect(
        color,
        topLeft = Offset(-g - w / 2, -g - w / 2),
        size = Size(size.width + 2 * g + w, size.height + 2 * g + w),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 2.2f, w * 1.6f))),
    )
}

/** Border drawn over the content, inside the bounds, so changing its width never moves layout. */
fun Modifier.innerBorder(width: Dp, color: Color): Modifier = drawWithContent {
    drawContent()
    val w = width.toPx()
    drawRect(color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w))
}

/** Polygon clip given as fractions of the box (0..1). */
class PolyShape(private val pts: List<Pair<Float, Float>>) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply {
            pts.forEachIndexed { i, (x, y) ->
                if (i == 0) moveTo(x * size.width, y * size.height) else lineTo(x * size.width, y * size.height)
            }
            close()
        })
}

/** Rectangle whose right edge leans in at the bottom, like a manga panel. */
fun slantRight(bottomInset: Float) = PolyShape(listOf(0f to 0f, 1f to 0f, (1f - bottomInset) to 1f, 0f to 1f))

/** Rectangle whose left edge leans so the top is cut in by [topInset]. */
fun slantLeft(topInset: Float) = PolyShape(listOf(topInset to 0f, 1f to 0f, 1f to 1f, 0f to 1f))

// ---- Manga page filter --------------------------------------------------------------------

private fun mangaMatrix(contrast: Float): ColorMatrix {
    val r = 0.299f * contrast
    val g = 0.587f * contrast
    val b = 0.114f * contrast
    val shift = 255f * (0.5f - 0.5f * contrast) + 14f
    return ColorMatrix(
        floatArrayOf(
            r, g, b, 0f, shift,
            r, g, b, 0f, shift,
            r, g, b, 0f, shift,
            0f, 0f, 0f, 1f, 0f,
        )
    )
}

private val MangaFilter = ColorFilter.colorMatrix(mangaMatrix(1.55f))

/**
 * A thumbnail run through the manga-page filter: black-and-white, punched-up contrast and a
 * halftone screentone. [color] restores the original colours (used for the focused tile).
 */
@Composable
fun MangaImage(url: String?, modifier: Modifier = Modifier, color: Boolean = false) {
    val dot = 5.u
    Box(modifier.background(Paper)) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = if (color) null else MangaFilter,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!color) {
            // One tiled shader draw instead of thousands of circles per frame.
            val dotPx = with(androidx.compose.ui.platform.LocalDensity.current) { dot.toPx() }
            val brush = remember(dotPx) { ShaderBrush(ImageShader(halftoneTile(dotPx, Color(0xFF111111)), TileMode.Repeated, TileMode.Repeated)) }
            Box(Modifier.fillMaxSize().drawBehind { drawRect(brush, blendMode = BlendMode.Multiply) })
        }
    }
}

/** A small repeating tile of staggered ink dots (the screentone). */
private fun halftoneTile(dotPx: Float, ink: Color, alpha: Float = 0.34f): ImageBitmap {
    val step = dotPx * 1.6f
    val w = kotlin.math.ceil(step).toInt().coerceAtLeast(2)
    val h = kotlin.math.ceil(step * 1.72f).toInt().coerceAtLeast(2)
    val bmp = ImageBitmap(w, h)
    val canvas = androidx.compose.ui.graphics.Canvas(bmp)
    val paint = androidx.compose.ui.graphics.Paint().apply { color = ink.copy(alpha = alpha); isAntiAlias = true }
    val r = dotPx * 0.42f
    canvas.drawCircle(Offset(w * 0.25f, h * 0.25f), r, paint)
    canvas.drawCircle(Offset(w * 0.75f, h * 0.75f), r, paint)
    return bmp
}

/**
 * Halftone dots that fade out across the box (dense at the bottom-right, gone at the top-left),
 * drawn behind the content. One tiled shader plus a gradient mask, so it is cheap to render.
 */
@Composable
fun Modifier.dotGradient(dot: Dp = 7.u, peak: Float = 0.5f): Modifier {
    val dotPx = with(androidx.compose.ui.platform.LocalDensity.current) { dot.toPx() }
    val inkColor = Ink
    val dots = remember(dotPx, inkColor) { ShaderBrush(ImageShader(halftoneTile(dotPx, inkColor, alpha = 1f), TileMode.Repeated, TileMode.Repeated)) }
    return this
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawBehind {
            drawRect(dots)
            drawRect(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = peak),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                blendMode = BlendMode.DstIn,
            )
        }
}

// ---- Focus --------------------------------------------------------------------------------

/** A clickable, D-pad focusable box. [content] gets the focus state. */
@Composable
fun FocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (focused: Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Box(modifier.clickable(interactionSource = source, indication = null, onClick = onClick)) { content(focused) }
}

@Composable
private fun focusScale(focused: Boolean, to: Float): State<Float> =
    animateFloatAsState(if (focused) to else 1f, label = "focusScale")

// ---- Buttons ------------------------------------------------------------------------------

/**
 * Slanted comic button. [primary] is the red call-to-action; [dashed] is the dashed "random"
 * style. Focus fills it red and rings it with a dashed outline.
 */
@Composable
fun InkButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    dashed: Boolean = false,
    size: Number = 28,
) {
    FocusBox(onClick, modifier) { focused ->
        val scale by focusScale(focused, 1.06f)
        // Red means "primary"; focus is an inverted (ink) fill with a dashed red ring, so they never look alike.
        val bg = when {
            focused -> Ink
            primary -> Red
            else -> Paper
        }
        val fg = if (focused || primary) Paper else Ink
        val borderColor = if (dashed && !focused) Red else Ink
        Box(
            Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .skewX(-8f)
                .then(if (focused) Modifier.dashedOutline(4.u, 8.u, Red) else Modifier)
                .hardShadow(if (primary || focused) 8.u else 5.u)
                .background(bg)
                .innerBorder(if (focused) 7.u else 5.u, borderColor)
                .padding(horizontal = (size.toFloat() * 1.1f).u, vertical = (size.toFloat() * 0.7f).u),
            contentAlignment = Alignment.Center,
        ) {
            CText(label, size, color = fg)
        }
    }
}

/** Small slanted chip used for filters and the top navigation. */
@Composable
fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Number = 22,
    onDark: Boolean = false,
    dashed: Boolean = false,
) {
    FocusBox(onClick, modifier) { focused ->
        val scale by focusScale(focused, 1.07f)
        // Selected = red. Focused = inverted fill + dashed red ring (paper on the dark header, ink elsewhere).
        // A focused chip that is also selected stays red, so choosing one (OK) visibly changes it.
        val bg = when {
            focused && selected -> Red
            focused -> if (onDark) OnBar else Ink
            selected -> Red
            else -> if (onDark) Color.Transparent else Paper
        }
        val fg = when {
            focused && selected -> Paper
            focused -> if (onDark) Bar else Paper
            selected -> if (onDark) OnBar else Paper
            else -> if (onDark) OnBar else Ink
        }
        val border = when {
            focused -> if (onDark) OnBar else Ink
            selected -> if (onDark) Color.Transparent else Ink
            dashed -> Red
            else -> if (onDark) Color.Transparent else Ink
        }
        Box(
            Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .skewX(-8f)
                .then(if (focused) Modifier.dashedOutline(3.u, 6.u, Red) else Modifier)
                .background(bg)
                .innerBorder(if (dashed && !focused && !selected) 3.u else 4.u, border)
                .padding(horizontal = (size.toFloat() * 0.95f).u, vertical = (size.toFloat() * 0.5f).u),
            contentAlignment = Alignment.Center,
        ) {
            CText(label, size, color = fg)
        }
    }
}

// ---- Tiles --------------------------------------------------------------------------------

/**
 * A manga-panel tile: filtered thumbnail, corner badge, title and a footer line. The focused
 * tile loses the filter (full colour), grows a thick red border and tilts slightly.
 */
@Composable
fun PanelTile(
    imageUrl: String?,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    corner: String? = null,
    tags: List<String> = emptyList(),
    progress: Float? = null,
    tilt: Float = 0f,
    focusBubble: String? = null,
    onFocused: (() -> Unit)? = null,
) {
    FocusBox(onClick, modifier) { focused ->
        val scale by focusScale(focused, 1.05f)
        if (focused) LaunchedEffect(Unit) { onFocused?.invoke() }
        Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale; rotationZ = if (focused) -1f else tilt }) {
            Column(
                Modifier
                    .fillMaxSize()
                    .then(if (focused) Modifier.hardShadow(8.u) else Modifier)
                    .background(Paper)
                    .innerBorder(if (focused) 10.u else 5.u, if (focused) Red else Ink),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(if (focused) 10.u else 5.u)) {
                    MangaImage(imageUrl, Modifier.fillMaxSize(), color = focused)
                    if (badge != null) {
                        CText(badge, 18, color = Paper, modifier = Modifier.align(Alignment.TopStart).background(Ink).padding(horizontal = 10.u, vertical = 5.u))
                    }
                    if (corner != null) {
                        CText(corner, 17, color = Paper, modifier = Modifier.align(Alignment.BottomEnd).padding(6.u).graphicsLayer { rotationZ = -4f }.background(Red).padding(horizontal = 9.u, vertical = 4.u))
                    }
                }
                Box(Modifier.fillMaxWidth().height(5.u).background(Ink))
                Column(Modifier.padding(horizontal = 12.u, vertical = 9.u), verticalArrangement = Arrangement.spacedBy(6.u)) {
                    CText(title, 22, maxLines = 1, lineHeight = 24)
                    if (progress != null) {
                        Box(Modifier.fillMaxWidth().height(10.u).innerBorder(2.u, Ink)) {
                            Box(Modifier.fillMaxSize(progress.coerceIn(0f, 1f)).background(Red))
                        }
                    }
                    if (tags.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.u)) {
                            tags.forEach { t ->
                                CText(t, 15, modifier = Modifier.innerBorder(2.u, Ink).padding(horizontal = 8.u, vertical = 1.u))
                            }
                        }
                    }
                }
            }
            val bubbleLift = 30.u
            if (focused && focusBubble != null) {
                CText(
                    focusBubble, 21,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 28.u)
                        .graphicsLayer { translationY = -bubbleLift.toPx() }
                        .background(Paper, androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .innerBorder(4.u, Ink)
                        .padding(horizontal = 22.u, vertical = 9.u),
                )
            }
        }
    }
}

// ---- Navigation header --------------------------------------------------------------------

object Dest {
    const val HOME = "home"
    const val LATEST = "latest"
    const val TOP = "top"
    const val SEARCH = "search"
    const val LIST = "list"
    const val SETTINGS = "settings"
    const val RANDOM = "random"
}

/** Logo mark plus the "COMET TV" wordmark: heavy "COMET" with a red "TV". */
@Composable
fun Wordmark(size: Number, modifier: Modifier = Modifier, onDark: Boolean = false, logo: Boolean = true) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (logo) CometLogo((size.toFloat() * 1.5f).u, tilt = -6f, modifier = Modifier.padding(end = (size.toFloat() * 0.25f).u))
        CText("COMET", size, color = if (onDark) OnBar else Ink, display = true)
        CText("TV", size, color = Red, display = true, modifier = Modifier.padding(start = (size.toFloat() * 0.18f).u))
    }
}

@Composable
fun Clock(size: Number, color: Color = Mist) {
    val time by produceState("") {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            value = fmt.format(Date())
            delay(15_000)
        }
    }
    CText(time, size, color = color)
}

private val headerItems = listOf(
    Dest.HOME to "HOME",
    Dest.LATEST to "LATEST",
    Dest.TOP to "TOP ANIME",
    Dest.SEARCH to "SEARCH",
    Dest.LIST to "MY LIST",
    Dest.SETTINGS to "SETTINGS",
)

/** The black bar across the top of every screen except Home. */
@Composable
fun CometHeader(current: String, onNavigate: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(88.u).background(Bar).padding(horizontal = 28.u),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.u),
    ) {
        Wordmark(40, onDark = true, modifier = Modifier.padding(end = 28.u))
        headerItems.forEach { (route, label) ->
            Chip(label, selected = route == current, onClick = { onNavigate(route) }, size = 24, onDark = true)
        }
        Chip("⚄ RANDOM!", selected = false, onClick = { onNavigate(Dest.RANDOM) }, size = 24, onDark = true, dashed = true)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Clock(22) }
    }
}

/** Standard screen frame: paper, header bar, content, and a one-line remote hint footer. */
@Composable
fun ScreenFrame(
    current: String,
    onNavigate: (String) -> Unit,
    hint: String,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 48.u)) {
            CometHeader(current, onNavigate, Modifier.padding(top = 40.u))
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            CText(hint, 18, color = Grey, weight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.u))
        }
    }
}

// ---- States -------------------------------------------------------------------------------

@Composable
fun LoadingView(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CText("LOADING…", 40, display = true)
    }
}

@Composable
fun ErrorView(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(message) { focus.requestFocusSafely() }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.u)) {
            CText("OOPS!", 64, display = true, color = Red)
            CText(message, 28, align = TextAlign.Center, modifier = Modifier.widthIn(max = 900.u))
            InkButton("TRY AGAIN", onRetry, primary = true, modifier = Modifier.focusRequester(focus))
        }
    }
}

@Composable
fun EmptyView(message: String, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CText(message, 30, color = Grey, align = TextAlign.Center, modifier = Modifier.widthIn(max = 1000.u))
    }
}

/** Heavy display text with a thick ink outline (the big rank numerals). */
@Composable
fun OutlinedDisplay(text: String, size: Number, fill: Color, modifier: Modifier = Modifier, strokeWidth: Number = 8) {
    val scale = LocalU.current
    val base = TextStyle(
        fontSize = (size.toFloat() * scale).sp,
        fontFamily = Display,
        lineHeight = (size.toFloat() * scale).sp,
    )
    val strokePx = with(androidx.compose.ui.platform.LocalDensity.current) { (strokeWidth.toFloat() * scale).dp.toPx() } * 2
    Box(modifier) {
        BasicText(
            text,
            style = base.copy(
                color = Ink,
                drawStyle = Stroke(width = strokePx, join = androidx.compose.ui.graphics.StrokeJoin.Round),
            ),
        )
        BasicText(text, style = base.copy(color = fill))
    }
}
