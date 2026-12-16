package eu.logophilia.embers.data.auth

import android.util.Log
import eu.logophilia.embers.BuildConfig

/**
 * Debug-only session tracing. Values are never logged: only cookie names,
 * hosts, paths and response shapes, so a logcat capture can explain a login
 * failure without leaking the session.
 */
internal object SessionTrace {

    private const val TAG = "EmbersSession"

    fun log(message: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, message)
    }

    /** Sorted cookie names in a header, or "none". */
    fun names(header: String?): String {
        if (header.isNullOrBlank()) return "none"
        return header.split(';')
            .mapNotNull { part ->
                val equals = part.indexOf('=')
                if (equals <= 0) null else part.substring(0, equals).trim()
            }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .joinToString(",")
            .ifEmpty { "none" }
    }
}
