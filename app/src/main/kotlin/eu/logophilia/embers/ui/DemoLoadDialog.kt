package eu.logophilia.embers.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R

/**
 * Hidden demo-data confirmation. The warning is deliberately emphatic: loading
 * the demo replaces all local data, and the app must be fully reset before a
 * real KDP account is connected.
 */
@Composable
fun DemoLoadDialog(
    inProgress: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (failed) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.demo_failed_title)) },
            text = { Text(stringResource(R.string.demo_failed_detail)) },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!inProgress) onDismiss() },
        title = {
            Text(
                stringResource(
                    if (inProgress) R.string.demo_progress_title else R.string.demo_title,
                ),
            )
        },
        text = {
            if (inProgress) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                    )
                    Text(
                        text = stringResource(R.string.demo_progress_detail),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.demo_detail),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.demo_note),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (!inProgress) {
                TextButton(
                    onClick = onConfirm,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.demo_confirm))
                }
            }
        },
        dismissButton = {
            if (!inProgress) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}
