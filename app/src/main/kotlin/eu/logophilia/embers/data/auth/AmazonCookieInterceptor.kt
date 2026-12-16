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
 * the target is not an API host.
 */
internal class AmazonCookieInterceptor(
    private val headerFor: (String) -> String?,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val cookie = scopedCookie(request.url.host, headerFor)
        val scoped = request.newBuilder().apply {
            if (cookie != null) header("Cookie", cookie) else removeHeader("Cookie")
        }.build()
        return chain.proceed(scoped)
    }
}

/**
 * The cookie that may be sent to [host], or null. Extracted so the redirect
 * rule is unit-testable without a live server.
 */
internal fun scopedCookie(host: String, headerFor: (String) -> String?): String? =
    if (isApiHost(host)) headerFor(host) else null
