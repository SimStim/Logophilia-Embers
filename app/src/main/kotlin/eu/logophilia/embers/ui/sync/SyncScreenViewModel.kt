package eu.logophilia.embers.ui.sync

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.R
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class SyncScreenState(
    val connected: Boolean = false,
    val days: Int = 0,
    val titles: Int = 0,
    val oldestDay: String? = null,
    val newestDay: String? = null,
) {
    val hasData: Boolean get() = days > 0
}

class SyncScreenViewModel(
    repository: EmbersRepository,
    cookieStore: CookieStore,
    database: EmbersDatabase,
    private val context: Context,
) : ViewModel() {

    /**
     * Recomputes the library summary whenever sync state changes, so counts
     * and the date range stay current after a backfill window.
     */
    private val library = database.syncStateDao().observe().map {
        repository.librarySummary()
    }

    val state: StateFlow<SyncScreenState> =
        combine(cookieStore.connected, library) { connected, summary ->
            SyncScreenState(
                connected = connected,
                days = summary.days,
                titles = summary.titles,
                oldestDay = summary.oldestDay?.let(::formatDay),
                newestDay = summary.newestDay?.let(::formatDay),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SyncScreenState(),
        )

    private fun formatDay(raw: String): String? =
        runCatching {
            val pattern = context.getString(R.string.format_short_date)
            LocalDate.parse(raw).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        }.getOrNull()

    companion object {
        fun factory(
            repository: EmbersRepository,
            cookieStore: CookieStore,
            database: EmbersDatabase,
            context: Context,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SyncScreenViewModel(repository, cookieStore, database, context) as T
        }
    }
}
