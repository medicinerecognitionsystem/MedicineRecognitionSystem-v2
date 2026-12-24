package np.edu.mrs.swetsandhya.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject

/**
 * A scan that did not produce a result.
 *
 * [message] is a few words for the person holding the phone, never what the HTTP
 * layer called it.
 */
class ScanException(
    override val message: String,
    val statusCode: Int? = null,
    /** Whether sending the same photo again could plausibly work. */
    val isRetryable: Boolean = true,
    /** The photo was read, but no medicine was recognised in it. */
    val foundNothing: Boolean = false,
) : Exception(message) {
    /** The photo was read, but it does not say which medicine it is. */
    val isUnresolved: Boolean get() = foundNothing || statusCode == 409
}

/** Talks to the Medicine Recognition System FastAPI backend. */
class MedicineApi(
    /** Root of the backend, without a trailing slash. */
    private val baseUrl: String,
    private val connectTimeoutMillis: Int = 10_000,
    // The first scan loads the OCR model, which is slow.
    private val readTimeoutMillis: Int = 45_000,
) {
    /**
     * Uploads one photo and returns the medicines recognised in it. Blocking:
     * call it off the main thread.
     *
     * @throws ScanException for every failure.
     */
    fun identify(photo: Photo): ScanResult {
        val connection = URL("$baseUrl/api/upload").openConnection() as HttpURLConnection
        try {
            return handle(send(connection, photo))
        } finally {
            connection.disconnect()
        }
    }

    /** Whether anything answers at the address. Blocking, like [identify]. */
    fun isReachable(): Boolean = try {
        val connection = URL("$baseUrl/").openConnection() as HttpURLConnection
        connection.connectTimeout = 4_000
        connection.readTimeout = 8_000
        // A redirect is an answer too.
        connection.instanceFollowRedirects = false
        try {
            // -1 if the answer is not HTTP.
            connection.responseCode > 0
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        false
    }

    private class Response(val status: Int, val body: String)

    private fun send(connection: HttpURLConnection, photo: Photo): Response {
        val boundary = "mrs-${UUID.randomUUID()}"
        val head = "--$boundary\r\n" +
            "Content-Disposition: form-data; name=\"photo\"; filename=\"${photo.fileName}\"\r\n" +
            "Content-Type: ${photo.format.mimeType}\r\n\r\n"
        val tail = "\r\n--$boundary--\r\n"

        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMillis
        connection.readTimeout = readTimeoutMillis
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.setRequestProperty("Accept", "application/json")
        connection.setFixedLengthStreamingMode(head.length + photo.bytes.size + tail.length)

        try {
            connection.connect()
        } catch (_: IOException) {
            throw ScanException(
                "Can't reach the server",
            )
        }

        try {
            connection.outputStream.use { stream ->
                stream.write(head.toByteArray())
                stream.write(photo.bytes)
                stream.write(tail.toByteArray())
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            return Response(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
        } catch (_: SocketTimeoutException) {
            throw ScanException("The server took too long")
        } catch (_: IOException) {
            throw ScanException("The connection dropped")
        }
    }

    private fun handle(response: Response): ScanResult {
        if (response.status != 200) {
            throw ScanException(
                messageFor(response),
                statusCode = response.status,
                // A rejected photo needs a different photo, not a repeat.
                isRetryable = response.status >= 500,
                foundNothing = response.status == 422,
            )
        }

        val result = ScanResult.fromJson(decode(response.body))
        if (result.isEmpty) {
            throw ScanException(
                NOTHING_FOUND,
                statusCode = 200,
                isRetryable = false,
                foundNothing = true,
            )
        }
        return result
    }

    private fun messageFor(response: Response): String = when (response.status) {
        415 -> "Use a JPEG or PNG photo"
        422 -> NOTHING_FOUND
        406, 500 -> "Couldn't read the photo. Try again"
        else -> {
            val body = decode(response.body)
            val detail = (body.opt("error") ?: body.opt("detail")) as? String
            if (detail.isNullOrEmpty()) {
                "Something went wrong (${response.status})"
            } else {
                detail
            }
        }
    }

    private fun decode(body: String): JSONObject = try {
        JSONObject(body)
    } catch (_: JSONException) {
        JSONObject()
    }

    private companion object {
        const val NOTHING_FOUND = "No medicine found. Move closer"
    }
}
