package np.edu.mrs.swetsandhya.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoFlawTest {
    private fun photo(value: (x: Int, y: Int) -> Int) =
        Luma(IntArray(100 * 80) { value(it % 100, it / 100) }, 100, 80)

    @Test
    fun `sharp edges pass, also on a dark background`() {
        assertNull(photo { x, _ -> if (x / 5 % 2 == 0) 230 else 20 }.flaw())
        // A strip lit up on a black table: dark on average, but readable.
        assertNull(photo { x, _ -> if (x < 85) 3 else if (x % 4 < 2) 90 else 10 }.flaw())
    }

    @Test
    fun `an even, dark photo is dark before it is anything else`() {
        assertEquals(PhotoFlaw.DARK, photo { x, _ -> if (x / 5 % 2 == 0) 30 else 5 }.flaw())
    }

    @Test
    fun `slow changes and blank photos are blurry`() {
        assertEquals(PhotoFlaw.BLURRY, photo { x, _ -> x * 2 }.flaw())
        assertEquals(PhotoFlaw.BLURRY, photo { _, _ -> 200 }.flaw())
    }

    @Test
    fun `a photo too small to judge passes`() {
        assertNull(Luma(IntArray(4), 2, 2).flaw())
    }
}
