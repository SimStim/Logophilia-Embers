package eu.logophilia.embers.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** One title's royalty in one currency for a month, used by the Visual carousel. */
data class TitleRoyaltyRow(
    val asin: String,
    val title: String,
    val currency: String,
    val amount: Double,
)

/** One marketplace's royalty for a month, used by the Visual pie. */
data class MarketplaceRoyaltyRow(
    val marketplace: String,
    val amount: Double,
)

/**
 * One marketplace's native total for a month. Null means the snapshot predates
 * native capture, so the Detail table can fall back to the workbook instead of
 * treating the month as zero.
 */
data class MarketplaceNativeRow(
    val marketplace: String,
    val nativeAmount: Double?,
)

/** The month's converted royalties split into order sales and KENP reads. */
data class RoyaltySplitRow(
    val orders: Double,
    val pagesRead: Double,
)

/**
 * The month's converted royalty total. [rowCount] distinguishes "no estimate
 * for this month" from a genuine zero.
 */
data class RoyaltyTotalRow(
    val total: Double,
    val rowCount: Int,
)

/** One day's totals across every title and marketplace, used by Book trends. */
data class DailyActivityRow(
    val date: String,
    val paidUnits: Double,
    val freeUnits: Double,
    val pagesRead: Double,
)

/** Workbook totals summed from the daily rows, used by the Month and Ever tables. */
data class ActivityTotals(
    val paidUnits: Double,
    val freeUnits: Double,
    val pagesRead: Double,
    val rowCount: Int,
)

/** One day's royalty total in one native currency, used by the Day table. */
data class DailyRoyaltyRow(
    val date: String,
    val currency: String,
    val amount: Double,
)

/** One day's converted (base-currency) royalty total, used by the Day table. */
data class DailyRoyaltyTotalRow(
    val date: String,
    val amount: Double,
)

/** One marketplace's native total for one day, before currency grouping. */
data class DailyMarketplaceRoyaltyRow(
    val date: String,
    val marketplace: String,
    val amount: Double,
)

/** Aggregated row used by the daily log: one title on one day, across marketplaces. */
data class DayTitleRow(
    val date: String,
    val asin: String,
    val title: String,
    val paidUnits: Double,
    val freeUnits: Double,
    val pages: Double,
) {
    val units: Double get() = paidUnits + freeUnits
}

@Dao
interface ActivityDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDays(rows: List<ActivityDayEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonths(rows: List<ActivityMonthEntity>)

    @Query("DELETE FROM activity_day WHERE date BETWEEN :start AND :end")
    suspend fun deleteDaysBetween(start: String, end: String)

    @Query("DELETE FROM activity_month WHERE month BETWEEN :start AND :end")
    suspend fun deleteMonthsBetween(start: String, end: String)

    @Query("SELECT MIN(date) FROM activity_day")
    suspend fun oldestDay(): String?

    @Query("SELECT MAX(date) FROM activity_day")
    suspend fun newestDay(): String?

    @Query("SELECT COUNT(*) FROM activity_day")
    suspend fun countDays(): Int

    @Query("SELECT COUNT(DISTINCT date) FROM activity_day")
    suspend fun countDistinctDays(): Int

    /** Every day with any activity row, used to decide which royalties to fetch. */
    @Query("SELECT DISTINCT date FROM activity_day ORDER BY date")
    suspend fun activityDays(): List<String>

    /**
     * One row per day with the three workbook totals Book trends draws. Days
     * absent from the sheet are not returned; the caller fills them with zero.
     */
    @Query(
        """
        SELECT date,
               COALESCE(SUM(paidUnits), 0.0) AS paidUnits,
               COALESCE(SUM(freeUnits), 0.0) AS freeUnits,
               COALESCE(SUM(pagesRead), 0.0) AS pagesRead
        FROM activity_day
        WHERE date BETWEEN :start AND :end
        GROUP BY date
        ORDER BY date
        """,
    )
    suspend fun dailyTotals(start: String, end: String): List<DailyActivityRow>

    /** Every stored day's workbook totals, snapshotted for date-window trends. */
    @Query(
        """
        SELECT date,
               COALESCE(SUM(paidUnits), 0.0) AS paidUnits,
               COALESCE(SUM(freeUnits), 0.0) AS freeUnits,
               COALESCE(SUM(pagesRead), 0.0) AS pagesRead
        FROM activity_day
        GROUP BY date
        ORDER BY date
        """,
    )
    suspend fun allDailyTotals(): List<DailyActivityRow>

    /**
     * The Month tables' KENP, paid and free totals, summed from the daily
     * workbook rows instead of the monthly Summary sheet. [rowCount] tells a
     * real zero month from one with no daily coverage.
     */
    @Query(
        """
        SELECT COALESCE(SUM(paidUnits), 0.0) AS paidUnits,
               COALESCE(SUM(freeUnits), 0.0) AS freeUnits,
               COALESCE(SUM(pagesRead), 0.0) AS pagesRead,
               COUNT(*) AS rowCount
        FROM activity_day
        WHERE substr(date, 1, 7) = :month
        """,
    )
    suspend fun monthTotals(month: String): ActivityTotals

    /** Ever's all-time workbook totals, summed from every stored daily row. */
    @Query(
        """
        SELECT COALESCE(SUM(paidUnits), 0.0) AS paidUnits,
               COALESCE(SUM(freeUnits), 0.0) AS freeUnits,
               COALESCE(SUM(pagesRead), 0.0) AS pagesRead,
               COUNT(*) AS rowCount
        FROM activity_day
        """,
    )
    suspend fun totalAllTime(): ActivityTotals

    @Query(
        """
        SELECT date, asin, MAX(title) AS title,
               SUM(paidUnits) AS paidUnits,
               SUM(freeUnits) AS freeUnits,
               SUM(pagesRead) AS pages
        FROM activity_day
        GROUP BY date, asin
        HAVING SUM(paidUnits + freeUnits) > 0 OR SUM(pagesRead) > 0
        ORDER BY date DESC, SUM(paidUnits + freeUnits) DESC, pages DESC
        """,
    )
    suspend fun allDayTitles(): List<DayTitleRow>

    /** One day's title rows in the Log view's shape, for the Day activity card. */
    @Query(
        """
        SELECT date, asin, MAX(title) AS title,
               SUM(paidUnits) AS paidUnits,
               SUM(freeUnits) AS freeUnits,
               SUM(pagesRead) AS pages
        FROM activity_day
        WHERE date = :date
        GROUP BY date, asin
        HAVING SUM(paidUnits + freeUnits) > 0 OR SUM(pagesRead) > 0
        ORDER BY date DESC, SUM(paidUnits + freeUnits) DESC, pages DESC
        """,
    )
    suspend fun dayTitles(date: String): List<DayTitleRow>

    @Query(
        """
        SELECT DISTINCT substr(date, 1, 7) AS month
        FROM activity_day
        WHERE paidUnits + freeUnits > 0 OR pagesRead > 0
        ORDER BY month DESC
        """,
    )
    suspend fun monthsWithEntries(): List<String>

    /**
     * Every month that has any stored derived data, used when rebuilding the
     * monthly snapshot map. The view selects the current and previous system
     * month from this map; keys are real `YYYY-MM` dates, not "current".
     */
    @Query(
        """
        SELECT DISTINCT month FROM (
            SELECT substr(date, 1, 7) AS month FROM activity_day
            UNION SELECT month FROM activity_month
            UNION SELECT substr(date, 1, 7) AS month FROM royalty_day
            UNION SELECT month FROM royalty_month
            UNION SELECT month FROM royalty_estimate_month
            UNION SELECT month FROM marketplace_estimate_month
            UNION SELECT substr(date, 1, 7) AS month FROM marketplace_estimate_day
            UNION SELECT substr(date, 1, 7) AS month FROM title_estimate_day
            UNION SELECT month FROM title_marketplace_estimate_month
            UNION SELECT month FROM summary_month
        )
        ORDER BY month
        """,
    )
    suspend fun dataMonths(): List<String>

    @Query("SELECT SUM(paidUnits + freeUnits) FROM activity_day WHERE substr(date, 1, 7) = :month")
    suspend fun unitsForMonth(month: String): Double?

    @Query("SELECT SUM(pagesRead) FROM activity_day WHERE substr(date, 1, 7) = :month")
    suspend fun pagesForMonth(month: String): Double?

    /**
     * Months that actually have orders or reads. The estimate API is asked only
     * for these, so an account with long publication gaps does not spend a
     * request per empty calendar month.
     */
    @Query(
        """
        SELECT DISTINCT month FROM (
            SELECT month
            FROM activity_month
            WHERE paidUnits + freeUnits > 0 OR pagesRead > 0 OR pagesListened > 0
            UNION
            SELECT substr(date, 1, 7) AS month
            FROM activity_day
            WHERE paidUnits + freeUnits > 0 OR pagesRead > 0 OR pagesListened > 0
        )
        ORDER BY month DESC
        """,
    )
    suspend fun monthsWithActivity(): List<String>
}

@Dao
interface RoyaltyDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDays(rows: List<RoyaltyDayEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonths(rows: List<RoyaltyMonthEntity>)

    @Query("DELETE FROM royalty_day WHERE date BETWEEN :start AND :end")
    suspend fun deleteDaysBetween(start: String, end: String)

    @Query("DELETE FROM royalty_month WHERE month BETWEEN :start AND :end")
    suspend fun deleteMonthsBetween(start: String, end: String)

    /**
     * One row per day and native currency. Royalties are never summed across
     * currencies; the Day table shows each currency separately.
     */
    @Query(
        """
        SELECT date, currency, COALESCE(SUM(royalty), 0.0) AS amount
        FROM royalty_day
        WHERE date BETWEEN :start AND :end
        GROUP BY date, currency
        ORDER BY date, currency
        """,
    )
    suspend fun dailyRoyalties(start: String, end: String): List<DailyRoyaltyRow>

    @Query(
        """
        SELECT asin, MAX(title) AS title, currency, SUM(royalty) AS amount
        FROM royalty_month
        WHERE month = :month
        GROUP BY asin, currency
        HAVING SUM(royalty) > 0
        ORDER BY amount DESC
        """,
    )
    suspend fun titleRoyaltiesForMonth(month: String): List<TitleRoyaltyRow>
}

/**
 * KDP's own per-marketplace estimate, already converted to the account's base
 * currency. Unlike the native order rows, this includes KENP, so the pie can
 * agree with the royalties dashboard instead of understating read-heavy regions.
 */
@Dao
interface MarketplaceEstimateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<MarketplaceEstimateMonthEntity>)

    @Query("DELETE FROM marketplace_estimate_month WHERE month = :month")
    suspend fun deleteMonth(month: String)

    @Query("SELECT COUNT(*) FROM marketplace_estimate_month WHERE month = :month")
    suspend fun countForMonth(month: String): Int

    /** Months that already have a stored marketplace snapshot. */
    @Query("SELECT DISTINCT month FROM marketplace_estimate_month")
    suspend fun monthsWithRows(): List<String>

    /**
     * One row per marketplace, largest first. Zero rows are kept so a region
     * that only had a tiny page read still gets a legend entry at 0%.
     */
    @Query(
        """
        SELECT marketplace, amount
        FROM marketplace_estimate_month
        WHERE month = :month
        ORDER BY amount DESC, marketplace
        """,
    )
    suspend fun rowsForMonth(month: String): List<MarketplaceRoyaltyRow>

    /**
     * The month's storefront-native totals, including print and KENP. Unlike
     * the per-title rows, these are the unrounded aggregate KDP shows on the
     * dashboard, so they are what the Detail table reports. A null amount is an
     * old snapshot, not a zero month.
     */
    @Query(
        """
        SELECT marketplace, nativeAmount
        FROM marketplace_estimate_month
        WHERE month = :month
        """,
    )
    suspend fun nativeRowsForMonth(month: String): List<MarketplaceNativeRow>

    /**
     * The month's converted total split into order sales and KENP reads. Both
     * shares come from the same rows as [rowsForMonth], so they add up to the
     * marketplace pie's total.
     */
    @Query(
        """
        SELECT COALESCE(SUM(orderAmount), 0.0) AS orders,
               COALESCE(SUM(pagesReadAmount), 0.0) AS pagesRead
        FROM marketplace_estimate_month
        WHERE month = :month
        """,
    )
    suspend fun splitForMonth(month: String): RoyaltySplitRow

    /**
     * The month's Total column, summed across marketplaces: KDP's own
     * base-currency total including orders and KENP. [rowCount] is zero when
     * the month has no estimate, so the caller can tell "missing" from "zero".
     */
    @Query(
        """
        SELECT COALESCE(SUM(amount), 0.0) AS total,
               COUNT(*) AS rowCount
        FROM marketplace_estimate_month
        WHERE month = :month
        """,
    )
    suspend fun totalForMonth(month: String): RoyaltyTotalRow

    /**
     * The base currency of the newest estimate on file. Used for the Detail
     * note when the current or previous month has no estimate of its own.
     */
    @Query(
        """
        SELECT currency FROM marketplace_estimate_month
        WHERE currency != ''
        ORDER BY month DESC
        LIMIT 1
        """,
    )
    suspend fun latestCurrency(): String?

    /**
     * Rows written before the split columns existed have a nonzero total but
     * both shares at zero. The archive replay uses this to backfill them.
     */
    @Query(
        """
        SELECT COUNT(*) FROM marketplace_estimate_month
        WHERE month = :month AND amount != 0.0
          AND orderAmount = 0.0 AND pagesReadAmount = 0.0
        """,
    )
    suspend fun countMissingComponents(month: String): Int
}

/**
 * One-day `marketplaceOverviewV2` snapshots. The endpoint aggregates over the
 * requested range, so a one-day request stores that day's native and converted
 * totals. Rows are replaced per day, like the monthly snapshot.
 */
@Dao
interface MarketplaceEstimateDayDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<MarketplaceEstimateDayEntity>)

    @Query("DELETE FROM marketplace_estimate_day WHERE date = :date")
    suspend fun deleteDay(date: String)

    @Query("SELECT COUNT(*) FROM marketplace_estimate_day WHERE date = :date")
    suspend fun countForDay(date: String): Int

    /** Days that already have a stored snapshot. */
    @Query("SELECT DISTINCT date FROM marketplace_estimate_day ORDER BY date")
    suspend fun datesWithRows(): List<String>

    /** All stored days in one calendar month, used to rebuild the monthly snapshot. */
    @Query("SELECT * FROM marketplace_estimate_day WHERE date LIKE :month || '%'")
    suspend fun rowsForMonth(month: String): List<MarketplaceEstimateDayEntity>

    /**
     * The one-day native totals the Day table groups by currency. A null native
     * amount is an old snapshot and is skipped rather than shown as zero.
     */
    @Query(
        """
        SELECT date, marketplace, nativeAmount AS amount
        FROM marketplace_estimate_day
        WHERE date BETWEEN :start AND :end AND nativeAmount IS NOT NULL
        ORDER BY date, marketplace
        """,
    )
    suspend fun nativeRows(start: String, end: String): List<DailyMarketplaceRoyaltyRow>

    /** One converted base-currency total per day, for the Day card's total row. */
    @Query(
        """
        SELECT date, SUM(amount) AS amount
        FROM marketplace_estimate_day
        WHERE date BETWEEN :start AND :end
        GROUP BY date
        ORDER BY date
        """,
    )
    suspend fun dailyRoyaltyTotals(start: String, end: String): List<DailyRoyaltyTotalRow>

    @Query("SELECT COUNT(*) FROM marketplace_estimate_day WHERE substr(date, 1, 7) = :month")
    suspend fun countForMonth(month: String): Int

    /**
     * The Visual Top marketplaces pie, summed directly from the daily snapshots
     * per storefront.
     */
    @Query(
        """
        SELECT marketplace, SUM(amount) AS amount
        FROM marketplace_estimate_day
        WHERE substr(date, 1, 7) = :month
        GROUP BY marketplace
        ORDER BY amount DESC, marketplace
        """,
    )
    suspend fun marketplaceRowsForMonth(month: String): List<MarketplaceRoyaltyRow>

    /**
     * The Visual Royalty sources pie, summed directly from the daily converted
     * order and pages-read shares.
     */
    @Query(
        """
        SELECT COALESCE(SUM(orderAmount), 0.0) AS orders,
               COALESCE(SUM(pagesReadAmount), 0.0) AS pagesRead
        FROM marketplace_estimate_day
        WHERE substr(date, 1, 7) = :month
        """,
    )
    suspend fun splitForMonth(month: String): RoyaltySplitRow

    /**
     * The Month tables' native royalty rows, summed from the daily snapshots
     * per storefront. This is the direct daily source, not the monthly rollup.
     */
    @Query(
        """
        SELECT marketplace, SUM(nativeAmount) AS nativeAmount
        FROM marketplace_estimate_day
        WHERE substr(date, 1, 7) = :month
        GROUP BY marketplace
        """,
    )
    suspend fun nativeRowsForMonth(month: String): List<MarketplaceNativeRow>

    /**
     * The Month tables' converted Total, summed from the daily snapshots.
     * [rowCount] is zero when the month has no daily royalty rows.
     */
    @Query(
        """
        SELECT COALESCE(SUM(amount), 0.0) AS total,
               COUNT(*) AS rowCount
        FROM marketplace_estimate_day
        WHERE substr(date, 1, 7) = :month
        """,
    )
    suspend fun totalForMonth(month: String): RoyaltyTotalRow

    /** Ever's Top marketplaces pie, summed across every stored day per storefront. */
    @Query(
        """
        SELECT marketplace, SUM(amount) AS amount
        FROM marketplace_estimate_day
        GROUP BY marketplace
        ORDER BY amount DESC, marketplace
        """,
    )
    suspend fun marketplaceRowsAllTime(): List<MarketplaceRoyaltyRow>

    /** Ever's Royalty sources pie, summed across every stored day. */
    @Query(
        """
        SELECT COALESCE(SUM(orderAmount), 0.0) AS orders,
               COALESCE(SUM(pagesReadAmount), 0.0) AS pagesRead
        FROM marketplace_estimate_day
        """,
    )
    suspend fun splitAllTime(): RoyaltySplitRow

    /** Ever's all-time native rows, summed across every stored day per storefront. */
    @Query(
        """
        SELECT marketplace, SUM(nativeAmount) AS nativeAmount
        FROM marketplace_estimate_day
        GROUP BY marketplace
        """,
    )
    suspend fun nativeRowsAllTime(): List<MarketplaceNativeRow>

    /** Ever's all-time converted Total, summed across every stored daily snapshot. */
    @Query(
        """
        SELECT COALESCE(SUM(amount), 0.0) AS total,
               COUNT(*) AS rowCount
        FROM marketplace_estimate_day
        """,
    )
    suspend fun totalAllTime(): RoyaltyTotalRow

    /** The base currency of the newest daily snapshot on file. */
    @Query(
        """
        SELECT currency FROM marketplace_estimate_day
        WHERE currency != ''
        ORDER BY date DESC
        LIMIT 1
        """,
    )
    suspend fun latestCurrency(): String?

}

/**
 * The converted, KENP-inclusive estimates from the royalties page. Rows are
 * keyed by format as well as ASIN because the API works in title/format bins,
 * but every read here aggregates to one amount per title and currency.
 */
@Dao
interface RoyaltyEstimateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<RoyaltyEstimateMonthEntity>)

    @Query("DELETE FROM royalty_estimate_month WHERE month = :month")
    suspend fun deleteMonth(month: String)

    @Query("SELECT COUNT(*) FROM royalty_estimate_month WHERE month = :month")
    suspend fun countForMonth(month: String): Int

    /**
     * One row per title and currency, in the account's base currency. The title
     * comes from the workbook-derived title table; a title that only ever
     * appeared as KENP still has a name from the KENP sheet.
     */
    @Query(
        """
        SELECT e.asin AS asin,
               COALESCE(MAX(t.title), e.asin) AS title,
               e.currency AS currency,
               SUM(e.totalRoyalty) AS amount
        FROM royalty_estimate_month e
        LEFT JOIN title t ON t.asin = e.asin
        WHERE e.month = :month
        GROUP BY e.asin, e.currency
        HAVING SUM(e.totalRoyalty) > 0
        ORDER BY amount DESC
        """,
    )
    suspend fun titleEstimatesForMonth(month: String): List<TitleRoyaltyRow>
}

/**
 * Daily converted per-title estimates from `chart/tooltip/titles`. Rows are
 * replaced per month on sync and summed per ASIN for the Visual carousel rank.
 */
@Dao
interface TitleEstimateDayDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<TitleEstimateDayEntity>)

    @Query("DELETE FROM title_estimate_day WHERE substr(date, 1, 7) = :month")
    suspend fun deleteMonth(month: String)

    @Query("SELECT COUNT(*) FROM title_estimate_day WHERE substr(date, 1, 7) = :month")
    suspend fun countForMonth(month: String): Int

    /**
     * One row per title with the sum of its daily converted royalties for the
     * month, used as the carousel's rank key. The title comes from the
     * workbook-derived title table; a KENP-only title still gets its name.
     */
    @Query(
        """
        SELECT e.asin AS asin,
               COALESCE(MAX(t.title), e.asin) AS title,
               MAX(e.currency) AS currency,
               SUM(e.totalRoyalty) AS amount
        FROM title_estimate_day e
        LEFT JOIN title t ON t.asin = e.asin
        WHERE substr(e.date, 1, 7) = :month
        GROUP BY e.asin
        HAVING SUM(e.totalRoyalty) > 0
        ORDER BY amount DESC
        """,
    )
    suspend fun amountsForMonth(month: String): List<TitleRoyaltyRow>

    /** All-time converted royalties per title, summed from every daily row. */
    @Query(
        """
        SELECT e.asin AS asin,
               COALESCE(MAX(t.title), e.asin) AS title,
               MAX(e.currency) AS currency,
               SUM(e.totalRoyalty) AS amount
        FROM title_estimate_day e
        LEFT JOIN title t ON t.asin = e.asin
        GROUP BY e.asin
        HAVING SUM(e.totalRoyalty) > 0
        ORDER BY amount DESC
        """,
    )
    suspend fun amountsAllTime(): List<TitleRoyaltyRow>
}

/**
 * Native-currency title estimates, one row per title and marketplace for a
 * month. These are the amounts the royalties dashboard shows under a title,
 * including its KENP share, so the Visual carousel can display dollars, pounds
 * and euros side by side without deriving anything from the order workbook.
 */
@Dao
interface TitleMarketplaceEstimateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<TitleMarketplaceEstimateMonthEntity>)

    @Query(
        """
        DELETE FROM title_marketplace_estimate_month
        WHERE month = :month AND marketplace = :marketplace
        """,
    )
    suspend fun deleteMarketplace(month: String, marketplace: String)

    @Query("SELECT COUNT(*) FROM title_marketplace_estimate_month WHERE month = :month")
    suspend fun countForMonth(month: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM title_marketplace_estimate_month
        WHERE month = :month AND marketplace = :marketplace
        """,
    )
    suspend fun countForMarketplace(month: String, marketplace: String): Int

    /**
     * One row per title and native currency, largest first. The title name
     * comes from the workbook-derived title table, so a title that only ever
     * appeared as KENP still has a label. Zero rows are filtered out; a title
     * with no positive amount in any marketplace is left out of the carousel.
     */
    @Query(
        """
        SELECT e.asin AS asin,
               COALESCE(MAX(t.title), e.asin) AS title,
               e.currency AS currency,
               SUM(e.amount) AS amount
        FROM title_marketplace_estimate_month e
        LEFT JOIN title t ON t.asin = e.asin
        WHERE e.month = :month
        GROUP BY e.asin, e.currency
        HAVING SUM(e.amount) > 0
        ORDER BY amount DESC
        """,
    )
    suspend fun titleAmountsForMonth(month: String): List<TitleRoyaltyRow>

    /**
     * One row per title with the sum of the storefront responses' converted
     * `TotalRoyalties`, used as the carousel rank key. The unfiltered
     * `table/titles` response is no longer fetched; summing the per-storefront
     * slices gives the same converted total in the live data. [currency] is
     * only a fallback label and is never used for display when native rows
     * exist.
     */
    @Query(
        """
        SELECT e.asin AS asin,
               COALESCE(MAX(t.title), e.asin) AS title,
               MAX(e.currency) AS currency,
               SUM(e.convertedAmount) AS amount
        FROM title_marketplace_estimate_month e
        LEFT JOIN title t ON t.asin = e.asin
        WHERE e.month = :month
        GROUP BY e.asin
        HAVING SUM(e.convertedAmount) > 0
        ORDER BY amount DESC
        """,
    )
    suspend fun convertedTitleAmountsForMonth(month: String): List<TitleRoyaltyRow>
}

@Dao
interface SummaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonths(rows: List<SummaryMonthEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCurrencies(rows: List<SummaryCurrencyEntity>)

    @Query("DELETE FROM summary_month WHERE month BETWEEN :start AND :end")
    suspend fun deleteMonthsBetween(start: String, end: String)

    @Query("DELETE FROM summary_currency WHERE month BETWEEN :start AND :end")
    suspend fun deleteCurrenciesBetween(start: String, end: String)

    @Query("SELECT * FROM summary_month ORDER BY month DESC")
    suspend fun allMonths(): List<SummaryMonthEntity>

    @Query("SELECT * FROM summary_month WHERE month = :month")
    suspend fun month(month: String): SummaryMonthEntity?

    @Query("SELECT MIN(month) FROM summary_month")
    suspend fun earliestMonth(): String?

    @Query("SELECT * FROM summary_currency WHERE month = :month")
    suspend fun currenciesFor(month: String): List<SummaryCurrencyEntity>
}

@Dao
interface TitleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<TitleEntity>)

    @Query("SELECT COUNT(*) FROM title")
    suspend fun count(): Int

    @Query("SELECT asin FROM title")
    suspend fun allAsins(): List<String>

    /** Every known title's lifetime KENP pages, including zero when never read. */
    @Query(
        """
        SELECT t.asin AS asin, t.title AS title,
               COALESCE(SUM(a.pagesRead), 0.0) AS pages
        FROM title t
        LEFT JOIN activity_day a ON a.asin = t.asin
        WHERE t.title != ''
        GROUP BY t.asin, t.title
        """,
    )
    suspend fun allWithKenp(): List<TitleKenpRow>

    /**
     * Every ASIN that appears anywhere in the local data, not only the titles
     * with a non-blank display name. Sales Rank sync filters out KENP's
     * `title:` placeholders and ISBN-13 values afterwards.
     */
    @Query(
        """
        SELECT asin FROM title
        UNION SELECT asin FROM activity_day
        UNION SELECT asin FROM activity_month
        UNION SELECT asin FROM royalty_day
        UNION SELECT asin FROM royalty_month
        UNION SELECT asin FROM royalty_estimate_month
        """,
    )
    suspend fun allKnownAsins(): List<String>
}

/** One known title and its lifetime KENP pages, including zero when unread. */
data class TitleKenpRow(
    val asin: String,
    val title: String,
    val pages: Double,
)

/** One known title and its best paid and free Sales Ranks, when present. */
data class TitleBsrRow(
    val asin: String,
    val title: String,
    val bsr: Int?,
    val freeBsr: Int?,
    val bsrDate: String? = null,
    val freeBsrDate: String? = null,
)

@Dao
interface TitleBsrDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<TitleBsrEntity>)

    @Query("SELECT * FROM title_bsr")
    suspend fun all(): List<TitleBsrEntity>

    /** Every known title with its best paid and free BSR and their dates. */
    @Query(
        """
        SELECT t.asin AS asin, t.title AS title,
               b.bestPaidRank AS bsr, b.bestFreeRank AS freeBsr,
               b.bestPaidDate AS bsrDate, b.bestFreeDate AS freeBsrDate
        FROM title t
        LEFT JOIN title_bsr b ON b.asin = t.asin
        WHERE t.title != ''
        """,
    )
    suspend fun allWithBsr(): List<TitleBsrRow>
}

@Dao
interface SyncStateDao {
    @Query("SELECT * FROM sync_state WHERE id = 1")
    suspend fun get(): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: SyncStateEntity)
}

@Dao
interface SummarySnapshotDao {
    @Query("SELECT * FROM summary_snapshot WHERE kind = :kind")
    suspend fun get(kind: String): SummarySnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<SummarySnapshotEntity>)
}

@Dao
interface EstimateMonthStateDao {
    @Query("SELECT month FROM estimate_month_state WHERE settledAt IS NOT NULL")
    suspend fun settledMonths(): List<String>

    /** Explicitly requested title-estimate refreshes waiting for a sync. */
    @Query("SELECT month FROM estimate_month_state WHERE settledAt IS NULL")
    suspend fun pendingMonths(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: EstimateMonthStateEntity)

    @Query("DELETE FROM estimate_month_state WHERE month = :month")
    suspend fun deleteMonth(month: String)
}

@Dao
interface TitleEstimateSyncStateDao {
    @Query("SELECT * FROM title_estimate_sync_state WHERE month = :month")
    suspend fun get(month: String): TitleEstimateSyncStateEntity?

    @Query("SELECT * FROM title_estimate_sync_state")
    suspend fun all(): List<TitleEstimateSyncStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: TitleEstimateSyncStateEntity)
}

@Dao
interface LogDayStateDao {
    @Query("SELECT * FROM log_day_state")
    suspend fun all(): List<LogDayStateEntity>

    @Query("SELECT * FROM log_day_state WHERE date = :date")
    suspend fun get(date: String): LogDayStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<LogDayStateEntity>)

    @Query(
        "UPDATE log_day_state SET finalizedAt = NULL, settledAt = NULL " +
            "WHERE date BETWEEN :start AND :end",
    )
    suspend fun clearMarkersBetween(start: String, end: String)
}

@Dao
interface RoyaltyDayStateDao {
    @Query("SELECT * FROM royalty_day_state")
    suspend fun all(): List<RoyaltyDayStateEntity>

    @Query("SELECT * FROM royalty_day_state WHERE date = :date")
    suspend fun get(date: String): RoyaltyDayStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: RoyaltyDayStateEntity)

    @Query(
        "UPDATE royalty_day_state SET finalizedAt = NULL, settledAt = NULL " +
            "WHERE date BETWEEN :start AND :end",
    )
    suspend fun clearMarkersBetween(start: String, end: String)
}
