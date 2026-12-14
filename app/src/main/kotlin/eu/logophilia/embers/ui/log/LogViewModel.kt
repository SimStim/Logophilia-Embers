package eu.logophilia.embers.ui.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.EmbersRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class LogViewModel(private val repository: EmbersRepository) : ViewModel() {

    val state: StateFlow<LogUiState> = repository.observeDayTitles()
        .map { rows -> LogUiState(loading = false, days = rows.toSections()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LogUiState(),
        )

    private fun List<eu.logophilia.embers.data.db.DayTitleRow>.toSections(): List<LogDaySection> =
        groupBy { it.date }
            .mapNotNull { (rawDate, dayRows) ->
                val date = runCatching { LocalDate.parse(rawDate) }.getOrNull() ?: return@mapNotNull null
                LogDaySection(
                    date = date,
                    weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    label = date.format(LABEL_FORMAT),
                    rows = dayRows
                        .map { row ->
                            LogTitleRow(
                                asin = row.asin,
                                title = row.title,
                                units = row.units,
                                pages = row.pages,
                            )
                        }
                        .sortedWith(
                            compareByDescending<LogTitleRow> { it.units + it.pages }
                                .thenBy { it.title.lowercase(Locale.getDefault()) },
                        ),
                )
            }
            .sortedByDescending { it.date }

    companion object {
        private val LABEL_FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault())

        fun factory(repository: EmbersRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LogViewModel(repository) as T
            }
    }
}
