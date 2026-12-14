package eu.logophilia.embers

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.logophilia.embers.ui.EmbersApp
import eu.logophilia.embers.ui.theme.EmbersTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as EmbersApplication).repository
        setContent {
            EmbersTheme {
                EmbersApp(repository = repository)
            }
        }
    }
}
