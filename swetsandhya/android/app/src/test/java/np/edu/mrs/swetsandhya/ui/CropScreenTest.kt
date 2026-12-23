package np.edu.mrs.swetsandhya.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CropScreenTest {
    private val bounds = Rect(0f, 0f, 400f, 600f)
    private val box = Rect(100f, 100f, 300f, 300f)

    @Test
    fun `a finger catches a corner, a side, the box or nothing`() {
        assertEquals(Grip(left = true, top = true), box.gripAt(Offset(90f, 110f), 20f))
        assertEquals(Grip(right = true), box.gripAt(Offset(305f, 200f), 20f))
        assertEquals(Grip(), box.gripAt(Offset(200f, 200f), 20f))
        assertNull(box.gripAt(Offset(350f, 200f), 20f))
    }

    @Test
    fun `in a small box the nearer side is caught`() {
        val small = Rect(100f, 100f, 120f, 120f)

        assertEquals(Grip(right = true, bottom = true), small.gripAt(Offset(118f, 118f), 30f))
    }

    @Test
    fun `dragging a corner moves its two sides, no further than the photo`() {
        val corner = Grip(right = true, bottom = true)

        assertEquals(Rect(100f, 100f, 350f, 280f), box.dragged(corner, Offset(50f, -20f), bounds, 50f))
        assertEquals(Rect(100f, 100f, 400f, 600f), box.dragged(corner, Offset(999f, 999f), bounds, 50f))
        assertEquals(Rect(100f, 100f, 150f, 150f), box.dragged(corner, Offset(-999f, -999f), bounds, 50f))
    }

    @Test
    fun `dragging the box keeps its size`() {
        assertEquals(Rect(200f, 0f, 400f, 200f), box.dragged(Grip(), Offset(999f, -999f), bounds, 50f))
    }

    @Test
    fun `a photo is shown whole and centred`() {
        assertEquals(Rect(0f, 150f, 400f, 450f), fitted(Size(800f, 600f), Size(400f, 600f)))
    }
}
