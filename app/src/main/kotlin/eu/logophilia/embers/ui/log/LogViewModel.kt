package eu.logophilia.embers.ui.log

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.R
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.db.DayTitleRow
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class LogViewModel(
    private val repository: EmbersRepository,
    context: Context,
) : ViewModel() {

    private val labelFormat = DateTimeFormatter.ofPattern(
        context.getString(R.string.format_day),
        Locale.getDefault(),
    )

    /** Null means "follow the newest month"; a tap pins a month. */
    private val selectedMonth = MutableStateFlow<YearMonth?>(null)

    val state: StateFlow<LogUiState> = combine(
        repository.observeDayTitles(),
        repository.observeMonths(),
        selectedMonth,
    ) { rows, rawMonths, pinned ->
        val months = rawMonths.mapNotNull { raw ->
            runCatching { YearMonth.parse(raw) }.getOrNull()
        }
        val active = pinned?.takeIf { it in months } ?: months.firstOrNull()
        val visible = if (active == null) {
            rows
        } else {
            val prefix = active.toString()
            rows.filter { it.date.startsWith(prefix) }
        }
        LogUiState(
            loading = false,
            months = months,
            selectedMonth = active,
            days = visible.toSections(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LogUiState(),
    )

    fun selectMonth(month: YearMonth) {
        selectedMonth.value = month
    }

    private fun List<DayTitleRow>.toSections(): List<LogDaySection> =
        groupBy { it.date }
            .mapNotNull { (rawDate, dayRows) ->
                val date = runCatching { LocalDate.parse(rawDate) }.getOrNull() ?: return@mapNotNull null
                LogDaySection(
                    date = date,
                    weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    label = date.format(labelFormat),
                    rows = dayRows
                        .map { row ->
                            LogTitleRow(
                                asin = row.asin,
                                title = row.title,
                                paidUnits = row.paidUnits,
                                freeUnits = row.freeUnits,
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
        fun factory(repository: EmbersRepository, context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LogViewModel(repository, context) as T
            }
    }
}
