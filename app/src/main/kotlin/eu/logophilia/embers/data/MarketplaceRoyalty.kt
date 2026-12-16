package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.MarketplaceNativeRow
import eu.logophilia.embers.data.db.MarketplaceRoyaltyRow

/**
 * One marketplace's royalty total for the current month.
 *
 * [amount] is KDP's `TotalRoyaltiesInPreferredCurrency`: order royalties plus
 * KENP, already converted to the account's base currency. It is used both to
 * size the pie slice and to calculate the legend percentage, so the two always
 * agree with the royalties dashboard.
 */
data class MarketplaceRoyalty(
    val marketplace: String,
    val amount: Double,
)

/**
 * Groups the rows into one slice per marketplace and orders the slices largest
 * first. Ties fall back to the marketplace name so a slice keeps its colour
 * when two regions earn the same amount.
 */
internal fun groupMarketplaceRoyalties(
    rows: List<MarketplaceRoyaltyRow>,
): List<MarketplaceRoyalty> =
    rows.groupBy { it.marketplace }
        .mapNotNull { (marketplace, entries) ->
            val total = entries.sumOf { it.amount }
            if (total < 0.0) return@mapNotNull null

            MarketplaceRoyalty(
                marketplace = marketplace,
                amount = total,
            )
        }
        .sortedWith(
            compareByDescending<MarketplaceRoyalty> { it.amount }
                .thenBy { it.marketplace },
        )

/**
 * Groups storefront-native totals by their currency. Unknown storefronts and
 * zero totals are left out so the Month tables never guess a currency or show
 * a zero-only line. Native amounts in different currencies are never summed.
 */
internal fun groupNativeRoyalties(rows: List<MarketplaceNativeRow>): Map<String, Double> =
    rows.mapNotNull { row ->
        val amount = row.nativeAmount ?: return@mapNotNull null
        val currency = marketplaceCurrency(row.marketplace) ?: return@mapNotNull null
        currency to amount
    }
        .groupBy { it.first }
        .mapValues { (_, entries) -> entries.sumOf { it.second } }
        .filterValues { it != 0.0 }

/**
 * KDP identifies a marketplace by its storefront URL (`Amazon.co.uk`), but the
 * dashboard labels the same bin with a country. The legend follows the
 * dashboard; an unknown storefront is left as-is rather than guessed.
 */
internal fun marketplaceCountryName(marketplace: String): String =
    MARKETPLACE_COUNTRIES[marketplace] ?: marketplace

/**
 * The currency a storefront's native royalty amounts are denominated in. KDP's
 * `TotalMarketplaceRoyalties` is not converted, so a per-title amount can only
 * be labelled correctly when the marketplace is known. An unknown storefront
 * returns null rather than guessing the account's base currency.
 */
internal fun marketplaceCurrency(marketplace: String): String? =
    MARKETPLACE_CURRENCIES[marketplace]

private val MARKETPLACE_CURRENCIES = mapOf(
    "Amazon.com" to "USD",
    "Amazon.ca" to "CAD",
    "Amazon.com.mx" to "MXN",
    "Amazon.com.br" to "BRL",
    "Amazon.co.uk" to "GBP",
    "Amazon.de" to "EUR",
    "Amazon.fr" to "EUR",
    "Amazon.it" to "EUR",
    "Amazon.es" to "EUR",
    "Amazon.nl" to "EUR",
    "Amazon.se" to "SEK",
    "Amazon.pl" to "PLN",
    "Amazon.com.be" to "EUR",
    "Amazon.ie" to "EUR",
    "Amazon.co.jp" to "JPY",
    "Amazon.in" to "INR",
    "Amazon.com.au" to "AUD",
    "Amazon.sg" to "SGD",
    "Amazon.ae" to "AED",
    "Amazon.sa" to "SAR",
    "Amazon.com.tr" to "TRY",
    "Amazon.eg" to "EGP",
    "Amazon.co.za" to "ZAR",
    "CreateSpace US" to "USD",
    "CreateSpace UK" to "GBP",
    "CreateSpace DE" to "EUR",
    "CreateSpace JP" to "JPY",
)

private val MARKETPLACE_COUNTRIES = mapOf(
    "Amazon.com" to "United States",
    "Amazon.ca" to "Canada",
    "Amazon.com.mx" to "Mexico",
    "Amazon.com.br" to "Brazil",
    "Amazon.co.uk" to "United Kingdom",
    "Amazon.de" to "Germany",
    "Amazon.fr" to "France",
    "Amazon.it" to "Italy",
    "Amazon.es" to "Spain",
    "Amazon.nl" to "Netherlands",
    "Amazon.se" to "Sweden",
    "Amazon.pl" to "Poland",
    "Amazon.com.be" to "Belgium",
    "Amazon.ie" to "Ireland",
    "Amazon.co.jp" to "Japan",
    "Amazon.in" to "India",
    "Amazon.com.au" to "Australia",
    "Amazon.sg" to "Singapore",
    "Amazon.ae" to "United Arab Emirates",
    "Amazon.sa" to "Saudi Arabia",
    "Amazon.com.tr" to "Türkiye",
    "Amazon.eg" to "Egypt",
    "Amazon.co.za" to "South Africa",
)
