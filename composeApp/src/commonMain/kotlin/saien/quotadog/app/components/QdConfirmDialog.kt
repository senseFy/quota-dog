package saien.quotadog.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import saien.quotadog.app.theme.QdTheme

@Composable
fun QdConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    cancelLabel: String = "Cancel",
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    QdDialogShell(visible = visible, onDismiss = onDismiss) {
        Text(title, style = QdTheme.typography.titleLarge, color = colors.textPrimary)
        Text(message, style = QdTheme.typography.bodyMedium, color = colors.textSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
        ) {
            QdButton(text = cancelLabel, onClick = onDismiss, variant = QdButtonVariant.Ghost, size = QdButtonSize.Small)
            QdButton(
                text = confirmLabel,
                onClick = onConfirm,
                variant = if (destructive) QdButtonVariant.Danger else QdButtonVariant.Primary,
                size = QdButtonSize.Small,
            )
        }
    }
}
