package eu.logophilia.embers.data.sync

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRoyaltyPlannerTest {

    private val today = LocalDate.of(2026, 12, 16)
    private val yesterday = today.minusDays(1)
    private val settleThrough = today.minusDays(SettlementPolicy.SETTLE_AFTER_DAYS)

    @Test
    fun `today is always fetched`() {
        val plan = plan()

        assertEquals(listOf(today), plan)
    }

    @Test
    fun `a first run backfills active days within the hard cap, newest first`() {
        val days = setOf(
            settleThrough.minusDays(1),
            LocalDate.of(2026, 12, 14),
            yesterday,
            today,
        )

        val plan = plan(activityDays = days)

        assertEquals(listOf(today, yesterday, LocalDate.of(2026, 12, 14)), plan)
        assertTrue(plan.none { it.isBefore(settleThrough) })
    }

    @Test
    fun `a finalized day is left alone`() {
        val rows = setOf(LocalDate.of(2026, 12, 14), yesterday)
        val finalized = setOf(LocalDate.of(2026, 12, 14))

        val first = plan(
            activityDays = rows,
            daysWithRows = rows,
            finalizedDays = finalized,
        )
        assertEquals(listOf(today, yesterday), first)

        val second = plan(
            activityDays = rows,
            daysWithRows = rows,
            finalizedDays = finalized + yesterday,
        )
        assertEquals(listOf(today), second)
    }

    @Test
    fun `a missing past day is fetched with one day before it`() {
        val day = LocalDate.of(2026, 12, 10)
        val before = day.minusDays(1)

        val plan = plan(
            activityDays = setOf(before, day),
            daysWithRows = setOf(before),
            finalizedDays = setOf(before, yesterday),
        )

        assertEquals(listOf(today, day, before), plan)
    }

    @Test
    fun `a finalized day with no activity is not requested`() {
        val closed = LocalDate.of(2026, 12, 14)
        val plan = plan(
            activityDays = setOf(closed),
            daysWithRows = setOf(closed),
            finalizedDays = setOf(closed, yesterday),
        )

        assertEquals(listOf(today), plan)
    }

    @Test
    fun `a finalized but recently closed day waits for settlement`() {
        val day = settleThrough.plusDays(1)
        val plan = plan(
            activityDays = setOf(day),
            daysWithRows = setOf(day),
            finalizedDays = setOf(day, yesterday),
        )

        assertEquals(listOf(today), plan)
    }

    @Test
    fun `a day at the hard cap is settled once and not requested again`() {
        val day = settleThrough

        val before = plan(
            activityDays = setOf(day),
            daysWithRows = setOf(day),
            finalizedDays = setOf(day, yesterday),
        )
        assertEquals(listOf(today, day), before)

        val after = plan(
            activityDays = setOf(day),
            daysWithRows = setOf(day),
            finalizedDays = setOf(day, yesterday),
            settledDays = setOf(day),
        )
        assertEquals(listOf(today), after)
    }

    @Test
    fun `a day before the hard cap is never requested`() {
        val day = settleThrough.minusDays(1)

        val plan = plan(
            activityDays = setOf(day),
            finalizedDays = setOf(yesterday),
        )

        assertEquals(listOf(today), plan)
    }

    @Test
    fun `the hard cap is the same cutoff as settlement`() {
        val plan = plan(
            activityDays = setOf(
                settleThrough.minusDays(1),
                settleThrough,
            ),
            finalizedDays = setOf(yesterday),
        )

        assertEquals(SettlementPolicy.settledThrough(today), settleThrough)
        assertEquals(listOf(today, settleThrough), plan)
        assertTrue(plan.none { it.isBefore(SettlementPolicy.settledThrough(today)) })
    }

    @Test
    fun `old unsettled activity days are planned for daily settlement newest first`() {
        val days = setOf(
            settleThrough.minusDays(2),
            settleThrough.minusDays(1),
            settleThrough,
            settleThrough.plusDays(1),
        )

        val plan = planDailyRoyaltySettlement(
            today = today,
            activityDays = days,
            settledDays = setOf(settleThrough),
        )

        assertEquals(
            listOf(settleThrough.minusDays(1), settleThrough.minusDays(2)),
            plan,
        )
        assertTrue(plan.all { it.isBefore(settleThrough) })
    }

    @Test
    fun `daily settlement skips settled and recent days`() {
        val plan = planDailyRoyaltySettlement(
            today = today,
            activityDays = setOf(settleThrough.minusDays(1), settleThrough.plusDays(1)),
            settledDays = setOf(settleThrough.minusDays(1)),
        )

        assertTrue(plan.isEmpty())
    }

    @Test
    fun `a zero day that was fetched while current is still finalized`() {
        val plan = plan(daysWithRows = setOf(yesterday))

        assertEquals(listOf(today, yesterday), plan)
    }

    @Test
    fun `the overlap does not reach before the oldest known day`() {
        val oldest = LocalDate.of(2026, 12, 14)
        val plan = plan(
            activityDays = setOf(oldest, yesterday),
            daysWithRows = setOf(yesterday),
            finalizedDays = setOf(yesterday),
        )

        assertEquals(listOf(today, oldest), plan)
        assertTrue(plan.none { it.isBefore(oldest) })
    }

    @Test
    fun `the two-day consolidation window is fetched without an overlap re-fetch`() {
        val day = LocalDate.of(2026, 12, 17)
        val twoDaysAgo = LocalDate.of(2026, 12, 15)
        val threeDaysAgo = LocalDate.of(2026, 12, 14)
        val yesterday = LocalDate.of(2026, 12, 16)

        val plan = planDailyRoyalties(
            today = day,
            activityDays = setOf(threeDaysAgo, twoDaysAgo, yesterday, day),
            fetchedDays = setOf(threeDaysAgo, twoDaysAgo, yesterday),
            finalizedDays = setOf(threeDaysAgo),
            settledDays = emptySet(),
        )

        assertEquals(listOf(day, yesterday, twoDaysAgo), plan)
    }

    @Test
    fun `the day-before-yesterday is finalized after a fetch two days later`() {
        val day = LocalDate.of(2026, 12, 18)
        val twoDaysAgo = LocalDate.of(2026, 12, 16)
        val yesterday = LocalDate.of(2026, 12, 17)
        val previous = LocalDate.of(2026, 12, 15)

        val plan = planDailyRoyalties(
            today = day,
            activityDays = setOf(previous, twoDaysAgo, yesterday, day),
            fetchedDays = setOf(previous, twoDaysAgo, yesterday),
            finalizedDays = setOf(previous),
            settledDays = emptySet(),
        )

        assertEquals(listOf(day, yesterday, twoDaysAgo), plan)
    }

    private fun plan(
        activityDays: Set<LocalDate> = emptySet(),
        daysWithRows: Set<LocalDate> = emptySet(),
        finalizedDays: Set<LocalDate> = emptySet(),
        settledDays: Set<LocalDate> = emptySet(),
    ): List<LocalDate> = planDailyRoyalties(
        today = today,
        activityDays = activityDays,
        fetchedDays = daysWithRows,
        finalizedDays = finalizedDays,
        settledDays = settledDays,
    )
}
