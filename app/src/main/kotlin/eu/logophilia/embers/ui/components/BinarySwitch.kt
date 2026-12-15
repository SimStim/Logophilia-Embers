package eu.logophilia.embers.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A two-state control for a symmetric pair of views, not for on/off settings.
 *
 * The labels sit on either side of a switch. The active label uses the primary
 * ink and the inactive label is muted but remains tappable, so tapping "Visual"
 * while Detail is selected moves the switch to Visual. The switch itself
 * toggles on tap.
 *
 * The track always uses the "on" ink and the thumb keeps one size, because this
 * is not an on/off setting; only the thumb position shows the active side.
 * Reuse this whenever a screen offers exactly two ways to look at the same
 * data. For a genuine on/off setting, use a plain Material switch instead.
 *
 * Accessibility: the two labels are the controls, exposed as a selectable
 * group of radio buttons, so TalkBack never has to interpret the switch as an
 * on/off setting. The switch is decorative for semantics but still accepts
 * touch.
 */
@Composable
fun BinarySwitch(
    leftLabel: String,
    rightLabel: String,
    rightSelected: Boolean,
    onSelect: (rightSelected: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        OptionLabel(
            label = leftLabel,
            selected = !rightSelected,
            enabled = enabled,
            onClick = { onSelect(false) },
        )
        Spacer(Modifier.width(10.dp))
        SwitchTrack(
            rightSelected = rightSelected,
            enabled = enabled,
            onToggle = { onSelect(!rightSelected) },
        )
        Spacer(Modifier.width(10.dp))
        OptionLabel(
            label = rightLabel,
            selected = rightSelected,
            enabled = enabled,
            onClick = { onSelect(true) },
        )
    }
}

/**
 * The switch graphic. The track always uses the "on" ink and the thumb keeps
 * one fixed size on both sides; only its offset moves. Drawn by hand because
 * Material's switch shrinks the thumb in its unchecked state, which would make
 * a left/right choice look like on/off.
 */
@Composable
private fun SwitchTrack(
    rightSelected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val trackColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    }
    val thumbColor = if (enabled) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.surface
    }
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onToggle,
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 32.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(trackColor),
            contentAlignment = Alignment.CenterStart,
        ) {
            val thumbOffset by animateDpAsState(
                targetValue = if (rightSelected) 24.dp else 4.dp,
                label = "binary-switch-thumb",
            )
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .background(thumbColor, CircleShape),
            )
        }
    }
}

@Composable
private fun OptionLabel(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = label,
        modifier = Modifier
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 14.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = color,
    )
}
