package eu.logophilia.embers.data.settings

import android.content.Context
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The app's three theme choices in Settings display order; SYSTEM follows the
 * device setting and stays first so future themes can follow it.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    PHOSPHOR_P3,
    PHOSPHOR_P31,
    COMMODORE_64,
    ZX_SPECTRUM,
}

/** Reads the stored theme name, migrating the two short-lived pre-release names. */
internal fun parseThemeMode(stored: String?): ThemeMode = when (stored) {
    "AMBER" -> ThemeMode.PHOSPHOR_P3
    "GREEN" -> ThemeMode.PHOSPHOR_P31
    else -> ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.SYSTEM
}

/** The view the app opens on when it is launched fresh. */
enum class DefaultView {
    DAY,
    MONTH_DETAIL,
    MONTH_VISUAL,
    EVER_DETAIL,
    EVER_VISUAL,
    LOGS,
}

/** Reads the current or a legacy stored default-view name. */
internal fun parseDefaultView(stored: String?): DefaultView = when (stored) {
    DefaultView.DAY.name -> DefaultView.DAY
    DefaultView.MONTH_DETAIL.name, "HOME_DETAIL" -> DefaultView.MONTH_DETAIL
    DefaultView.MONTH_VISUAL.name, "HOME_VISUAL" -> DefaultView.MONTH_VISUAL
    DefaultView.EVER_DETAIL.name -> DefaultView.EVER_DETAIL
    DefaultView.EVER_VISUAL.name -> DefaultView.EVER_VISUAL
    DefaultView.LOGS.name -> DefaultView.LOGS
    else -> DefaultView.MONTH_DETAIL
}

/**
 * The cards on Home's Visual side, in their default order. The order is a
 * user preference: the grabber on each card can move it up or down.
 */
enum class VisualCard {
    OVERVIEW,
    ROYALTIES,
    CAROUSEL,
    TRENDS,
    MARKETPLACE,
    SOURCE,
}

/** Every card exactly once, keeping the stored order and appending new ones. */
internal fun normaliseVisualOrder(order: List<VisualCard>): List<VisualCard> {
    val seen = LinkedHashSet<VisualCard>(VisualCard.entries.size)
    order.forEach(seen::add)
    VisualCard.entries.forEach(seen::add)
    return seen.toList()
}

/** The cards on Ever's Visual side, in their default order. */
enum class EverCard {
    BSR,
    ROYALTIES,
    KENP,
    MARKETPLACE,
    SOURCE,
}

/** Every Ever card exactly once, keeping the stored order and appending new ones. */
internal fun normaliseEverOrder(order: List<EverCard>): List<EverCard> {
    val seen = LinkedHashSet<EverCard>(EverCard.entries.size)
    order.forEach(seen::add)
    EverCard.entries.forEach(seen::add)
    return seen.toList()
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val defaultView: DefaultView = DefaultView.MONTH_DETAIL,
    /**
     * Last chosen Detail/Visual sub-view for Month and Ever. Kept even while
     * the default view is Day or Log, so the Startup switches and returning to
     * Month/Ever restore the last state instead of resetting to Detail.
     */
    val monthVisual: Boolean = defaultView == DefaultView.MONTH_VISUAL,
    val everVisual: Boolean = defaultView == DefaultView.EVER_VISUAL,
    val visualOrder: List<VisualCard> = VisualCard.entries.toList(),
    val everOrder: List<EverCard> = EverCard.entries.toList(),
    /** When true, a foreground app start/resume may start a sync if allowed. */
    val autoSyncOnStart: Boolean = false,
    /** Local date on which the data invalidation action was last used. */
    val lastInvalidationDate: LocalDate? = null,
)

/** Selects a startup view while retaining the last Month/Ever sub-view. */
internal fun AppSettings.withDefaultView(view: DefaultView): AppSettings {
    val nextMonthVisual = when (view) {
        DefaultView.MONTH_DETAIL -> false
        DefaultView.MONTH_VISUAL -> true
        else -> monthVisual
    }
    val nextEverVisual = when (view) {
        DefaultView.EVER_DETAIL -> false
        DefaultView.EVER_VISUAL -> true
        else -> everVisual
    }
    return copy(
        defaultView = view,
        monthVisual = nextMonthVisual,
        everVisual = nextEverVisual,
    )
}

/** The data-invalidation action is available at most once per calendar day. */
internal fun canInvalidateData(lastInvalidated: LocalDate?, today: LocalDate): Boolean =
    lastInvalidated != today

/**
 * Small SharedPreferences-backed settings store. Like the cookie store, it
 * exposes a StateFlow so the UI and the theme react immediately; writes are
 * local and never leave the device.
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setTheme(theme: ThemeMode) {
        update { it.copy(theme = theme) }
    }

    fun setDefaultView(view: DefaultView) {
        update { it.withDefaultView(view) }
    }

    fun setVisualOrder(order: List<VisualCard>) {
        update { it.copy(visualOrder = normaliseVisualOrder(order)) }
    }

    fun setEverOrder(order: List<EverCard>) {
        update { it.copy(everOrder = normaliseEverOrder(order)) }
    }

    fun setAutoSyncOnStart(enabled: Boolean) {
        update { it.copy(autoSyncOnStart = enabled) }
    }

    fun markDataInvalidated(date: LocalDate) {
        update { it.copy(lastInvalidationDate = date) }
    }

    /** Restores the first-install settings and removes the stored preferences. */
    fun reset() {
        prefs.edit().clear().commit()
        _settings.value = AppSettings()
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit()
            .putString(KEY_THEME, next.theme.name)
            .putString(KEY_DEFAULT_VIEW, next.defaultView.name)
            .putBoolean(KEY_MONTH_VISUAL, next.monthVisual)
            .putBoolean(KEY_EVER_VISUAL, next.everVisual)
            .putString(KEY_VISUAL_ORDER, next.visualOrder.joinToString(",") { it.name })
            .putString(KEY_EVER_ORDER, next.everOrder.joinToString(",") { it.name })
            .putBoolean(KEY_AUTO_SYNC_ON_START, next.autoSyncOnStart)
            .putString(KEY_LAST_INVALIDATION, next.lastInvalidationDate?.toString())
            .apply()
    }

    private fun read(): AppSettings {
        val defaultView = parseDefaultView(prefs.getString(KEY_DEFAULT_VIEW, null))
        return AppSettings(
            theme = parseThemeMode(prefs.getString(KEY_THEME, null)),
            defaultView = defaultView,
            monthVisual = if (prefs.contains(KEY_MONTH_VISUAL)) {
                prefs.getBoolean(KEY_MONTH_VISUAL, false)
            } else {
                defaultView == DefaultView.MONTH_VISUAL
            },
            everVisual = if (prefs.contains(KEY_EVER_VISUAL)) {
                prefs.getBoolean(KEY_EVER_VISUAL, false)
            } else {
                defaultView == DefaultView.EVER_VISUAL
            },
            visualOrder = prefs.getString(KEY_VISUAL_ORDER, null)
                ?.split(',')
                ?.mapNotNull { name -> VisualCard.entries.firstOrNull { it.name == name } }
                ?.let(::normaliseVisualOrder)
                ?: VisualCard.entries.toList(),
            everOrder = prefs.getString(KEY_EVER_ORDER, null)
                ?.split(',')
                ?.mapNotNull { name -> EverCard.entries.firstOrNull { it.name == name } }
                ?.let(::normaliseEverOrder)
                ?: EverCard.entries.toList(),
            autoSyncOnStart = prefs.getBoolean(KEY_AUTO_SYNC_ON_START, false),
            lastInvalidationDate = prefs.getString(KEY_LAST_INVALIDATION, null)
                ?.let { stored -> runCatching { LocalDate.parse(stored) }.getOrNull() },
        )
    }

    private companion object {
        const val PREFS = "embers_settings"
        const val KEY_THEME = "theme"
        const val KEY_DEFAULT_VIEW = "default_view"
        const val KEY_MONTH_VISUAL = "month_visual"
        const val KEY_EVER_VISUAL = "ever_visual"
        const val KEY_VISUAL_ORDER = "visual_order"
        const val KEY_EVER_ORDER = "ever_order"
        const val KEY_AUTO_SYNC_ON_START = "auto_sync_on_start"
        // Keep the stored key name so an existing same-day usage date survives.
        const val KEY_LAST_INVALIDATION = "last_month_invalidation_date"
    }
}
