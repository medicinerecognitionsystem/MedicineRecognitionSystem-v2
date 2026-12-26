package np.edu.mrs.swetsandhya.ui

import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

class ViewfinderTest {
    @Test
    fun `window is centred inside the preview and wider than tall, in any shape`() {
        for (screen in listOf(Size(390f, 844f), Size(844f, 390f), Size(800f, 1280f))) {
            val window = viewfinderWindow(screen, inset = 28f)

            assertTrue("$screen", window.left >= 28f && window.right <= screen.width - 28f)
            assertTrue("$screen", window.top > 0f && window.bottom < screen.height)
            assertTrue("$screen", window.width > window.height)
            assertEquals(screen.height / 2, window.center.y, 0.01f)
        }
    }

    @Test
    fun `window spans a portrait phone between the insets`() {
        assertEquals(334f, viewfinderWindow(Size(390f, 844f), inset = 28f).width, 0.01f)
    }

    // A 400 x 600 preview has a 352 x 242.76 window with an inset of 24.
    private val preview = Size(400f, 600f)

    @Test
    fun `crop is the window plus a margin, in photo pixels`() {
        val crop = viewfinderCrop(Size(2000f, 3000f), preview, inset = 24f)!!

        assertEquals(min(2000f, 352f * 5 * 1.16f), crop.width, 0.1f)
        assertEquals(352f / 1.45f * 5 * 1.16f, crop.height, 0.1f)
        assertEquals(1000f, crop.center.x, 0.1f)
        assertEquals(1500f, crop.center.y, 0.1f)
    }

    @Test
    fun `crop allows for the sides of the photo the preview does not show`() {
        // Only the middle 2000 of 2400 are on screen, at the same scale.
        val crop = viewfinderCrop(Size(2400f, 3000f), preview, inset = 24f)!!

        assertEquals(352f * 5 * 1.16f, crop.width, 0.1f)
        assertEquals(1200f, crop.center.x, 0.1f)
    }

    @Test
    fun `crop turns with a photo taken sideways`() {
        val crop = viewfinderCrop(Size(3000f, 2000f), preview, inset = 24f)!!

        assertEquals(352f / 1.45f * 5 * 1.16f, crop.width, 0.1f)
        assertEquals(min(2000f, 352f * 5 * 1.16f), crop.height, 0.1f)
        assertEquals(1500f, crop.center.x, 0.1f)
    }

    @Test
    fun `crop stays inside the photo, and there is none without a preview`() {
        val crop = viewfinderCrop(Size(2000f, 3000f), preview, inset = 0f)!!

        assertEquals(0f, crop.left, 0.1f)
        assertEquals(2000f, crop.width, 0.1f)
        assertNull(viewfinderCrop(Size(2000f, 3000f), Size.Zero, inset = 24f))
    }

    @Test
    fun `the brackets breathe in and out again`() {
        assertEquals(0f, breath(0), 0.001f)
        assertEquals(1f, breath(800), 0.001f)
        assertEquals(breath(300), breath(1_300), 0.001f)
        assertEquals(0f, breath(1_600), 0.001f)
    }
}
