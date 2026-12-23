package np.edu.mrs.swetsandhya.data

import kotlin.math.abs
import kotlin.math.max

/** Why a photo is not worth sending, and what to do about it. */
enum class PhotoFlaw(val advice: String) {
    DARK("Too dark. Add more light"),
    BLURRY("Too blurry. Hold steady"),
    NO_TEXT("No text found. Move closer"),
}

/** Brightness values of a photo, 0 to 255, row by row. */
class Luma(val values: IntArray, val width: Int, val height: Int)

/** The brightest parts of a readable photo are at least this bright. */
private const val DARKEST = 40

/** Edge strength against contrast. Every readable test photo had 0.19 or more. */
private const val BLURRIEST = 0.08

/** Keeps an evenly coloured photo from counting as sharp because of its noise. */
private const val LEAST_CONTRAST = 20

/**
 * The flaw that shows in brightness alone, or null. The limits come from the
 * photos in `dataset/`, so they hold for photos of [Photo.LUMA_EDGE] pixels.
 */
fun Luma.flaw(): PhotoFlaw? {
    if (width < 3 || height < 3) return null
    val bright = percentile(values, 95)
    if (bright < DARKEST) return PhotoFlaw.DARK

    val edges = IntArray((width - 2) * (height - 2))
    var next = 0
    for (y in 1 until height - 1) {
        for (x in 1 until width - 1) {
            val at = y * width + x
            edges[next++] = abs(
                4 * values[at] - values[at - 1] - values[at + 1] -
                    values[at - width] - values[at + width],
            )
        }
    }
    val contrast = max(bright - percentile(values, 5), LEAST_CONTRAST)
    val sharpness = percentile(edges, 99).toDouble() / contrast
    return if (sharpness < BLURRIEST) PhotoFlaw.BLURRY else null
}

/** The value that [percent] of [values] do not exceed. Values run from 0 to 1020. */
private fun percentile(values: IntArray, percent: Int): Int {
    val counts = IntArray(1021)
    for (value in values) counts[value]++
    val wanted = (values.size.toLong() * percent + 99) / 100
    var seen = 0L
    for (value in counts.indices) {
        seen += counts[value]
        if (seen >= wanted) return value
    }
    return counts.lastIndex
}
