package eu.logophilia.embers.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's three theme choices; SYSTEM follows the device setting. */
enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM,
}

/** The view the app opens on when it is launched fresh. */
enum class DefaultView {
    HOME_DETAIL,
    HOME_VISUAL,
    LOGS,
    SYNC,
    SETTINGS,
}

/**
 * The cards on Home's Visual side, in their default order. The order is a
 * user preference: the grabber on each card can move it up or down.
 */
enum class VisualCard {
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

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val defaultView: DefaultView = DefaultView.HOME_DETAIL,
    val visualOrder: List<VisualCard> = VisualCard.entries.toList(),
)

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
        update { it.copy(defaultView = view) }
    }

    fun setVisualOrder(order: List<VisualCard>) {
        update { it.copy(visualOrder = normaliseVisualOrder(order)) }
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit()
            .putString(KEY_THEME, next.theme.name)
            .putString(KEY_DEFAULT_VIEW, next.defaultView.name)
            .putString(KEY_VISUAL_ORDER, next.visualOrder.joinToString(",") { it.name })
            .apply()
    }

    private fun read(): AppSettings = AppSettings(
        theme = prefs.getString(KEY_THEME, null)
            ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
            ?: ThemeMode.SYSTEM,
        defaultView = prefs.getString(KEY_DEFAULT_VIEW, null)
            ?.let { stored -> DefaultView.entries.firstOrNull { it.name == stored } }
            ?: DefaultView.HOME_DETAIL,
        visualOrder = prefs.getString(KEY_VISUAL_ORDER, null)
            ?.split(',')
            ?.mapNotNull { name -> VisualCard.entries.firstOrNull { it.name == name } }
            ?.let(::normaliseVisualOrder)
            ?: VisualCard.entries.toList(),
    )

    private companion object {
        const val PREFS = "embers_settings"
        const val KEY_THEME = "theme"
        const val KEY_DEFAULT_VIEW = "default_view"
        const val KEY_VISUAL_ORDER = "visual_order"
    }
}
