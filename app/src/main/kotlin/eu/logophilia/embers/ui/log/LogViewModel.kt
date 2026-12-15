package eu.logophilia.embers.ui.log

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.R
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.TitleBsr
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

    /**
     * How many older months, beyond the selected one, have been appended by
     * scrolling to the bottom. Reset whenever the pager picks another month.
     */
    private val olderMonthsLoaded = MutableStateFlow(0)

    val state: StateFlow<LogUiState> = combine(
        repository.observeDayTitles(),
        repository.observeMonths(),
        selectedMonth,
        olderMonthsLoaded,
        repository.observeBsr(),
    ) { rows, rawMonths, pinned, extra, bsr ->
        val months = rawMonths.mapNotNull { raw ->
            runCatching { YearMonth.parse(raw) }.getOrNull()
        }
        val active = pinned?.takeIf { it in months } ?: months.firstOrNull()
        val anchorIndex = active?.let { months.indexOf(it) }?.coerceAtLeast(0) ?: 0
        val loadedCount = if (active == null) {
            0
        } else {
            (extra + 1).coerceAtMost(months.size - anchorIndex)
        }
        val loadedMonths = if (active == null) {
            emptyList()
        } else {
            months.subList(anchorIndex, anchorIndex + loadedCount)
        }
        val prefixes = loadedMonths.map { it.toString() }
        val visible = if (active == null) {
            rows
        } else {
            rows.filter { row -> prefixes.any { row.date.startsWith(it) } }
        }
        val bsrByAsin = bsr.associateBy { it.asin }
        LogUiState(
            loading = false,
            months = months,
            selectedMonth = active,
            days = visible.toSections(bsrByAsin),
            hasMoreOlder = active != null && anchorIndex + loadedCount < months.size,
            loadedMonthCount = loadedCount,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LogUiState(),
    )

    fun selectMonth(month: YearMonth) {
        selectedMonth.value = month
        olderMonthsLoaded.value = 0
    }

    /** Appends the next older month; no-op when history is exhausted. */
    fun loadOlder() {
        if (!state.value.hasMoreOlder) return
        olderMonthsLoaded.value += 1
    }

    private fun List<DayTitleRow>.toSections(
        bsrByAsin: Map<String, TitleBsr>,
    ): List<LogDaySection> =
        groupBy { it.date }
            .mapNotNull { (rawDate, dayRows) ->
                val date = runCatching { LocalDate.parse(rawDate) }.getOrNull() ?: return@mapNotNull null
                LogDaySection(
                    date = date,
                    weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                    label = date.format(labelFormat),
                    rows = dayRows
                        .map { row ->
                            val bsr = bsrByAsin[row.asin]
                            LogTitleRow(
                                asin = row.asin,
                                title = row.title,
                                paidUnits = row.paidUnits,
                                freeUnits = row.freeUnits,
                                pages = row.pages,
                                bsr = bsr?.bestPaidRank,
                                bsrDate = bsr?.bestPaidDate
                                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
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
