package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyWorkbookPolicyTest {

    private val today = LocalDate.of(2026, 12, 21)
    private val current = YearMonth.of(2026, 12)
    private val previous = YearMonth.of(2026, 11)

    @Test
    fun `normal refresh starts at the previous month`() {
        assertEquals(
            previous.atDay(1),
            MonthlyWorkbookPolicy.refreshStart(
                today = today,
                lastSuccessfulSyncDate = LocalDate.of(2026, 12, 20),
                pendingMonths = emptySet(),
            ),
        )
    }

    @Test
    fun `a recent sync in the current month leaves the routine start unchanged`() {
        assertEquals(
            previous.atDay(1),
            MonthlyWorkbookPolicy.refreshStart(
                today = today,
                lastSuccessfulSyncDate = LocalDate.of(2026, 12, 1),
                pendingMonths = emptySet(),
            ),
        )
    }

    @Test
    fun `a long gap widens the start to the last successful sync month`() {
        assertEquals(
            LocalDate.of(2026, 6, 1),
            MonthlyWorkbookPolicy.refreshStart(
                today = today,
                lastSuccessfulSyncDate = LocalDate.of(2026, 6, 15),
                pendingMonths = emptySet(),
            ),
        )
    }

    @Test
    fun `explicitly queued older months widen the start further`() {
        assertEquals(
            LocalDate.of(2026, 10, 1),
            MonthlyWorkbookPolicy.refreshStart(
                today = today,
                lastSuccessfulSyncDate = LocalDate.of(2026, 12, 20),
                pendingMonths = setOf(YearMonth.of(2026, 10)),
            ),
        )
    }

    @Test
    fun `a missing last success keeps the routine previous month`() {
        assertEquals(
            previous.atDay(1),
            MonthlyWorkbookPolicy.refreshStart(
                today = today,
                lastSuccessfulSyncDate = null,
                pendingMonths = listOf(current),
            ),
        )
    }
}
