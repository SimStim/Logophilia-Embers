package eu.logophilia.embers.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.R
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
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val label: @Composable () -> Unit = {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
    // Plain clickable rather than Surface(onClick): M3's clickable Surface
    // enforces a 48 dp square around the pill, which would change the row
    // layout when a title carries two chips.
    val clickModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .clip(shape)
            .clickable(
                onClickLabel = stringResource(R.string.metric_details_open),
                role = Role.Button,
                onClick = onClick,
            )
    }
    Surface(
        modifier = modifier.then(clickModifier),
        color = background,
        contentColor = contentColor,
        shape = shape,
    ) {
        label()
    }
}

@Composable
fun OrdersChip(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    MetricChip(
        text = text,
        background = OrdersCopper,
        contentColor = OnOrdersCopper,
        modifier = modifier,
        onClick = onClick,
    )
}

@Composable
fun KenpChip(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val dark = LocalEmbersDarkTheme.current
    MetricChip(
        text = text,
        background = if (dark) DarkKenpChip else KenpCobalt,
        contentColor = if (dark) OnDarkKenpChip else OnKenpCobalt,
        modifier = modifier,
        onClick = onClick,
    )
}
