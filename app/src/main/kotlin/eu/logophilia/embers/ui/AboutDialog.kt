package eu.logophilia.embers.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.BuildConfig
import eu.logophilia.embers.R
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Image(
                painter = painterResource(
                    if (LocalEmbersDarkTheme.current) {
                        R.drawable.app_logo_dark
                    } else {
                        R.drawable.app_logo_light
                    },
                ),
                contentDescription = null,
                modifier = Modifier.size(96.dp),
            )
        },
        title = { Text(stringResource(R.string.app_name_short)) },
        text = {
            val tagline = stringResource(R.string.app_tagline)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A blank tagline means "no subtitle"; do not reserve a line.
                if (tagline.isNotBlank()) {
                    Text(
                        text = tagline,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_privacy),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
