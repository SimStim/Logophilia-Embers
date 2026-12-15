package eu.logophilia.embers.data.kdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketplaceEstimateParserTest {

    private val parser = MarketplaceEstimateParser()

    @Test
    fun `reads the base-currency total and keeps zero marketplaces`() {
        val report = parser.parse(
            month = "2026-12",
            body = """
                {
                  "histogram": {
                    "data": [
                      {
                        "bin": "Amazon.com",
                        "values": {
                          "TotalRoyaltiesInPreferredCurrency": 13.48,
                          "TotalMarketplaceRoyalties": 13.48,
                          "MarketplaceDigitalRoyalties": 6.88,
                          "MarketplaceDigitalRoyaltiesInPreferredCurrency": 6.88,
                          "MarketplacePagesReadRoyalties": 6.6,
                          "MarketplacePagesReadRoyaltiesInPreferredCurrency": 6.6
                        }
                      },
                      {
                        "bin": "Amazon.co.uk",
                        "values": {
                          "TotalRoyaltiesInPreferredCurrency": 1.69,
                          "MarketplaceDigitalRoyalties": 0.27,
                          "MarketplacePagesReadRoyalties": 1.04
                        }
                      },
                      {
                        "bin": "Amazon.de",
                        "values": {
                          "TotalRoyaltiesInPreferredCurrency": 0.07
                        }
                      },
                      {
                        "bin": "Amazon.es",
                        "values": {
                          "TotalRoyaltiesInPreferredCurrency": 0.0
                        }
                      }
                    ],
                    "props": {"preferredCurrency": "USD"}
                  }
                }
            """.trimIndent(),
        )

        assertEquals("2026-12", report.month)
        assertEquals("USD", report.currency)
        assertEquals(
            listOf("Amazon.com", "Amazon.co.uk", "Amazon.de", "Amazon.es"),
            report.rows.map { it.marketplace },
        )
        assertEquals(13.48, report.rows[0].amount, 0.0001)
        assertEquals(6.88, report.rows[0].orderAmount, 0.0001)
        assertEquals(6.6, report.rows[0].pagesReadAmount, 0.0001)
        assertEquals(13.48, report.rows[0].nativeAmount!!, 0.0001)
        assertEquals(6.88, report.rows[0].nativeOrderAmount!!, 0.0001)
        assertEquals(6.6, report.rows[0].nativePagesReadAmount!!, 0.0001)
        assertEquals(1.69, report.rows[1].amount, 0.0001)
        // Only the converted total is present here, so the native components
        // give the proportional split. The native total is still exact.
        assertEquals(0.3483, report.rows[1].orderAmount, 0.001)
        assertEquals(1.3417, report.rows[1].pagesReadAmount, 0.001)
        assertEquals(1.31, report.rows[1].nativeAmount!!, 0.0001)
        assertEquals(0.27, report.rows[1].nativeOrderAmount!!, 0.0001)
        assertEquals(1.04, report.rows[1].nativePagesReadAmount!!, 0.0001)
        assertEquals(0.07, report.rows[2].amount, 0.0001)
        assertEquals(0.07, report.rows[2].orderAmount, 0.0001)
        assertEquals(0.0, report.rows[2].pagesReadAmount, 0.0001)
        assertNull(report.rows[2].nativeAmount)
        assertEquals(0.0, report.rows[3].amount, 0.0001)
        assertNull(report.rows[3].nativeAmount)
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun `falls back to the converted order and pages-read pieces`() {
        val report = parser.parse(
            month = "2026-12",
            body = """
                {"histogram":{"data":[
                  {"bin":"Amazon.co.uk","values":{
                    "MarketplaceDigitalRoyaltiesInPreferredCurrency":0.35,
                    "MarketplacePagesReadRoyaltiesInPreferredCurrency":1.34
                  }},
                  {"bin":"Amazon.com","values":{
                    "MarketplaceDigitalRoyaltiesInPreferredCurrency":6.88,
                    "MarketplacePagesReadRoyaltiesInPreferredCurrency":6.6
                  }}
                ],"props":{"preferredCurrency":"EUR"}}}
            """.trimIndent(),
        )

        assertEquals("EUR", report.currency)
        assertEquals(1.69, report.rows[0].amount, 0.0001)
        assertEquals(0.35, report.rows[0].orderAmount, 0.0001)
        assertEquals(1.34, report.rows[0].pagesReadAmount, 0.0001)
        assertEquals(13.48, report.rows[1].amount, 0.0001)
        assertEquals(6.88, report.rows[1].orderAmount, 0.0001)
        assertEquals(6.6, report.rows[1].pagesReadAmount, 0.0001)
    }

    @Test
    fun `splits a row whose other component KDP omitted`() {
        val report = parser.parse(
            "2026-12",
            """
                {"histogram":{"data":[
                  {"bin":"Amazon.de","values":{
                    "TotalRoyaltiesInPreferredCurrency":0.07,
                    "MarketplacePagesReadRoyaltiesInPreferredCurrency":0.07
                  }}
                ],"props":{"preferredCurrency":"EUR"}}}
            """.trimIndent(),
        )

        val row = report.rows.single()
        assertEquals(0.07, row.amount, 0.0001)
        assertEquals(0.0, row.orderAmount, 0.0001)
        assertEquals(0.07, row.pagesReadAmount, 0.0001)
    }

    @Test
    fun `uses the session currency when the response omits it`() {
        val report = parser.parse(
            "2026-10",
            """{"histogram":{"data":[{"bin":"Amazon.de","values":{"TotalRoyaltiesInPreferredCurrency":2.0}}]}}""",
            fallbackCurrency = "GBP",
        )

        assertEquals("GBP", report.currency)
        assertEquals(2.0, report.rows.single().amount, 0.0001)
    }

    @Test
    fun `sums duplicate bins and skips blank ones`() {
        val report = parser.parse(
            "2026-10",
            """
                {"histogram":{"data":[
                  {"bin":"Amazon.com","values":{"TotalRoyaltiesInPreferredCurrency":1.0}},
                  {"bin":"Amazon.com","values":{"TotalRoyaltiesInPreferredCurrency":2.5}},
                  {"bin":"  ","values":{"TotalRoyaltiesInPreferredCurrency":9.0}}
                ],"props":{"preferredCurrency":"USD"}}}
            """.trimIndent(),
        )

        assertEquals(3.5, report.rows.single().amount, 0.0001)
        assertEquals(1, report.warnings.size)
    }
}
