package eu.logophilia.embers.ui.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.TitleBsr
import eu.logophilia.embers.data.db.DayTitleRow
import eu.logophilia.embers.ui.components.toTitleActivities
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class LogViewModel(
    private val repository: EmbersRepository,
) : ViewModel() {

    /** The system's long date order, e.g. "28 November 2026" in the UK. */
    private val labelFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
        .withLocale(Locale.getDefault())

    private val _state = MutableStateFlow(LogUiState())
    val state: StateFlow<LogUiState> = _state.asStateFlow()

    private var rawMonths: List<YearMonth> = emptyList()
    private var rawRows: List<DayTitleRow> = emptyList()
    private var rawBsr: Map<String, TitleBsr> = emptyMap()
    private var loaded = false

    /** Null means "follow the newest month"; a tap pins a month. */
    private var selectedMonth: YearMonth? = null

    /** Older months appended by scrolling to the bottom, beyond the selected one. */
    private var olderMonthsLoaded = 0
    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            repository.snapshotVersion.collect { refresh() }
        }
    }

    /** One-shot read of the raw Log rows; the trigger/resume calls this. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val months = repository.dayMonths()
                .mapNotNull { raw -> runCatching { YearMonth.parse(raw) }.getOrNull() }
            rawMonths = months
            rawRows = repository.allDayTitleRows()
            rawBsr = repository.bsrMap()
            loaded = true
            publish()
        }
    }

    fun selectMonth(month: YearMonth) {
        selectedMonth = month
        olderMonthsLoaded = 0
        publish()
    }

    /** Appends the next older month; no-op when history is exhausted. */
    fun loadOlder() {
        if (!_state.value.hasMoreOlder) return
        olderMonthsLoaded += 1
        publish()
    }

    private fun publish() {
        if (!loaded) return
        val months = rawMonths
        val active = selectedMonth?.takeIf { it in months } ?: months.firstOrNull()
        val anchorIndex = active?.let { months.indexOf(it) }?.coerceAtLeast(0) ?: 0
        val loadedCount = if (active == null) {
            0
        } else {
            (olderMonthsLoaded + 1).coerceAtMost(months.size - anchorIndex)
        }
        val loadedMonths = if (active == null) {
            emptyList()
        } else {
            months.subList(anchorIndex, anchorIndex + loadedCount)
        }
        val prefixes = loadedMonths.map { it.toString() }
        val visible = if (active == null) {
            rawRows
        } else {
            rawRows.filter { row -> prefixes.any { row.date.startsWith(it) } }
        }
        val bsrByAsin = rawBsr
        _state.value = LogUiState(
            loading = false,
            months = months,
            selectedMonth = active,
            days = visible.toSections(bsrByAsin),
            hasMoreOlder = active != null && anchorIndex + loadedCount < months.size,
            loadedMonthCount = loadedCount,
        )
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
                    rows = dayRows.toTitleActivities(bsrByAsin),
                )
            }
            .sortedByDescending { it.date }

    companion object {
        fun factory(repository: EmbersRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LogViewModel(repository) as T
            }
    }
}
