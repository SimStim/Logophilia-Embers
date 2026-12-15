package eu.logophilia.embers.ui.log

import java.time.LocalDate

data class LogTitleRow(
    val asin: String,
    val title: String,
    val paidUnits: Double,
    val freeUnits: Double,
    val pages: Double,
    val bsr: Int? = null,
) {
    val units: Double get() = paidUnits + freeUnits

    /** The title followed by `#rank` when a best paid rank is known. */
    val displayTitle: String get() = if (bsr == null) title else "$title #$bsr"
}

data class LogDaySection(
    val date: LocalDate,
    val weekday: String,
    val label: String,
    val rows: List<LogTitleRow>,
)

data class LogUiState(
    val loading: Boolean = true,
    val months: List<java.time.YearMonth> = emptyList(),
    val selectedMonth: java.time.YearMonth? = null,
    val days: List<LogDaySection> = emptyList(),
    val hasMoreOlder: Boolean = false,
    val loadedMonthCount: Int = 1,
) {
    val isEmpty: Boolean get() = !loading && days.isEmpty()
}
