package eu.logophilia.embers.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.sync.SyncEngine
import kotlinx.coroutines.delay

/**
 * Explains what exiting during a sync means: the run stops, the next sync waits
 * for the cooldown, and the already-saved offline data stays intact for the
 * next sync cycle to complete. Tapping outside, pressing back or choosing
 * "Return to app" dismisses it; only "Exit app" finishes the activity.
 *
 * While the dialog is open the run may finish. In that case the warning is
 * replaced by a short finished message and the dialog closes itself after two
 * seconds unless the user reacts first.
 */
@Composable
fun SyncExitDialog(
    syncing: Boolean,
    onDismiss: () -> Unit,
    onExit: () -> Unit,
) {
    val finished = !syncing
    if (finished) {
        LaunchedEffect(Unit) {
            delay(FINISHED_DISMISS_MS)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (finished) {
                        R.string.sync_exit_finished_title
                    } else {
                        R.string.sync_exit_title
                    },
                ),
            )
        },
        text = {
            if (finished) {
                Text(
                    text = stringResource(R.string.sync_exit_finished_detail),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.sync_exit_detail),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    val cooldownMinutes = (SyncEngine.MIN_INTERVAL_MS / 60_000L).toInt()
                    Text(
                        text = pluralStringResource(
                            R.plurals.sync_exit_timeout,
                            cooldownMinutes,
                            cooldownMinutes,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.sync_exit_data_safe),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onExit,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.sync_exit_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sync_exit_return))
            }
        },
    )
}

private const val FINISHED_DISMISS_MS = 3_000L
