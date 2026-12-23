package eu.logophilia.embers.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
import eu.logophilia.embers.data.settings.AppSettings
import eu.logophilia.embers.data.settings.DefaultView
import eu.logophilia.embers.data.settings.ThemeMode
import eu.logophilia.embers.ui.components.BinarySwitch
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.EmbersThemes
import eu.logophilia.embers.ui.theme.LocalEmbersTheme

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeChange: (ThemeMode) -> Unit,
    onDefaultViewChange: (DefaultView) -> Unit,
    onAutoSyncChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsCard {
            SectionLabel(stringResource(R.string.settings_appearance))
            Text(
                text = stringResource(R.string.settings_theme),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(modifier = Modifier.selectableGroup()) {
                ChoiceRow(
                    label = stringResource(ThemeMode.SYSTEM.labelRes()),
                    selected = settings.theme == ThemeMode.SYSTEM,
                    onClick = { onThemeChange(ThemeMode.SYSTEM) },
                )
                ThemePairs.forEach { (left, right) ->
                    RowDivider()
                    ThemePairRow(
                        left = left,
                        right = right,
                        selected = settings.theme,
                        onThemeChange = onThemeChange,
                    )
                }
            }
        }

        SettingsCard {
            SectionLabel(stringResource(R.string.settings_startup))
            Text(
                text = stringResource(R.string.settings_default_view),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.settings_default_view_detail),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.selectableGroup()) {
                ChoiceRow(
                    label = stringResource(R.string.tab_day),
                    selected = settings.defaultView == DefaultView.DAY,
                    onClick = { onDefaultViewChange(DefaultView.DAY) },
                )
                RowDivider()
                StartupPairRow(
                    label = stringResource(R.string.tab_month),
                    selected = settings.defaultView == DefaultView.MONTH_DETAIL ||
                        settings.defaultView == DefaultView.MONTH_VISUAL,
                    rightSelected = settings.monthVisual,
                    onSelect = {
                        onDefaultViewChange(
                            if (settings.monthVisual) {
                                DefaultView.MONTH_VISUAL
                            } else {
                                DefaultView.MONTH_DETAIL
                            },
                        )
                    },
                    onDetail = { onDefaultViewChange(DefaultView.MONTH_DETAIL) },
                    onVisual = { onDefaultViewChange(DefaultView.MONTH_VISUAL) },
                )
                RowDivider()
                StartupPairRow(
                    label = stringResource(R.string.tab_ever),
                    selected = settings.defaultView == DefaultView.EVER_DETAIL ||
                        settings.defaultView == DefaultView.EVER_VISUAL,
                    rightSelected = settings.everVisual,
                    onSelect = {
                        onDefaultViewChange(
                            if (settings.everVisual) {
                                DefaultView.EVER_VISUAL
                            } else {
                                DefaultView.EVER_DETAIL
                            },
                        )
                    },
                    onDetail = { onDefaultViewChange(DefaultView.EVER_DETAIL) },
                    onVisual = { onDefaultViewChange(DefaultView.EVER_VISUAL) },
                )
                RowDivider()
                ChoiceRow(
                    label = stringResource(R.string.tab_logs),
                    selected = settings.defaultView == DefaultView.LOGS,
                    onClick = { onDefaultViewChange(DefaultView.LOGS) },
                )
            }
        }

        SettingsCard {
            SectionLabel(stringResource(R.string.settings_sync))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = settings.autoSyncOnStart,
                        role = Role.Switch,
                        onValueChange = onAutoSyncChange,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_auto_sync_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.settings_auto_sync_detail),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val switchOff = LocalEmbersTheme.current.switchOff
                val switchColors = switchOff?.let {
                    SwitchDefaults.colors(
                        uncheckedThumbColor = it.thumb,
                        uncheckedTrackColor = it.track,
                        uncheckedBorderColor = it.border,
                    )
                } ?: SwitchDefaults.colors()
                Switch(
                    checked = settings.autoSyncOnStart,
                    onCheckedChange = null,
                    colors = switchColors,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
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
            content = content,
        )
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

private val ThemePairs = listOf(
    ThemeMode.LIGHT to ThemeMode.DARK,
    ThemeMode.PHOSPHOR_P3 to ThemeMode.PHOSPHOR_P31,
    ThemeMode.COMMODORE_64 to ThemeMode.ZX_SPECTRUM,
)

/** Same radio-to-label gap on one-line and paired settings rows. */
private val ChoiceLabelGap = 12.dp

@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ChoiceLabelGap),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ThemePairRow(
    left: ThemeMode,
    right: ThemeMode,
    selected: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactChoice(
            label = stringResource(left.labelRes()),
            selected = selected == left,
            onClick = { onThemeChange(left) },
            modifier = Modifier.weight(1f),
        )
        CompactChoice(
            label = stringResource(right.labelRes()),
            selected = selected == right,
            onClick = { onThemeChange(right) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CompactChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ChoiceLabelGap),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun StartupPairRow(
    label: String,
    selected: Boolean,
    rightSelected: Boolean,
    onSelect: () -> Unit,
    onDetail: () -> Unit,
    onVisual: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onSelect,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ChoiceLabelGap),
        ) {
            RadioButton(selected = selected, onClick = null)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        BinarySwitch(
            leftLabel = stringResource(R.string.home_view_detail),
            rightLabel = stringResource(R.string.home_view_visual),
            rightSelected = rightSelected,
            onSelect = { if (it) onVisual() else onDetail() },
            compact = true,
        )
    }
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.PHOSPHOR_P3 -> R.string.settings_theme_phosphor_p3
    ThemeMode.PHOSPHOR_P31 -> R.string.settings_theme_phosphor_p31
    ThemeMode.COMMODORE_64 -> R.string.settings_theme_commodore64
    ThemeMode.ZX_SPECTRUM -> R.string.settings_theme_zx_spectrum
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsLightPreview() {
    EmbersTheme(theme = EmbersThemes.Light) {
        SettingsScreen(
            settings = AppSettings(),
            onThemeChange = {},
            onDefaultViewChange = {},
            onAutoSyncChange = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsDarkPreview() {
    EmbersTheme(theme = EmbersThemes.Dark) {
        SettingsScreen(
            settings = AppSettings(theme = ThemeMode.DARK, defaultView = DefaultView.LOGS),
            onThemeChange = {},
            onDefaultViewChange = {},
            onAutoSyncChange = {},
        )
    }
}
