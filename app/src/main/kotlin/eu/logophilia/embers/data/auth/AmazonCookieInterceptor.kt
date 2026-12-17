package eu.logophilia.embers.data.auth

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Keeps the stored session on the hosts that own it.
 *
 * OkHttp copies a manually set `Cookie` header onto every redirect target. A
 * report POST that Amazon redirects to S3, to a sign-in host, or to any other
 * domain would therefore carry the KDP session with it. This interceptor runs
 * for every network request, including each redirect hop, and replaces the
 * header with the one stored for the target host — or removes it entirely when
 * the target is not allowed.
 *
 * `www.amazon.com` is allowed its own exact-host header (never the KDP header)
 * so the `/ax/claim` redirect can complete using the cookies Amazon's sign-in
 * host already captured.
 */
internal class AmazonCookieInterceptor(
    private val headerFor: (String) -> String?,
    private val exactHeaderFor: (String) -> String?,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val cookie = scopedCookie(request.url.host, headerFor, exactHeaderFor)
        val scoped = request.newBuilder().apply {
            if (cookie != null) header("Cookie", cookie) else removeHeader("Cookie")
        }.build()
        return chain.proceed(scoped)
    }
}

/**
 * The cookie that may be sent to [host], or null. Extracted so the redirect
 * rule is unit-testable without a live server.
 *
 * API hosts use their normal host header. `www.amazon.com` gets only its exact
 * stored header, with no parent-domain fallback and no KDP credential. S3 and
 * every other host get nothing.
 */
internal fun scopedCookie(
    host: String,
    headerFor: (String) -> String?,
    exactHeaderFor: (String) -> String?,
): String? = when {
    isApiHost(host) -> headerFor(host)
    host.equals(CookieStore.WWW_HOST, ignoreCase = true) -> exactHeaderFor(host)
    else -> null
}
