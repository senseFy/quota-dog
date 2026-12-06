package saien.quotadog.app.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import saien.quotadog.app.theme.QdTheme

/**
 * Responsive modal sheet shared by Settings, Device Sync, and other full panels.
 * Renders as a centered flat-bordered modal on desktop widths and a bottom-anchored sheet on phones.
 */
@Composable
fun QdModalSheet(
    visible: Boolean,
    title: String,
    closeLabel: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 600.dp,
    maxHeight: Dp = 720.dp,
    headerExtra: (@Composable RowScope.() -> Unit)? = null,
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val motion = QdTheme.motion
    val sizing = QdTheme.sizing

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isDesktop = this.maxWidth >= sizing.modalDesktopBreakpoint
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(motion.normalMs)),
            exit = fadeOut(tween(motion.normalMs)),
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
                fadeIn(tween(motion.normalMs))
            } else {
                slideInVertically(animationSpec = tween(motion.slowMs)) { it } + fadeIn(tween(motion.normalMs))
            },
            exit = if (isDesktop) {
                fadeOut(tween(motion.normalMs))
            } else {
                slideOutVertically(animationSpec = tween(motion.normalMs)) { it } + fadeOut(tween(motion.normalMs))
            },
            modifier = Modifier.align(if (isDesktop) Alignment.Center else Alignment.BottomCenter),
        ) {
            val safeBottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
            Column(
                modifier = modifier
                    .widthIn(max = maxWidth)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .padding(
                        start = spacing.md,
                        end = spacing.md,
                        top = spacing.md,
                        bottom = spacing.md + if (isDesktop) 0.dp else safeBottom,
                    )
                    .clip(QdTheme.shapes.lg)
                    .background(colors.backgroundElevated)
                    .border(sizing.borderWidth, colors.border, QdTheme.shapes.lg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = spacing.xl, end = spacing.md, top = spacing.md, bottom = spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Text(
                        text = title,
                        style = QdTheme.typography.titleLarge,
                        color = colors.textPrimary,
                    )
                    headerExtra?.invoke(this)
                    Box(modifier = Modifier.weight(1f))
                    headerActions?.invoke(this)
                    QdGlassIconButton(
                        onClick = onDismiss,
                        modifier = Modifier.semantics { contentDescription = closeLabel },
                        diameter = sizing.actionChrome,
                    ) {
                        if (isDesktop) {
                            QdCloseIcon(tint = colors.textSecondary, size = sizing.iconMd)
                        } else {
                            QdChevronRightIcon(
                                modifier = Modifier.rotate(90f),
                                tint = colors.textSecondary,
                                size = sizing.iconMd,
                            )
                        }
                    }
                }

                QdDivider(horizontalInset = spacing.xl)

                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(spacing.lg),
                    content = content,
                )
            }
        }
    }
}

/**
 * Compact centered dialog shell shared by [QdConfirmDialog] and [QdTextInputDialog].
 * Set [useSystemDialog] when presenting above an existing Compose [Dialog] (e.g. [QdPhoneSheet]).
 */
@Composable
fun QdDialogShell(
    visible: Boolean,
    onDismiss: () -> Unit,
    useSystemDialog: Boolean = false,
    maxWidth: Dp = 380.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val motion = QdTheme.motion

    if (useSystemDialog) {
        if (!visible) return
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                    .imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                DialogCard(maxWidth = maxWidth, content = content)
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
            enter = fadeIn(tween(motion.normalMs)) + scaleIn(initialScale = 0.94f, animationSpec = tween(motion.normalMs)),
            exit = fadeOut(tween(motion.fastMs)) + scaleOut(targetScale = 0.96f, animationSpec = tween(motion.fastMs)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            DialogCard(maxWidth = maxWidth, content = content)
        }
    }
}

@Composable
private fun DialogCard(
    maxWidth: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    Column(
        modifier = Modifier
            .padding(spacing.xl)
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .clip(QdTheme.shapes.md)
            .background(colors.backgroundElevated)
            .border(QdTheme.sizing.borderWidth, colors.border, QdTheme.shapes.md)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
        content = content,
    )
}
