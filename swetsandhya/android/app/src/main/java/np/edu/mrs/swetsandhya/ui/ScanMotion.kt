package np.edu.mrs.swetsandhya.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

/** Between two pictures of a movement, so 25 a second. */
private const val FRAME_MILLIS = 40L

/**
 * Milliseconds since [isRunning] began, for movements while a scan runs. Compose's
 * own endless animations draw as often as the screen can, 90 times a second on
 * some phones, and took much of the processor. Read it only while
 * drawing: then nothing is composed again.
 */
@Composable
fun rememberScanClock(isRunning: Boolean): State<Long> = produceState(0L, isRunning) {
    value = 0
    if (!isRunning) return@produceState
    val start = SystemClock.uptimeMillis()
    while (true) {
        delay(FRAME_MILLIS)
        value = SystemClock.uptimeMillis() - start
    }
}
