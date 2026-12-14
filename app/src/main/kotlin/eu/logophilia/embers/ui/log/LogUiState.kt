package eu.logophilia.embers.ui.log

import java.time.LocalDate

data class LogTitleRow(
    val asin: String,
    val title: String,
    val units: Double,
    val pages: Double,
)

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
) {
    val isEmpty: Boolean get() = !loading && days.isEmpty()
}
