package eu.logophilia.embers.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.BookTrend
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.MonthlyOverview
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.TitleRoyalty
import eu.logophilia.embers.data.db.EmbersDatabase
import java.time.YearMonth
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
    val loading: Boolean = true,
    val overview: MonthlyOverview? = null,
    val titleRoyalties: List<TitleRoyalty> = emptyList(),
    val marketplaceRoyalties: List<MarketplaceRoyalty> = emptyList(),
    val royaltySplit: RoyaltySplit = RoyaltySplit(0.0, 0.0),
    val bookTrend: BookTrend = BookTrend(),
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
    database: EmbersDatabase,
) : ViewModel() {

    /**
     * Recomputes the monthly totals whenever sync state or any estimate table
     * changes, so a finished sync and an archive import both refresh the
     * dashboard without reopening the app. The native title-marketplace table
     * drives the carousel, and the daily activity table drives Book trends, so
     * both are observed alongside the converted estimates.
     */
    private val estimatesChanged = combine(
        database.royaltyEstimateDao().observeLastUpdate(),
        database.marketplaceEstimateDao().observeLastUpdate(),
        database.marketplaceEstimateDayDao().observeLastUpdate(),
        database.titleEstimateDayDao().observeLastUpdate(),
        database.titleMarketplaceEstimateDao().observeLastUpdate(),
    ) { _, _, _, _, _ -> Unit }

    val state: StateFlow<HomeUiState> = combine(
        database.syncStateDao().observe(),
        database.activityDao().observeLastUpdate(),
        estimatesChanged,
    ) { _, _, _ -> Unit }
        .map {
            val current = YearMonth.now()
            val overview = repository.monthlyOverview(current)
            val marketplaces = repository.monthlyMarketplaceRoyalties(current)
            HomeUiState(
                loading = false,
                overview = overview,
                titleRoyalties = repository.monthlyTitleRoyalties(current),
                marketplaceRoyalties = marketplaces,
                royaltySplit = repository.monthlyRoyaltySplit(current),
                bookTrend = repository.bookTrend(),
                estimatesMissing = !overview.current.isEmpty && marketplaces.isEmpty(),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )

    companion object {
        fun factory(
            repository: EmbersRepository,
            database: EmbersDatabase,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeViewModel(repository, database) as T
        }
    }
}
