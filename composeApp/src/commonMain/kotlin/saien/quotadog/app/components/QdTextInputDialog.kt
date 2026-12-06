package saien.quotadog.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import saien.quotadog.app.theme.QdTheme

/**
 * Compact modal dialog for low-frequency renaming (account nickname, device name).
 * Keeps infrequent editing flows out of primary dashboards and detail sheets.
 */
@Composable
fun QdTextInputDialog(
    visible: Boolean,
    title: String,
    initialValue: String,
    label: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    description: String? = null,
    placeholder: String? = null,
    saveLabel: String = "Save",
    cancelLabel: String = "Cancel",
    clearLabel: String? = null,
    maxLength: Int = 48,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    var draft by remember(visible, initialValue) { mutableStateOf(initialValue) }

    QdDialogShell(visible = visible, onDismiss = onDismiss, useSystemDialog = true) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(title, style = QdTheme.typography.titleLarge, color = colors.textPrimary)
            if (!description.isNullOrBlank()) {
                Text(description, style = QdTheme.typography.caption, color = colors.textSecondary)
            }
        }
        QdTextField(
            value = draft,
            onValueChange = { draft = it },
            label = label,
            placeholder = placeholder,
            maxLength = maxLength,
            modifier = Modifier.padding(top = spacing.xs),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            if (clearLabel != null && initialValue.isNotBlank()) {
                QdButton(
                    text = clearLabel,
                    onClick = {
                        onSave("")
                        onDismiss()
                    },
                    variant = QdButtonVariant.Ghost,
                    size = QdButtonSize.Small,
                )
            }
            Spacer(Modifier.weight(1f))
            QdButton(
                text = cancelLabel,
                onClick = onDismiss,
                variant = QdButtonVariant.Ghost,
                size = QdButtonSize.Small,
            )
            QdButton(
                text = saveLabel,
                onClick = {
                    onSave(draft)
                    onDismiss()
                },
                variant = QdButtonVariant.Primary,
                size = QdButtonSize.Small,
            )
        }
    }
}
