package saien.quotadog.app.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import saien.quotadog.app.theme.QdTone

/** Plan tier badge (e.g. Pro, Max, Business) styled via [QdBadge]. */
@Composable
fun QdPlanLabel(text: String, modifier: Modifier = Modifier) {
    QdBadge(text = text, modifier = modifier, tone = QdTone.Primary, bold = true)
}
