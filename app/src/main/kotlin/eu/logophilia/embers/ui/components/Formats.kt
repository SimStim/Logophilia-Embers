package eu.logophilia.embers.ui.components

import java.text.NumberFormat
import java.util.Locale

/** Whole numbers with grouping; one decimal when the value is fractional. */
internal fun formatCount(value: Double): String {
    val locale = Locale.getDefault()
    return if (value % 1.0 == 0.0) {
        NumberFormat.getIntegerInstance(locale).format(value.toLong())
    } else {
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }.format(value)
    }
}

/** Up to two decimals, no symbol. Used for the change percentages. */
internal fun formatPercent(value: Double): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        maximumFractionDigits = 2
    }.format(value)

/** Two decimals with grouping, no symbol. The currency code is shown separately. */
internal fun formatMoney(value: Double): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value)
