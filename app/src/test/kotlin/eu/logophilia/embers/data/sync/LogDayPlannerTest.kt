package eu.logophilia.embers.data.sync

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogDayPlannerTest {

    private val today = LocalDate.of(2026, 12, 16)
    private val yesterday = today.minusDays(1)
    private val recentStart = SettlementPolicy.settledThrough(today).plusDays(1)

    @Test
    fun `today is always fetched when past days are finalized`() {
        val oldest = today.minusDays(30)
        val ranges = plan(
            oldest = oldest,
            finalizedDays = days(oldest, yesterday),
        )

        assertEquals(listOf(today..today), ranges)
    }

    @Test
    fun `today is still fetched when a finalized marker already exists`() {
        val oldest = today.minusDays(30)
        val ranges = plan(
            oldest = oldest,
            finalizedDays = days(oldest, today),
        )

        assertEquals(listOf(today..today), ranges)
    }

    @Test
    fun `an unfinalized yesterday is fetched with today in one range`() {
        val oldest = today.minusDays(30)
        val ranges = plan(
            oldest = oldest,
            finalizedDays = days(oldest, today.minusDays(2)),
        )

        assertEquals(listOf(yesterday..today), ranges)
    }

    @Test
    fun `a finalized past day is left alone`() {
        val oldest = today.minusDays(30)
        val ranges = plan(
            oldest = oldest,
            finalizedDays = days(oldest, yesterday),
        )

        assertEquals(listOf(today..today), ranges)
    }

    @Test
    fun `all missing days after a skipped sync are fetched together`() {
        val oldest = today.minusDays(30)
        val ranges = plan(
            oldest = oldest,
            finalizedDays = days(oldest, today.minusDays(4)),
        )

        assertEquals(listOf(today.minusDays(3)..today), ranges)
    }

    @Test
    fun `unfinalized days separated by finalized days use separate ranges`() {
        val oldest = today.minusDays(30)
        val first = today.minusDays(5)
        val finalized = days(oldest, first.minusDays(1)) +
            days(first.plusDays(1), first.plusDays(3))
        val ranges = plan(
            oldest = oldest,
            finalizedDays = finalized,
        )

        assertEquals(listOf(first..first, yesterday..today), ranges)
    }

    @Test
    fun `days before the oldest fetched day are not requested`() {
        val oldest = today.minusDays(3)
        val ranges = plan(
            oldest = oldest,
            finalizedDays = emptySet(),
        )

        assertEquals(listOf(oldest..today), ranges)
    }

    @Test
    fun `the recent window starts after the shared settlement cutoff`() {
        val ranges = plan(
            oldest = today.minusDays(400),
            finalizedDays = emptySet(),
        )

        assertEquals(listOf(recentStart..today), ranges)
        assertEquals(SettlementPolicy.settledThrough(today).plusDays(1), ranges.single().start)
    }

    @Test
    fun `a settled day is never requested again`() {
        val oldest = today.minusDays(30)
        val settled = today.minusDays(2)
        val finalized = days(oldest, settled.minusDays(1)) + yesterday
        val ranges = plan(
            oldest = oldest,
            finalizedDays = finalized,
            settledDays = setOf(settled),
        )

        assertEquals(listOf(today..today), ranges)
    }

    @Test
    fun `an empty account with no oldest day checks only today`() {
        val ranges = plan(oldest = null)

        assertEquals(listOf(today..today), ranges)
    }

    @Test
    fun `the unfinalized eight-day consolidation window is fetched together`() {
        val day = LocalDate.of(2026, 12, 17)
        val oldest = day.minusDays(30)
        val ranges = planLogDays(
            today = day,
            oldest = oldest,
            finalizedDays = days(oldest, day.minusDays(9)),
        )

        assertEquals(listOf(day.minusDays(8)..day), ranges)
    }

    @Test
    fun `needed days are kept within the ninety day request cap`() {
        val ranges = plan(
            oldest = today.minusDays(400),
            finalizedDays = emptySet(),
        )

        assertTrue(ranges.all { range ->
            val days = range.endInclusive.toEpochDay() - range.start.toEpochDay() + 1
            days in 1..90
        })
    }

    private fun plan(
        oldest: LocalDate? = today.minusDays(30),
        finalizedDays: Set<LocalDate> = emptySet(),
        settledDays: Set<LocalDate> = emptySet(),
    ): List<ClosedRange<LocalDate>> = planLogDays(
        today = today,
        oldest = oldest,
        finalizedDays = finalizedDays,
        settledDays = settledDays,
    )

    private fun days(start: LocalDate, end: LocalDate): Set<LocalDate> = buildSet {
        var date = start
        while (!date.isAfter(end)) {
            add(date)
            date = date.plusDays(1)
        }
    }
}
