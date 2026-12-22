package eu.logophilia.embers.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Daily grain. One row per title, marketplace and day. Orders and KENP are
 * merged into the same row because they share the same key.
 */
@Entity(
    tableName = "activity_day",
    primaryKeys = ["date", "asin", "marketplace"],
    indices = [Index("date"), Index("asin")],
)
data class ActivityDayEntity(
    val date: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val paidUnits: Double = 0.0,
    val freeUnits: Double = 0.0,
    val pagesRead: Double = 0.0,
    val pagesListened: Double = 0.0,
    val updatedAt: Long = 0L,
)

/**
 * Monthly grain. Kept separate from [ActivityDayEntity] so the monthly KENP
 * rows (printed as the first of the month by KDP) can never overwrite a real
 * day-1 value.
 */
@Entity(
    tableName = "activity_month",
    primaryKeys = ["month", "asin", "marketplace"],
    indices = [Index("month"), Index("asin")],
)
data class ActivityMonthEntity(
    val month: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val paidUnits: Double = 0.0,
    val freeUnits: Double = 0.0,
    val pagesRead: Double = 0.0,
    val pagesListened: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "royalty_day",
    primaryKeys = [
        "date", "asin", "marketplace", "format",
        "royaltyType", "transactionType", "currency",
    ],
    indices = [Index("date"), Index("asin")],
)
data class RoyaltyDayEntity(
    val date: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val format: String,
    val royaltyType: String,
    val transactionType: String,
    val currency: String,
    val unitsSold: Double = 0.0,
    val unitsRefunded: Double = 0.0,
    val netUnits: Double = 0.0,
    val royalty: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "royalty_month",
    primaryKeys = [
        "month", "asin", "marketplace", "format",
        "royaltyType", "transactionType", "currency",
    ],
    indices = [Index("month"), Index("asin")],
)
data class RoyaltyMonthEntity(
    val month: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val format: String,
    val royaltyType: String,
    val transactionType: String,
    val currency: String,
    val unitsSold: Double = 0.0,
    val unitsRefunded: Double = 0.0,
    val netUnits: Double = 0.0,
    val royalty: Double = 0.0,
    val updatedAt: Long = 0L,
)

/**
 * KDP's own per-title royalty estimate, including the KENP component, already
 * converted to the account's base currency. This is a different snapshot from
 * [RoyaltyMonthEntity]: those rows are the native-currency order detail, while
 * these are the converted estimate the royalties page ranks titles by.
 *
 * [orderRoyalty] is everything that is not pages-read (ebook, print, tandem,
 * audiobook); [pagesReadRoyalty] is the KENP share. [totalRoyalty] is their sum,
 * stored so the carousel sort is a plain column aggregate.
 */
@Entity(
    tableName = "royalty_estimate_month",
    primaryKeys = ["month", "asin", "format", "currency"],
    indices = [Index("month"), Index("asin")],
)
data class RoyaltyEstimateMonthEntity(
    val month: String,
    val asin: String,
    val format: String,
    val currency: String,
    val orderRoyalty: Double = 0.0,
    val pagesReadRoyalty: Double = 0.0,
    val totalRoyalty: Double = 0.0,
    val kenpRate: Double = 1.0,
    val updatedAt: Long = 0L,
)

/**
 * One marketplace's converted royalty estimate for a month, as KDP's own
 * royalties dashboard reports it.
 *
 * [amount] is `TotalRoyaltiesInPreferredCurrency`: order royalties plus KENP,
 * already converted to the account's base currency. [orderAmount] and
 * [pagesReadAmount] are the two shares of that total, from
 * `MarketplaceDigitalRoyaltiesInPreferredCurrency` and
 * `MarketplacePagesReadRoyaltiesInPreferredCurrency`. This is deliberately a
 * different table from [RoyaltyMonthEntity], which holds native-currency order
 * detail and has no KENP component. [currency] is stored so the UI can explain
 * which base currency the pies use.
 *
 * [nativeAmount] is `TotalMarketplaceRoyalties`: the same total in the
 * storefront's own currency, including print and KENP. It is nullable because
 * snapshots captured before version 7 do not have it; the Detail table falls
 * back to the workbook for those months rather than inventing a native total.
 * The native shares let a future split be shown without another request.
 */
@Entity(
    tableName = "marketplace_estimate_month",
    primaryKeys = ["month", "marketplace"],
    indices = [Index("month")],
)
data class MarketplaceEstimateMonthEntity(
    val month: String,
    val marketplace: String,
    val currency: String,
    val amount: Double = 0.0,
    val orderAmount: Double = 0.0,
    val pagesReadAmount: Double = 0.0,
    val nativeAmount: Double? = null,
    val nativeOrderAmount: Double? = null,
    val nativePagesReadAmount: Double? = null,
    val updatedAt: Long = 0L,
)

/**
 * One marketplace's converted royalty estimate for one day.
 *
 * This is the same `marketplaceOverviewV2` payload as
 * [MarketplaceEstimateMonthEntity], but requested with a one-day range. The
 * endpoint aggregates over the requested dates, so this is that day's total,
 * including KENP. [nativeAmount] is in the storefront's own currency and is what
 * the Day table shows; the converted columns are kept so a daily view can later
 * use the same rows without another request.
 *
 * [nativeAmount] is nullable for the same reason as the monthly table: an old
 * snapshot must not be mistaken for a genuine zero.
 */
@Entity(
    tableName = "marketplace_estimate_day",
    primaryKeys = ["date", "marketplace"],
    indices = [Index("date")],
)
data class MarketplaceEstimateDayEntity(
    val date: String,
    val marketplace: String,
    val currency: String,
    val amount: Double = 0.0,
    val orderAmount: Double = 0.0,
    val pagesReadAmount: Double = 0.0,
    val nativeAmount: Double? = null,
    val nativeOrderAmount: Double? = null,
    val nativePagesReadAmount: Double? = null,
    val updatedAt: Long = 0L,
)

/**
 * One title/format bin's converted estimate for one day, from
 * `chart/tooltip/titles`. The Visual carousel ranks titles by summing these
 * daily `totalRoyalty` values across the current month instead of trusting a
 * monthly range aggregate.
 */
@Entity(
    tableName = "title_estimate_day",
    primaryKeys = ["date", "asin", "format"],
    indices = [Index("date"), Index("asin")],
)
data class TitleEstimateDayEntity(
    val date: String,
    val asin: String,
    val format: String,
    val currency: String,
    val orderRoyalty: Double = 0.0,
    val pagesReadRoyalty: Double = 0.0,
    val totalRoyalty: Double = 0.0,
    val updatedAt: Long = 0L,
)

/**
 * One title's native-currency estimate in one marketplace for a month.
 *
 * [amount] is `TotalMarketplaceRoyalties`: order royalties plus KENP in the
 * storefront's own currency. [orderAmount] and [pagesReadAmount] are its two
 * shares. [convertedAmount] is the same row in the account's base currency,
 * kept so the storefront split and the carousel rank can be reconciled. This is
 * the source of the native amounts under the Visual carousel's covers; the
 * order workbook only has the order share and cannot show a KENP-only title.
 */
@Entity(
    tableName = "title_marketplace_estimate_month",
    primaryKeys = ["month", "asin", "marketplace"],
    indices = [Index("month"), Index("asin")],
)
data class TitleMarketplaceEstimateMonthEntity(
    val month: String,
    val asin: String,
    val marketplace: String,
    val currency: String,
    val amount: Double = 0.0,
    val orderAmount: Double = 0.0,
    val pagesReadAmount: Double = 0.0,
    val convertedAmount: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(tableName = "summary_month")
data class SummaryMonthEntity(
    @androidx.room.PrimaryKey val month: String,
    val paidUnitsEbook: Double = 0.0,
    val freeUnitsEbook: Double = 0.0,
    val netUnitsPaperback: Double = 0.0,
    val netUnitsHardcover: Double = 0.0,
    val netUnitsAudiobook: Double = 0.0,
    val kollBorrows: Double? = null,
    val kenp: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "summary_currency",
    primaryKeys = ["month", "currency"],
)
data class SummaryCurrencyEntity(
    val month: String,
    val currency: String,
    val royalty: Double,
)

@Entity(tableName = "title")
data class TitleEntity(
    @androidx.room.PrimaryKey val asin: String,
    val title: String,
    val author: String,
    val updatedAt: Long = 0L,
)

/**
 * The best paid and free historical Sales Rank per ASIN, maintained across syncs.
 *
 * [bestPaidRank] and [bestFreeRank] are the lowest numbers seen in their own
 * rank scales, not the latest ranks; [fetchedAt] is only advanced after a
 * successful Author Central response, so a failed request never turns a good
 * rank into "not available".
 */
@Entity(tableName = "title_bsr")
data class TitleBsrEntity(
    @androidx.room.PrimaryKey val asin: String,
    val bestPaidRank: Int? = null,
    val bestPaidDate: String? = null,
    val bestFreeRank: Int? = null,
    val bestFreeDate: String? = null,
    val fetchedAt: Long = 0L,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @androidx.room.PrimaryKey val id: Int = 1,
    /**
     * When the last successful run finished. The cooldown is armed here, not at
     * the start, so "last sync" names the moment the data was complete.
     */
    val lastSyncAt: Long? = null,
    /**
     * How long that run took, recorded for diagnostics. It does not shorten the
     * cooldown: the wait is the full minimum interval from [lastSyncAt].
     */
    val lastSyncDurationMs: Long = 0L,
    val oldestDayFetched: String? = null,
    val newestDayFetched: String? = null,
    val backfillComplete: Boolean = false,
    val backfillNext: String? = null,
    /**
     * The newest day whose report has had its final fetch. Null means the
     * history has not been settled yet; the first pass starts at
     * [oldestDayFetched].
     */
    val dailySettledThrough: String? = null,
    val monthlySeedDone: Boolean = false,
    val lastMonthlySyncAt: Long? = null,
    val schemaVersion: Int = 1,
    /** Last completed Author Central Sales Rank check; gates the 24-hour check. */
    val lastRankCheckAt: Long? = null,
)

/**
 * Precomputed, screen-ready view data. [kind] is `month` or `ever`; [payload]
 * is the encoded snapshot for that screen, replaced atomically after a sync
 * that changed source data. [computedAt] is the time the calculation finished.
 */
@Entity(tableName = "summary_snapshot")
data class SummarySnapshotEntity(
    @PrimaryKey val kind: String,
    val computedAt: Long,
    val payload: String,
)

/**
 * Per-month settlement state for royalty estimates. A month is settled once
 * KDP's values are final and its marketplace overview has been fetched one
 * last time. Months absent from this table are unsettled.
 */
@Entity(tableName = "estimate_month_state")
data class EstimateMonthStateEntity(
    @PrimaryKey val month: String,
    val settledAt: Long? = null,
)

/**
 * Successful completion timestamps for the two monthly title-estimate request
 * families. [titleDailyFetchedAt] records a successful `chart/tooltip/titles`
 * fetch and [titleMarketplaceFetchedAt] a successful complete per-storefront
 * `table/titles` pass for the month. Both stay null until the first success;
 * existing rows are backfilled at their migration timestamp.
 */
@Entity(tableName = "title_estimate_sync_state")
data class TitleEstimateSyncStateEntity(
    @PrimaryKey val month: String,
    val titleDailyFetchedAt: Long? = null,
    val titleMarketplaceFetchedAt: Long? = null,
)

/**
 * Per-day progress for the daily Log workbooks (orders, KENP and order
 * royalties in [ActivityDayEntity] and [RoyaltyDayEntity]).
 *
 * [finalizedAt] is set after the first successful DAY fetch that ran once the
 * day was at least three days old; the recent days stay null so the next sync
 * fetches them again until they are consolidated. [settledAt] is set after the
 * one fetch at the 65-day cutoff. The workbook rows themselves are kept after
 * both markers.
 */
@Entity(tableName = "log_day_state")
data class LogDayStateEntity(
    @PrimaryKey val date: String,
    val fetchedAt: Long = 0L,
    val finalizedAt: Long? = null,
    val settledAt: Long? = null,
)

/**
 * Per-day progress for the daily royalty series.
 *
 * [finalizedAt] is set after the first successful request that ran once the day
 * was at least three days old; that is the consolidated "final daily value"
 * marker, so routine syncs stop asking for the day again. [settledAt] is set
 * after the one request at the 65-day cutoff. The marketplace rows themselves
 * are kept in both cases: the Day table still needs every day after settlement.
 */
@Entity(tableName = "royalty_day_state")
data class RoyaltyDayStateEntity(
    @PrimaryKey val date: String,
    val fetchedAt: Long = 0L,
    val finalizedAt: Long? = null,
    val settledAt: Long? = null,
)
