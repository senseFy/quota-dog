package saien.quotadog.app.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import saien.quotadog.app.theme.QdTheme

/**
 * Animated bottom sheet. Scrim fades, content slides up. Tapping scrim dismisses.
 *
 * `visible` controls the animation so callers can keep the sheet mounted briefly to allow
 * clean exit transitions instead of popping out.
 */
@Composable
fun QdBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val spacing = QdTheme.spacing
    val colors = QdTheme.colors
    val motion = QdTheme.motion
    val sizing = QdTheme.sizing
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isDesktop = maxWidth >= sizing.modalDesktopBreakpoint
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(motion.normalMs)),
            exit = fadeOut(animationSpec = tween(motion.normalMs)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = if (isDesktop) {
                fadeIn(animationSpec = tween(motion.normalMs))
            } else {
                slideInVertically(animationSpec = tween(motion.slowMs)) { it } + fadeIn(animationSpec = tween(motion.slowMs))
            },
            exit = if (isDesktop) {
                fadeOut(animationSpec = tween(motion.normalMs))
            } else {
                slideOutVertically(animationSpec = tween(motion.normalMs)) { it } + fadeOut(animationSpec = tween(motion.normalMs))
            },
            modifier = Modifier.align(if (isDesktop) Alignment.Center else Alignment.BottomCenter),
        ) {
            val safeBottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
            Box(
                modifier = Modifier
                    .padding(
                        start = spacing.md,
                        end = spacing.md,
                        top = spacing.md,
                        bottom = spacing.md + if (isDesktop) 0.dp else safeBottom,
                    )
                    .widthIn(max = if (isDesktop) 480.dp else 560.dp)
                    .fillMaxWidth()
                    .clip(QdTheme.shapes.lg)
                    .background(colors.backgroundElevated)
                    .border(1.dp, colors.border, QdTheme.shapes.lg),
            ) {
                Column(modifier = Modifier.padding(spacing.xl)) {
                    if (!isDesktop) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = spacing.md)
                                .size(width = 32.dp, height = 3.dp)
                                .clip(QdTheme.shapes.xs)
                                .background(colors.borderStrong),
                        )
                    }
                    content()
                }
            }
        }
    }
}
