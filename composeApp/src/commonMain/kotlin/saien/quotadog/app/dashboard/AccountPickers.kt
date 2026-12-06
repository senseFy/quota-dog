package saien.quotadog.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.ProviderId
import saien.quotadog.app.components.QdButton
import saien.quotadog.app.components.QdButtonVariant
import saien.quotadog.app.components.QdCheckIcon
import saien.quotadog.app.components.QdMinusIcon
import saien.quotadog.app.components.QdNavigationRow
import saien.quotadog.app.components.QdPlusIcon
import saien.quotadog.app.components.QdProviderAvatar
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.availableProviders
import saien.quotadog.cliImportAvailable
import saien.quotadog.oauthAvailable

@Composable
internal fun AddAccountButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    QdButton(
        text = stringResource(Res.string.add_account),
        onClick = onClick,
        modifier = modifier,
        variant = QdButtonVariant.Secondary,
        leading = { QdPlusIcon(tint = QdTheme.colors.textPrimary, size = QdTheme.sizing.iconMd) },
    )
}

@Composable
internal fun ProviderPickerContent(onConnectComputer: (() -> Unit)?, onSelect: (ProviderId) -> Unit) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    val providers = availableProviders()
    val description = stringResource(Res.string.picker_choose_provider)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(stringResource(Res.string.add_account), style = typo.titleLarge, color = colors.textPrimary)
            Text(
                description,
                style = typo.bodyMedium,
                color = colors.textSecondary,
            )
        }
        onConnectComputer?.let { QdButton(stringResource(Res.string.connect_my_computer), it, variant = QdButtonVariant.Secondary) }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            SignInSupportHeaderRow()
            providers.forEach { provider ->
                ProviderOptionRow(
                    provider = provider,
                    oauthAvailable = provider.oauthAvailable(),
                    cliImportAvailable = provider.cliImportAvailable(),
                    onClick = { onSelect(provider) },
                )
            }
        }
    }
}

@Composable
private fun SignInSupportHeaderRow() {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Spacer(modifier = Modifier.size(ProviderPickerAvatarSize))
        Text(
            text = stringResource(Res.string.picker_col_provider),
            style = typo.caption,
            color = colors.textTertiary,
            modifier = Modifier.weight(1f),
        )
        SignInSupportColumnLabel(text = stringResource(Res.string.picker_col_oauth), width = SignInSupportColumnWidth)
        SignInSupportColumnLabel(text = stringResource(Res.string.picker_col_cli), width = SignInSupportColumnWidth)
    }
}

@Composable
private fun SignInSupportColumnLabel(text: String, width: Dp) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    Text(
        text = text,
        style = typo.caption,
        color = colors.textTertiary,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(width),
    )
}

@Composable
private fun SignInSupportCell(supported: Boolean, width: Dp) {
    val colors = QdTheme.colors
    Box(
        modifier = Modifier.width(width),
        contentAlignment = Alignment.Center,
    ) {
        if (supported) {
            QdCheckIcon(tint = colors.success, size = SignInSupportIconSize)
        } else {
            QdMinusIcon(
                tint = colors.textTertiary.copy(alpha = 0.65f),
                size = SignInSupportIconSize,
            )
        }
    }
}

@Composable
internal fun AuthMethodPickerContent(
    title: String,
    description: String,
    oauthTitle: String,
    oauthSubtitle: String,
    importTitle: String,
    importSubtitle: String,
    onSelectOauth: () -> Unit,
    onSelectCliImport: () -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(title, style = typo.titleLarge, color = colors.textPrimary)
            Text(
                description,
                style = typo.bodyMedium,
                color = colors.textSecondary,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            QdNavigationRow(
                title = oauthTitle,
                description = oauthSubtitle,
                onClick = onSelectOauth,
            )
            QdNavigationRow(
                title = importTitle,
                description = importSubtitle,
                onClick = onSelectCliImport,
            )
        }
    }
}

@Composable
private fun ProviderOptionRow(
    provider: ProviderId,
    oauthAvailable: Boolean,
    cliImportAvailable: Boolean,
    onClick: () -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = if (hovered) colors.surfaceHover else colors.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(QdTheme.shapes.md)
            .background(bg)
            .border(QdTheme.sizing.borderWidth, colors.border, QdTheme.shapes.md)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        QdProviderAvatar(provider, size = ProviderPickerAvatarSize)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(provider.displayName, style = typo.titleMedium, color = colors.textPrimary)
            Text(provider.subtitle(), style = typo.caption, color = colors.textTertiary)
        }
        SignInSupportCell(supported = oauthAvailable, width = SignInSupportColumnWidth)
        SignInSupportCell(supported = cliImportAvailable, width = SignInSupportColumnWidth)
    }
}

private val ProviderPickerAvatarSize = 28.dp
private val SignInSupportColumnWidth = 54.dp
private val SignInSupportIconSize = 15.dp

@Composable
internal fun providerNamesLabel(): String {
    val names = availableProviders().map { it.displayName }
    return when (names.size) {
        1 -> names.first()
        2 -> stringResource(Res.string.provider_pair, names[0], names[1])
        else -> {
            val leading = names.dropLast(1).reduce { list, name -> stringResource(Res.string.provider_series, list, name) }
            stringResource(Res.string.provider_list, leading, names.last())
        }
    }
}

private fun ProviderId.subtitle(): String = when (this) {
    ProviderId.CODEX -> "OpenAI Codex / ChatGPT usage"
    ProviderId.CLAUDE_CODE -> "Anthropic Claude Code usage"
    ProviderId.GROK -> "Grok Build / SuperGrok credits"
    ProviderId.CURSOR -> "Cursor plan / on-demand usage (app or CLI)"
    ProviderId.ANTIGRAVITY -> "Google Antigravity quota windows"
    ProviderId.DEVIN -> "Devin daily / weekly quota (CLI import)"
    ProviderId.DROID -> "Factory Droid quota windows"
    ProviderId.AMP -> "Amp Free, tier usage, and credits"
}
