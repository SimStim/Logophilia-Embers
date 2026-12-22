package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth

/** The per-title estimate requests one month still needs in a run. */
internal data class EstimateWork(
    val month: YearMonth,
    val titleMarketplaces: Boolean = false,
    val titleDaily: Boolean = true,
)

/**
 * The title-estimate work for one run: the current month plus any months
 * queued for an explicit refresh by manual invalidation.
 */
internal data class EstimatePlan(val work: List<EstimateWork>)

/**
 * Decides which monthly per-title requests a run needs.
 *
 * Marketplace totals, native currency rows and the royalty split are derived
 * locally from the one-day `marketplaceOverviewV2` snapshots, so the monthly
 * marketplace overview and unfiltered title table are no longer fetched.
 * What remains monthly is the per-storefront `table/titles` snapshot behind the
 * Visual carousel: its native per-title amounts can only come from that
 * endpoint. It is refreshed for the current month on every run, and older
 * months keep the snapshot they captured while current unless invalidation
 * explicitly queued them with [pendingMonths].
 */
internal fun planEstimates(
    today: LocalDate,
    activeMonths: Set<YearMonth>,
    pendingMonths: Set<YearMonth> = emptySet(),
): EstimatePlan {
    val current = YearMonth.from(today)
    val work = LinkedHashMap<YearMonth, EstimateWork>()
    if (current in activeMonths) {
        work[current] = EstimateWork(
            month = current,
            titleMarketplaces = true,
            titleDaily = true,
        )
    }
    pendingMonths
        .filter { it in activeMonths && it !in work }
        .sortedDescending()
        .forEach { month ->
            work[month] = EstimateWork(
                month = month,
                titleMarketplaces = true,
                titleDaily = true,
            )
        }
    return EstimatePlan(work.values.toList())
}

/**
 * Catch-up work for older active months whose monthly title-estimate family has
 * never completed since the month ended. Current/pending/already-planned months
 * stay in [planEstimates]; old months already handled by the daily title
 * settlement pass skip the duplicate daily request but can still catch up their
 * missing per-storefront marketplace snapshot.
 */
internal fun planTitleEstimateCatchUp(
    activeMonths: Set<YearMonth>,
    currentMonth: YearMonth,
    dailyCompleteMonths: Set<YearMonth>,
    marketplaceCompleteMonths: Set<YearMonth>,
    alreadyPlannedMonths: Set<YearMonth> = emptySet(),
    settlementMonths: Set<YearMonth> = emptySet(),
): EstimatePlan {
    val work = activeMonths
        .asSequence()
        .filter { it != currentMonth && it !in alreadyPlannedMonths }
        .filter { it !in dailyCompleteMonths || it !in marketplaceCompleteMonths }
        .sortedDescending()
        .map { month ->
            EstimateWork(
                month = month,
                titleMarketplaces = month !in marketplaceCompleteMonths,
                titleDaily = month !in dailyCompleteMonths && month !in settlementMonths,
            )
        }
        .filter { it.titleMarketplaces || it.titleDaily }
        .toList()
    return EstimatePlan(work)
}
