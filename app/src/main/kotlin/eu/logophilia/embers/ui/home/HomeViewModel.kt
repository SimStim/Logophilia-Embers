package eu.logophilia.embers.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.BookTrend
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.MonthlyOverview
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.RoyaltyTrend
import eu.logophilia.embers.data.TitleRoyalty
import eu.logophilia.embers.data.bookTrend
import eu.logophilia.embers.data.monthlyOverview
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val overview: MonthlyOverview? = null,
    val titleRoyalties: List<TitleRoyalty> = emptyList(),
    val marketplaceRoyalties: List<MarketplaceRoyalty> = emptyList(),
    val royaltySplit: RoyaltySplit = RoyaltySplit(0.0, 0.0),
    val bookTrend: BookTrend = BookTrend(),
    val royaltyTrend: RoyaltyTrend = RoyaltyTrend(),
    /**
     * True when the current month has workbook activity but KDP's royalty
     * estimate never arrived. The two estimate-driven pies are hidden in that
     * case, and the Visual page says so instead of silently dropping them.
     */
    val estimatesMissing: Boolean = false,
) {
    val isEmpty: Boolean get() = !loading && (overview?.isEmpty != false)
}

class HomeViewModel(
    private val repository: EmbersRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            repository.snapshotVersion.collect { refresh() }
        }
    }

    /**
     * One-shot load of the post-sync snapshot. No Room observer is active; the
     * single snapshot version trigger and screen resumes call this. The system
     * date selects the current/previous month and trend window at read time.
     */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val payload = repository.monthSnapshot() ?: return@launch
            val today = LocalDate.now()
            val overview = payload.monthlyOverview(today)
            val currentSnapshot = payload.months[overview.currentMonth.toString()]
            val marketplaces = currentSnapshot?.marketplaceRoyalties ?: emptyList()
            _state.value = HomeUiState(
                loading = false,
                overview = overview,
                titleRoyalties = currentSnapshot?.titleRoyalties ?: emptyList(),
                marketplaceRoyalties = marketplaces,
                royaltySplit = currentSnapshot?.royaltySplit ?: RoyaltySplit(0.0, 0.0),
                bookTrend = payload.bookTrend(today),
                royaltyTrend = repository.royaltyTrend(today),
                estimatesMissing = !overview.current.isEmpty && marketplaces.isEmpty(),
            )
        }
    }

    companion object {
        fun factory(repository: EmbersRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(repository) as T
            }
    }
}
