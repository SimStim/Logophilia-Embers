package eu.logophilia.embers.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.ui.theme.DarkKenpChip
import eu.logophilia.embers.ui.theme.KenpCobalt
import eu.logophilia.embers.ui.theme.LocalEmbersDarkTheme
import eu.logophilia.embers.ui.theme.OnDarkKenpChip
import eu.logophilia.embers.ui.theme.OnKenpCobalt
import eu.logophilia.embers.ui.theme.OnOrdersCopper
import eu.logophilia.embers.ui.theme.OrdersCopper

@Composable
fun MetricChip(
    text: String,
    background: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = background,
        contentColor = contentColor,
        shape = RoundedCornerShape(percent = 50),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun OrdersChip(text: String, modifier: Modifier = Modifier) {
    MetricChip(
        text = text,
        background = OrdersCopper,
        contentColor = OnOrdersCopper,
        modifier = modifier,
    )
}

@Composable
fun KenpChip(text: String, modifier: Modifier = Modifier) {
    val dark = LocalEmbersDarkTheme.current
    MetricChip(
        text = text,
        background = if (dark) DarkKenpChip else KenpCobalt,
        contentColor = if (dark) OnDarkKenpChip else OnKenpCobalt,
        modifier = modifier,
    )
}
