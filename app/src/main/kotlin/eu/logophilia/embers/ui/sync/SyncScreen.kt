package eu.logophilia.embers.ui.sync

import android.text.format.DateFormat
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.net.NetworkStatus
import eu.logophilia.embers.data.settings.canInvalidateData
import eu.logophilia.embers.data.sync.SyncIncomplete
import eu.logophilia.embers.data.sync.SyncPhase
import eu.logophilia.embers.data.sync.SyncProgress
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.EmbersThemes
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private const val INVALIDATE_HOLD_MS = 5_000L
private const val DEMO_HOLD_MS = 5_000L

@Composable
fun SyncScreen(
    state: SyncScreenState,
    progress: SyncProgress?,
    message: SyncMessage?,
    networkStatus: NetworkStatus,
    lastSyncAt: Long?,
    nextSyncAt: Long?,
    sessionExpired: Boolean = false,
    syncing: Boolean = false,
    onConnect: () -> Unit,
    onSync: () -> Unit,
    onSignOut: () -> Unit,
    onInvalidateData: () -> Unit,
    onLoadDemo: () -> Unit,
) {
    val remaining = cooldownRemaining(nextSyncAt)
    val coolingDown = remaining > 0L
    val connected = state.connected && !sessionExpired
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    var confirmInvalidate by rememberSaveable { mutableStateOf(false) }
    val canInvalidate = canInvalidateData(state.lastInvalidationDate, LocalDate.now())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SyncCard {
            SectionLabel(stringResource(R.string.settings_connection))
            if (connected) {
                SettingRow(
                    title = stringResource(R.string.sync_connected),
                    detail = stringResource(R.string.sync_connected_detail),
                    heading = true,
                )
                Text(
                    text = lastSyncAt?.let {
                        stringResource(R.string.sync_last, lastSyncTime(it))
                    } ?: stringResource(R.string.sync_never),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SettingRow(
                    title = stringResource(
                        if (sessionExpired) R.string.sync_reconnect else R.string.settings_not_connected,
                    ),
                    detail = stringResource(
                        if (sessionExpired) R.string.sync_reconnect_detail else R.string.sync_connect_detail,
                    ),
                    heading = true,
                )
            }

            if (connected) {
                SyncNowButton(
                    enabled = progress == null &&
                        !syncing &&
                        !coolingDown &&
                        networkStatus == NetworkStatus.UNMETERED,
                    longPressEnabled = progress == null && !syncing,
                    onSync = onSync,
                    onInvalidateRequest = { confirmInvalidate = true },
                )
                if (networkStatus == NetworkStatus.METERED) {
                    Text(
                        text = stringResource(R.string.sync_unmetered_only),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (coolingDown) {
                    Text(
                        text = stringResource(
                            R.string.sync_available_in,
                            formatRemaining(remaining),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (sessionExpired) {
                ConnectButton(
                    label = stringResource(R.string.sync_reconnect_action),
                    longPressEnabled = progress == null && !syncing,
                    onClick = onConnect,
                    onDemoRequest = onLoadDemo,
                )
            } else {
                ConnectButton(
                    label = stringResource(R.string.empty_action),
                    longPressEnabled = progress == null && !syncing,
                    onClick = onConnect,
                    onDemoRequest = onLoadDemo,
                )
            }

            if (progress != null) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = progressText(progress),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (message != null) {
                val text = messageText(message)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = text.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = text.color,
                    )
                    Text(
                        text = text.detail,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (text.note != null) {
                        Text(
                            text = text.note,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SectionLabel(stringResource(R.string.settings_data))
            if (state.hasData) {
                SettingRow(
                    title = pluralStringResource(
                        id = R.plurals.settings_days_titles,
                        count = state.days,
                        state.days,
                        state.titles,
                    ),
                    detail = stringResource(
                        R.string.settings_data_range,
                        state.oldestDay.orEmpty(),
                        state.newestDay.orEmpty(),
                    ),
                )
            } else {
                SettingRow(title = stringResource(R.string.settings_no_data))
            }

            // Kept apart from Sync now: disconnecting deletes the credential
            // and may need a fresh password and code to come back.
            if (state.connected || sessionExpired) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Button(
                    onClick = { confirmDisconnect = true },
                    enabled = progress == null && !syncing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.sync_disconnect))
                }
            }
        }
    }

    if (confirmDisconnect) {
        DisconnectDialog(
            onDismiss = { confirmDisconnect = false },
            onConfirm = {
                confirmDisconnect = false
                onSignOut()
            },
        )
    }

    if (confirmInvalidate) {
        InvalidateDataDialog(
            canInvalidate = canInvalidate,
            onDismiss = { confirmInvalidate = false },
            onConfirm = {
                confirmInvalidate = false
                onInvalidateData()
            },
        )
    }
}

/**
 * The Connect KDP/Reconnect button, with demo-data loading hidden behind a
 * five-second hold. A normal tap still opens the Amazon login; a completed hold
 * opens the demo confirmation modal without opening the login.
 */
@Composable
private fun ConnectButton(
    label: String,
    longPressEnabled: Boolean,
    onClick: () -> Unit,
    onDemoRequest: () -> Unit,
) {
    var suppressClick by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier.pointerInput(longPressEnabled, onDemoRequest) {
            if (!longPressEnabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                suppressClick = false
                var cancelled = false
                val finished = withTimeoutOrNull(DEMO_HOLD_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        val moved = (change.position - down.position)
                            .getDistance() > viewConfiguration.touchSlop
                        if (moved) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) break
                    }
                }
                if (finished == null && !cancelled) {
                    suppressClick = true
                    onDemoRequest()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                    }
                }
            }
        },
    ) {
        Button(
            onClick = {
                if (!suppressClick) onClick()
            },
        ) {
            Text(label)
        }
    }
}

/**
 * The Sync now button, with the unconsolidated-data refresh hidden behind a
 * five-second hold. A normal tap still starts the sync; a completed hold opens
 * the existing confirmation modal without also starting a sync.
 */
@Composable
private fun SyncNowButton(
    enabled: Boolean,
    longPressEnabled: Boolean,
    onSync: () -> Unit,
    onInvalidateRequest: () -> Unit,
) {
    var suppressClick by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier.pointerInput(longPressEnabled, onInvalidateRequest) {
            if (!longPressEnabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                suppressClick = false
                var cancelled = false
                val finished = withTimeoutOrNull(INVALIDATE_HOLD_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        val moved = (change.position - down.position)
                            .getDistance() > viewConfiguration.touchSlop
                        if (moved) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) break
                    }
                }
                if (finished == null && !cancelled) {
                    suppressClick = true
                    onInvalidateRequest()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                    }
                }
            }
        },
    ) {
        Button(
            onClick = {
                if (!suppressClick) onSync()
            },
            enabled = enabled,
        ) {
            Text(stringResource(R.string.sync_now))
        }
    }
}

/**
 * Confirms the one action that throws away the stored session. Tapping the
 * scrim, the back key or Cancel all dismiss it without disconnecting.
 */
@Composable
private fun DisconnectDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_disconnect_title)) },
        text = { Text(stringResource(R.string.sync_disconnect_detail)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.sync_disconnect))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Confirms re-downloading unconsolidated data. Once the action has been used
 * on the current date the button is disabled; the dialog is defensive and
 * would still show only Close.
 */
@Composable
private fun InvalidateDataDialog(
    canInvalidate: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_invalidate_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.sync_invalidate_detail))
                if (!canInvalidate) {
                    Text(
                        text = stringResource(R.string.sync_invalidate_used_today),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (canInvalidate) {
                TextButton(
                    onClick = onConfirm,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.sync_invalidate_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    stringResource(
                        if (canInvalidate) R.string.action_cancel else R.string.action_close,
                    ),
                )
            }
        },
    )
}

@Composable
private fun progressText(progress: SyncProgress): String = when (progress.phase) {
    SyncPhase.MONTHLY -> stringResource(R.string.sync_progress_monthly)
    SyncPhase.ESTIMATES -> stringResource(
        R.string.sync_progress_estimates,
        progress.step,
        progress.steps,
    )
    SyncPhase.DAILY_ROYALTIES -> stringResource(
        R.string.sync_progress_daily_royalties,
        progress.step,
        progress.steps,
    )
    SyncPhase.SETTLEMENT -> stringResource(
        R.string.sync_progress_settlement,
        progress.step,
        progress.steps,
    )
    SyncPhase.DOWNLOADING -> windowText(progress, R.string.sync_progress_download)
    SyncPhase.READING -> windowText(progress, R.string.sync_progress_read)
    SyncPhase.RANKS -> if (progress.steps > 0) {
        stringResource(
            R.string.sync_progress_ranks,
            progress.step,
            progress.steps,
        )
    } else {
        stringResource(R.string.sync_progress_ranks_open)
    }
    SyncPhase.FINISHING -> stringResource(R.string.sync_progress_finishing)
    SyncPhase.COVERS -> stringResource(
        R.string.sync_progress_covers,
        progress.step,
        progress.steps,
    )
}

@Composable
private fun windowText(progress: SyncProgress, stringId: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    val dayFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val start = progress.start?.format(dayFormatter).orEmpty()
    val end = progress.end?.format(dayFormatter).orEmpty()
    // The backwards walk does not know how many windows are left until it
    // finds the first sale, so it reports no total.
    if (progress.steps <= 0) {
        val openId = if (stringId == R.string.sync_progress_download) {
            R.string.sync_progress_download_open
        } else {
            R.string.sync_progress_read_open
        }
        return stringResource(openId, start, end)
    }
    return stringResource(stringId, start, end, progress.step, progress.steps)
}

/**
 * The finished-run message: a short heading, the cause when something went
 * wrong, and a line that tells the user what the run means for their data.
 * The window count is deliberately not shown; it is a sync detail, not
 * something a reader can act on.
 */
private data class SyncMessageText(
    val title: String,
    val detail: String,
    val note: String?,
    val color: Color,
)

@Composable
private fun messageText(message: SyncMessage): SyncMessageText = when (message) {
    is SyncMessage.Complete -> SyncMessageText(
        title = stringResource(R.string.sync_complete),
        detail = stringResource(R.string.sync_complete_detail),
        note = null,
        color = MaterialTheme.colorScheme.secondary,
    )

    is SyncMessage.Partial -> SyncMessageText(
        title = stringResource(R.string.sync_partial_title),
        detail = stringResource(
            R.string.sync_partial_detail,
            incompleteLabels(message.incomplete),
        ),
        note = stringResource(R.string.sync_partial_note),
        color = MaterialTheme.colorScheme.secondary,
    )

    is SyncMessage.Failed -> SyncMessageText(
        title = stringResource(R.string.sync_failed),
        detail = errorText(message.error),
        note = stringResource(R.string.sync_failed_detail),
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun incompleteLabels(incomplete: Set<SyncIncomplete>): String {
    val labels = mutableListOf<String>()
    for (part in SyncIncomplete.entries) {
        if (part !in incomplete) continue
        labels += stringResource(
            when (part) {
                SyncIncomplete.DAILY_ROYALTIES -> R.string.sync_pending_daily_royalties
                SyncIncomplete.MONTHLY_TITLE_ESTIMATES -> R.string.sync_pending_title_estimates
                SyncIncomplete.SALES_RANKS -> R.string.sync_pending_sales_ranks
                SyncIncomplete.BOOK_COVERS -> R.string.sync_pending_covers
            },
        )
    }
    return labels.joinToString(", ")
}

@Composable
private fun errorText(error: KdpException?): String = when (error) {
    null -> stringResource(R.string.sync_err_unknown)
    KdpException.NotConnected -> stringResource(R.string.sync_err_not_connected)
    KdpException.NotUnmetered -> stringResource(R.string.sync_unmetered_only)
    KdpException.SessionExpired, KdpException.ClaimRequired ->
        stringResource(R.string.sync_err_session)
    KdpException.NotAuthorized -> stringResource(R.string.sync_err_access)
    KdpException.ReportFailed -> stringResource(R.string.sync_err_report)
    KdpException.Timeout -> stringResource(R.string.sync_err_timeout)
    KdpException.NotAWorkbook -> stringResource(R.string.sync_err_workbook)
    KdpException.UnexpectedPage -> stringResource(R.string.sync_err_page)
    is KdpException.Http -> if (error.code == 0) {
        stringResource(R.string.sync_err_unknown)
    } else {
        stringResource(R.string.sync_err_http, error.code)
    }
}

/** The system's preferred clock format, including its 12/24-hour setting. */
@Composable
private fun lastSyncTime(epochMillis: Long): String {
    val context = LocalContext.current
    return remember(epochMillis, context) {
        DateFormat.getTimeFormat(context).format(Date(epochMillis))
    }
}

/**
 * Milliseconds until the next sync, recomputed once a second while the
 * cooldown runs. Returns 0 when no cooldown is active.
 */
@Composable
private fun cooldownRemaining(nextSyncAt: Long?): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(nextSyncAt) {
        if (nextSyncAt == null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            if (now >= nextSyncAt) break
            delay(1_000)
        }
    }
    return nextSyncAt?.let { (it - now).coerceAtLeast(0L) } ?: 0L
}

/**
 * On/off form of [cooldownRemaining] for the top bar. It only needs to know
 * whether a sync may start, so it recomposes once when the wait ends instead of
 * ticking every second.
 */
@Composable
internal fun cooldownActive(nextSyncAt: Long?): Boolean {
    var active by remember(nextSyncAt) {
        mutableStateOf(nextSyncAt != null && nextSyncAt > System.currentTimeMillis())
    }
    LaunchedEffect(nextSyncAt) {
        val target = nextSyncAt ?: return@LaunchedEffect
        val wait = target - System.currentTimeMillis()
        if (wait > 0L) {
            delay(wait)
            active = false
        }
    }
    return active
}

private fun formatRemaining(millis: Long): String {
    // Round up: the last second should read 00:01, not 00:00.
    val seconds = (millis + 999) / 1000
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainder = seconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, remainder)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, remainder)
    }
}

@Composable
private fun SyncCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SettingRow(title: String, detail: String? = null, heading: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = if (heading) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.bodyLarge
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun previewState(days: Int = 43, titles: Int = 29) = SyncScreenState(
    connected = false,
    days = days,
    titles = titles,
    oldestDay = "1 Dec 2025",
    newestDay = "13 Dec 2026",
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SyncLightPreview() {
    EmbersTheme(theme = EmbersThemes.Light) {
        SyncScreen(
            state = previewState(),
            progress = null,
            message = null,
            networkStatus = NetworkStatus.UNMETERED,
            lastSyncAt = null,
            nextSyncAt = null,
            onConnect = {},
            onSync = {},
            onSignOut = {},
            onInvalidateData = {},
            onLoadDemo = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SyncDarkPreview() {
    EmbersTheme(theme = EmbersThemes.Dark) {
        SyncScreen(
            state = previewState(),
            progress = null,
            message = null,
            networkStatus = NetworkStatus.UNMETERED,
            lastSyncAt = null,
            nextSyncAt = null,
            onConnect = {},
            onSync = {},
            onSignOut = {},
            onInvalidateData = {},
            onLoadDemo = {},
        )
    }
}
