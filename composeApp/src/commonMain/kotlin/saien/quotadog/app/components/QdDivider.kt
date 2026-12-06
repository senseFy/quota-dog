package saien.quotadog.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import saien.quotadog.app.theme.QdTheme

/** Standard 1dp hairline horizontal divider matching the flat bordered surface system. */
@Composable
fun QdDivider(
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 0.dp,
    color: Color = QdTheme.colors.border,
) {
    Box(
        modifier = modifier
            .padding(horizontal = horizontalInset)
            .fillMaxWidth()
            .height(QdTheme.sizing.borderWidth)
            .background(color),
    )
}
