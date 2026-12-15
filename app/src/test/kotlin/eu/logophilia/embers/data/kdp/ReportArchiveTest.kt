package eu.logophilia.embers.data.kdp

import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportArchiveTest {

    private val root = Files.createTempDirectory("embers-archive").toFile()
    private val archive = ReportArchive(root)

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun `estimate files round trip and list newest first`() = runBlocking {
        archive.writeEstimate("2026-10", """{"month":"2026-10"}""")
        archive.writeEstimate("2026-12", """{"month":"2026-12"}""")

        assertEquals(listOf("2026-12", "2026-10"), archive.archivedEstimateMonths())
        assertTrue(archive.hasEstimate("2026-10"))
        assertEquals("""{"month":"2026-12"}""", archive.readEstimate("2026-12"))
    }

    @Test
    fun `marketplace estimate files round trip separately from title estimates`() = runBlocking {
        archive.writeEstimate("2026-12", """{"kind":"titles"}""")
        archive.writeMarketplaceEstimate("2026-12", """{"kind":"marketplaces"}""")

        assertTrue(archive.hasMarketplaceEstimate("2026-12"))
        assertEquals(
            listOf("2026-12"),
            archive.archivedMarketplaceEstimateMonths(),
        )
        assertEquals(
            """{"kind":"marketplaces"}""",
            archive.readMarketplaceEstimate("2026-12"),
        )
        assertEquals("""{"kind":"titles"}""", archive.readEstimate("2026-12"))
    }

    @Test
    fun `title marketplace files round trip per storefront`() = runBlocking {
        archive.writeTitleMarketplaceEstimate("2026-12", "Amazon.com", """{"store":"us"}""")
        archive.writeTitleMarketplaceEstimate("2026-12", "Amazon.co.uk", """{"store":"uk"}""")

        assertTrue(archive.hasTitleMarketplaceEstimate("2026-12", "Amazon.com"))
        assertTrue(archive.hasAnyTitleMarketplaceEstimate("2026-12"))
        assertEquals(
            listOf("Amazon.co.uk", "Amazon.com"),
            archive.archivedTitleMarketplaces("2026-12"),
        )
        assertEquals(
            listOf("2026-12"),
            archive.archivedTitleMarketplaceMonths(),
        )
        assertEquals(
            """{"store":"uk"}""",
            archive.readTitleMarketplaceEstimate("2026-12", "Amazon.co.uk"),
        )
    }

    @Test
    fun `order files are named by grain and requested range`() = runBlocking {
        val bytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        val start = LocalDate.of(2026, 9, 16)
        val end = LocalDate.of(2026, 12, 14)

        archive.writeOrder(Grain.DAY, start, end, bytes)

        assertArrayEquals(bytes, archive.readOrder(Grain.DAY, start, end))
        assertTrue(File(root, "orders/day-2026-09-16-2026-12-14.xlsx").isFile)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a malformed month cannot escape the archive directory`() = runBlocking {
        archive.writeEstimate("../../bad", "{}")
    }
}
