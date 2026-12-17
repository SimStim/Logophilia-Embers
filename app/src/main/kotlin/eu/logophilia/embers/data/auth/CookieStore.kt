package eu.logophilia.embers.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import org.json.JSONObject

/**
 * Holds the post-login `Cookie` headers for the Amazon hosts. This is the only
 * credential the app keeps; the Amazon password is never touched.
 *
 * The headers are stored per host rather than as one flat string. Amazon uses
 * the same `.amazon.com` cookies across KDP and Author Central, but each host
 * also sets its own bookkeeping cookies; merging everything by name meant a
 * response from one host could overwrite the other host's session cookies.
 */
class CookieStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val headers: MutableMap<String, String> = loadHeaders()

    private val _connected = MutableStateFlow(hasSession())
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    /**
     * True after Amazon has explicitly rejected the stored session. Persisted
     * so a process restart does not briefly show a false "Connected"; a
     * successful validation or sync clears it.
     */
    private val _needsReconnect =
        MutableStateFlow(prefs.getBoolean(KEY_NEEDS_RECONNECT, false))
    val needsReconnect: StateFlow<Boolean> = _needsReconnect.asStateFlow()

    /** The same check the WebView uses: an auth token plus the session id. */
    @Synchronized
    fun hasSession(): Boolean {
        val kdp = headerFor(KDP_HOST) ?: return false
        val authenticated = kdp.contains("at-main=") || kdp.contains("sess-at-main=")
        return authenticated && kdp.contains("session-id=")
    }

    /** The cookie header to send to [host], falling back to a parent domain. */
    @Synchronized
    fun headerFor(host: String): String? {
        val key = host.lowercase()
        headers[key]?.let { return it }

        // A response may have been stored for `.amazon.com`; use it for any
        // Amazon subdomain that has no header of its own.
        var candidate = key
        while (true) {
            val dot = candidate.indexOf('.')
            if (dot < 0) break
            candidate = candidate.substring(dot + 1)
            headers[".$candidate"]?.let { return it }
        }
        return null
    }

    /** The header stored for exactly [host], without parent-domain fallback. */
    @Synchronized
    fun exactHeaderFor(host: String): String? = headers[host.lowercase()]

    /** Stores the headers captured from the WebView after sign-in. */
    @Synchronized
    fun saveLogin(headersByHost: Map<String, String>) {
        var changed = false
        for ((host, header) in headersByHost) {
            val key = host.lowercase()
            val clean = header.trim()
            if (key.isBlank() || clean.isEmpty()) continue
            headers[key] = clean
            changed = true
            SessionTrace.log("login host=$key names=${SessionTrace.names(clean)}")
        }
        if (changed) persist()
        _connected.value = hasSession()
        // A new capture supersedes the previous failure; the post-capture probe
        // sets the flag again if Amazon still rejects it.
        setNeedsReconnect(false)
    }

    /**
     * Merges `Set-Cookie` from an authenticated response into that host's
     * header. Callers must not call this for sign-in or challenge pages.
     */
    @Synchronized
    fun saveFromResponse(url: HttpUrl, setCookies: List<String>) {
        if (setCookies.isEmpty()) return
        val key = url.host.lowercase()
        val current = headers[key] ?: headers[".amazon.com"] ?: return
        val merged = mergeCookieHeader(current, setCookies)
        if (merged == current) return

        headers[key] = merged
        persist()
        _connected.value = hasSession()

        SessionTrace.log(
            "cookies host=$key changed=${changedCookieNames(current, merged)} " +
                "names=${SessionTrace.names(merged)}",
        )
    }

    /** Amazon accepted the stored session. */
    @Synchronized
    fun markValidated() {
        setNeedsReconnect(false)
    }

    /** Amazon explicitly rejected the stored session; keep the cookies. */
    @Synchronized
    fun markReconnectNeeded() {
        setNeedsReconnect(true)
    }

    private fun setNeedsReconnect(value: Boolean) {
        if (_needsReconnect.value == value) return
        _needsReconnect.value = value
        prefs.edit().putBoolean(KEY_NEEDS_RECONNECT, value).commit()
        SessionTrace.log("reconnect needed=$value")
    }

    @Synchronized
    fun clear() {
        headers.clear()
        prefs.edit().clear().commit()
        _connected.value = false
        _needsReconnect.value = false
        SessionTrace.log("cookies cleared")
    }

    private fun loadHeaders(): MutableMap<String, String> {
        val raw = prefs.getString(KEY, null)
            ?.let(CookieCrypto::decrypt)
            ?.takeIf { it.isNotBlank() }
            ?: return mutableMapOf()

        val json = runCatching { JSONObject(raw) }.getOrNull()
        if (json != null) {
            val stored = mutableMapOf<String, String>()
            for (key in json.keys()) {
                val value = json.optString(key)
                if (value.isNotBlank()) stored[key.lowercase()] = value
            }
            return stored
        }

        // Legacy single header from 0.0.2 and earlier: apply it to both API
        // hosts so the upgrade keeps the existing session.
        return mutableMapOf(
            KDP_HOST to raw,
            AUTHOR_HOST to raw,
        )
    }

    @Synchronized
    private fun persist() {
        val json = JSONObject()
        for ((host, header) in headers) json.put(host, header)
        prefs.edit().putString(KEY, CookieCrypto.encrypt(json.toString())).commit()
    }

    companion object {
        const val KDP_HOST = "kdpreports.amazon.com"
        const val AUTHOR_HOST = "author.amazon.com"
        const val WWW_HOST = "www.amazon.com"

        /** Hosts captured at login; the API uses the first two. */
        val LOGIN_HOSTS = listOf(KDP_HOST, AUTHOR_HOST, WWW_HOST, "kdp.amazon.com")

        private const val PREFS = "embers_session"
        private const val KEY = "cookie_header"
        private const val KEY_NEEDS_RECONNECT = "needs_reconnect"
    }
}
