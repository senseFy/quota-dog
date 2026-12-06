package saien.quotadog.app.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import saien.quotadog.app.theme.QdTheme

/**
 * Thin animated progress bar. Fill colour derives from [QdColors.quotaFill] unless overridden.
 */
@Composable
fun QdProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = QdTheme.sizing.barThin,
    track: Color = QdTheme.colors.surfaceMuted,
    fill: Color? = null,
) {
    val colors = QdTheme.colors
    val target = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(target, animationSpec = tween(durationMillis = QdTheme.motion.meterMs))
    val resolvedFill = fill ?: colors.quotaFill(target.toDouble())

    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val r = size.height / 2f
        val radius = CornerRadius(r, r)
        drawRoundRect(color = track, size = size, cornerRadius = radius)
        if (animated > 0f) {
            val w = (size.width * animated).coerceAtLeast(size.height)
            drawRoundRect(
                color = resolvedFill,
                topLeft = Offset.Zero,
                size = Size(w, size.height),
                cornerRadius = radius,
            )
        }
    }
}
