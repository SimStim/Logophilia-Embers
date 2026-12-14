package eu.logophilia.embers.ui.components

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * The thin rule drawn between table rows and title rows: the theme's outline,
 * softened so it separates without cutting the card in half.
 */
@Composable
internal fun RowDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}
