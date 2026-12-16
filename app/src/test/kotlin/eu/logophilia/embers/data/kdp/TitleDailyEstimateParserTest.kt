package eu.logophilia.embers.data.kdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleDailyEstimateParserTest {

    private val parser = TitleDailyEstimateParser()

    @Test
    fun `parses daily title rows with order and pages split`() {
        val report = parser.parse(
            month = "2026-12",
            body = """
                {
                  "nestedHistogram": {
                    "histogramList": [
                      {
                        "title": "2026-12-01",
                        "data": [
                          {
                            "bin": "DIGITAL=B0GPXTV979:::",
                            "values": {
                              "TotalRoyalties": 0.23,
                              "PagesReadRoyalties": 0.23,
                              "TotalMarketplaceRoyalties": 0.19
                            }
                          },
                          {
                            "bin": "DIGITAL=B0HLX8DDNL:::",
                            "values": {
                              "TotalRoyalties": 1.83,
                              "TotalMarketplaceRoyalties": 1.97
                            }
                          }
                        ]
                      },
                      {
                        "title": "2026-12-02",
                        "data": [
                          {
                            "bin": "DIGITAL=B0HLX8DDNL:::",
                            "values": {
                              "TotalRoyalties": 0.05,
                              "PagesReadRoyalties": 0.05
                            }
                          }
                        ]
                      }
                    ],
                    "props": {
                      "preferredCurrency": "EUR"
                    }
                  }
                }
            """.trimIndent(),
        )

        assertEquals("EUR", report.currency)
        assertEquals(3, report.rows.size)
        val day1 = report.rows.first { it.date == "2026-12-01" && it.asin == "B0GPXTV979" }
        assertEquals(0.0, day1.orderRoyalty, 1e-9)
        assertEquals(0.23, day1.pagesReadRoyalty, 1e-9)
        val day2 = report.rows.first { it.date == "2026-12-02" && it.asin == "B0HLX8DDNL" }
        assertEquals(0.0, day2.orderRoyalty, 1e-9)
        assertEquals(0.05, day2.pagesReadRoyalty, 1e-9)
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun `sums duplicate day and bin rows and skips outside months or bad bins`() {
        val report = parser.parse(
            month = "2026-12",
            body = """
                {
                  "nestedHistogram": {
                    "histogramList": [
                      {
                        "title": "2026-11-30",
                        "data": [
                          {
                            "bin": "DIGITAL=B0A:::",
                            "values": { "TotalRoyalties": 9.0 }
                          }
                        ]
                      },
                      {
                        "title": "2026-12-03",
                        "data": [
                          {
                            "bin": "DIGITAL=B0A:::",
                            "values": { "TotalRoyalties": 0.30 }
                          },
                          {
                            "bin": "DIGITAL=B0A:::",
                            "values": { "TotalRoyalties": 0.20 }
                          },
                          {
                            "bin": "DIGITAL=[internal]:::",
                            "values": { "TotalRoyalties": 5.0 }
                          }
                        ]
                      }
                    ]
                  }
                }
            """.trimIndent(),
            fallbackCurrency = "EUR",
        )

        assertEquals("EUR", report.currency)
        val row = report.rows.single()
        assertEquals("2026-12-03", row.date)
        assertEquals("B0A", row.asin)
        assertEquals(0.50, row.totalRoyalty, 1e-9)
        assertEquals(2, report.warnings.size)
    }

    @Test
    fun `missing nested histogram returns an empty report`() {
        val report = parser.parse("2026-12", "{}", "EUR")

        assertEquals("EUR", report.currency)
        assertTrue(report.rows.isEmpty())
    }
}
