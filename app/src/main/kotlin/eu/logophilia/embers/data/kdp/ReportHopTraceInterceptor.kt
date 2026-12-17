package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.auth.SessionTrace
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Debug-only trace of the report POST redirect chain. Values, query strings and
 * cookies are never logged: only method, host, path, HTTP code, redirect
 * host/path and cookie names. Added only to debug builds by [KdpClient].
 */
internal class ReportHopTraceInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (shouldTrace(request.url)) {
            val location = response.header("Location")
                ?.let { resolveLabel(request.url, it) }
                ?: "none"
            SessionTrace.log(
                "hop method=${request.method} host=${request.url.host} " +
                    "path=${request.url.encodedPath} code=${response.code} " +
                    "location=$location " +
                    "cookie=${SessionTrace.names(request.header("Cookie"))} " +
                    "setCookies=${SessionTrace.setCookieDomains(response.headers("Set-Cookie"))}",
            )
        }
        return response
    }

    private fun resolveLabel(base: HttpUrl, location: String): String {
        val resolved = base.resolve(location) ?: return "unresolved"
        return "${resolved.host}${resolved.encodedPath}"
    }

    companion object {
        fun shouldTrace(url: HttpUrl): Boolean {
            val path = url.encodedPath.lowercase()
            return path.contains("/download/report/orders/") ||
                isClaimHopUrl(url) ||
                path.contains("/ap/signin") ||
                path == "/reports/orders"
        }
    }
}
