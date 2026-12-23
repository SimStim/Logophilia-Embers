package eu.logophilia.embers

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.logophilia.embers.ui.EmbersApp
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.EmbersThemes

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EmbersApplication
        setContent {
            val settings by app.settingsStore.settings.collectAsStateWithLifecycle()
            val theme = EmbersThemes.resolve(
                mode = settings.theme,
                systemDark = isSystemInDarkTheme(),
            )
            EmbersTheme(theme = theme) {
                EmbersApp(
                    repository = app.repository,
                    cookieStore = app.cookieStore,
                    syncEngine = app.syncEngine,
                    networkGate = app.networkGate,
                    database = app.database,
                    settingsStore = app.settingsStore,
                )
            }
        }
    }
}
