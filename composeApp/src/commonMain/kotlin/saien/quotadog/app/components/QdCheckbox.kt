package saien.quotadog.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import saien.quotadog.app.theme.QdTheme

/** Flat bordered checkbox indicator matching QuotaDog's Zed-style chrome. */
@Composable
fun QdCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    val colors = QdTheme.colors
    val shape = QdTheme.shapes.xs
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(if (checked) colors.primary else colors.surface)
            .border(QdTheme.sizing.borderWidth, if (checked) colors.primary else colors.borderStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            QdCheckIcon(tint = colors.onPrimary, size = QdTheme.sizing.iconXs)
        }
    }
}
