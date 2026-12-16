package eu.logophilia.embers.data.sync

import java.time.LocalDate
import java.time.YearMonth

/** The estimate requests one month still needs in a run. */
internal data class EstimateWork(
    val month: YearMonth,
    val titles: Boolean = false,
    val marketplace: Boolean = false,
    val titleMarketplaces: Boolean = false,
    val settle: Boolean = false,
)

/**
 * The estimate work for one run: the current month first, then every month
 * that still needs a snapshot, oldest first.
 */
internal data class EstimatePlan(val work: List<EstimateWork>)

/**
 * Decides which estimate requests a run needs.
 *
 * The current month is refreshed by every run: it drives the Home tables and
 * the visualisations, and Amazon keeps changing it until the month closes.
 *
 * A non-current month is fetched at most twice in its life: once if it has no
 * snapshot at all (a new install or a rebuilt database), and once more when it
 * is [SettlementPolicy.SETTLE_AFTER_DAYS] past its end. The second fetch is
 * the settlement; after it succeeds the month is recorded as settled and never
 * requested again. Between those points its values are allowed to drift.
 *
 * Only the marketplace overview is requested for a non-current month. The
 * per-title and per-storefront snapshots are used by the current month's
 * views, and an old month keeps whatever it stored while it was current.
 */
internal fun planEstimates(
    today: LocalDate,
    activeMonths: Set<YearMonth>,
    settledMonths: Set<String>,
    monthsWithSnapshot: Set<YearMonth>,
): EstimatePlan {
    val current = YearMonth.from(today)
    val work = LinkedHashMap<YearMonth, EstimateWork>()

    if (current in activeMonths) {
        work[current] = EstimateWork(
            month = current,
            titles = true,
            marketplace = true,
            titleMarketplaces = true,
        )
    }

    for (month in activeMonths.sorted()) {
        if (month == current) continue
        val settle = SettlementPolicy.settleable(month, today) &&
            month.toString() !in settledMonths
        val missing = month !in monthsWithSnapshot
        if (settle || missing) {
            work[month] = EstimateWork(
                month = month,
                marketplace = true,
                settle = settle,
            )
        }
    }

    return EstimatePlan(work.values.toList())
}
