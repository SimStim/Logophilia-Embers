package eu.logophilia.embers.data.kdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoyaltyEstimateParserTest {

    private val parser = RoyaltyEstimateParser()

    @Test
    fun `splits the row total into order and pages read`() {
        val report = parser.parse(
            month = "2026-12",
            body = """
                {
                  "histogram": {
                    "data": [
                      {
                        "bin": "DIGITAL=B0KENPONLY:::",
                        "values": {
                          "TotalRoyalties": 5.77,
                          "DigitalRoyalties": 0.0,
                          "PagesReadRoyalties": 5.77
                        }
                      },
                      {
                        "bin": "DIGITAL=B0MIXED:::",
                        "values": {
                          "TotalRoyalties": 3.13,
                          "DigitalRoyalties": 1.83,
                          "PagesReadRoyalties": 1.3
                        }
                      }
                    ],
                    "props": {"preferredCurrency": "EUR"}
                  }
                }
            """.trimIndent(),
        )

        assertEquals("2026-12", report.month)
        assertEquals("EUR", report.currency)
        assertEquals(2, report.rows.size)

        val kenpOnly = report.rows[0]
        assertEquals("B0KENPONLY", kenpOnly.asin)
        assertEquals("DIGITAL", kenpOnly.format)
        assertEquals(0.0, kenpOnly.orderRoyalty, 0.0001)
        assertEquals(5.77, kenpOnly.pagesReadRoyalty, 0.0001)
        assertEquals(5.77, kenpOnly.totalRoyalty, 0.0001)

        val mixed = report.rows[1]
        assertEquals(1.83, mixed.orderRoyalty, 0.0001)
        assertEquals(1.3, mixed.pagesReadRoyalty, 0.0001)
        assertEquals(3.13, mixed.totalRoyalty, 0.0001)
    }

    @Test
    fun `print royalty is order money, not pages read`() {
        val report = parser.parse(
            "2026-10",
            """
                {"histogram":{"data":[
                  {"bin":":PRINT=B0PRINT:::","values":{"TotalRoyalties":2.0,"PaperbackRoyalties":2.0}}
                ],"props":{"preferredCurrency":"EUR"}}}
            """.trimIndent(),
        )

        val row = report.rows.single()
        assertEquals("PRINT", row.format)
        assertEquals("B0PRINT", row.asin)
        assertEquals(2.0, row.orderRoyalty, 0.0001)
        assertEquals(0.0, row.pagesReadRoyalty, 0.0)
    }

    @Test
    fun `sums known order components when a total is absent`() {
        val report = parser.parse(
            "2026-10",
            """
                {"histogram":{"data":[
                  {"bin":"DIGITAL=B0SHAPE:::","values":{"DigitalRoyalties":1.25,"TandemRoyalties":0.25}}
                ],"props":{"preferredCurrency":"EUR"}}}
            """.trimIndent(),
        )

        assertEquals(1.5, report.rows.single().orderRoyalty, 0.0001)
    }

    @Test
    fun `falls back to the session currency when props are absent`() {
        val report = parser.parse(
            "2026-10",
            """{"histogram":{"data":[]}}""",
            fallbackCurrency = "GBP",
            kenpRate = 1.2,
        )

        assertEquals("GBP", report.currency)
        assertEquals(1.2, report.kenpRate, 0.0001)
    }

    @Test
    fun `parses the format slots used by the royalties bin`() {
        assertEquals("DIGITAL" to "B0A", RoyaltyEstimateParser.estimateIdentity("DIGITAL=B0A:::"))
        assertEquals("PRINT" to "B0B", RoyaltyEstimateParser.estimateIdentity(":PRINT=B0B:::"))
        assertEquals(
            "HARDCOVER" to "B0C",
            RoyaltyEstimateParser.estimateIdentity(":HARDCOVER=B0C::"),
        )
        assertEquals(
            "TANDEM" to "B0D",
            RoyaltyEstimateParser.estimateIdentity(":::TANDEM=B0D"),
        )
    }

    @Test
    fun `ignores metadata-integration title ids and empty bins`() {
        assertNull(RoyaltyEstimateParser.estimateIdentity("DIGITAL=[internal-id]:::"))
        assertNull(RoyaltyEstimateParser.estimateIdentity(":::"))
        assertNull(RoyaltyEstimateParser.estimateIdentity("internal-id"))
    }

    @Test
    fun `reports a skipped bin instead of guessing`() {
        val report = parser.parse(
            "2026-10",
            """{"histogram":{"data":[{"bin":"internal-id","values":{"TotalRoyalties":1.0}}]}}""",
        )

        assertEquals(0, report.rows.size)
        assertEquals(1, report.warnings.size)
    }
}
