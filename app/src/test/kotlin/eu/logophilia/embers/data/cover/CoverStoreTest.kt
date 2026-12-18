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
    fun `a missing cover is always downloaded`() {
        assertTrue(CoverStore.needsDownload(localModified = null, remoteModified = null))
        assertTrue(CoverStore.needsDownload(localModified = null, remoteModified = 100L))
    }

    @Test
    fun `only a strictly newer cdn cover replaces the local file`() {
        assertTrue(CoverStore.needsDownload(localModified = 100L, remoteModified = 101L))
        assertFalse(CoverStore.needsDownload(localModified = 100L, remoteModified = 100L))
        assertFalse(CoverStore.needsDownload(localModified = 100L, remoteModified = 99L))
    }

    @Test
    fun `an absent cdn timestamp does not trigger a download`() {
        assertFalse(CoverStore.needsDownload(localModified = 100L, remoteModified = null))
    }

    @Test
    fun `the cdn last-modified header is parsed`() {
        assertEquals(
            1_780_725_738_000L,
            CoverStore.parseLastModified("Sat, 06 Jun 2026 06:02:18 GMT"),
        )
        assertEquals(null, CoverStore.parseLastModified("not a date"))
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

    @Test
    fun `a cover check is due when no check timestamp exists`() {
        assertTrue(CoverStore.isCoverCheckDue(lastCheckAt = null, now = 1_000L))
    }

    @Test
    fun `existing covers are checked at most once per twenty four hours`() {
        val last = 1_000_000L
        val interval = CoverStore.COVER_CHECK_INTERVAL_MS

        assertFalse(CoverStore.isCoverCheckDue(last, last + interval - 1))
        assertTrue(CoverStore.isCoverCheckDue(last, last + interval))
        assertTrue(CoverStore.isCoverCheckDue(last, last + 2 * interval))
    }

    @Test
    fun `a clock moved backwards triggers a fresh cover check`() {
        assertTrue(CoverStore.isCoverCheckDue(lastCheckAt = 2_000L, now = 1_000L))
    }
}
