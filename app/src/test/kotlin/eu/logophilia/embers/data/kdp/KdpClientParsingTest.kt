package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.auth.isAmazonHost
import eu.logophilia.embers.data.auth.isApiHost
import eu.logophilia.embers.data.auth.isSignInOrChallenge
import eu.logophilia.embers.data.auth.looksLikeSignInPage
import eu.logophilia.embers.data.auth.mergeCookieHeader
import eu.logophilia.embers.data.auth.scopedCookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KdpClientParsingTest {

    @Test
    fun `reads the csrf token from the page bootstrap`() {
        val html = """
            <html><body>
            <script id="__data__" type="application/json">
              {"csrftoken":{"token":"abc123"},"other":true}
            </script>
            </body></html>
        """.trimIndent()

        assertEquals("abc123", extractCsrfToken(html))
    }

    @Test
    fun `a sign-in page has no csrf token`() {
        assertNull(extractCsrfToken("<html><title>Amazon Sign-In</title></html>"))
    }

    @Test
    fun `rotated cookie replaces the old value`() {
        val current = "session-id=1; session-token=old; ubid-main=2"

        val merged = mergeCookieHeader(
            current,
            listOf("session-token=new; Path=/; Secure; HttpOnly"),
        )

        assertEquals("session-id=1; session-token=new; ubid-main=2", merged)
    }

    @Test
    fun `new cookies are appended and equals signs in values survive`() {
        val merged = mergeCookieHeader(
            "a=1",
            listOf("b=Zm9v==; Path=/", "c=3; Max-Age=3600"),
        )

        assertEquals("a=1; b=Zm9v==; c=3", merged)
    }

    @Test
    fun `an expired cookie is removed`() {
        val merged = mergeCookieHeader(
            "a=1; b=2",
            listOf("b=deleted; Max-Age=0; Path=/"),
        )

        assertEquals("a=1", merged)
    }

    @Test
    fun `an epoch Expires also removes the cookie`() {
        val merged = mergeCookieHeader(
            "at-main=token; session-id=1",
            listOf("at-main=deleted; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"),
        )

        assertEquals("session-id=1", merged)
    }

    @Test
    fun `sign-in and challenge pages are recognised`() {
        assertTrue(isSignInOrChallenge("https://www.amazon.com/ap/signin?openid=1".toHttpUrl()))
        assertTrue(isSignInOrChallenge("https://www.amazon.com/errors/validateCaptcha".toHttpUrl()))
        assertTrue(isSignInOrChallenge("https://www.amazon.com/ax/claim".toHttpUrl()))
        assertTrue(isSignInOrChallenge("https://kdpreports.amazon.com/ax/claim".toHttpUrl()))
        assertFalse(isSignInOrChallenge("https://kdpreports.amazon.com/reports/orders".toHttpUrl()))
        assertFalse(isSignInOrChallenge("https://example.com/ap/signin".toHttpUrl()))
    }

    @Test
    fun `only amazon hosts are accepted`() {
        assertTrue(isAmazonHost("kdpreports.amazon.com"))
        assertTrue(isAmazonHost("author.amazon.com"))
        assertTrue(isAmazonHost("amazon.com"))
        assertFalse(isAmazonHost("amazon.com.evil.example"))
        assertFalse(isAmazonHost("s3.amazonaws.com"))
    }

    @Test
    fun `only the two api hosts may receive the session`() {
        assertTrue(isApiHost("kdpreports.amazon.com"))
        assertTrue(isApiHost("author.amazon.com"))
        assertFalse(isApiHost("www.amazon.com"))
        assertFalse(isApiHost("kdp.amazon.com"))
        assertFalse(isApiHost("s3.amazonaws.com"))
        assertFalse(isApiHost("amazon.com.evil.example"))
    }

    @Test
    fun `only the api hosts and exact www host receive a cookie`() {
        val api = { host: String ->
            when (host) {
                "kdpreports.amazon.com" -> "a=1"
                "author.amazon.com" -> "b=2"
                else -> null
            }
        }
        val exact = { host: String ->
            if (host == "www.amazon.com") "w=3" else null
        }

        assertEquals("a=1", scopedCookie("kdpreports.amazon.com", api, exact))
        assertEquals("b=2", scopedCookie("author.amazon.com", api, exact))
        assertEquals("w=3", scopedCookie("www.amazon.com", api, exact))
        // The KDP header must never be sent to www.amazon.com, even when it is
        // the only header available.
        assertNull(scopedCookie("www.amazon.com", { "a=1" }, { null }))
        assertNull(scopedCookie("s3.amazonaws.com", api, exact))
        assertNull(scopedCookie("example.com", api, exact))
    }

    @Test
    fun `a claim hop is detected anywhere in the redirect chain`() {
        val reportUrl =
            "https://kdpreports.amazon.com/download/report/orders/en_US/ordersReport.xslx"
                .toHttpUrl()
        val claimUrl = "https://www.amazon.com/ax/claim".toHttpUrl()
        val reportGetUrl = "https://kdpreports.amazon.com/reports/orders".toHttpUrl()

        assertTrue(isClaimHopUrl(claimUrl))
        assertTrue(isClaimHopUrl("https://kdpreports.amazon.com/ax/claim".toHttpUrl()))
        assertFalse(isClaimHopUrl(reportUrl))

        fun response(url: String, code: Int, prior: Response? = null) =
            Response.Builder()
                .request(Request.Builder().url(url).build())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .body("".toResponseBody())
                .apply { if (prior != null) priorResponse(prior) }
                .build()

        val claim = response(claimUrl.toString(), 200)
        val report302 = response(reportUrl.toString(), 302)
            .newBuilder()
            .priorResponse(claim)
            .build()
        val reportsPage = response(reportGetUrl.toString(), 200)
            .newBuilder()
            .priorResponse(response(claimUrl.toString(), 302))
            .build()

        assertTrue(claim.hasClaimHop())
        assertTrue(report302.hasClaimHop())
        assertTrue(reportsPage.hasClaimHop())
        assertFalse(response(reportGetUrl.toString(), 200).hasClaimHop())
    }

    @Test
    fun `a sign-in body is recognised without the URL`() {
        assertTrue(
            looksLikeSignInPage("<html><head><title>Amazon Sign-In</title></head></html>"),
        )
        assertFalse(
            looksLikeSignInPage("<html><head><title>Service Unavailable</title></head></html>"),
        )
    }
}
