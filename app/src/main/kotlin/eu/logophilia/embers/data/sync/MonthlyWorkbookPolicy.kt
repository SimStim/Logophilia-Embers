package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth

/**
 * Chooses the start of a routine MONTH workbook refresh.
 *
 * Normal operation re-reads the previous month. If the last successful seed
 * or refresh is older than that routine window, the start expands to the month
 * of that last success so a long sync gap does not leave intermediate months
 * unread. Explicitly queued invalidation months can widen it further.
 */
internal object MonthlyWorkbookPolicy {

    fun routineStart(today: LocalDate): LocalDate =
        today.withDayOfMonth(1).minusMonths(1)

    fun refreshStart(
        today: LocalDate,
        lastSuccessfulSyncDate: LocalDate?,
        pendingMonths: Collection<YearMonth>,
    ): LocalDate {
        var start = routineStart(today)
        if (lastSuccessfulSyncDate != null) {
            val catchUpStart = YearMonth.from(lastSuccessfulSyncDate).atDay(1)
            if (catchUpStart.isBefore(start)) start = catchUpStart
        }
        val pendingStart = pendingMonths.minOrNull()?.atDay(1)
        if (pendingStart != null && pendingStart.isBefore(start)) start = pendingStart
        return start
    }
}
