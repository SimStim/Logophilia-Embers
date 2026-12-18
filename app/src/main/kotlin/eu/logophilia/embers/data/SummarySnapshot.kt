package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DailyActivityRow
import java.time.LocalDate
import java.time.YearMonth
import org.json.JSONArray
import org.json.JSONObject

/** Names of the rows stored in `summary_snapshot`. */
object SnapshotKind {
    const val MONTH = "month"
    const val EVER = "ever"
}

/** One month's precomputed dashboard data, keyed by its real `YYYY-MM`. */
data class MonthSnapshot(
    val totals: MonthlyTotals = MonthlyTotals(),
    val titleRoyalties: List<TitleRoyalty> = emptyList(),
    val marketplaceRoyalties: List<MarketplaceRoyalty> = emptyList(),
    val royaltySplit: RoyaltySplit = RoyaltySplit(0.0, 0.0),
)

/**
 * The Month/Visual snapshot. Months are keyed by `YYYY-MM`; daily totals are
 * keyed by `YYYY-MM-DD`. The views choose the system's current/previous month
 * and last 31 days at load time, so advancing the calendar never freezes the
 * dashboard on a stale "today".
 */
data class MonthSnapshotPayload(
    val coverageEnd: String? = null,
    val baseCurrency: String? = null,
    val months: Map<String, MonthSnapshot> = emptyMap(),
    val dailyTotals: List<DailyActivityRow> = emptyList(),
)

/** The ever-view snapshot: all-time totals and fully built carousel lists. */
data class EverSnapshotPayload(
    val totals: AllTimeTotals = AllTimeTotals(),
    val titles: List<EverTitle> = emptyList(),
    val royaltyTitles: List<EverRoyaltyTitle> = emptyList(),
    val kenpTitles: List<EverKenpTitle> = emptyList(),
    val marketplaceRoyalties: List<MarketplaceRoyalty> = emptyList(),
    val royaltySplit: RoyaltySplit = RoyaltySplit(0.0, 0.0),
)

/**
 * Selects the system's current and previous month from the dated snapshot map
 * and builds the Month detail overview. A month without a snapshot entry is an
 * empty month, so opening a new calendar month before syncing shows zero/dash
 * instead of yesterday's "current" month.
 */
fun MonthSnapshotPayload.monthlyOverview(today: LocalDate): MonthlyOverview {
    val currentMonth = YearMonth.from(today)
    val previousMonth = currentMonth.minusMonths(1)
    val currentSnapshot = months[currentMonth.toString()]
    val previousSnapshot = months[previousMonth.toString()]
    val coverageEnd = this.coverageEnd
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val currentDays = coveredDays(currentMonth, coverageEnd)
    val previousDays = coveredDays(previousMonth, coverageEnd)
    val currentTotals = currentSnapshot?.totals ?: MonthlyTotals()
    val previousTotals = previousSnapshot?.totals ?: MonthlyTotals()
    return MonthlyOverview(
        currentMonth = currentMonth,
        previousMonth = previousMonth,
        current = currentTotals,
        previous = previousTotals,
        currentEstimate = currentTotals.projectedTo(currentMonth, currentDays),
        previousEstimate = previousTotals.projectedTo(previousMonth, previousDays),
        currentDaysCovered = currentDays,
        previousDaysCovered = previousDays,
        baseCurrency = this.baseCurrency,
    )
}

/** Last 31 days ending at the system's today, zero-filling absent dates. */
fun MonthSnapshotPayload.bookTrend(today: LocalDate): BookTrend =
    BookTrend(
        trendDays(
            rows = this.dailyTotals,
            start = today.minusDays(BOOK_TREND_DAYS.toLong()),
        ),
    )

/** JSON encoding for the snapshot rows; org.json is available on device and in JVM tests. */
internal object SnapshotJson {

    fun encodeMonth(payload: MonthSnapshotPayload): String {
        val root = JSONObject()
        root.putNullable("coverageEnd", payload.coverageEnd)
        root.putNullable("baseCurrency", payload.baseCurrency)
        val months = JSONObject()
        payload.months.forEach { (key, month) ->
            months.put(key, encodeMonthSnapshot(month))
        }
        root.put("months", months)
        val daily = JSONArray()
        payload.dailyTotals.forEach { row ->
            daily.put(
                JSONObject()
                    .put("date", row.date)
                    .put("paidUnits", row.paidUnits)
                    .put("freeUnits", row.freeUnits)
                    .put("pagesRead", row.pagesRead),
            )
        }
        root.put("dailyTotals", daily)
        return root.toString()
    }

    fun decodeMonth(json: String): MonthSnapshotPayload {
        val root = JSONObject(json)
        val months = LinkedHashMap<String, MonthSnapshot>()
        val monthsObject = root.optJSONObject("months") ?: JSONObject()
        val monthKeys = monthsObject.keys()
        while (monthKeys.hasNext()) {
            val key = monthKeys.next()
            val monthObject = monthsObject.optJSONObject(key) ?: continue
            months[key] = decodeMonthSnapshot(monthObject)
        }
        val daily = mutableListOf<DailyActivityRow>()
        val dailyArray = root.optJSONArray("dailyTotals") ?: JSONArray()
        for (index in 0 until dailyArray.length()) {
            val objectValue = dailyArray.optJSONObject(index) ?: continue
            daily.add(
                DailyActivityRow(
                    date = objectValue.optString("date"),
                    paidUnits = objectValue.optDouble("paidUnits", 0.0),
                    freeUnits = objectValue.optDouble("freeUnits", 0.0),
                    pagesRead = objectValue.optDouble("pagesRead", 0.0),
                ),
            )
        }
        return MonthSnapshotPayload(
            coverageEnd = root.stringOrNull("coverageEnd"),
            baseCurrency = root.stringOrNull("baseCurrency"),
            months = months,
            dailyTotals = daily,
        )
    }

    fun encodeEver(payload: EverSnapshotPayload): String {
        val root = JSONObject()
        root.put("totals", encodeAllTimeTotals(payload.totals))
        root.put("titles", JSONArray().also { array ->
            payload.titles.forEach { title ->
                array.put(
                    JSONObject()
                        .put("asin", title.asin)
                        .put("title", title.title)
                        .putNullable("bsr", title.bsr)
                        .putNullable("freeBsr", title.freeBsr)
                        .putNullable("bsrDate", title.bsrDate?.toString())
                        .putNullable("freeBsrDate", title.freeBsrDate?.toString()),
                )
            }
        })
        root.put("royaltyTitles", JSONArray().also { array ->
            payload.royaltyTitles.forEach { title ->
                array.put(
                    JSONObject()
                        .put("asin", title.asin)
                        .put("title", title.title)
                        .put("amount", title.amount)
                        .put("currency", title.currency),
                )
            }
        })
        root.put("kenpTitles", JSONArray().also { array ->
            payload.kenpTitles.forEach { title ->
                array.put(
                    JSONObject()
                        .put("asin", title.asin)
                        .put("title", title.title)
                        .put("pages", title.pages),
                )
            }
        })
        root.put("marketplaceRoyalties", JSONArray().also { array ->
            payload.marketplaceRoyalties.forEach { value ->
                array.put(
                    JSONObject()
                        .put("marketplace", value.marketplace)
                        .put("amount", value.amount),
                )
            }
        })
        root.put("royaltySplit", encodeRoyaltySplit(payload.royaltySplit))
        return root.toString()
    }

    fun decodeEver(json: String): EverSnapshotPayload {
        val root = JSONObject(json)
        val titles = mutableListOf<EverTitle>()
        val titlesArray = root.optJSONArray("titles") ?: JSONArray()
        for (index in 0 until titlesArray.length()) {
            val value = titlesArray.optJSONObject(index) ?: continue
            titles.add(
                EverTitle(
                    asin = value.optString("asin"),
                    title = value.optString("title"),
                    bsr = value.intOrNull("bsr"),
                    freeBsr = value.intOrNull("freeBsr"),
                    bsrDate = value.dateOrNull("bsrDate"),
                    freeBsrDate = value.dateOrNull("freeBsrDate"),
                ),
            )
        }
        val royaltyTitles = mutableListOf<EverRoyaltyTitle>()
        val royaltyArray = root.optJSONArray("royaltyTitles") ?: JSONArray()
        for (index in 0 until royaltyArray.length()) {
            val value = royaltyArray.optJSONObject(index) ?: continue
            royaltyTitles.add(
                EverRoyaltyTitle(
                    asin = value.optString("asin"),
                    title = value.optString("title"),
                    amount = value.optDouble("amount", 0.0),
                    currency = value.optString("currency"),
                ),
            )
        }
        val kenpTitles = mutableListOf<EverKenpTitle>()
        val kenpArray = root.optJSONArray("kenpTitles") ?: JSONArray()
        for (index in 0 until kenpArray.length()) {
            val value = kenpArray.optJSONObject(index) ?: continue
            kenpTitles.add(
                EverKenpTitle(
                    asin = value.optString("asin"),
                    title = value.optString("title"),
                    pages = value.optDouble("pages", 0.0),
                ),
            )
        }
        val marketplaceRoyalties = mutableListOf<MarketplaceRoyalty>()
        val marketplaceArray = root.optJSONArray("marketplaceRoyalties") ?: JSONArray()
        for (index in 0 until marketplaceArray.length()) {
            val value = marketplaceArray.optJSONObject(index) ?: continue
            marketplaceRoyalties.add(
                MarketplaceRoyalty(
                    marketplace = value.optString("marketplace"),
                    amount = value.optDouble("amount", 0.0),
                ),
            )
        }
        return EverSnapshotPayload(
            totals = root.optJSONObject("totals")?.let(::decodeAllTimeTotals)
                ?: AllTimeTotals(),
            titles = titles,
            royaltyTitles = royaltyTitles,
            kenpTitles = kenpTitles,
            marketplaceRoyalties = marketplaceRoyalties,
            royaltySplit = root.optJSONObject("royaltySplit")?.let(::decodeRoyaltySplit)
                ?: RoyaltySplit(0.0, 0.0),
        )
    }

    private fun encodeMonthSnapshot(snapshot: MonthSnapshot): JSONObject =
        JSONObject()
            .put("totals", encodeMonthlyTotals(snapshot.totals))
            .put("titleRoyalties", JSONArray().also { array ->
                snapshot.titleRoyalties.forEach { title ->
                    array.put(
                        JSONObject()
                            .put("asin", title.asin)
                            .put("title", title.title)
                            .put("amounts", JSONArray().also { amounts ->
                                title.amounts.forEach { amount ->
                                    amounts.put(
                                        JSONObject()
                                            .put("currency", amount.currency)
                                            .put("amount", amount.amount),
                                    )
                                }
                            })
                            .put("rankAmount", title.rankAmount),
                    )
                }
            })
            .put("marketplaceRoyalties", JSONArray().also { array ->
                snapshot.marketplaceRoyalties.forEach { value ->
                    array.put(
                        JSONObject()
                            .put("marketplace", value.marketplace)
                            .put("amount", value.amount),
                    )
                }
            })
            .put("royaltySplit", encodeRoyaltySplit(snapshot.royaltySplit))

    private fun decodeMonthSnapshot(value: JSONObject): MonthSnapshot {
        val titles = mutableListOf<TitleRoyalty>()
        val titlesArray = value.optJSONArray("titleRoyalties") ?: JSONArray()
        for (index in 0 until titlesArray.length()) {
            val title = titlesArray.optJSONObject(index) ?: continue
            val amounts = mutableListOf<CurrencyAmount>()
            val amountsArray = title.optJSONArray("amounts") ?: JSONArray()
            for (amountIndex in 0 until amountsArray.length()) {
                val amount = amountsArray.optJSONObject(amountIndex) ?: continue
                amounts.add(
                    CurrencyAmount(
                        currency = amount.optString("currency"),
                        amount = amount.optDouble("amount", 0.0),
                    ),
                )
            }
            titles.add(
                TitleRoyalty(
                    asin = title.optString("asin"),
                    title = title.optString("title"),
                    amounts = amounts,
                    rankAmount = title.optDouble("rankAmount", 0.0),
                ),
            )
        }
        val marketplaces = mutableListOf<MarketplaceRoyalty>()
        val marketplacesArray = value.optJSONArray("marketplaceRoyalties") ?: JSONArray()
        for (index in 0 until marketplacesArray.length()) {
            val marketplace = marketplacesArray.optJSONObject(index) ?: continue
            marketplaces.add(
                MarketplaceRoyalty(
                    marketplace = marketplace.optString("marketplace"),
                    amount = marketplace.optDouble("amount", 0.0),
                ),
            )
        }
        return MonthSnapshot(
            totals = value.optJSONObject("totals")?.let(::decodeMonthlyTotals)
                ?: MonthlyTotals(),
            titleRoyalties = titles,
            marketplaceRoyalties = marketplaces,
            royaltySplit = value.optJSONObject("royaltySplit")?.let(::decodeRoyaltySplit)
                ?: RoyaltySplit(0.0, 0.0),
        )
    }

    private fun encodeMonthlyTotals(totals: MonthlyTotals): JSONObject = JSONObject()
        .put("paidEbooks", totals.paidEbooks)
        .put("freeEbooks", totals.freeEbooks)
        .put("kenp", totals.kenp)
        .put("royalties", encodeStringDoubleMap(totals.royalties))
        .putNullable("royaltyTotal", totals.royaltyTotal)

    private fun decodeMonthlyTotals(value: JSONObject): MonthlyTotals = MonthlyTotals(
        paidEbooks = value.optDouble("paidEbooks", 0.0),
        freeEbooks = value.optDouble("freeEbooks", 0.0),
        kenp = value.optDouble("kenp", 0.0),
        royalties = decodeStringDoubleMap(value.optJSONObject("royalties")),
        royaltyTotal = value.doubleOrNull("royaltyTotal"),
    )

    private fun encodeAllTimeTotals(totals: AllTimeTotals): JSONObject = JSONObject()
        .put("paidEbooks", totals.paidEbooks)
        .put("freeEbooks", totals.freeEbooks)
        .put("kenp", totals.kenp)
        .put("royalties", encodeStringDoubleMap(totals.royalties))
        .putNullable("royaltyTotal", totals.royaltyTotal)
        .putNullable("baseCurrency", totals.baseCurrency)

    private fun decodeAllTimeTotals(value: JSONObject): AllTimeTotals = AllTimeTotals(
        paidEbooks = value.optDouble("paidEbooks", 0.0),
        freeEbooks = value.optDouble("freeEbooks", 0.0),
        kenp = value.optDouble("kenp", 0.0),
        royalties = decodeStringDoubleMap(value.optJSONObject("royalties")),
        royaltyTotal = value.doubleOrNull("royaltyTotal"),
        baseCurrency = value.stringOrNull("baseCurrency"),
    )

    private fun encodeRoyaltySplit(split: RoyaltySplit): JSONObject = JSONObject()
        .put("orders", split.orders)
        .put("kindleUnlimited", split.kindleUnlimited)

    private fun decodeRoyaltySplit(value: JSONObject): RoyaltySplit = RoyaltySplit(
        orders = value.optDouble("orders", 0.0),
        kindleUnlimited = value.optDouble("kindleUnlimited", 0.0),
    )

    private fun encodeStringDoubleMap(values: Map<String, Double>): JSONObject {
        val objectValue = JSONObject()
        values.toSortedMap().forEach { (key, value) ->
            objectValue.put(key, value)
        }
        return objectValue
    }

    private fun decodeStringDoubleMap(value: JSONObject?): Map<String, Double> {
        if (value == null) return emptyMap()
        val result = LinkedHashMap<String, Double>()
        val keys = value.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = value.optDouble(key, 0.0)
        }
        return result
    }
}

private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
    put(key, value ?: JSONObject.NULL)

private fun JSONObject.stringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key)

private fun JSONObject.doubleOrNull(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key)

private fun JSONObject.intOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

private fun JSONObject.dateOrNull(key: String): LocalDate? =
    stringOrNull(key)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
