package np.edu.mrs.swetsandhya.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import np.edu.mrs.swetsandhya.BuildConfig

/** Where the backend is. The typed address is kept after the app is closed. */
class ServerAddress(
    private val preferences: SharedPreferences,
    private val builtIn: String = BuildConfig.MRS_BASE_URL,
) {
    constructor(context: Context) :
        this(context.getSharedPreferences("server", Context.MODE_PRIVATE))

    /** What was typed last, or empty for the built-in address. */
    val typed: String get() = preferences.getString(KEY, null).orEmpty()

    /** Root of the backend, without a trailing slash. */
    val baseUrl: String get() = parse(typed) ?: builtIn

    /** Keeps [text], where empty means the built-in address. False if it is not an address. */
    fun save(text: String): Boolean {
        val address = text.trim()
        if (address.isNotEmpty() && parse(address) == null) return false
        preferences.edit { putString(KEY, address) }
        return true
    }

    companion object {
        private const val KEY = "address"
        private const val HTTP_PORT = 8000
        private val ADDRESS = Regex("(?:([A-Za-z]+)://)?([A-Za-z0-9.-]+)(?::([0-9]{1,5}))?/*")

        /** The base URL for a typed address, or null if it is not one. */
        fun parse(text: String): String? {
            val parts = ADDRESS.matchEntire(text.trim())?.groupValues ?: return null
            val scheme = parts[1].lowercase().ifEmpty { "http" }
            val host = parts[2]
            if (scheme != "http" && scheme != "https") return null
            if (!isHost(host)) return null

            if (parts[3].isEmpty()) {
                return if (scheme == "http") "http://$host:$HTTP_PORT" else "https://$host"
            }
            val port = parts[3].toInt()
            return if (port in 1..65535) "$scheme://$host:$port" else null
        }

        private fun isHost(host: String): Boolean {
            if (host.any { it != '.' && it !in '0'..'9' }) {
                return host.equals("localhost", ignoreCase = true) || '.' in host
            }
            val numbers = host.split('.')
            return numbers.size == 4 && numbers.all { it.toIntOrNull() in 0..255 }
        }
    }
}
