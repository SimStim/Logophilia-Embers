package eu.logophilia.embers.data

import androidx.room.withTransaction
import eu.logophilia.embers.data.db.DayTitleRow
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.db.EstimateMonthStateEntity
import eu.logophilia.embers.data.db.LogDayStateEntity
import eu.logophilia.embers.data.db.RoyaltyDayStateEntity
import eu.logophilia.embers.data.db.SummarySnapshotEntity
import eu.logophilia.embers.data.db.TitleBsrEntity
import eu.logophilia.embers.data.db.TitleEstimateSyncStateEntity
import eu.logophilia.embers.data.kdp.ParsedEstimateReport
import eu.logophilia.embers.data.kdp.ParsedMarketplaceEstimateReport
import eu.logophilia.embers.data.kdp.ParsedReport
import eu.logophilia.embers.data.kdp.ParsedTitleDailyEstimateReport
import eu.logophilia.embers.data.kdp.ParsedTitleMarketplaceEstimateReport
import eu.logophilia.embers.data.sync.SettlementPolicy
import java.io.InputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LibrarySummary(
    val days: Int,
    val oldestDay: String?,
    val newestDay: String?,
    val titles: Int,
)

/**
 * Single entry point for the UI. Owns the database handle and the ingestor so
 * screens never touch Room directly.
 */
class EmbersRepository(val database: EmbersDatabase) {

    private val dataChanged = AtomicBoolean(false)
    private val dataGeneration = AtomicLong(0L)
    private val snapshotMutex = Mutex()
    private val _snapshotVersion = MutableStateFlow(0L)

    /**
     * One trigger for the views after a post-sync snapshot has been committed.
     * It only advances when calculations actually ran; no table observers are
     * active between syncs.
     */
    val snapshotVersion: StateFlow<Long> = _snapshotVersion.asStateFlow()

    private val ingestor = ReportIngestor(database) { markDataChanged() }

    private fun markDataChanged() {
        dataGeneration.incrementAndGet()
        dataChanged.set(true)
    }

    /** One-shot raw rows for the Log screen; it groups them on load. */
    suspend fun allDayTitleRows(): List<DayTitleRow> = database.activityDao().allDayTitles()

    /** Months with Log activity, newest first; fetched once per Log reload. */
    suspend fun dayMonths(): List<String> = database.activityDao().monthsWithEntries()

    /** One day's active titles, ready for the shared Log/Day row model. */
    suspend fun dayTitleRows(date: LocalDate = LocalDate.now()): List<DayTitleRow> =
        database.activityDao().dayTitles(date.toString())

    suspend fun countDays(): Int = database.activityDao().countDays()

    /** ASINs seen in any report, used to fetch the matching covers after a sync. */
    suspend fun trackedAsins(): List<String> = database.titleDao().allAsins()

    /** Every ASIN anywhere in the database, used by the Sales Rank sync. */
    suspend fun rankedAsins(): List<String> = database.titleDao().allKnownAsins()

    /** Existing best-paid ranks, keyed by ASIN, for the sync's range choice and merge. */
    suspend fun bsrByAsin(): Map<String, TitleBsrEntity> =
        database.titleBsrDao().all().associateBy { it.asin }

    suspend fun upsertBsr(rows: List<TitleBsrEntity>) {
        if (rows.isEmpty()) return
        database.titleBsrDao().upsert(rows)
        markDataChanged()
    }

    /** One-shot BSR lookup for Day and Log row models. */
    suspend fun bsrMap(): Map<String, TitleBsr> =
        database.titleBsrDao().all().associate { row ->
            row.asin to TitleBsr(
                asin = row.asin,
                bestPaidRank = row.bestPaidRank,
                bestPaidDate = row.bestPaidDate,
                bestFreeRank = row.bestFreeRank,
                bestFreeDate = row.bestFreeDate,
                fetchedAt = row.fetchedAt,
            )
        }

    /** All known titles ordered by best paid BSR, with missing ranks last. */
    suspend fun everTitles(): List<EverTitle> =
        sortEverTitlesByBsr(
            database.titleBsrDao().allWithBsr().map { row ->
                EverTitle(
                    asin = row.asin,
                    title = row.title,
                    bsr = row.bsr,
                    freeBsr = row.freeBsr,
                    bsrDate = row.bsrDate
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    freeBsrDate = row.freeBsrDate
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                )
            },
        )

    suspend fun librarySummary(): LibrarySummary = LibrarySummary(
        days = database.activityDao().countDistinctDays(),
        oldestDay = database.activityDao().oldestDay(),
        newestDay = database.activityDao().newestDay(),
        titles = database.titleDao().count(),
    )

    suspend fun ingest(
        input: InputStream,
        replaceDays: ClosedRange<LocalDate>? = null,
        replaceMonths: ClosedRange<YearMonth>? = null,
    ): ParsedReport = ingestor.ingest(
        input = input,
        replaceDays = replaceDays,
        replaceMonths = replaceMonths,
    )

    suspend fun ingestEstimate(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
        kenpRate: Double = 1.0,
    ): ParsedEstimateReport =
        ingestor.ingestEstimate(month, body, fallbackCurrency, kenpRate)

    suspend fun ingestMarketplaceEstimate(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedMarketplaceEstimateReport =
        ingestor.ingestMarketplaceEstimate(month, body, fallbackCurrency)

    suspend fun ingestMarketplaceDayEstimate(
        date: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedMarketplaceEstimateReport =
        ingestor.ingestMarketplaceDayEstimate(date, body, fallbackCurrency)

    suspend fun ingestTitleDailyEstimate(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedTitleDailyEstimateReport =
        ingestor.ingestTitleDailyEstimate(
            month = month,
            body = body,
            fallbackCurrency = fallbackCurrency,
        )

    suspend fun ingestTitleMarketplaceEstimate(
        month: String,
        marketplace: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedTitleMarketplaceEstimateReport =
        ingestor.ingestTitleMarketplaceEstimate(
            month = month,
            marketplace = marketplace,
            body = body,
            fallbackCurrency = fallbackCurrency,
        )

    /** Months with orders or reads, newest first; the estimate walk uses these. */
    suspend fun monthsWithActivity(): List<String> = database.activityDao().monthsWithActivity()

    /** Every day with a workbook activity row, used by the daily royalty walk. */
    suspend fun activityDays(): List<String> = database.activityDao().activityDays()

    suspend fun hasEstimates(month: String): Boolean =
        database.royaltyEstimateDao().countForMonth(month) > 0

    suspend fun hasMarketplaceEstimates(month: String): Boolean =
        database.marketplaceEstimateDao().countForMonth(month) > 0

    /** False when the month predates the order/pages-read split columns. */
    suspend fun hasMarketplaceComponents(month: String): Boolean =
        database.marketplaceEstimateDao().countMissingComponents(month) == 0

    suspend fun hasTitleDailyEstimate(month: String): Boolean =
        database.titleEstimateDayDao().countForMonth(month) > 0

    suspend fun hasTitleMarketplaceEstimates(month: String): Boolean =
        database.titleMarketplaceEstimateDao().countForMonth(month) > 0

    /** True when this storefront's rows were already committed for the month. */
    suspend fun hasTitleMarketplaceEstimate(month: String, marketplace: String): Boolean =
        database.titleMarketplaceEstimateDao().countForMarketplace(month, marketplace) > 0

    /** Months whose daily per-title royalty data has already been settled. */
    suspend fun settledEstimateMonths(): Set<String> =
        database.estimateMonthStateDao().settledMonths().toSet()

    /** Marks a month's daily title settlement as stored, so it is not fetched again. */
    suspend fun markEstimateSettled(month: String, at: Long) =
        database.estimateMonthStateDao().save(EstimateMonthStateEntity(month, at))

    /** Months explicitly queued for a title-estimate refresh by invalidation. */
    suspend fun pendingEstimateMonths(): Set<String> =
        database.estimateMonthStateDao().pendingMonths().toSet()

    suspend fun markEstimateRefreshDone(month: String, at: Long, today: LocalDate) {
        if (SettlementPolicy.settleable(YearMonth.parse(month), today)) {
            markEstimateSettled(month, at)
        } else {
            database.estimateMonthStateDao().deleteMonth(month)
        }
    }

    suspend fun clearPendingEstimateRefresh(month: String) =
        database.estimateMonthStateDao().deleteMonth(month)

    /** Successful completion timestamps for the monthly title-estimate families. */
    suspend fun titleEstimateSyncStates(): Map<String, TitleEstimateSyncStateEntity> =
        database.titleEstimateSyncStateDao().all().associateBy { it.month }

    suspend fun markTitleDailyFetched(month: String, at: Long) {
        val existing = database.titleEstimateSyncStateDao().get(month)
        database.titleEstimateSyncStateDao().save(
            (existing ?: TitleEstimateSyncStateEntity(month)).copy(titleDailyFetchedAt = at),
        )
    }

    suspend fun markTitleMarketplaceFetched(month: String, at: Long) {
        val existing = database.titleEstimateSyncStateDao().get(month)
        database.titleEstimateSyncStateDao().save(
            (existing ?: TitleEstimateSyncStateEntity(month))
                .copy(titleMarketplaceFetchedAt = at),
        )
    }

    /** Storefronts with stored daily or monthly rows for this month, including zero rows. */
    suspend fun marketplaceNamesForMonth(month: String): List<String> =
        database.marketplaceEstimateDao().rowsForMonth(month).map { it.marketplace }

    /**
     * Unmarks all daily data in the unconsolidated window (the settlement cutoff
     * plus one overlap day through [today]) and queues an explicit refresh of
     * the title estimates for every month in that range. Existing rows stay
     * until their replacements arrive, so views keep showing data while the
     * next sync refetches the range.
     */
    suspend fun invalidateUnconsolidatedData(today: LocalDate) {
        val start = SettlementPolicy.invalidationStart(today)
        val startKey = start.toString()
        val endKey = today.toString()
        database.withTransaction {
            database.logDayStateDao().clearMarkersBetween(startKey, endKey)
            database.royaltyDayStateDao().clearMarkersBetween(startKey, endKey)
            var month = YearMonth.from(start)
            val lastMonth = YearMonth.from(today)
            while (!month.isAfter(lastMonth)) {
                database.estimateMonthStateDao().save(
                    EstimateMonthStateEntity(month.toString(), settledAt = null),
                )
                month = month.plusMonths(1)
            }
            database.syncStateDao().get()?.let { state ->
                val watermarkFloor = start.minusDays(1)
                val watermark = state.dailySettledThrough
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val adjustedWatermark = if (watermark != null && watermark.isAfter(watermarkFloor)) {
                    watermarkFloor.toString()
                } else {
                    state.dailySettledThrough
                }
                database.syncStateDao().save(
                    state.copy(
                        dailySettledThrough = adjustedWatermark,
                        lastMonthlySyncAt = null,
                    ),
                )
            }
        }
    }

    /** True when this day's one-day marketplace snapshot was already committed. */
    suspend fun hasMarketplaceDayEstimate(date: String): Boolean =
        database.marketplaceEstimateDayDao().countForDay(date) > 0

    /** True when this day has been fetched, including a genuine zero day. */
    suspend fun hasRoyaltyDayState(date: String): Boolean =
        database.royaltyDayStateDao().get(date) != null

    /** Days that already have a one-day marketplace snapshot. */
    suspend fun marketplaceDayDatesWithRows(): Set<LocalDate> =
        database.marketplaceEstimateDayDao().datesWithRows()
            .mapNotNull { date -> runCatching { LocalDate.parse(date) }.getOrNull() }
            .toSet()

    /** Per-day fetch markers for the daily Log workbook series. */
    suspend fun logDayStates(): List<LogDayStateEntity> =
        database.logDayStateDao().all()

    /**
     * Records a successful Log workbook request for every day in the fetched
     * range. Consolidation (finalizedAt) and settlement are monotonic: a later
     * routine fetch of a day must not clear an earlier marker. The activity and
     * order-royalty rows themselves are never deleted here.
     */
    suspend fun markLogDaysFetched(
        start: LocalDate,
        end: LocalDate,
        at: Long,
        finalized: (LocalDate) -> Boolean,
        settled: (LocalDate) -> Boolean,
    ) {
        val existing = database.logDayStateDao().all().associateBy { it.date }
        val rows = buildList {
            var date = start
            while (!date.isAfter(end)) {
                val key = date.toString()
                val previous = existing[key]
                add(
                    LogDayStateEntity(
                        date = key,
                        fetchedAt = at,
                        finalizedAt = previous?.finalizedAt ?: at.takeIf { finalized(date) },
                        settledAt = previous?.settledAt ?: at.takeIf { settled(date) },
                    ),
                )
                date = date.plusDays(1)
            }
        }
        if (rows.isNotEmpty()) database.logDayStateDao().upsert(rows)
    }

    /** Per-day fetch markers for the daily royalty series. */
    suspend fun royaltyDayStates(): List<RoyaltyDayStateEntity> =
        database.royaltyDayStateDao().all()

    /**
     * Records a successful daily request. Consolidation (finalizedAt) and
     * settlement are monotonic: a later routine fetch of a day must not clear
     * an earlier marker. The marketplace rows themselves are never deleted here.
     */
    suspend fun markRoyaltyDayFetched(
        date: LocalDate,
        at: Long,
        finalized: Boolean,
        settled: Boolean,
    ) {
        val key = date.toString()
        val existing = database.royaltyDayStateDao().get(key)
        database.royaltyDayStateDao().save(
            RoyaltyDayStateEntity(
                date = key,
                fetchedAt = at,
                finalizedAt = existing?.finalizedAt ?: at.takeIf { finalized },
                settledAt = existing?.settledAt ?: at.takeIf { settled },
            ),
        )
    }

    /**
     * The current month's per-title royalties.
     *
     * Display comes from the royalties page's per-marketplace title estimates:
     * native currency, orders plus KENP, so a KENP-only title still shows the
     * dollars and pounds it earned. The order workbook is only a fallback for
     * months captured before that table existed.
     *
     * Ranking uses the sum of the daily converted per-title rows from
     * `chart/tooltip/titles` when they exist. The monthly per-storefront
     * converted sum, then the older unfiltered monthly estimate, remain only as
     * fallbacks for months without daily title data.
     */
    suspend fun monthlyTitleRoyalties(current: YearMonth = YearMonth.now()): List<TitleRoyalty> {
        val month = current.toString()
        val native = database.titleMarketplaceEstimateDao().titleAmountsForMonth(month)
        val dailyEstimates = database.titleEstimateDayDao().amountsForMonth(month)
        val estimates = when {
            dailyEstimates.isNotEmpty() -> dailyEstimates
            native.isNotEmpty() ->
                database.titleMarketplaceEstimateDao().convertedTitleAmountsForMonth(month)
            else -> database.royaltyEstimateDao().titleEstimatesForMonth(month)
        }
        return groupTitleRoyalties(
            rows = database.royaltyDao().titleRoyaltiesForMonth(month),
            estimates = estimates,
            native = native,
        )
    }

    /**
     * Ever's all-time KENP pages per title, highest first. Titles with no
     * logged reads stay in the list with a zero total.
     */
    suspend fun everKenpTitles(): List<EverKenpTitle> =
        sortEverKenpTitles(
            database.titleDao().allWithKenp().map { row ->
                EverKenpTitle(
                    asin = row.asin,
                    title = row.title,
                    pages = row.pages,
                )
            },
        )

    /**
     * Ever's all-time per-title royalties, sorted by summed daily converted
     * base-currency royalties (highest revenue first). The total is the same
     * value shown on the card and used for sorting.
     */
    suspend fun everRoyaltyTitles(): List<EverRoyaltyTitle> =
        sortEverRoyaltyTitles(
            database.titleEstimateDayDao().amountsAllTime().map { row ->
                EverRoyaltyTitle(
                    asin = row.asin,
                    title = row.title,
                    amount = row.amount,
                    currency = row.currency,
                )
            },
        )

    /** Ever's all-time royalties per marketplace, largest first. */
    suspend fun allTimeMarketplaceRoyalties(): List<MarketplaceRoyalty> =
        groupMarketplaceRoyalties(
            database.marketplaceEstimateDayDao().marketplaceRowsAllTime(),
        )

    /** Ever's all-time royalties split into orders and Kindle+ reads. */
    suspend fun allTimeRoyaltySplit(): RoyaltySplit {
        val row = database.marketplaceEstimateDayDao().splitAllTime()
        return RoyaltySplit(
            orders = row.orders,
            kindleUnlimited = row.pagesRead,
        )
    }

    /**
     * The current month's royalties per marketplace, largest first, summed
     * directly from the daily marketplace snapshots in the account's base
     * currency. That is deliberately not a sum of native order rows: doing that
     * would understate read-heavy regions such as the UK. The monthly rollup is
     * only a fallback when no daily rows exist for the month.
     */
    suspend fun monthlyMarketplaceRoyalties(
        current: YearMonth = YearMonth.now(),
    ): List<MarketplaceRoyalty> {
        val month = current.toString()
        val daily = database.marketplaceEstimateDayDao().marketplaceRowsForMonth(month)
        val rows = if (daily.isNotEmpty()) {
            daily
        } else {
            database.marketplaceEstimateDao().rowsForMonth(month)
        }
        return groupMarketplaceRoyalties(rows)
    }

    /**
     * The current month's royalties split into order sales and KENP reads,
     * summed directly from the same daily marketplace snapshots as the
     * Top marketplaces pie, so the two pies' totals agree exactly. The monthly
     * rollup is only a fallback when no daily rows exist for the month.
     */
    suspend fun monthlyRoyaltySplit(
        current: YearMonth = YearMonth.now(),
    ): RoyaltySplit {
        val month = current.toString()
        val row = if (database.marketplaceEstimateDayDao().countForMonth(month) > 0) {
            database.marketplaceEstimateDayDao().splitForMonth(month)
        } else {
            database.marketplaceEstimateDao().splitForMonth(month)
        }
        return RoyaltySplit(
            orders = row.orders,
            kindleUnlimited = row.pagesRead,
        )
    }

    /**
     * The last 30 days of daily workbook activity, today included, oldest first.
     *
     * The window always ends today and is always full: a delayed workbook or a
     * brand-new account simply leaves days at zero. That is honest, because no
     * row means no sale, so the chart can be drawn from the first install.
     */
    suspend fun bookTrend(today: LocalDate = LocalDate.now()): BookTrend {
        val start = today.minusDays(BOOK_TREND_DAYS.toLong())
        val rows = database.activityDao().dailyTotals(start.toString(), today.toString())
        return BookTrend(trendDays(rows, start))
    }

    /**
     * The rolling 30-day royalty chart, computed directly from the existing
     * daily marketplace snapshots over that window. The converted total is
     * summed per day in base currency; native amounts stay grouped by local
     * currency for the popover. No extra storage is introduced for this view.
     */
    suspend fun royaltyTrend(today: LocalDate = LocalDate.now()): RoyaltyTrend {
        val start = today.minusDays(BOOK_TREND_DAYS.toLong())
        val startDate = start.toString()
        val endDate = today.toString()
        val daily = database.marketplaceEstimateDayDao()
        return buildRoyaltyTrend(
            start = start,
            totals = daily.dailyRoyaltyTotals(startDate, endDate),
            native = dailyRoyaltiesByCurrency(daily.nativeRows(startDate, endDate)),
        )
    }

    /**
     * The three-day window ending today for the Day table. Counts come from the
     * daily Log workbooks; royalties come from the one-day marketplace
     * snapshots, which include KENP, both as the converted base-currency total
     * and per native currency. Days with no snapshot are empty, not zero, so the
     * card stays stable while KDP's reports catch up.
     */
    suspend fun dailyOverview(today: LocalDate = LocalDate.now()): DailyOverview {
        val start = today.minusDays(2)
        val startDate = start.toString()
        val endDate = today.toString()
        val daily = database.marketplaceEstimateDayDao()
        return buildDailyOverview(
            currentDay = today,
            activity = database.activityDao().dailyTotals(startDate, endDate),
            royalties = dailyRoyaltiesByCurrency(daily.nativeRows(startDate, endDate)),
            convertedTotals = daily.dailyRoyaltyTotals(startDate, endDate),
            baseCurrency = daily.latestCurrency()
                ?: database.marketplaceEstimateDao().latestCurrency(),
        )
    }

    /**
     * The current calendar month and the one before it, summed from the daily
     * activity and royalty rows, plus a linear projection of each to a whole
     * month.
     *
     * Coverage ends at the newest day the sync fetched: KDP sheets are sparse,
     * and this app treats an absent day as zero, so the requested window end is
     * the honest denominator. Without sync state, the newest stored day is used.
     */
    suspend fun monthlyOverview(current: YearMonth = YearMonth.now()): MonthlyOverview {
        val previous = current.minusMonths(1)
        val coverageEnd = database.syncStateDao().get()
            ?.newestDayFetched
            ?.let(LocalDate::parse)
            ?: database.activityDao().newestDay()?.let(LocalDate::parse)

        val currentTotals = totalsFor(current.toString())
        val previousTotals = totalsFor(previous.toString())
        val currentDays = coveredDays(current, coverageEnd)
        val previousDays = coveredDays(previous, coverageEnd)
        val baseCurrency = database.marketplaceEstimateDayDao().latestCurrency()
            ?: database.marketplaceEstimateDao().latestCurrency()

        return MonthlyOverview(
            currentMonth = current,
            previousMonth = previous,
            current = currentTotals,
            previous = previousTotals,
            currentEstimate = currentTotals.projectedTo(current, currentDays),
            previousEstimate = previousTotals.projectedTo(previous, previousDays),
            currentDaysCovered = currentDays,
            previousDaysCovered = previousDays,
            baseCurrency = baseCurrency,
        )
    }

    /**
     * Ever's all-time totals, summed from every stored daily row. Counts come
     * from `activity_day`; royalties from the one-day marketplace snapshots,
     * with native currencies grouped by storefront currency and the converted
     * total summed across all days.
     */
    suspend fun allTimeTotals(): AllTimeTotals {
        val activity = database.activityDao().totalAllTime()
        val daily = database.marketplaceEstimateDayDao()
        val total = daily.totalAllTime()
        return AllTimeTotals(
            paidEbooks = activity.paidUnits,
            freeEbooks = activity.freeUnits,
            kenp = activity.pagesRead,
            royalties = groupNativeRoyalties(daily.nativeRowsAllTime()),
            royaltyTotal = total.total.takeIf { total.rowCount > 0 },
            baseCurrency = daily.latestCurrency()
                ?: database.marketplaceEstimateDao().latestCurrency(),
        )
    }

    /**
     * Recomputes every screen-ready snapshot once when the post-sync hook sees
     * a source write, or once on first launch/migration while the snapshot
     * table is still empty. Source reads and snapshot writes happen in one Room
     * transaction, so views never see a mixed old/new snapshot. The trigger is
     * bumped only after the transaction commits.
     */
    suspend fun rebuildSnapshotsIfNeeded(): Boolean = snapshotMutex.withLock {
        val missing = database.summarySnapshotDao().get(SnapshotKind.MONTH) == null ||
            database.summarySnapshotDao().get(SnapshotKind.EVER) == null
        if (!missing && !dataChanged.get()) return@withLock false

        val generation = dataGeneration.get()
        database.withTransaction {
            val month = SnapshotJson.encodeMonth(buildMonthSnapshot())
            val ever = SnapshotJson.encodeEver(buildEverSnapshot())
            val now = System.currentTimeMillis()
            database.summarySnapshotDao().upsert(
                listOf(
                    SummarySnapshotEntity(SnapshotKind.MONTH, now, month),
                    SummarySnapshotEntity(SnapshotKind.EVER, now, ever),
                ),
            )
        }
        // If a source write raced the build, keep the flag set so the next hook
        // rebuilds rather than losing that update.
        if (dataGeneration.get() == generation) dataChanged.set(false)
        _snapshotVersion.value += 1L
        true
    }

    /** One-shot read for the Month/Visual screen. Null while initial seeding runs. */
    suspend fun monthSnapshot(): MonthSnapshotPayload? {
        val row = database.summarySnapshotDao().get(SnapshotKind.MONTH) ?: return null
        return runCatching { SnapshotJson.decodeMonth(row.payload) }
            .getOrElse { MonthSnapshotPayload() }
    }

    /** One-shot read for the Ever screen. Null while initial seeding runs. */
    suspend fun everSnapshot(): EverSnapshotPayload? {
        val row = database.summarySnapshotDao().get(SnapshotKind.EVER) ?: return null
        return runCatching { SnapshotJson.decodeEver(row.payload) }
            .getOrElse { EverSnapshotPayload() }
    }

    private suspend fun buildMonthSnapshot(): MonthSnapshotPayload {
        val coverageEnd = database.syncStateDao().get()
            ?.newestDayFetched
            ?: database.activityDao().newestDay()
        val baseCurrency = database.marketplaceEstimateDayDao().latestCurrency()
            ?: database.marketplaceEstimateDao().latestCurrency()
        val months = LinkedHashMap<String, MonthSnapshot>()
        for (month in database.activityDao().dataMonths()) {
            val parsed = runCatching { YearMonth.parse(month) }.getOrNull() ?: continue
            months[month] = MonthSnapshot(
                totals = totalsFor(month),
                titleRoyalties = monthlyTitleRoyalties(parsed),
                marketplaceRoyalties = monthlyMarketplaceRoyalties(parsed),
                royaltySplit = monthlyRoyaltySplit(parsed),
            )
        }
        return MonthSnapshotPayload(
            coverageEnd = coverageEnd,
            baseCurrency = baseCurrency,
            months = months,
            dailyTotals = database.activityDao().allDailyTotals(),
        )
    }

    private suspend fun buildEverSnapshot(): EverSnapshotPayload = EverSnapshotPayload(
        totals = allTimeTotals(),
        titles = everTitles(),
        royaltyTitles = everRoyaltyTitles(),
        kenpTitles = everKenpTitles(),
        marketplaceRoyalties = allTimeMarketplaceRoyalties(),
        royaltySplit = allTimeRoyaltySplit(),
    )

    private suspend fun totalsFor(month: String): MonthlyTotals {
        val activity = database.activityDao().monthTotals(month)
        // Fall back to the monthly Summary only for months without daily rows.
        val summary = if (activity.rowCount == 0) database.summaryDao().month(month) else null
        val dailyTotal = database.marketplaceEstimateDayDao().totalForMonth(month)
        val total = if (dailyTotal.rowCount > 0) {
            dailyTotal
        } else {
            database.marketplaceEstimateDao().totalForMonth(month)
        }
        return MonthlyTotals(
            paidEbooks = if (activity.rowCount > 0) {
                activity.paidUnits
            } else {
                summary?.paidUnitsEbook ?: 0.0
            },
            freeEbooks = if (activity.rowCount > 0) {
                activity.freeUnits
            } else {
                summary?.freeUnitsEbook ?: 0.0
            },
            kenp = if (activity.rowCount > 0) {
                activity.pagesRead
            } else {
                summary?.kenp ?: 0.0
            },
            royalties = royaltiesFor(month),
            royaltyTotal = total.total.takeIf { total.rowCount > 0 },
        )
    }

    /**
     * Native royalties by currency, summed directly from the daily marketplace
     * snapshots. The workbook's Summary sheet only carries the digital-retail
     * column, so it understates every month with print or KENP. The daily
     * snapshots' `TotalMarketplaceRoyalties` is the dashboard's own total,
     * including both, and its unrounded per-marketplace values add up to the
     * figure the user sees. Only months without daily rows fall back to the
     * monthly rollup, and finally to the workbook's Summary currencies.
     */
    private suspend fun royaltiesFor(month: String): Map<String, Double> {
        val daily = database.marketplaceEstimateDayDao().nativeRowsForMonth(month)
        if (daily.isNotEmpty()) return groupNativeRoyalties(daily)

        val native = database.marketplaceEstimateDao().nativeRowsForMonth(month)
        if (native.any { it.nativeAmount != null }) return groupNativeRoyalties(native)

        return database.summaryDao().currenciesFor(month)
            .filter { it.royalty != 0.0 }
            .associate { it.currency to it.royalty }
    }
}
