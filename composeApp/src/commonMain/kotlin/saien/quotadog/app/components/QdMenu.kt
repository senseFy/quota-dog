package saien.quotadog.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import saien.quotadog.app.theme.QdTheme

/** Descriptor for an item inside [QdOverflowMenu]. */
class QdMenuAction(
    val label: String,
    val destructive: Boolean = false,
    val icon: (@Composable (tint: Color, size: Dp) -> Unit)? = null,
    val onClick: () -> Unit,
)

/**
 * Standard `···` overflow menu button for cards, sheets, and headers.
 * Keeps low-frequency and destructive management actions tucked out of primary content.
 */
@Composable
fun QdOverflowMenu(
    actions: List<QdMenuAction>,
    contentDescription: String,
    modifier: Modifier = Modifier,
    diameter: Dp = QdTheme.sizing.actionRegular,
    iconSize: Dp = QdTheme.sizing.iconMd,
    chrome: Boolean = false,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    if (actions.isEmpty()) return
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    var expanded by remember { mutableStateOf(false) }

    fun setOpen(open: Boolean) {
        expanded = open
        onExpandedChange?.invoke(open)
    }

    Box(modifier = modifier) {
        val triggerModifier = Modifier.semantics { this.contentDescription = contentDescription }
        if (chrome) {
            QdGlassIconButton(
                onClick = { setOpen(true) },
                modifier = triggerModifier,
                diameter = diameter,
            ) {
                QdMoreIcon(tint = colors.textSecondary, size = iconSize)
            }
        } else {
            QdIconButton(
                onClick = { setOpen(true) },
                modifier = triggerModifier,
                diameter = diameter,
            ) {
                QdMoreIcon(tint = colors.textSecondary, size = iconSize)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { setOpen(false) },
        ) {
            actions.forEach { item ->
                val tint = if (item.destructive) colors.danger else colors.textSecondary
                val textColor = if (item.destructive) colors.danger else colors.textPrimary
                DropdownMenuItem(
                    onClick = {
                        setOpen(false)
                        item.onClick()
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        item.icon?.invoke(tint, QdTheme.sizing.iconSm)
                        Text(
                            text = item.label,
                            style = QdTheme.typography.bodyMedium,
                            color = textColor,
                        )
                    }
                }
            }
        }
    }
}
