package eu.logophilia.embers.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.LibrarySummary
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.settings.SettingsStore
import eu.logophilia.embers.data.settings.canInvalidateData
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncScreenState(
    val connected: Boolean = false,
    val days: Int = 0,
    val titles: Int = 0,
    val oldestDay: String? = null,
    val newestDay: String? = null,
    val lastInvalidationDate: LocalDate? = null,
) {
    val hasData: Boolean get() = days > 0
}

class SyncScreenViewModel(
    private val repository: EmbersRepository,
    cookieStore: CookieStore,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val summary = MutableStateFlow(LibrarySummary(0, null, null, 0))
    private var invalidating = false

    val state: StateFlow<SyncScreenState> =
        combine(cookieStore.connected, summary, settingsStore.settings) { connected, library, settings ->
            SyncScreenState(
                connected = connected,
                days = library.days,
                titles = library.titles,
                oldestDay = library.oldestDay?.let(::formatDay),
                newestDay = library.newestDay?.let(::formatDay),
                lastInvalidationDate = settings.lastInvalidationDate,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SyncScreenState(),
        )

    init {
        viewModelScope.launch {
            repository.snapshotVersion.collect { loadSummary() }
        }
    }

    /** Unmarks unconsolidated data and records the once-a-day usage date. */
    fun invalidateUnconsolidatedData() {
        if (invalidating) return
        val today = LocalDate.now()
        if (!canInvalidateData(settingsStore.settings.value.lastInvalidationDate, today)) return
        invalidating = true
        viewModelScope.launch {
            try {
                repository.invalidateUnconsolidatedData(today)
                settingsStore.markDataInvalidated(today)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Leave the usage date unset so the action can be retried.
            } finally {
                invalidating = false
            }
        }
    }

    private suspend fun loadSummary() {
        summary.value = repository.librarySummary()
    }

    private fun formatDay(raw: String): String? =
        runCatching {
            LocalDate.parse(raw).format(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(Locale.getDefault()),
            )
        }.getOrNull()

    companion object {
        fun factory(
            repository: EmbersRepository,
            cookieStore: CookieStore,
            settingsStore: SettingsStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SyncScreenViewModel(repository, cookieStore, settingsStore) as T
        }
    }
}
