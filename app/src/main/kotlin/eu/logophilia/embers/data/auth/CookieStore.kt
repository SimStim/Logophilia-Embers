package eu.logophilia.embers.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the post-login `Cookie` header for kdpreports.amazon.com. This is the
 * only credential the app keeps; the Amazon password is never touched.
 */
class CookieStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _connected = MutableStateFlow(load() != null)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    fun hasSession(): Boolean = load() != null

    fun save(header: String) {
        val trimmed = header.trim()
        if (trimmed.isEmpty()) return
        val encrypted = CookieCrypto.encrypt(trimmed)
        prefs.edit().putString(KEY, encrypted).apply()
        _connected.value = true
    }

    fun load(): String? =
        prefs.getString(KEY, null)
            ?.let(CookieCrypto::decrypt)
            ?.takeIf { it.isNotBlank() }

    fun clear() {
        prefs.edit().remove(KEY).apply()
        _connected.value = false
    }

    private companion object {
        const val PREFS = "embers_session"
        const val KEY = "cookie_header"
    }
}
