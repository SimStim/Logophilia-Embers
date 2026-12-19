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

    @Test
    fun `the current month gets only the per-storefront title snapshots`() {
        val plan = plan(active = setOf(current))

        assertEquals(
            listOf(EstimateWork(month = current, titleMarketplaces = true)),
            plan.work,
        )
    }

    @Test
    fun `older months are never requested again`() {
        val plan = plan(active = setOf(current, previous))

        assertEquals(
            listOf(EstimateWork(month = current, titleMarketplaces = true)),
            plan.work,
        )
    }

    @Test
    fun `no current activity means no monthly title work`() {
        val plan = plan(active = setOf(previous))

        assertTrue(plan.work.isEmpty())
    }

    @Test
    fun `an empty account has no monthly title work`() {
        val plan = plan(active = emptySet())

        assertTrue(plan.work.isEmpty())
    }

    @Test
    fun `a pending older month is included for explicit refresh`() {
        val plan = plan(active = setOf(current, previous), pending = setOf(previous))

        assertEquals(
            listOf(
                EstimateWork(month = current, titleMarketplaces = true),
                EstimateWork(month = previous, titleMarketplaces = true),
            ),
            plan.work,
        )
    }

    @Test
    fun `a pending month without activity is not requested`() {
        val plan = plan(active = setOf(current), pending = setOf(previous))

        assertEquals(
            listOf(EstimateWork(month = current, titleMarketplaces = true)),
            plan.work,
        )
    }

    private fun plan(
        active: Set<YearMonth>,
        pending: Set<YearMonth> = emptySet(),
    ): EstimatePlan = planEstimates(
        today = today,
        activeMonths = active,
        pendingMonths = pending,
    )
}
