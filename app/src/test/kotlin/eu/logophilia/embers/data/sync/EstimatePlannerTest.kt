package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EstimatePlannerTest {

    private val today = LocalDate.of(2026, 12, 15)
    private val current = YearMonth.of(2026, 12)
    private val previous = YearMonth.of(2026, 11)
    private val settleableMonth = YearMonth.of(2026, 9)
    private val oldMonth = YearMonth.of(2025, 1)

    @Test
    fun `the current month gets every family`() {
        val plan = plan(active = setOf(current))

        assertEquals(
            listOf(
                EstimateWork(
                    month = current,
                    titles = true,
                    marketplace = true,
                    titleMarketplaces = true,
                ),
            ),
            plan.work,
        )
    }

    @Test
    fun `a non-current month with a snapshot is left alone`() {
        val plan = plan(
            active = setOf(current, previous),
            snapshots = setOf(current, previous),
        )

        assertEquals(listOf(current), plan.work.map { it.month })
    }

    @Test
    fun `a month without a snapshot is fetched once without settling`() {
        val plan = plan(
            active = setOf(current, previous),
            snapshots = setOf(current),
        )

        assertEquals(
            listOf(
                EstimateWork(
                    month = current,
                    titles = true,
                    marketplace = true,
                    titleMarketplaces = true,
                ),
                EstimateWork(month = previous, marketplace = true),
            ),
            plan.work,
        )
    }

    @Test
    fun `a settleable month is fetched and marked settled`() {
        val plan = plan(
            active = setOf(current, settleableMonth),
            snapshots = setOf(current, settleableMonth),
        )

        assertEquals(
            listOf(
                EstimateWork(
                    month = current,
                    titles = true,
                    marketplace = true,
                    titleMarketplaces = true,
                ),
                EstimateWork(month = settleableMonth, marketplace = true, settle = true),
            ),
            plan.work,
        )
    }

    @Test
    fun `a settled month is not planned again`() {
        val plan = plan(
            active = setOf(current, settleableMonth),
            snapshots = setOf(current, settleableMonth),
            settled = setOf(settleableMonth.toString()),
        )

        assertEquals(listOf(current), plan.work.map { it.month })
    }

    @Test
    fun `settlement runs oldest first`() {
        val plan = plan(
            active = setOf(current, previous, settleableMonth, oldMonth),
            snapshots = setOf(current, previous, settleableMonth, oldMonth),
        )

        assertEquals(
            listOf(current, oldMonth, settleableMonth),
            plan.work.map { it.month },
        )
    }

    @Test
    fun `a month with no activity is never planned`() {
        val plan = plan(active = setOf(previous))

        assertTrue(plan.work.isEmpty())
    }

    @Test
    fun `the current month is refreshed even if it was marked settled`() {
        val plan = plan(
            active = setOf(current),
            snapshots = setOf(current),
            settled = setOf(current.toString()),
        )

        assertEquals(listOf(current), plan.work.map { it.month })
        assertTrue(plan.work.single().titles)
    }

    private fun plan(
        active: Set<YearMonth>,
        snapshots: Set<YearMonth> = active,
        settled: Set<String> = emptySet(),
    ): EstimatePlan = planEstimates(
        today = today,
        activeMonths = active,
        settledMonths = settled,
        monthsWithSnapshot = snapshots,
    )
}
