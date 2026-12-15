package eu.logophilia.embers.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.kdp.KdpClient
import eu.logophilia.embers.data.kdp.ReportArchive
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The archive is the resume marker for the per-storefront native estimates.
 * These tests cover the recovery path when a month has some storefronts but a
 * response for another was archived just before the process died.
 */
@RunWith(AndroidJUnit4::class)
class SyncEngineArchiveReplayTest {

    private lateinit var db: EmbersDatabase
    private lateinit var repository: EmbersRepository
    private lateinit var archive: ReportArchive
    private lateinit var engine: SyncEngine
    private lateinit var root: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, EmbersDatabase::class.java).build()
        repository = EmbersRepository(db)
        root = Files.createTempDirectory("embers-replay").toFile()
        archive = ReportArchive(root)
        engine = SyncEngine(
            repository = repository,
            client = KdpClient(CookieStore(context)),
            stateDao = db.syncStateDao(),
            archive = archive,
            networkGate = { false },
        )
    }

    @After
    fun tearDown() {
        db.close()
        root.deleteRecursively()
    }

    @Test
    fun `replay fills a storefront missing from a month that has others`() = runBlocking {
        repository.ingestTitleMarketplaceEstimate(
            "2026-12",
            "Amazon.com",
            body("B0US", 2.0),
        )
        // The archive for the ingested storefront holds an older value. Replay
        // must not overwrite the committed rows with it.
        archive.writeTitleMarketplaceEstimate("2026-12", "Amazon.com", body("B0US", 9.0))
        archive.writeTitleMarketplaceEstimate("2026-12", "Amazon.co.uk", body("B0UK", 1.0))

        engine.importArchivedEstimates()

        val dao = db.titleMarketplaceEstimateDao()
        assertEquals(1, dao.countForMarketplace("2026-12", "Amazon.co.uk"))
        val us = dao.titleAmountsForMonth("2026-12").single { it.asin == "B0US" }
        assertEquals(2.0, us.amount, 0.0001)

        // A second pass must not duplicate or change anything.
        engine.importArchivedEstimates()
        assertEquals(1, dao.countForMarketplace("2026-12", "Amazon.com"))
        assertEquals(1, dao.countForMarketplace("2026-12", "Amazon.co.uk"))
    }

    private fun body(asin: String, amount: Double) = """
        {
          "histogram": {
            "data": [
              {
                "bin": "DIGITAL=$asin:::",
                "values": {
                  "TotalRoyalties": $amount,
                  "TotalMarketplaceRoyalties": $amount,
                  "MarketplaceDigitalRoyalties": $amount
                }
              }
            ]
          }
        }
    """.trimIndent()
}
