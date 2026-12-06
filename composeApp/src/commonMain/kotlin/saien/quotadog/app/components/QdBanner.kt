package saien.quotadog.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone

/**
 * Unified inline status/alert banner used across cards, sheets, and modals.
 * Use [compact] inside dense account rows and default sizing inside sheets or status panels.
 */
@Composable
fun QdBanner(
    message: String,
    modifier: Modifier = Modifier,
    tone: QdTone = QdTone.Neutral,
    showIcon: Boolean = tone != QdTone.Neutral,
    compact: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    action: (@Composable () -> Unit)? = null,
) {
    val palette = QdTheme.colors.forTone(tone)
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val bg = if (tone == QdTone.Neutral) palette.container.copy(alpha = 0.65f) else palette.container

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(if (compact) QdTheme.shapes.sm else QdTheme.shapes.md)
            .background(bg)
            .padding(
                horizontal = if (compact) spacing.sm else spacing.md,
                vertical = if (compact) spacing.xs else spacing.sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) spacing.xs else spacing.sm),
    ) {
        if (showIcon) {
            QdAlertIcon(
                tint = palette.content,
                size = if (compact) sizing.iconSm else sizing.iconMd,
            )
        }
        Text(
            text = message,
            style = if (compact) QdTheme.typography.caption else QdTheme.typography.bodyMedium,
            color = palette.content,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}
