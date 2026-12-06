package saien.quotadog.app.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import saien.quotadog.app.theme.QdTheme

/** Standard flat bordered text field using QuotaDog colors, typography, and radii. */
@Composable
fun QdTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    maxLength: Int? = null,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val cleaned = if (singleLine) raw.replace("\n", "") else raw
            onValueChange(if (maxLength != null) cleaned.take(maxLength) else cleaned)
        },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        shape = QdTheme.shapes.sm,
        label = label?.let { { Text(it, style = typo.caption) } },
        placeholder = placeholder?.let { { Text(it, style = typo.bodyMedium, color = colors.textTertiary) } },
        textStyle = typo.bodyLarge.copy(color = colors.textPrimary),
        colors = TextFieldDefaults.outlinedTextFieldColors(
            textColor = colors.textPrimary,
            cursorColor = colors.primary,
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = colors.borderStrong,
            focusedLabelColor = colors.primary,
            unfocusedLabelColor = colors.textSecondary,
            backgroundColor = colors.surface,
        ),
    )
}
