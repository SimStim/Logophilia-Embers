package eu.logophilia.embers.data.kdp

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleMarketplaceEstimateParserTest {

    private val parser = TitleMarketplaceEstimateParser()

    @Test
    fun `reads the native total and derives the missing KENP share`() {
        val report = parser.parse(
            month = "2026-12",
            marketplace = "Amazon.com",
            body = """
                {"histogram":{"data":[
                  {"bin":"DIGITAL=B0MIXED:::","values":{
                    "TotalRoyalties":3.13,
                    "TotalMarketplaceRoyalties":3.37,
                    "MarketplaceDigitalRoyalties":1.97,
                    "MarketplacePagesReadRoyalties":1.4
                  }}
                ]}}
            """.trimIndent(),
        )

        val row = report.rows.single()
        assertEquals("USD", report.currency)
        assertEquals("B0MIXED", row.asin)
        assertEquals(3.37, row.amount, 0.0001)
        assertEquals(1.97, row.orderAmount, 0.0001)
        assertEquals(1.4, row.pagesReadAmount, 0.0001)
        assertEquals(3.13, row.convertedAmount, 0.0001)
    }

    @Test
    fun `derives an omitted order share from the native total`() {
        val report = parser.parse(
            "2026-12",
            "Amazon.co.uk",
            """
                {"histogram":{"data":[
                  {"bin":"DIGITAL=B0KENP:::","values":{
                    "TotalRoyalties":1.04,
                    "TotalMarketplaceRoyalties":0.86,
                    "MarketplacePagesReadRoyalties":0.86
                  }}
                ]}}
            """.trimIndent(),
        )

        val row = report.rows.single()
        assertEquals("GBP", report.currency)
        assertEquals(0.86, row.amount, 0.0001)
        assertEquals(0.0, row.orderAmount, 0.0001)
        assertEquals(0.86, row.pagesReadAmount, 0.0001)
    }

    @Test
    fun `aggregates format bins for the same title`() {
        val report = parser.parse(
            "2026-12",
            "Amazon.com",
            """
                {"histogram":{"data":[
                  {"bin":"DIGITAL=B0TITLE:::","values":{
                    "TotalMarketplaceRoyalties":1.0,
                    "MarketplaceDigitalRoyalties":1.0,
                    "TotalRoyalties":0.9
                  }},
                  {"bin":":PRINT=B0TITLE::","values":{
                    "TotalMarketplaceRoyalties":2.0,
                    "MarketplaceDigitalRoyalties":2.0,
                    "TotalRoyalties":1.8
                  }}
                ]}}
            """.trimIndent(),
        )

        val row = report.rows.single()
        assertEquals(3.0, row.amount, 0.0001)
        assertEquals(3.0, row.orderAmount, 0.0001)
        assertEquals(2.7, row.convertedAmount, 0.0001)
    }

    @Test
    fun `sums native components when the total is absent`() {
        val report = parser.parse(
            "2026-12",
            "Amazon.com",
            """
                {"histogram":{"data":[
                  {"bin":"DIGITAL=B0SHAPE:::","values":{
                    "MarketplaceDigitalRoyalties":1.25,
                    "MarketplacePagesReadRoyalties":0.25
                  }}
                ]}}
            """.trimIndent(),
        )

        val row = report.rows.single()
        assertEquals(1.5, row.amount, 0.0001)
        assertEquals(1.25, row.orderAmount, 0.0001)
        assertEquals(0.25, row.pagesReadAmount, 0.0001)
    }

    @Test
    fun `skips a row that only carries the converted figure`() {
        val report = parser.parse(
            "2026-12",
            "Amazon.com",
            """
                {"histogram":{"data":[
                  {"bin":"DIGITAL=B0CONVERTED:::","values":{"TotalRoyalties":2.0}}
                ]}}
            """.trimIndent(),
        )

        assertEquals(0, report.rows.size)
        assertEquals(1, report.warnings.size)
    }
}
