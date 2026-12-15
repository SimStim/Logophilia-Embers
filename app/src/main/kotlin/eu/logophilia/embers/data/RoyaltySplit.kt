package eu.logophilia.embers.data

/**
 * The current month's converted royalties split into order sales and KENP
 * (Kindle+) reads, in the account's base currency.
 *
 * Both shares come from the same `marketplaceOverviewV2` rows as
 * [MarketplaceRoyalty], so [total] equals the marketplace pie's total. They are
 * kept as two numbers rather than a list because the split is always binary.
 */
data class RoyaltySplit(
    val orders: Double,
    val kindleUnlimited: Double,
) {
    val total: Double get() = orders + kindleUnlimited
}
