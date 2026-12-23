package np.edu.mrs.swetsandhya.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import np.edu.mrs.swetsandhya.R

/** The whole photo, as shares of its width and height. */
val WHOLE = Rect(0f, 0f, 1f, 1f)

/** The sides of the crop box a finger holds. None of them: the box itself. */
data class Grip(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false,
) {
    val isWholeBox get() = !(left || top || right || bottom)
}

/** What a finger at [point] holds, if anything. Sides can be caught from [reach] away. */
fun Rect.gripAt(point: Offset, reach: Float): Grip? {
    if (!inflate(reach).contains(point)) return null
    // In a small box a finger can be near both sides: the nearer one it is.
    val isLeft = abs(point.x - left) <= abs(point.x - right)
    val isTop = abs(point.y - top) <= abs(point.y - bottom)
    return Grip(
        left = isLeft && abs(point.x - left) <= reach,
        top = isTop && abs(point.y - top) <= reach,
        right = !isLeft && abs(point.x - right) <= reach,
        bottom = !isTop && abs(point.y - bottom) <= reach,
    )
}

/** The box after dragging [grip] by [by]. It stays in [bounds] and at least [least] wide and high. */
fun Rect.dragged(grip: Grip, by: Offset, bounds: Rect, least: Float): Rect {
    if (grip.isWholeBox) {
        return translate(
            by.x.coerceIn(bounds.left - left, bounds.right - right),
            by.y.coerceIn(bounds.top - top, bounds.bottom - bottom),
        )
    }
    val wide = min(least, width)
    val high = min(least, height)
    return Rect(
        left = if (grip.left) (left + by.x).coerceIn(bounds.left, right - wide) else left,
        top = if (grip.top) (top + by.y).coerceIn(bounds.top, bottom - high) else top,
        right = if (grip.right) (right + by.x).coerceIn(left + wide, bounds.right) else right,
        bottom = if (grip.bottom) (bottom + by.y).coerceIn(top + high, bounds.bottom) else bottom,
    )
}

/** Where a picture of size [picture] goes when it is shown whole and centred in [space]. */
fun fitted(picture: Size, space: Size): Rect {
    val scale = min(space.width / picture.width, space.height / picture.height)
    val size = Size(picture.width * scale, picture.height * scale)
    return Rect(Offset((space.width - size.width) / 2, (space.height - size.height) / 2), size)
}

/** Lets someone choose the part of a gallery photo to scan. Starts with all of it. */
@Composable
fun CropScreen(photo: ImageBitmap, onScan: (Rect) -> Unit, onCancel: () -> Unit) {
    var part by remember(photo) { mutableStateOf(WHOLE) }
    BackHandler(onBack = onCancel)

    Column(
        modifier = Modifier.fillMaxSize().background(Dusk).safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Frame the medicine name",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(20.dp),
        )
        Cropper(photo, part, onChange = { part = it }, Modifier.weight(1f).fillMaxWidth())
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            Arrangement.spacedBy(4.dp),
            Alignment.CenterHorizontally,
        ) {
            PrimaryButton("Scan", R.drawable.ic_scan, onClick = { onScan(part) })
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun Cropper(
    photo: ImageBitmap,
    part: Rect,
    onChange: (Rect) -> Unit,
    modifier: Modifier,
) = BoxWithConstraints(modifier.background(Color.Black)) {
    val density = LocalDensity.current
    // Room for a finger beside a box that spans the photo.
    val margin = with(density) { 24.dp.toPx() }
    val reach = with(density) { 28.dp.toPx() }
    val least = with(density) { 56.dp.toPx() }
    val space = Size(constraints.maxWidth - 2 * margin, constraints.maxHeight - 2 * margin)
    val shown = remember(photo, space) {
        fitted(Size(photo.width.toFloat(), photo.height.toFloat()), space)
            .translate(margin, margin)
    }
    val box = Rect(
        shown.left + part.left * shown.width,
        shown.top + part.top * shown.height,
        shown.left + part.right * shown.width,
        shown.top + part.bottom * shown.height,
    )
    // The gesture outlives a recomposition, so it must not keep the first box.
    val current = remember { mutableStateOf(box) }.apply { value = box }

    Canvas(
        Modifier
            .fillMaxSize()
            .systemGestureExclusion()
            .semantics { contentDescription = "Your photo. Drag the box to choose a part" }
            .pointerInput(shown) {
                // Not detectDragGestures: it reports a drag only once the finger has
                // moved, and a quick one has left the side it caught by then.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = current.value
                    val grip = start.gripAt(down.position, reach) ?: return@awaitEachGesture
                    drag(down.id) { change ->
                        val new = start.dragged(grip, change.position - down.position, shown, least)
                        change.consume()
                        onChange(
                            Rect(
                                (new.left - shown.left) / shown.width,
                                (new.top - shown.top) / shown.height,
                                (new.right - shown.left) / shown.width,
                                (new.bottom - shown.top) / shown.height,
                            ),
                        )
                    }
                }
            },
    ) {
        drawImage(
            photo,
            dstOffset = IntOffset(shown.left.roundToInt(), shown.top.roundToInt()),
            dstSize = IntSize(shown.width.roundToInt(), shown.height.roundToInt()),
        )
        shade(shown, box)
        drawRect(Color.White, box.topLeft, box.size, style = Stroke(1.5.dp.toPx()))
        corners(box)
    }
}

/** Dims what will not be sent. */
private fun DrawScope.shade(shown: Rect, box: Rect) {
    val dim = Color.Black.copy(alpha = 0.6f)
    fun strip(left: Float, top: Float, right: Float, bottom: Float) =
        drawRect(dim, Offset(left, top), Size(right - left, bottom - top))
    strip(shown.left, shown.top, shown.right, box.top)
    strip(shown.left, box.bottom, shown.right, shown.bottom)
    strip(shown.left, box.top, box.left, box.bottom)
    strip(box.right, box.top, shown.right, box.bottom)
}

private fun DrawScope.corners(box: Rect) {
    val leg = 22.dp.toPx()
    fun corner(at: Offset, dx: Int, dy: Int) {
        for (end in listOf(Offset(at.x + dx * leg, at.y), Offset(at.x, at.y + dy * leg))) {
            drawLine(Color(0xFFF26A0F), at, end, 5.dp.toPx(), StrokeCap.Round)
        }
    }
    corner(box.topLeft, 1, 1)
    corner(box.topRight, -1, 1)
    corner(box.bottomLeft, 1, -1)
    corner(box.bottomRight, -1, -1)
}
