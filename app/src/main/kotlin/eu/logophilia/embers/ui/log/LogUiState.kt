package eu.logophilia.embers.ui.log

import eu.logophilia.embers.ui.components.TitleActivity
import java.time.LocalDate

data class LogDaySection(
    val date: LocalDate,
    val weekday: String,
    val label: String,
    val rows: List<TitleActivity>,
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
