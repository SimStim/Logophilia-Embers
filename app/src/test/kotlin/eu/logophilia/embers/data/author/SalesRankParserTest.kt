package eu.logophilia.embers.data.author

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SalesRankParserTest {

    @Test
    fun `best paid rank ignores free promotion days`() {
        val body = """
            {"data":{"B0TEST0001":{"dataPoints":[
              {"date":"2026-05-01T00:00:00Z","historicalSalesRank":12307,"salesRankType":"FREE"},
              {"date":"2026-05-04T00:00:00Z","historicalSalesRank":5831,"salesRankType":"FREE"},
              {"date":"2026-05-12T00:00:00Z","historicalSalesRank":355839,"salesRankType":"PAID"},
              {"date":"2026-11-26T00:00:00Z","historicalSalesRank":334396,"salesRankType":"PAID"},
              {"date":"2026-12-13T00:00:00Z","historicalSalesRank":1620123,"salesRankType":"PAID"}
            ]}}}
        """.trimIndent()

        val history = parseSalesRankHistory(body).getValue("B0TEST0001")
        val best = history.bestPaid()

        assertEquals(334396, best?.rank)
        assertEquals(LocalDate.of(2026, 11, 26), best?.date)
    }

    @Test
    fun `an ASIN with only free days has no paid rank but keeps its free rank`() {
        val body = """
            {"data":{"B0TEST0002":{"dataPoints":[
              {"date":"2026-05-01T00:00:00Z","historicalSalesRank":12307,"salesRankType":"FREE"},
              {"date":"2026-05-02T00:00:00Z","historicalSalesRank":8252,"salesRankType":"FREE"}
            ]}}}
        """.trimIndent()

        val history = parseSalesRankHistory(body).getValue("B0TEST0002")

        assertNull(history.bestPaid())
        assertEquals(8252, history.bestFree()?.rank)
        assertEquals(LocalDate.of(2026, 5, 2), history.bestFree()?.date)
    }

    @Test
    fun `an unclaimed ASIN is an empty history, not an error`() {
        val body = """{"data":{"B000000000":{"dataPoints":[]}}}"""

        val history = parseSalesRankHistory(body).getValue("B000000000")

        assertEquals(emptyList<SalesRankPoint>(), history.points)
        assertNull(history.bestPaid())
    }

    @Test
    fun `malformed bodies produce no histories`() {
        assertEquals(emptyMap<String, SalesRankHistory>(), parseSalesRankHistory("not json"))
        assertEquals(emptyMap<String, SalesRankHistory>(), parseSalesRankHistory("{}"))
    }

    @Test
    fun `author id comes from the current claim`() {
        val html = """
            <html><body>
            <script id="__data__" type="application/json">
              {"account":{"claims":[
                {"amazonAuthorId":"old","approved":true,"current":false},
                {"amazonAuthorId":"current-author","approved":true,"current":true}
              ]}}
            </script>
            </body></html>
        """.trimIndent()

        assertEquals("current-author", extractAuthorId(html))
    }

    @Test
    fun `author id falls back to an approved claim`() {
        val html = """
            <html><body>
            <script id="__data__" type="application/json">
              {"account":{"claims":[
                {"amazonAuthorId":"approved-author","approved":true}
              ]}}
            </script>
            </body></html>
        """.trimIndent()

        assertEquals("approved-author", extractAuthorId(html))
    }

    @Test
    fun `a sign-in page has no author id`() {
        assertNull(extractAuthorId("<html><title>Amazon Sign-In</title></html>"))
    }
}
