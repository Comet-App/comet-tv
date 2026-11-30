package tv.aniwaves.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import tv.aniwaves.app.ui.theme.Ink
import tv.aniwaves.app.ui.theme.Paper
import tv.aniwaves.app.ui.theme.Red
import tv.aniwaves.app.ui.theme.u

// Geometry from the "Comet TV logo" artboard, in a 100 x 100 space.
private class SpeedLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val w: Float)

private val speedLines = listOf(
    SpeedLine(31.8f, 34.2f, 81.3f, -15.3f, 1.2f), SpeedLine(41.0f, 33.5f, 104.7f, -30.1f, 2.4f),
    SpeedLine(49.0f, 35.4f, 91.4f, -7.0f, 1.4f), SpeedLine(54.5f, 38.4f, 121.7f, -28.8f, 3.2f),
    SpeedLine(59.7f, 43.1f, 116.3f, -13.5f, 1.6f), SpeedLine(63.7f, 49.0f, 134.4f, -21.7f, 2.8f),
    SpeedLine(65.9f, 55.3f, 115.4f, 5.8f, 1.2f), SpeedLine(66.5f, 63.2f, 126.6f, 3.1f, 2.2f),
    SpeedLine(65.2f, 70.2f, 107.6f, 27.7f, 1.0f),
)

private val craters = listOf(
    Triple(28f, 44f, 6.5f), Triple(45f, 50f, 4.5f), Triple(25f, 70f, 5f), Triple(42f, 75f, 6.5f), Triple(50f, 37f, 3.2f),
)

private fun Path.sparkle(vararg p: Float) {
    moveTo(p[0], p[1])
    for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
    close()
}

private fun DrawScope.fineDots(cx: Float, cy: Float, r: Float, k: Float, ink: Color, step: Int = 3, dot: Float = 0.7f, alpha: Float = 1f) {
    var gy = -step
    while (gy < 100 + step) {
        var gx = -step
        while (gx < 100 + step) {
            val x = gx + step / 2f
            val y = gy + step / 2f
            if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r) {
                drawCircle(ink.copy(alpha = alpha), dot * k, Offset(x * k, y * k))
            }
            gx += step
        }
        gy += step
    }
}

/** The Comet TV mark: a manga comet in an inked rounded square. [tilt] is in degrees. */
@Composable
fun CometLogo(size: Dp, modifier: Modifier = Modifier, tilt: Float = 0f) {
    val Ink = Ink
    val Paper = Paper
    val Red = Red
    Canvas(modifier.size(size)) {
        val k = this.size.width / 100f
        rotate(tilt) {
            val shape = Path().apply {
                addRoundRect(RoundRect(0f, 0f, 100f * k, 100f * k, CornerRadius(22f * k)))
            }
            clipPath(shape) {
                drawRect(Paper)
                // halftone wedge, bottom left
                var gy = 0
                while (gy < 100) {
                    var gx = 0
                    while (gx < 100) {
                        val cx = gx + 2f
                        val cy = gy + 2f
                        if (cy >= 48 + cx && cx < 52) drawCircle(Ink.copy(alpha = 0.55f), 1.05f * k, Offset(cx * k, cy * k))
                        gx += 4
                    }
                    gy += 4
                }
                // speed lines
                speedLines.forEach { l ->
                    drawLine(Ink, Offset(l.x1 * k, l.y1 * k), Offset(l.x2 * k, l.y2 * k), strokeWidth = l.w * k, cap = StrokeCap.Round)
                }
                // ball
                val ball = Offset(40f * k, 60f * k)
                drawCircle(Red, 28f * k, ball)
                val ballPath = Path().apply { addOval(androidx.compose.ui.geometry.Rect(ball, 28f * k)) }
                clipPath(ballPath) {
                    fineDots(61f, 45f, 16f, k, Ink, alpha = 0.5f)
                    drawCircle(Paper, 28f * k, Offset(33.5f * k, 60f * k))
                    drawCircle(Ink, 28f * k, Offset(33.5f * k, 60f * k), style = Stroke(2.5f * k))
                    craters.forEach { (cx, cy, r) ->
                        drawCircle(Paper, r * k, Offset(cx * k, cy * k))
                        fineDots(cx, cy, r - 0.8f, k, Ink)
                        drawCircle(Ink, r * k, Offset(cx * k, cy * k), style = Stroke(1.6f * k))
                    }
                }
                drawCircle(Ink, 28f * k, ball, style = Stroke(3.5f * k))
                // sparkles
                val ink = Path().apply { sparkle(14f, 14f, 16f, 20f, 22f, 22f, 16f, 24f, 14f, 30f, 12f, 24f, 6f, 22f, 12f, 20f) }
                val red = Path().apply { sparkle(82f, 80f, 83f, 84f, 87f, 85f, 83f, 86f, 82f, 90f, 81f, 86f, 77f, 85f, 81f, 84f) }
                scaleTo(k) { drawPath(ink, Ink) }
                scaleTo(k) {
                    drawPath(red, Red)
                    drawPath(red, Ink, style = Stroke(0.8f, join = StrokeJoin.Round))
                }
            }
            // ink ring (5% border, 22% radius)
            val ring = 5f * k
            drawRoundRect(
                Ink, Offset(ring / 2, ring / 2), Size(100f * k - ring, 100f * k - ring),
                CornerRadius(22f * k - ring / 2), style = Stroke(ring),
            )
        }
    }
}

/** Draws in the logo's 100-unit space. */
private inline fun DrawScope.scaleTo(k: Float, crossinline block: DrawScope.() -> Unit) {
    scale(k, k, pivot = Offset.Zero) { block() }
}
