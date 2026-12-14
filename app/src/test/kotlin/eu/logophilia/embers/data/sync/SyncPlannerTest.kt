package eu.logophilia.embers.data.sync

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {

    @Test
    fun `full backfill stays within the 90 day cap`() {
        val from = LocalDate.of(2024, 5, 1)
        val to = LocalDate.of(2026, 12, 13)
        val windows = SyncPlanner.windows(from, to)

        assertEquals(11, windows.size)
        assertEquals(from, windows.first().start)
        assertEquals(to, windows.last().endInclusive)

        for (window in windows) {
            val days = window.endInclusive.toEpochDay() - window.start.toEpochDay() + 1
            assertTrue("window $window has $days days", days in 1..90)
        }

        for (index in 1 until windows.size) {
            assertEquals(
                windows[index - 1].endInclusive.plusDays(1),
                windows[index].start,
            )
        }
    }

    @Test
    fun `exactly ninety days is a single window`() {
        val from = LocalDate.of(2024, 5, 1)
        val to = from.plusDays(89)
        val windows = SyncPlanner.windows(from, to)

        assertEquals(1, windows.size)
        assertEquals(from, windows.single().start)
        assertEquals(to, windows.single().endInclusive)
    }

    @Test
    fun `ninety one days splits into two`() {
        val from = LocalDate.of(2024, 5, 1)
        val to = from.plusDays(90)
        val windows = SyncPlanner.windows(from, to)

        assertEquals(2, windows.size)
        assertEquals(from.plusDays(89), windows[0].endInclusive)
        assertEquals(to, windows[1].endInclusive)
    }

    @Test
    fun `single day is one window`() {
        val day = LocalDate.of(2026, 12, 13)
        val windows = SyncPlanner.windows(day, day)

        assertEquals(1, windows.size)
        assertEquals(day, windows.single().start)
        assertEquals(day, windows.single().endInclusive)
    }

    @Test
    fun `empty range produces no windows`() {
        assertTrue(
            SyncPlanner.windows(
                LocalDate.of(2026, 12, 13),
                LocalDate.of(2026, 12, 12),
            ).isEmpty(),
        )
    }

    @Test
    fun `incremental start re-reads the overlap`() {
        val today = LocalDate.of(2026, 12, 13)
        assertEquals(
            today.minusDays(7),
            SyncPlanner.incrementalStart(today, today),
        )
    }

    @Test
    fun `incremental start reaches back across a long gap`() {
        val today = LocalDate.of(2026, 12, 13)
        val newest = today.minusDays(30)
        assertEquals(
            newest.plusDays(1),
            SyncPlanner.incrementalStart(newest, today),
        )
    }

    @Test
    fun `incremental start never goes into the future`() {
        val today = LocalDate.of(2026, 12, 13)
        val start = SyncPlanner.incrementalStart(today.plusDays(5), today)
        assertFalse(start.isAfter(today))
    }
}
