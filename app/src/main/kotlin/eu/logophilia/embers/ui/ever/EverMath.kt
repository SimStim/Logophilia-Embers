package eu.logophilia.embers.ui.ever

/** Non-zero native currencies, ordered alphabetically by currency code. */
internal fun allTimeRoyaltyCurrencies(royalties: Map<String, Double>): List<String> =
    royalties.filterValues { it != 0.0 }.keys.sorted()
