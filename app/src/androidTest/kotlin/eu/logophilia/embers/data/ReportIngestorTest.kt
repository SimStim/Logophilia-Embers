package eu.logophilia.embers.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.db.SummaryCurrencyEntity
import eu.logophilia.embers.data.kdp.Grain
import eu.logophilia.embers.data.kdp.ParsedKenp
import eu.logophilia.embers.data.kdp.ParsedOrder
import eu.logophilia.embers.data.kdp.ParsedReport
import eu.logophilia.embers.data.kdp.ParsedSummary
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guards the grain split. A DAY workbook's Summary sheet is scoped to the
 * requested range, so its month rows are partial; letting them through would
 * overwrite the whole-month totals from the MONTH report.
 */
@RunWith(AndroidJUnit4::class)
class ReportIngestorTest {

    private lateinit var db: EmbersDatabase
    private lateinit var ingestor: ReportIngestor

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            EmbersDatabase::class.java,
        ).build()
        ingestor = ReportIngestor(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun dayReportNeverWritesMonthlySummary() = runBlocking {
        ingestor.ingest(
            ParsedReport(
                grain = Grain.DAY,
                orders = listOf(
                    ParsedOrder(
                        date = "2025-10-30",
                        title = "A Title",
                        author = "An Author",
                        asin = "B000000001",
                        marketplace = "Amazon.com",
                        paidUnits = 0.0,
                        freeUnits = 1.0,
                    ),
                ),
                kenp = listOf(
                    ParsedKenp(
                        date = "2025-10-30",
                        title = "A Title",
                        author = "An Author",
                        asin = "B000000001",
                        marketplace = "Amazon.com",
                        pagesRead = 42.0,
                        pagesListened = 0.0,
                    ),
                ),
                royalties = emptyList(),
                summary = listOf(partialOctober()),
            ),
        )

        assertEquals(1, db.activityDao().countDays())
        assertTrue(db.summaryDao().allMonths().isEmpty())
        assertTrue(db.summaryDao().currenciesFor("2025-10").isEmpty())
    }

    @Test
    fun monthReportWritesWholeMonthSummary() = runBlocking {
        ingestor.ingest(
            ParsedReport(
                grain = Grain.MONTH,
                orders = emptyList(),
                kenp = emptyList(),
                royalties = emptyList(),
                summary = listOf(partialOctober().copy(kenp = 5_548.0)),
            ),
        )

        val months = db.summaryDao().allMonths()
        assertEquals(1, months.size)
        assertEquals("2025-10", months.single().month)
        assertEquals(5_548.0, months.single().kenp, 0.0)
    }

    @Test
    fun titleMarketplaceEstimatesReplaceOneStorefrontOnly() = runBlocking {
        ingestor.ingestTitleMarketplaceEstimate(
            "2026-12",
            "Amazon.com",
            titleMarketplaceBody("B000000001", 2.0),
        )
        ingestor.ingestTitleMarketplaceEstimate(
            "2026-12",
            "Amazon.co.uk",
            titleMarketplaceBody("B000000001", 1.0),
        )

        ingestor.ingestTitleMarketplaceEstimate(
            "2026-12",
            "Amazon.com",
            titleMarketplaceBody("B000000002", 3.0),
        )

        val dao = db.titleMarketplaceEstimateDao()
        assertEquals(1, dao.countForMarketplace("2026-12", "Amazon.com"))
        assertEquals(1, dao.countForMarketplace("2026-12", "Amazon.co.uk"))
        val rows = dao.titleAmountsForMonth("2026-12")
        assertTrue(rows.any { it.asin == "B000000002" && it.currency == "USD" })
        assertTrue(rows.any { it.asin == "B000000001" && it.currency == "GBP" })
    }

    @Test
    fun monthlyOverviewRoyaltiesUseNativeMarketplaceTotals() = runBlocking {
        ingestor.ingestMarketplaceEstimate("2026-12", marketplaceBody)

        val overview = EmbersRepository(db).monthlyOverview(YearMonth.of(2026, 12))

        assertEquals(
            mapOf("USD" to 13.48, "GBP" to 1.31, "EUR" to 0.07),
            overview.current.royalties,
        )
    }

    @Test
    fun monthlyOverviewFallsBackToWorkbookWithoutNativeSnapshot() = runBlocking {
        db.summaryDao().upsertCurrencies(
            listOf(SummaryCurrencyEntity("2026-12", "USD", 6.88)),
        )

        val overview = EmbersRepository(db).monthlyOverview(YearMonth.of(2026, 12))

        assertEquals(mapOf("USD" to 6.88), overview.current.royalties)
    }

    private val marketplaceBody = """
        {"histogram":{"data":[
          {"bin":"Amazon.com","values":{
            "TotalRoyaltiesInPreferredCurrency":12.56,
            "TotalMarketplaceRoyalties":13.48,
            "MarketplaceDigitalRoyalties":6.88,
            "MarketplacePagesReadRoyalties":6.6
          }},
          {"bin":"Amazon.co.uk","values":{
            "TotalRoyaltiesInPreferredCurrency":1.58,
            "TotalMarketplaceRoyalties":1.31,
            "MarketplaceDigitalRoyalties":0.27,
            "MarketplacePagesReadRoyalties":1.04
          }},
          {"bin":"Amazon.de","values":{
            "TotalRoyaltiesInPreferredCurrency":0.07,
            "TotalMarketplaceRoyalties":0.07,
            "MarketplaceDigitalRoyalties":0.0,
            "MarketplacePagesReadRoyalties":0.07
          }}
        ],"props":{"preferredCurrency":"EUR"}}}
    """.trimIndent()

    private fun titleMarketplaceBody(asin: String, amount: Double) = """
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

    private fun partialOctober() = ParsedSummary(
        month = "2025-10",
        paidUnitsEbook = 0.0,
        freeUnitsEbook = 14.0,
        netUnitsPaperback = 0.0,
        netUnitsHardcover = 0.0,
        netUnitsAudiobook = 0.0,
        kollBorrows = null,
        kenp = 1_464.0,
        royalties = emptyMap(),
    )
}
