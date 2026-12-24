package np.edu.mrs.swetsandhya.data

import android.content.SharedPreferences

/** Preferences in memory, with only what [ServerAddress] uses. */
class FakePreferences : SharedPreferences, SharedPreferences.Editor {
    private val values = mutableMapOf<String, String?>()

    override fun getString(key: String, defValue: String?) = values[key] ?: defValue
    override fun edit() = this
    override fun putString(key: String, value: String?) = apply { values[key] = value }
    override fun apply() = Unit
    override fun commit() = true

    override fun getAll() = values
    override fun contains(key: String) = key in values
    override fun getStringSet(key: String, defValues: Set<String>?) = unused()
    override fun getInt(key: String, defValue: Int) = unused()
    override fun getLong(key: String, defValue: Long) = unused()
    override fun getFloat(key: String, defValue: Float) = unused()
    override fun getBoolean(key: String, defValue: Boolean) = unused()
    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = unused()
    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = unused()
    override fun putStringSet(key: String, values: Set<String>?) = unused()
    override fun putInt(key: String, value: Int) = unused()
    override fun putLong(key: String, value: Long) = unused()
    override fun putFloat(key: String, value: Float) = unused()
    override fun putBoolean(key: String, value: Boolean) = unused()
    override fun remove(key: String) = unused()
    override fun clear() = unused()

    private fun unused(): Nothing = throw UnsupportedOperationException()
}
