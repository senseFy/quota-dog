package saien.quotadog.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone

/**
 * Bordered vertical surface group for lists, detail cards, and settings panels.
 * Uses flat 1dp borders consistent with [QdCard].
 */
@Composable
fun QdSurfaceGroup(
    modifier: Modifier = Modifier,
    background: Color = QdTheme.colors.surface,
    shape: Shape = QdTheme.shapes.md,
    padding: PaddingValues = PaddingValues(0.dp),
    spacedBy: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(QdTheme.sizing.borderWidth, QdTheme.colors.border, shape)
            .padding(padding),
        verticalArrangement = if (spacedBy > 0.dp) Arrangement.spacedBy(spacedBy) else Arrangement.Top,
        content = content,
    )
}

/** Compact section header with optional right-aligned action (e.g. "Paired devices" + "Pair another"). */
@Composable
fun QdSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(QdTheme.spacing.sm),
    ) {
        Text(
            text = title,
            style = QdTheme.typography.labelLarge,
            color = QdTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** Standard key-value row with secondary label on the left and right-aligned numeric/mono value. */
@Composable
fun QdFactRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = QdTheme.colors.textPrimary,
    valueMaxWidth: Dp = 195.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(QdTheme.spacing.md),
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = QdTheme.typography.bodyMedium,
            color = QdTheme.colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            modifier = Modifier.widthIn(max = valueMaxWidth),
            style = QdTheme.typography.numeric,
            color = valueColor,
            textAlign = TextAlign.End,
        )
    }
}

/** Clickable flat bordered navigation/option row with leading icon, title/subtitle, optional status dot, and chevron. */
@Composable
fun QdNavigationRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    leading: (@Composable () -> Unit)? = null,
    statusTone: QdTone? = null,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = true,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = if (hovered) colors.surfaceHover else colors.surface

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(QdTheme.shapes.md)
            .background(bg)
            .border(QdTheme.sizing.borderWidth, colors.border, QdTheme.shapes.md)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = spacing.md, vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(
                text = title,
                style = QdTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = QdTheme.typography.caption,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (statusTone != null) {
            QdStatusDot(tone = statusTone, size = 7.dp)
        }
        trailing?.invoke()
        if (showChevron) {
            QdChevronRightIcon(tint = colors.textTertiary, size = QdTheme.sizing.iconMd)
        }
    }
}
