package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth

/** The per-title estimate requests one month still needs in a run. */
internal data class EstimateWork(
    val month: YearMonth,
    val titleMarketplaces: Boolean = false,
)

/**
 * The title-estimate work for one run. Only the current month can still
 * change, so older months are never requested again.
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
 * months keep the snapshot they captured while current.
 */
internal fun planEstimates(
    today: LocalDate,
    activeMonths: Set<YearMonth>,
): EstimatePlan {
    val current = YearMonth.from(today)
    if (current !in activeMonths) return EstimatePlan(emptyList())
    return EstimatePlan(
        listOf(
            EstimateWork(
                month = current,
                titleMarketplaces = true,
            ),
        ),
    )
}
