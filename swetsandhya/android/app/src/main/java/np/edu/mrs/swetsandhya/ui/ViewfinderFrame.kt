package np.edu.mrs.swetsandhya.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/** The least space between the window and the sides of the preview. */
val VIEWFINDER_INSET = 24.dp

/** Wider than tall: generic names are long single words across a box face. */
private const val ASPECT_RATIO = 1.45f
private const val MAX_HEIGHT_FRACTION = 0.6f

/** Extra kept on each side of the crop, as a share of the window. */
private const val CROP_MARGIN = 0.08f

/** The framing window centred in a preview of [size], [inset] from each side. */
fun viewfinderWindow(size: Size, inset: Float): Rect {
    val width = min(size.width - inset * 2, size.height * MAX_HEIGHT_FRACTION * ASPECT_RATIO)
    val height = width / ASPECT_RATIO
    return Rect(
        Offset((size.width - width) / 2, (size.height - height) / 2),
        Size(width, height),
    )
}

/**
 * The part of an upright [photo] that was inside the brackets of a [preview],
 * plus a margin so that text touching them is not cut. The preview shows the
 * centre of the photo, scaled to fill.
 */
fun viewfinderCrop(photo: Size, preview: Size, inset: Float): Rect? {
    if (photo.isEmpty() || preview.isEmpty()) return null
    var window = viewfinderWindow(preview, inset).size
    var shown = preview
    // With rotation locked, a phone held sideways takes a photo turned by a
    // quarter relative to the screen.
    if ((photo.width > photo.height) != (preview.width > preview.height)) {
        window = Size(window.height, window.width)
        shown = Size(preview.height, preview.width)
    }
    val scale = max(shown.width / photo.width, shown.height / photo.height)
    val width = min(photo.width, window.width * (1 + 2 * CROP_MARGIN) / scale)
    val height = min(photo.height, window.height * (1 + 2 * CROP_MARGIN) / scale)
    return Rect(
        Offset((photo.width - width) / 2, (photo.height - height) / 2),
        Size(width, height),
    )
}

private const val BREATH_MILLIS = 800

/** In for 800 ms and out again: 0 to 1 and back. */
internal fun breath(millis: Long): Float {
    val part = millis % (2 * BREATH_MILLIS) / BREATH_MILLIS.toFloat()
    return FastOutSlowInEasing.transform(if (part <= 1) part else 2 - part)
}

/**
 * Corner brackets that show where the name goes. Still while aiming, so nothing
 * competes with the label; while scanning they turn orange and breathe, which
 * says "working" without words.
 */
@Composable
fun ViewfinderFrame(isBusy: Boolean, modifier: Modifier = Modifier) {
    val color by animateColorAsState(
        if (isBusy) MaterialTheme.colorScheme.secondary else Color.White,
        label = "bracket colour",
    )
    val clock = rememberScanClock(isBusy)

    Canvas(modifier.fillMaxSize()) {
        val window = viewfinderWindow(size, VIEWFINDER_INSET.toPx())
            .deflate(12.dp.toPx() * breath(clock.value))
        val radius = 24.dp.toPx()
        // Leaves the brackets on the dimmed area, where white shows up even
        // around a white box.
        val gap = 7.dp.toPx()

        // Two shapes in one path, of which the inner one is left out.
        val dimmed = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(RoundRect(window.deflate(gap), CornerRadius(radius - gap)))
        }
        drawPath(dimmed, Color.Black.copy(alpha = 0.4f))

        val leg = 18.dp.toPx()
        val brackets = Path()

        /** One corner: a leg, the arc around it, and the other leg. */
        fun corner(x: Float, y: Float, dx: Int, dy: Int) {
            brackets.moveTo(x, y + dy * (radius + leg))
            brackets.lineTo(x, y + dy * radius)
            brackets.quadraticTo(x, y, x + dx * radius, y)
            brackets.lineTo(x + dx * (radius + leg), y)
        }
        corner(window.left, window.top, 1, 1)
        corner(window.right, window.top, -1, 1)
        corner(window.left, window.bottom, 1, -1)
        corner(window.right, window.bottom, -1, -1)
        drawPath(brackets, color, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
