package np.edu.mrs.swetsandhya.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    private val preferences = FakePreferences()
    private val address = ServerAddress(preferences, "http://built.in:8000")

    @Test
    fun `accepted addresses become a base URL`() {
        val used = mapOf(
            "192.168.1.5" to "http://192.168.1.5:8000",
            " 192.168.1.5:8001/ " to "http://192.168.1.5:8001",
            "HTTP://192.168.1.5" to "http://192.168.1.5:8000",
            "localhost" to "http://localhost:8000",
            "Localhost" to "http://Localhost:8000",
            "laptop.local:8002" to "http://laptop.local:8002",
            "https://example.com" to "https://example.com",
        )

        for ((typed, url) in used) assertEquals(typed, url, ServerAddress.parse(typed))
    }

    @Test
    fun `anything else is refused`() {
        val refused = listOf(
            "192.168.1",
            "192.168.1.300",
            "192.168.1.5:0",
            "192.168.1.5:70000",
            "laptop",
            "192.168.1.5/api",
            "192.168 .1.5",
            "ftp://192.168.1.5",
            // Not in the table, but named in the rules above it.
            "192.168.1.5?a=b",
            "me@192.168.1.5",
            "192.168.1.5:",
            "http://",
            "",
        )

        for (typed in refused) assertNull(typed, ServerAddress.parse(typed))
    }

    @Test
    fun `a saved address is still there after a restart`() {
        assertTrue(address.save("192.168.1.5"))

        val restarted = ServerAddress(preferences, "http://built.in:8000")
        assertEquals("192.168.1.5", restarted.typed)
        assertEquals("http://192.168.1.5:8000", restarted.baseUrl)
    }

    @Test
    fun `a bad address changes nothing`() {
        address.save("192.168.1.5")

        assertFalse(address.save("laptop"))
        assertEquals("192.168.1.5", address.typed)
    }

    @Test
    fun `an empty address returns to the built-in one`() {
        assertEquals("http://built.in:8000", address.baseUrl)
        address.save("192.168.1.5")

        assertTrue(address.save(" "))
        assertEquals("", address.typed)
        assertEquals("http://built.in:8000", address.baseUrl)
    }
}
