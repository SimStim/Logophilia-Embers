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
import eu.logophilia.embers.ui.components.RowDivider
import eu.logophilia.embers.ui.theme.EmbersTheme
import eu.logophilia.embers.ui.theme.EmbersThemes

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
                ThemeMode.entries.forEachIndexed { index, mode ->
                    if (index > 0) RowDivider()
                    ChoiceRow(
                        label = stringResource(mode.labelRes()),
                        selected = settings.theme == mode,
                        onClick = { onThemeChange(mode) },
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
                DefaultView.entries.forEachIndexed { index, view ->
                    if (index > 0) RowDivider()
                    ChoiceRow(
                        label = stringResource(view.labelRes()),
                        selected = settings.defaultView == view,
                        onClick = { onDefaultViewChange(view) },
                    )
                }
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
                Switch(
                    checked = settings.autoSyncOnStart,
                    onCheckedChange = null,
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.PHOSPHOR_P3 -> R.string.settings_theme_phosphor_p3
    ThemeMode.PHOSPHOR_P31 -> R.string.settings_theme_phosphor_p31
    ThemeMode.COMMODORE_64 -> R.string.settings_theme_commodore64
    ThemeMode.ZX_SPECTRUM -> R.string.settings_theme_zx_spectrum
}

private fun DefaultView.labelRes(): Int = when (this) {
    DefaultView.DAY -> R.string.settings_default_day
    DefaultView.MONTH_DETAIL -> R.string.settings_default_month_detail
    DefaultView.MONTH_VISUAL -> R.string.settings_default_month_visual
    DefaultView.EVER_DETAIL -> R.string.settings_default_ever_detail
    DefaultView.EVER_VISUAL -> R.string.settings_default_ever_visual
    DefaultView.LOGS -> R.string.settings_default_logs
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
