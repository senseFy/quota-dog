package saien.quotadog.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone

/** Compact semantic pill badge for plans, permissions, and tags. */
@Composable
fun QdBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: QdTone = QdTone.Neutral,
    bold: Boolean = false,
) {
    val palette = QdTheme.colors.forTone(tone)
    val style = if (bold) {
        QdTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold)
    } else {
        QdTheme.typography.caption
    }
    Text(
        text = text,
        modifier = modifier
            .widthIn(max = 148.dp)
            .clip(QdTheme.shapes.pill)
            .background(palette.container)
            .padding(horizontal = QdTheme.spacing.sm, vertical = QdTheme.spacing.xxs),
        style = style,
        color = palette.content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Small semantic status dot, optionally framed with a cutout ring for icon badges. */
@Composable
fun QdStatusDot(
    tone: QdTone,
    modifier: Modifier = Modifier,
    size: Dp = QdTheme.sizing.statusDot,
    ringColor: Color? = null,
    ringWidth: Dp = 1.5.dp,
) {
    val dotColor = QdTheme.colors.forTone(tone).accent
    if (ringColor != null) {
        Box(
            modifier = modifier
                .size(size + ringWidth * 2)
                .clip(QdTheme.shapes.pill)
                .background(ringColor)
                .padding(ringWidth)
                .clip(QdTheme.shapes.pill)
                .background(dotColor),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(QdTheme.shapes.pill)
                .background(dotColor),
        )
    }
}

/** Compact pill combining a status dot and concise state label (e.g. Connected, Paused). */
@Composable
fun QdStatusPill(
    label: String,
    tone: QdTone,
    modifier: Modifier = Modifier,
) {
    val colors = QdTheme.colors
    Row(
        modifier = modifier
            .clip(QdTheme.shapes.pill)
            .background(colors.surfaceMuted)
            .padding(horizontal = QdTheme.spacing.sm, vertical = QdTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        QdStatusDot(tone = tone)
        Text(label, style = QdTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
    }
}
