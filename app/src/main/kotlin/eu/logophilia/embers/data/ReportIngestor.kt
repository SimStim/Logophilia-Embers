package eu.logophilia.embers.data

import androidx.room.withTransaction
import eu.logophilia.embers.data.db.ActivityDayEntity
import eu.logophilia.embers.data.db.ActivityMonthEntity
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.db.MarketplaceEstimateDayEntity
import eu.logophilia.embers.data.db.MarketplaceEstimateMonthEntity
import eu.logophilia.embers.data.db.RoyaltyDayEntity
import eu.logophilia.embers.data.db.RoyaltyEstimateMonthEntity
import eu.logophilia.embers.data.db.RoyaltyMonthEntity
import eu.logophilia.embers.data.db.SummaryCurrencyEntity
import eu.logophilia.embers.data.db.SummaryMonthEntity
import eu.logophilia.embers.data.db.TitleEntity
import eu.logophilia.embers.data.db.TitleEstimateDayEntity
import eu.logophilia.embers.data.db.TitleMarketplaceEstimateMonthEntity
import eu.logophilia.embers.data.kdp.Grain
import eu.logophilia.embers.data.kdp.KdpWorkbookParser
import eu.logophilia.embers.data.kdp.MarketplaceEstimateParser
import eu.logophilia.embers.data.kdp.ParsedEstimateReport
import eu.logophilia.embers.data.kdp.ParsedMarketplaceEstimateReport
import eu.logophilia.embers.data.kdp.ParsedReport
import eu.logophilia.embers.data.kdp.ParsedTitleDailyEstimateReport
import eu.logophilia.embers.data.kdp.ParsedTitleMarketplaceEstimateReport
import eu.logophilia.embers.data.kdp.RoyaltyEstimateParser
import eu.logophilia.embers.data.kdp.TitleDailyEstimateParser
import eu.logophilia.embers.data.kdp.TitleMarketplaceEstimateParser
import java.io.InputStream
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Routes one parsed workbook into the correct grain tables.
 *
 * Orders and KENP share a key, so they are merged into a single activity row
 * before upsert. Absolute values only: a re-sync replaces the same rows rather
 * than adding deltas, which makes the whole import idempotent.
 */
class ReportIngestor(
    private val db: EmbersDatabase,
    private val onDataChanged: () -> Unit = {},
) {

    private val parser = KdpWorkbookParser()
    private val estimateParser = RoyaltyEstimateParser()
    private val marketplaceEstimateParser = MarketplaceEstimateParser()
    private val titleDailyEstimateParser = TitleDailyEstimateParser()
    private val titleMarketplaceEstimateParser = TitleMarketplaceEstimateParser()

    /**
     * Replaces one month's converted estimates with the given raw JSON. Re-sync
     * deletes the month first so a title that disappeared from KDP cannot stay
     * behind at its old amount.
     */
    suspend fun ingestEstimate(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
        kenpRate: Double = 1.0,
    ): ParsedEstimateReport = withContext(Dispatchers.IO) {
        val report = estimateParser.parse(month, body, fallbackCurrency, kenpRate)
        // A blank currency or an empty row set is an error page or an empty
        // response, not a month that became empty. Do not delete the stored
        // rows for it: the next sync retries the request.
        if (report.currency.isBlank() || report.rows.isEmpty()) return@withContext report

        val now = System.currentTimeMillis()
        val rows = report.rows.map { row ->
            RoyaltyEstimateMonthEntity(
                month = row.month,
                asin = row.asin,
                format = row.format,
                currency = row.currency,
                orderRoyalty = row.orderRoyalty,
                pagesReadRoyalty = row.pagesReadRoyalty,
                totalRoyalty = row.totalRoyalty,
                kenpRate = report.kenpRate,
                updatedAt = now,
            )
        }

        db.withTransaction {
            db.royaltyEstimateDao().deleteMonth(month)
            if (rows.isNotEmpty()) db.royaltyEstimateDao().upsert(rows)
        }
        onDataChanged()
        report
    }

    /**
     * Replaces one month's marketplace breakdown. Like the title estimates,
     * this is a whole-month snapshot: re-sync deletes first so a marketplace
     * that disappeared from KDP cannot linger at its old amount.
     */
    suspend fun ingestMarketplaceEstimate(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedMarketplaceEstimateReport = withContext(Dispatchers.IO) {
        val report = marketplaceEstimateParser.parse(month, body, fallbackCurrency)
        // Same guard as the title estimates: an empty report must not wipe a
        // month that already has rows.
        if (report.currency.isBlank() || report.rows.isEmpty()) return@withContext report

        val now = System.currentTimeMillis()
        val rows = report.rows.map { row ->
            MarketplaceEstimateMonthEntity(
                month = month,
                marketplace = row.marketplace,
                currency = report.currency,
                amount = row.amount,
                orderAmount = row.orderAmount,
                pagesReadAmount = row.pagesReadAmount,
                nativeAmount = row.nativeAmount,
                nativeOrderAmount = row.nativeOrderAmount,
                nativePagesReadAmount = row.nativePagesReadAmount,
                updatedAt = now,
            )
        }

        db.withTransaction {
            db.marketplaceEstimateDao().deleteMonth(month)
            if (rows.isNotEmpty()) db.marketplaceEstimateDao().upsert(rows)
        }
        onDataChanged()
        report
    }

    /**
     * Replaces one day's marketplace breakdown. The same endpoint as the
     * monthly snapshot is requested with a one-day range, so the rows are that
     * day's totals. An empty `data` array is a genuine zero-royalty day (KDP
     * omits marketplaces that had no royalties), so it clears the day rather
     * than leaving older rows behind; only a missing currency marks an error
     * response that must not touch stored rows.
     */
    suspend fun ingestMarketplaceDayEstimate(
        date: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedMarketplaceEstimateReport = withContext(Dispatchers.IO) {
        val report = marketplaceEstimateParser.parse(date, body, fallbackCurrency)
        if (report.currency.isBlank()) return@withContext report

        val now = System.currentTimeMillis()
        val rows = report.rows.map { row ->
            MarketplaceEstimateDayEntity(
                date = date,
                marketplace = row.marketplace,
                currency = report.currency,
                amount = row.amount,
                orderAmount = row.orderAmount,
                pagesReadAmount = row.pagesReadAmount,
                nativeAmount = row.nativeAmount,
                nativeOrderAmount = row.nativeOrderAmount,
                nativePagesReadAmount = row.nativePagesReadAmount,
                updatedAt = now,
            )
        }

        val month = date.take(7)
        db.withTransaction {
            db.marketplaceEstimateDayDao().deleteDay(date)
            if (rows.isNotEmpty()) db.marketplaceEstimateDayDao().upsert(rows)
            // The monthly marketplace snapshot the Month dashboard reads is
            // now derived locally from the one-day rows.
            val monthRows = aggregateMarketplaceMonth(
                month = month,
                days = db.marketplaceEstimateDayDao().rowsForMonth(month),
            )
            db.marketplaceEstimateDao().deleteMonth(month)
            if (monthRows.isNotEmpty()) db.marketplaceEstimateDao().upsert(monthRows)
        }
        onDataChanged()
        report
    }

    /**
     * Replaces one month's daily converted per-title estimates. The rows are
     * kept by day and summed per ASIN when ranking the Visual carousel; a
     * currency-less response must not wipe a month that already has rows.
     */
    suspend fun ingestTitleDailyEstimate(
        month: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedTitleDailyEstimateReport = withContext(Dispatchers.IO) {
        val report = titleDailyEstimateParser.parse(month, body, fallbackCurrency)
        if (report.currency.isBlank()) return@withContext report

        val now = System.currentTimeMillis()
        val rows = report.rows.map { row ->
            TitleEstimateDayEntity(
                date = row.date,
                asin = row.asin,
                format = row.format,
                currency = row.currency,
                orderRoyalty = row.orderRoyalty,
                pagesReadRoyalty = row.pagesReadRoyalty,
                totalRoyalty = row.totalRoyalty,
                updatedAt = now,
            )
        }

        db.withTransaction {
            db.titleEstimateDayDao().deleteMonth(month)
            if (rows.isNotEmpty()) db.titleEstimateDayDao().upsert(rows)
        }
        onDataChanged()
        report
    }

    /**
     * Replaces one marketplace's native-currency title estimates for a month.
     * Only that marketplace's rows are deleted: each marketplace is a separate
     * `table/titles` request, and one failed request must not erase the others.
     */
    suspend fun ingestTitleMarketplaceEstimate(
        month: String,
        marketplace: String,
        body: String,
        fallbackCurrency: String? = null,
    ): ParsedTitleMarketplaceEstimateReport = withContext(Dispatchers.IO) {
        val report = titleMarketplaceEstimateParser.parse(
            month = month,
            marketplace = marketplace,
            body = body,
            fallbackCurrency = fallbackCurrency,
        )
        if (report.currency.isBlank()) return@withContext report

        val now = System.currentTimeMillis()
        val rows = report.rows.map { row ->
            TitleMarketplaceEstimateMonthEntity(
                month = row.month,
                asin = row.asin,
                marketplace = row.marketplace,
                currency = row.currency,
                amount = row.amount,
                orderAmount = row.orderAmount,
                pagesReadAmount = row.pagesReadAmount,
                convertedAmount = row.convertedAmount,
                updatedAt = now,
            )
        }

        db.withTransaction {
            db.titleMarketplaceEstimateDao().deleteMarketplace(month, marketplace)
            if (rows.isNotEmpty()) db.titleMarketplaceEstimateDao().upsert(rows)
        }
        onDataChanged()
        report
    }

    /**
     * Parses one workbook and replaces the covered slice in the same Room
     * transaction. Supplying [replaceDays] for a DAY workbook or
     * [replaceMonths] for a MONTH workbook removes rows absent from the fresh
     * report before upserting, so corrected/vanished rows cannot linger; a
     * process killed mid-write rolls the whole replacement back.
     */
    suspend fun ingest(
        input: InputStream,
        grainHint: Grain? = null,
        replaceDays: ClosedRange<LocalDate>? = null,
        replaceMonths: ClosedRange<YearMonth>? = null,
    ): ParsedReport = withContext(Dispatchers.IO) {
        val report = parser.parse(input, grainHint)
        val needsReplace = (report.grain == Grain.DAY && replaceDays != null) ||
            (report.grain == Grain.MONTH && replaceMonths != null)
        if (needsReplace) {
            db.withTransaction {
                if (report.grain == Grain.DAY && replaceDays != null) {
                    val start = replaceDays.start.toString()
                    val end = replaceDays.endInclusive.toString()
                    db.activityDao().deleteDaysBetween(start, end)
                    db.royaltyDao().deleteDaysBetween(start, end)
                } else if (report.grain == Grain.MONTH && replaceMonths != null) {
                    val start = replaceMonths.start.toString()
                    val end = replaceMonths.endInclusive.toString()
                    db.activityDao().deleteMonthsBetween(start, end)
                    db.royaltyDao().deleteMonthsBetween(start, end)
                    db.summaryDao().deleteMonthsBetween(start, end)
                    db.summaryDao().deleteCurrenciesBetween(start, end)
                }
                ingest(report)
            }
        } else {
            ingest(report)
        }
        report
    }

    suspend fun ingest(report: ParsedReport) {
        val now = System.currentTimeMillis()

        when (report.grain) {
            Grain.DAY -> ingestDays(report, now)
            Grain.MONTH -> ingestMonths(report, now)
        }

        // A DAY workbook's Summary sheet only covers the requested range, so its
        // month rows are partial at the edges. Writing them would overwrite the
        // authoritative monthly totals with, say, a two-week October. Only the
        // MONTH report carries whole-month summaries.
        if (report.grain == Grain.MONTH) {
            if (report.summary.isNotEmpty()) {
                db.summaryDao().upsertMonths(
                    report.summary.map { summary ->
                        SummaryMonthEntity(
                            month = summary.month,
                            paidUnitsEbook = summary.paidUnitsEbook,
                            freeUnitsEbook = summary.freeUnitsEbook,
                            netUnitsPaperback = summary.netUnitsPaperback,
                            netUnitsHardcover = summary.netUnitsHardcover,
                            netUnitsAudiobook = summary.netUnitsAudiobook,
                            kollBorrows = summary.kollBorrows,
                            kenp = summary.kenp,
                            updatedAt = now,
                        )
                    },
                )
                onDataChanged()
            }

            val currencies = report.summary.flatMap { summary ->
                summary.royalties.map { (currency, value) ->
                    SummaryCurrencyEntity(month = summary.month, currency = currency, royalty = value)
                }
            }
            if (currencies.isNotEmpty()) {
                db.summaryDao().upsertCurrencies(currencies)
                onDataChanged()
            }
        }

        val titleRows = buildList {
            report.orders.forEach { add(it.asin to (it.title to it.author)) }
            report.kenp.forEach { add(it.asin to (it.title to it.author)) }
            report.royalties.forEach { add(it.asin to (it.title to it.author)) }
        }.filter { (asin, meta) -> asin.isNotBlank() && meta.first.isNotBlank() }

        val titles = titleRows
            .groupBy { it.first }
            .map { (asin, rows) ->
                val meta = rows.first().second
                TitleEntity(
                    asin = asin,
                    title = meta.first,
                    author = meta.second,
                    updatedAt = now,
                )
            }
        if (titles.isNotEmpty()) {
            db.titleDao().upsert(titles)
            onDataChanged()
        }
    }

    private suspend fun ingestDays(report: ParsedReport, now: Long) {
        data class Key(val date: String, val asin: String, val marketplace: String)

        val activity = HashMap<Key, ActivityDayEntity>()

        fun accumulate(
            date: String,
            asin: String,
            title: String,
            marketplace: String,
            paid: Double = 0.0,
            free: Double = 0.0,
            pages: Double = 0.0,
            listened: Double = 0.0,
        ) {
            val key = Key(date, asin, marketplace)
            val existing = activity[key]
            activity[key] = if (existing == null) {
                ActivityDayEntity(
                    date = date,
                    asin = asin,
                    title = title,
                    marketplace = marketplace,
                    paidUnits = paid,
                    freeUnits = free,
                    pagesRead = pages,
                    pagesListened = listened,
                    updatedAt = now,
                )
            } else {
                existing.copy(
                    paidUnits = existing.paidUnits + paid,
                    freeUnits = existing.freeUnits + free,
                    pagesRead = existing.pagesRead + pages,
                    pagesListened = existing.pagesListened + listened,
                    updatedAt = now,
                )
            }
        }

        for (order in report.orders) {
            accumulate(
                date = order.date,
                asin = order.asin,
                title = order.title,
                marketplace = order.marketplace,
                paid = order.paidUnits,
                free = order.freeUnits,
            )
        }
        for (kenp in report.kenp) {
            accumulate(
                date = kenp.date,
                asin = kenp.asin,
                title = kenp.title,
                marketplace = kenp.marketplace,
                pages = kenp.pagesRead,
                listened = kenp.pagesListened,
            )
        }

        if (activity.isNotEmpty()) {
            db.activityDao().upsertDays(activity.values.toList())
            onDataChanged()
        }

        val royalties = report.royalties.map { row ->
            RoyaltyDayEntity(
                date = row.date,
                asin = row.asin,
                title = row.title,
                marketplace = row.marketplace,
                format = row.format,
                royaltyType = row.royaltyType,
                transactionType = row.transactionType,
                currency = row.currency,
                unitsSold = row.unitsSold,
                unitsRefunded = row.unitsRefunded,
                netUnits = row.netUnits,
                royalty = row.royalty,
                updatedAt = now,
            )
        }
        if (royalties.isNotEmpty()) {
            db.royaltyDao().upsertDays(royalties)
            onDataChanged()
        }
    }

    private suspend fun ingestMonths(report: ParsedReport, now: Long) {
        data class Key(val month: String, val asin: String, val marketplace: String)

        val activity = HashMap<Key, ActivityMonthEntity>()

        fun accumulate(
            month: String,
            asin: String,
            title: String,
            marketplace: String,
            paid: Double = 0.0,
            free: Double = 0.0,
            pages: Double = 0.0,
            listened: Double = 0.0,
        ) {
            val key = Key(month, asin, marketplace)
            val existing = activity[key]
            activity[key] = if (existing == null) {
                ActivityMonthEntity(
                    month = month,
                    asin = asin,
                    title = title,
                    marketplace = marketplace,
                    paidUnits = paid,
                    freeUnits = free,
                    pagesRead = pages,
                    pagesListened = listened,
                    updatedAt = now,
                )
            } else {
                existing.copy(
                    paidUnits = existing.paidUnits + paid,
                    freeUnits = existing.freeUnits + free,
                    pagesRead = existing.pagesRead + pages,
                    pagesListened = existing.pagesListened + listened,
                    updatedAt = now,
                )
            }
        }

        for (order in report.orders) {
            accumulate(
                month = order.date,
                asin = order.asin,
                title = order.title,
                marketplace = order.marketplace,
                paid = order.paidUnits,
                free = order.freeUnits,
            )
        }
        for (kenp in report.kenp) {
            accumulate(
                month = kenp.date,
                asin = kenp.asin,
                title = kenp.title,
                marketplace = kenp.marketplace,
                pages = kenp.pagesRead,
                listened = kenp.pagesListened,
            )
        }

        if (activity.isNotEmpty()) {
            db.activityDao().upsertMonths(activity.values.toList())
            onDataChanged()
        }

        val royalties = report.royalties.map { row ->
            RoyaltyMonthEntity(
                month = row.date,
                asin = row.asin,
                title = row.title,
                marketplace = row.marketplace,
                format = row.format,
                royaltyType = row.royaltyType,
                transactionType = row.transactionType,
                currency = row.currency,
                unitsSold = row.unitsSold,
                unitsRefunded = row.unitsRefunded,
                netUnits = row.netUnits,
                royalty = row.royalty,
                updatedAt = now,
            )
        }
        if (royalties.isNotEmpty()) {
            db.royaltyDao().upsertMonths(royalties)
            onDataChanged()
        }
    }
}
