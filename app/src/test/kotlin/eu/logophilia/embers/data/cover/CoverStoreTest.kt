package eu.logophilia.embers.data.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverStoreTest {

    @Test
    fun `cover url is derived only from the asin`() {
        assertEquals(
            "https://m.media-amazon.com/images/P/B0DCDL7173.01.LZZZZZZZ.jpg",
            CoverStore.coverUrl("B0DCDL7173"),
        )
    }

    @Test
    fun `a real jpeg is accepted`() {
        val jpeg = ByteArray(2048).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        assertTrue(CoverStore.isCoverJpeg(jpeg))
    }

    @Test
    fun `the transparent gif placeholder is rejected`() {
        val gif = ByteArray(43).apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'I'.code.toByte()
            this[2] = 'F'.code.toByte()
        }
        assertFalse(CoverStore.isCoverJpeg(gif))
    }

    @Test
    fun `a cover is rechecked only once it is thirty days old`() {
        val day = 24L * 60L * 60L * 1000L
        val now = 1_800_000_000_000L
        assertFalse(CoverStore.recheckDue(now - 29 * day, now))
        assertTrue(CoverStore.recheckDue(now - 30 * day, now))
        assertFalse(CoverStore.recheckDue(now + day, now))
    }

    @Test
    fun `a jpeg-magic fragment under one kilobyte is rejected`() {
        val fragment = ByteArray(3) {
            when (it) {
                0 -> 0xFF.toByte()
                1 -> 0xD8.toByte()
                else -> 0xFF.toByte()
            }
        }
        assertFalse(CoverStore.isCoverJpeg(fragment))
    }
}
