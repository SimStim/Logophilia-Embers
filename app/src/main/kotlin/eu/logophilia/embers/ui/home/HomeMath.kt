package eu.logophilia.embers.ui.home

import eu.logophilia.embers.data.MonthlyTotals

/** Current month expressed as a percentage of the previous one. */
internal fun monthRatio(current: Double, previous: Double): Double? =
    if (previous == 0.0) null else current * 100.0 / previous

/** A ratio only exists when both months have data and the previous is non-zero. */
internal fun ratioOf(previous: Double?, current: Double?): Double? =
    if (previous == null || current == null) null else monthRatio(current, previous)

/** 100% is flat; anything at or above it counts as growth. */
internal fun isGrowth(ratio: Double?): Boolean = ratio != null && ratio >= 100.0

/**
 * Scales a series so its own peak is 1.0. Book trends overlays metrics that
 * are not comparable in absolute units, so each line is normalised separately
 * to compare shapes. An all-zero (or empty) series stays on the baseline;
 * negative values are not expected and are clamped to zero.
 */
internal fun normaliseToPeak(values: List<Double>): List<Float> {
    val peak = values.maxOrNull() ?: 0.0
    if (peak <= 0.0) return List(values.size) { 0f }
    return values.map { value -> (value / peak).toFloat().coerceIn(0f, 1f) }
}

/** Currencies with a non-zero value in either month, largest first. */
internal fun royaltyCurrencies(
    previous: MonthlyTotals?,
    current: MonthlyTotals?,
): List<String> {
    val previousRoyalties = previous?.royalties.orEmpty()
    val currentRoyalties = current?.royalties.orEmpty()
    return (previousRoyalties.keys + currentRoyalties.keys)
        .filter { code ->
            (previousRoyalties[code] ?: 0.0) != 0.0 ||
                (currentRoyalties[code] ?: 0.0) != 0.0
        }
        .sortedByDescending { code ->
            (previousRoyalties[code] ?: 0.0) + (currentRoyalties[code] ?: 0.0)
        }
}
