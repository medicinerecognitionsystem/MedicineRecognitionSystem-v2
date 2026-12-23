package np.edu.mrs.swetsandhya.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PhotoTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private val jpeg = bytes(0xFF, 0xD8, 0xFF, 0xE0)
    private val png = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0)
    private val webp = "RIFF0000WEBP".toByteArray()

    @Test
    fun `recognises what the backend accepts`() {
        assertEquals(ImageFormat.JPEG, ImageFormat.of(jpeg))
        assertEquals(ImageFormat.PNG, ImageFormat.of(png))
        assertEquals(ImageFormat.WEBP, ImageFormat.of(webp))
    }

    @Test
    fun `anything else is unrecognised`() {
        assertNull(ImageFormat.of(ByteArray(0)))
        assertNull(ImageFormat.of("RIFF0000WAVE".toByteArray()))
        assertNull(ImageFormat.of("0000ftypheic".toByteArray()))
    }

    @Test
    fun `accepted photos are not re-encoded and are named by their contents`() {
        val photo = Photo.from(png)

        assertSame(png, photo.bytes)
        assertEquals("photo.png", photo.fileName)
    }
}
