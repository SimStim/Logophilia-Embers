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
    fun `incremental start asks for today when today is already stored`() {
        val today = LocalDate.of(2026, 12, 13)
        assertEquals(today, SyncPlanner.incrementalStart(today, today))
    }

    @Test
    fun `incremental start asks for today when yesterday is stored`() {
        val today = LocalDate.of(2026, 12, 13)
        assertEquals(today, SyncPlanner.incrementalStart(today.minusDays(1), today))
    }

    @Test
    fun `incremental start with nothing stored asks for today`() {
        val today = LocalDate.of(2026, 12, 13)
        assertEquals(today, SyncPlanner.incrementalStart(null, today))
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

    @Test
    fun `backwards window ends at the requested day and caps at ninety days`() {
        val end = LocalDate.of(2026, 12, 13)
        val window = SyncPlanner.windowEndingAt(end)

        assertEquals(end, window.endInclusive)
        assertEquals(end.minusDays(89), window.start)
        assertEquals(90L, window.endInclusive.toEpochDay() - window.start.toEpochDay() + 1)
    }

    @Test
    fun `backwards window is clamped at the safety floor`() {
        val window = SyncPlanner.windowEndingAt(LocalDate.of(2007, 2, 1))

        assertEquals(SyncPlanner.EARLIEST, window.start)
        assertEquals(LocalDate.of(2007, 2, 1), window.endInclusive)
    }

    @Test
    fun `backwards walk from December 2026 stops after covering August 2024`() {
        // Simulates this account: first activity 2024-08-02. A window is empty
        // when its end is before the first activity. The walk must pass through
        // August 2024 and stop on the window before it, not on a December date.
        val firstSale = LocalDate.of(2024, 8, 2)
        var end = LocalDate.of(2026, 12, 14)
        var lastActive: ClosedRange<LocalDate>? = null
        var emptyWindow: ClosedRange<LocalDate>? = null

        while (!end.isBefore(SyncPlanner.EARLIEST)) {
            val window = SyncPlanner.windowEndingAt(end)
            if (window.endInclusive.isBefore(firstSale)) {
                emptyWindow = window
                break
            }
            lastActive = window
            end = window.start.minusDays(1)
        }

        assertEquals(LocalDate.of(2024, 6, 28), lastActive?.start)
        assertTrue(firstSale in lastActive!!)
        assertEquals(LocalDate.of(2024, 3, 30), emptyWindow?.start)
        assertEquals(LocalDate.of(2024, 6, 27), emptyWindow?.endInclusive)
    }

    @Test
    fun `backwards walk always terminates at the safety floor`() {
        var end = LocalDate.of(2026, 12, 13)
        var windows = 0
        while (!end.isBefore(SyncPlanner.EARLIEST)) {
            val window = SyncPlanner.windowEndingAt(end)
            windows++
            val days = window.endInclusive.toEpochDay() - window.start.toEpochDay() + 1
            assertTrue("window $window has $days days", days in 1..90)
            end = window.start.minusDays(1)
            assertTrue("walk did not terminate", windows < 200)
        }

        assertTrue(end.isBefore(SyncPlanner.EARLIEST))
        assertTrue("a 20-year history should need many windows", windows > 80)
    }

    @Test
    fun `settlement covers the whole history when it was never settled`() {
        val today = LocalDate.of(2026, 12, 13)
        val oldest = LocalDate.of(2024, 8, 2)
        val windows = SyncPlanner.settlementWindows(null, oldest, today)

        assertEquals(oldest, windows.first().start)
        assertEquals(today.minusDays(65), windows.last().endInclusive)
        for (window in windows) {
            val days = window.endInclusive.toEpochDay() - window.start.toEpochDay() + 1
            assertTrue("window $window has $days days", days in 1..90)
        }
    }

    @Test
    fun `settlement resumes after the watermark`() {
        val today = LocalDate.of(2026, 12, 13)
        val watermark = today.minusDays(70)
        val window = SyncPlanner.settlementWindows(
            dailySettledThrough = watermark,
            oldest = LocalDate.of(2024, 8, 2),
            today = today,
        ).single()

        assertEquals(watermark.plusDays(1), window.start)
        assertEquals(today.minusDays(65), window.endInclusive)
    }

    @Test
    fun `settlement does nothing when the watermark has reached the cutoff`() {
        val today = LocalDate.of(2026, 12, 13)
        assertTrue(
            SyncPlanner.settlementWindows(
                dailySettledThrough = today.minusDays(65),
                oldest = LocalDate.of(2024, 8, 2),
                today = today,
            ).isEmpty(),
        )
    }

    @Test
    fun `settlement does nothing before a day is old enough`() {
        val today = LocalDate.of(2026, 12, 13)
        assertTrue(
            SyncPlanner.settlementWindows(
                dailySettledThrough = null,
                oldest = today.minusDays(10),
                today = today,
            ).isEmpty(),
        )
    }
}
