package eu.logophilia.embers.data.auth

import okhttp3.HttpUrl

/** Amazon hosts the app talks to directly, plus the hosts in the sign-in chain. */
internal fun isAmazonHost(host: String): Boolean {
    val lower = host.lowercase()
    return lower == "amazon.com" || lower.endsWith(".amazon.com")
}

/**
 * The only hosts that may receive the stored session. `www.amazon.com` and
 * `kdp.amazon.com` are part of the sign-in chain, but the app never sends the
 * KDP session to them: a redirect is not an authenticated API call.
 */
internal fun isApiHost(host: String): Boolean {
    val lower = host.lowercase()
    return lower == CookieStore.KDP_HOST || lower == CookieStore.AUTHOR_HOST
}

/**
 * True when the request ended on one of Amazon's sign-in or challenge pages.
 * Those pages are the only HTML responses that mean the session is really gone;
 * an ordinary HTML error page must not be treated as an expiry.
 */
internal fun isSignInOrChallenge(url: HttpUrl): Boolean {
    if (!isAmazonHost(url.host)) return false
    val path = url.encodedPath.lowercase()
    return path.contains("/ap/signin") ||
        path.contains("/signin") ||
        // The report POST ends here when the stored session cannot be claimed.
        // It is a 200 HTML page, not a sign-in form, so the path is the signal.
        path.contains("/ax/claim") ||
        path.contains("/errors/") ||
        path.contains("validatecaptcha") ||
        path.contains("/ap/cvf") ||
        path.contains("/ap/mfa") ||
        path.contains("/ap/challenge")
}

/** A sign-in page can also arrive at a non-sign-in URL; check the body as a fallback. */
internal fun looksLikeSignInPage(body: String): Boolean {
    val head = body.take(4_000)
    return head.contains("Amazon Sign-In", ignoreCase = true) ||
        head.contains("ap_signin", ignoreCase = true) ||
        head.contains("auth-workflow", ignoreCase = true)
}
