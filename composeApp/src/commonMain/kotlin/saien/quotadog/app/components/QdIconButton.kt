package saien.quotadog.app.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import saien.quotadog.app.theme.QdTheme

@Composable
fun QdIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    diameter: Dp = 30.dp,
    background: Color = Color.Transparent,
    hoverColor: Color = QdTheme.colors.surfaceHover.copy(alpha = 0.4f),
    pressedColor: Color = QdTheme.colors.surfaceMuted,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val shape = QdTheme.shapes.sm

    val target = when {
        !enabled -> background
        pressed -> pressedColor
        hovered -> hoverColor
        else -> background
    }
    val bg by animateColorAsState(target, animationSpec = tween(QdTheme.motion.fastMs))

    Box(
        modifier = modifier
            .size(diameter)
            .clip(shape)
            .background(bg)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Shared infinite 360° spin angle while [active] is true; returns 0° at rest. */
@Composable
fun rememberQdRefreshRotation(active: Boolean): Float {
    if (!active) return 0f
    val transition = rememberInfiniteTransition()
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = QdTheme.motion.spinnerMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
    )
    return rotation
}

/** Standard spinning refresh icon button shared across Desktop, Tray, and Mobile. */
@Composable
fun QdRefreshIconButton(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    diameter: Dp = QdTheme.sizing.actionRegular,
    iconSize: Dp = QdTheme.sizing.iconMd,
    tint: Color = QdTheme.colors.textSecondary,
    activeTint: Color = tint,
    hoverColor: Color = QdTheme.colors.surfaceHover.copy(alpha = 0.4f),
    pressedColor: Color = QdTheme.colors.surfaceMuted,
) {
    val rotation = rememberQdRefreshRotation(active = busy)
    val buttonModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    QdIconButton(
        onClick = onClick,
        enabled = enabled && !busy,
        diameter = diameter,
        hoverColor = hoverColor,
        pressedColor = pressedColor,
        modifier = buttonModifier,
    ) {
        QdRefreshIcon(
            modifier = Modifier.rotate(rotation),
            tint = if (busy) activeTint else tint,
            size = iconSize,
        )
    }
}
