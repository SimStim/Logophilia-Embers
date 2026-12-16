package eu.logophilia.embers.ui.components

import eu.logophilia.embers.data.TitleBsr
import eu.logophilia.embers.data.db.DayTitleRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleActivityTest {

    @Test
    fun `maps BSR and sorts by combined activity then title`() {
        val rows = listOf(
            DayTitleRow("2026-12-16", "B0A", "Beta", paidUnits = 1.0, freeUnits = 0.0, pages = 5.0),
            DayTitleRow("2026-12-16", "B0B", "Alpha", paidUnits = 2.0, freeUnits = 0.0, pages = 10.0),
            DayTitleRow("2026-12-16", "B0C", "Gamma", paidUnits = 0.0, freeUnits = 1.0, pages = 14.0),
        )
        val bsr = mapOf(
            "B0A" to TitleBsr("B0A", 123, "2026-11-26", fetchedAt = 1L),
            "B0B" to TitleBsr("B0B", null, null, fetchedAt = 1L),
        )

        val result = rows.toTitleActivities(bsr)

        assertEquals(listOf("B0C", "B0B", "B0A"), result.map { it.asin })
        val first = result.first { it.asin == "B0A" }
        assertEquals(123, first.bsr)
        assertEquals(LocalDate.of(2026, 11, 26), first.bsrDate)
        assertNull(result.first { it.asin == "B0C" }.bsr)
    }

    @Test
    fun `equal activity falls back to title`() {
        val rows = listOf(
            DayTitleRow("2026-12-16", "B0A", "Zeta", paidUnits = 1.0, freeUnits = 0.0, pages = 5.0),
            DayTitleRow("2026-12-16", "B0B", "Alpha", paidUnits = 1.0, freeUnits = 0.0, pages = 5.0),
        )

        assertEquals(listOf("B0B", "B0A"), rows.toTitleActivities(emptyMap()).map { it.asin })
    }
}
