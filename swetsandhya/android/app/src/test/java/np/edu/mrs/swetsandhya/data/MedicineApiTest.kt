package np.edu.mrs.swetsandhya.data

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the client against a real socket that gives one canned answer. */
class MedicineApiTest {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val baseUrl = "http://127.0.0.1:${server.localPort}"
    private val photo =
        Photo(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1), ImageFormat.JPEG)

    @Volatile
    private var requestHead = ""

    @Volatile
    private var requestBody = ByteArray(0)

    @After
    fun closeServer() = server.close()

    private fun answer(status: Int, body: String) = serve { socket ->
        val payload = body.toByteArray()
        socket.getOutputStream().run {
            write(
                "HTTP/1.1 $status X\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                    .toByteArray(),
            )
            write(payload)
            flush()
        }
    }

    private fun serve(respond: (Socket) -> Unit) = thread(isDaemon = true) {
        server.accept().use { socket ->
            val input = socket.getInputStream()
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
            requestHead = head.toString()
            val length = Regex("(?i)content-length: (\\d+)").find(head)?.run { groupValues[1].toInt() } ?: 0
            requestBody = input.readNBytes(length)
            respond(socket)
        }
    }

    private fun failure(status: Int, body: String): ScanException {
        answer(status, body)
        return assertThrows(ScanException::class.java) { MedicineApi(baseUrl).identify(photo) }
    }

    @Test
    fun `uploads the photo as multipart and parses the answer`() {
        val worker = answer(
            200,
            """{"genericName": "Ibuprofen", "purpose": ["Pain"], "do_not_use": ["Ulcers"]}""",
        )

        val result = MedicineApi(baseUrl).identify(photo)
        worker.join(5_000)

        assertEquals(listOf(Medicine("Ibuprofen", "Pain", "Ulcers")), result.medicines)
        assertTrue(requestHead.startsWith("POST /api/upload "))
        val boundary = Regex("boundary=(\\S+)").find(requestHead)!!.groupValues[1]
        val expected = "--$boundary\r\n" +
            "Content-Disposition: form-data; name=\"photo\"; filename=\"photo.jpg\"\r\n" +
            "Content-Type: image/jpeg\r\n\r\n"
        assertArrayEquals(
            expected.toByteArray() + photo.bytes + "\r\n--$boundary--\r\n".toByteArray(),
            requestBody,
        )
    }

    @Test
    fun `422 asks for a better photo and is not retryable`() {
        val error = failure(422, """{"error": "none"}""")

        assertEquals(422, error.statusCode)
        assertTrue(error.foundNothing)
        assertTrue(error.message.contains("No medicine found"))
        assertFalse(error.isRetryable)
    }

    @Test
    fun `415 names the formats that work`() =
        assertTrue(failure(415, """{"error": "bad"}""").message.contains("JPEG"))

    @Test
    fun `500 is retryable`() = assertTrue(failure(500, "{}").isRetryable)

    @Test
    fun `other statuses show the server's explanation`() {
        assertEquals("Too large", failure(413, """{"error": "Too large"}""").message)
    }

    @Test
    fun `an unexplained status is still reported`() =
        assertTrue(failure(418, "not json").message.contains("418"))

    @Test
    fun `200 without medicines, or without JSON, is a failed scan`() {
        val error = failure(200, "this is not json")

        assertTrue(error.message.contains("No medicine found"))
        assertFalse(error.isRetryable)
    }

    @Test
    fun `a refused connection says the server cannot be reached`() {
        server.close()

        val error = assertThrows(ScanException::class.java) { MedicineApi(baseUrl).identify(photo) }

        assertTrue(error.message.contains("Can't reach the server"))
    }

    @Test
    fun `a silent server times out`() {
        serve { Thread.sleep(2_000) }

        val error = assertThrows(ScanException::class.java) {
            MedicineApi(baseUrl, readTimeoutMillis = 200).identify(photo)
        }

        assertTrue(error.message.contains("too long"))
    }

    @Test
    fun `any answer means the server is reachable`() {
        val worker = answer(404, "{}")

        assertTrue(MedicineApi(baseUrl).isReachable())
        worker.join(5_000)
        assertTrue(requestHead.startsWith("GET / "))
    }

    @Test
    fun `a refused connection is not reachable`() {
        server.close()

        assertFalse(MedicineApi(baseUrl).isReachable())
    }
}
