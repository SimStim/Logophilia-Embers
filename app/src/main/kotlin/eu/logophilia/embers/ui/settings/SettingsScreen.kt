package eu.logophilia.embers.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.BuildConfig
import eu.logophilia.embers.R
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.sync.SyncPhase
import eu.logophilia.embers.data.sync.SyncProgress
import eu.logophilia.embers.ui.sync.SyncMessage
import eu.logophilia.embers.ui.theme.EmbersTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    progress: SyncProgress?,
    message: SyncMessage?,
    lastSyncAt: Long?,
    onConnect: () -> Unit,
    onSync: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsCard {
                SectionLabel(stringResource(R.string.settings_connection))
                if (state.connected) {
                    SettingRow(
                        title = stringResource(R.string.sync_connected),
                        detail = stringResource(R.string.sync_connected_detail),
                    )
                    val timePattern = stringResource(R.string.format_time)
                    Text(
                        text = lastSyncAt?.let {
                            stringResource(R.string.sync_last, formatTime(it, timePattern))
                        } ?: stringResource(R.string.sync_never),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    SettingRow(
                        title = stringResource(R.string.settings_not_connected),
                        detail = stringResource(R.string.sync_connect_detail),
                    )
                }

                if (state.connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onSync, enabled = progress == null) {
                            Text(stringResource(R.string.sync_now))
                        }
                        TextButton(onClick = onSignOut, enabled = progress == null) {
                            Text(stringResource(R.string.sync_disconnect))
                        }
                    }
                } else {
                    Button(onClick = onConnect) {
                        Text(stringResource(R.string.empty_action))
                    }
                }

                if (progress != null) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = progressText(progress),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (message != null) {
                    val (text, color) = messageText(message)
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                    )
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
                    SettingRow(
                        title = stringResource(R.string.settings_no_data),
                        detail = stringResource(R.string.legend_body),
                    )
                }
            }

            SettingsCard {
                SectionLabel(stringResource(R.string.settings_about))
                SettingRow(
                    title = stringResource(R.string.app_name),
                    detail = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                )
                Text(
                    text = stringResource(R.string.settings_privacy),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun progressText(progress: SyncProgress): String = when (progress.phase) {
    SyncPhase.MONTHLY -> stringResource(R.string.sync_progress_monthly)
    SyncPhase.DOWNLOADING -> windowText(progress, R.string.sync_progress_download)
    SyncPhase.READING -> windowText(progress, R.string.sync_progress_read)
    SyncPhase.FINISHING -> stringResource(R.string.sync_progress_finishing)
}

@Composable
private fun windowText(progress: SyncProgress, stringId: Int): String {
    val dayFormatter = DateTimeFormatter.ofPattern(
        stringResource(R.string.format_short_day),
        Locale.getDefault(),
    )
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

@Composable
private fun messageText(message: SyncMessage): Pair<String, Color> = when (message) {
    is SyncMessage.Complete -> stringResource(
        R.string.sync_complete_windows,
        message.windows,
    ) to MaterialTheme.colorScheme.secondary

    is SyncMessage.TooSoon -> stringResource(
        R.string.sync_too_soon,
        formatTime(message.eligibleAt, stringResource(R.string.format_time)),
    ) to MaterialTheme.colorScheme.onSurfaceVariant

    is SyncMessage.Failed -> errorText(message.error) to MaterialTheme.colorScheme.error
}

@Composable
private fun errorText(error: KdpException?): String = when (error) {
    null -> stringResource(R.string.sync_err_unknown)
    KdpException.NotConnected -> stringResource(R.string.sync_err_not_connected)
    KdpException.SessionExpired -> stringResource(R.string.sync_err_session)
    KdpException.ReportFailed -> stringResource(R.string.sync_err_report)
    KdpException.Timeout -> stringResource(R.string.sync_err_timeout)
    KdpException.NotAWorkbook -> stringResource(R.string.sync_err_workbook)
    is KdpException.Http -> if (error.code == 0) {
        stringResource(R.string.sync_err_unknown)
    } else {
        stringResource(R.string.sync_err_http, error.code)
    }
}

private fun formatTime(epochMillis: Long, pattern: String): String =
    DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMillis))

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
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
private fun SettingRow(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun previewState(days: Int = 43, titles: Int = 29) = SettingsUiState(
    connected = false,
    days = days,
    titles = titles,
    oldestDay = "1 Dec 2025",
    newestDay = "13 Dec 2026",
)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsLightPreview() {
    EmbersTheme(darkTheme = false) {
        SettingsScreen(
            state = previewState(),
            progress = null,
            message = null,
            lastSyncAt = null,
            onConnect = {},
            onSync = {},
            onSignOut = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsDarkPreview() {
    EmbersTheme(darkTheme = true) {
        SettingsScreen(
            state = previewState(),
            progress = null,
            message = null,
            lastSyncAt = null,
            onConnect = {},
            onSync = {},
            onSignOut = {},
            onBack = {},
        )
    }
}
