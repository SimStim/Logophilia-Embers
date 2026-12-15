package eu.logophilia.embers.data.kdp

import eu.logophilia.embers.data.auth.mergeCookieHeader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
