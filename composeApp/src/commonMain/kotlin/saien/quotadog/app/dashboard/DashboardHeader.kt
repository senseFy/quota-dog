package saien.quotadog.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.AccountSortMode
import saien.quotadog.ProviderId
import saien.quotadog.app.components.QdButton
import saien.quotadog.app.components.QdButtonSize
import saien.quotadog.app.components.QdButtonVariant
import saien.quotadog.app.components.QdCheckIcon
import saien.quotadog.app.components.QdDevicesIcon
import saien.quotadog.app.components.QdEmptyState
import saien.quotadog.app.components.QdGlassIconButton
import saien.quotadog.app.components.QdLaptopIcon
import saien.quotadog.app.components.QdPlusIcon
import saien.quotadog.app.components.QdRefreshIcon
import saien.quotadog.app.components.QdSegmentedControl
import saien.quotadog.app.components.QdSettingsGearIcon
import saien.quotadog.app.components.QdSortAscendingIcon
import saien.quotadog.app.components.QdSortDescendingIcon
import saien.quotadog.app.components.QdStatusDot
import saien.quotadog.app.components.fadingHorizontalScroll
import saien.quotadog.app.components.rememberQdRefreshRotation
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone

enum class SyncBadgeTone { Neutral, Online, Offline, Warning }

data class SyncHeaderEntry(
    val title: String? = null,
    val statusText: String? = null,
    val tone: SyncBadgeTone = SyncBadgeTone.Neutral,
    val onOpen: () -> Unit,
)

@Composable
internal fun DashboardHeader(
    isDesktop: Boolean,
    phoneDashboard: Boolean,
    showRefreshAll: Boolean,
    refreshAllBusy: Boolean,
    refreshAllEnabled: Boolean,
    onRefreshAll: () -> Unit,
    onAddAccount: () -> Unit,
    sortMode: AccountSortMode,
    sortReversed: Boolean,
    showSort: Boolean,
    onSelectSort: (AccountSortMode) -> Unit,
    onSelectSortReversed: (Boolean) -> Unit,
    syncEntry: SyncHeaderEntry?,
    onOpenSettings: () -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val refreshAllLabel = stringResource(if (refreshAllBusy) Res.string.refresh_remaining else Res.string.settings_refresh_all)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isDesktop) spacing.md else spacing.sm),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            Text(
                "Quota",
                style = if (isDesktop) typo.displayLarge else typo.titleLarge,
                color = colors.textPrimary,
                maxLines = 1,
            )
            Text(
                " / ",
                style = if (isDesktop) typo.displayLarge else typo.titleLarge,
                color = colors.textTertiary,
                maxLines = 1,
            )
            Text(
                "Dog",
                style = if (isDesktop) typo.displayLarge else typo.titleLarge,
                color = colors.textPrimary,
                maxLines = 1,
            )
        }

        if (isDesktop) {
            QdButton(
                text = refreshAllLabel,
                onClick = onRefreshAll,
                variant = QdButtonVariant.Secondary,
                size = QdButtonSize.Small,
                enabled = refreshAllEnabled,
            )
            QdButton(
                text = stringResource(Res.string.add_account),
                onClick = onAddAccount,
                variant = QdButtonVariant.Secondary,
                size = QdButtonSize.Small,
                leading = { QdPlusIcon(tint = colors.textPrimary, size = sizing.iconSm) },
            )
        }
        if (showSort) {
            AccountSortButton(
                mode = sortMode,
                reversed = sortReversed,
                onSelect = onSelectSort,
                onSelectReversed = onSelectSortReversed,
            )
        }
        if (!isDesktop && showRefreshAll) {
            QdGlassIconButton(
                onClick = onRefreshAll,
                modifier = Modifier.semantics { contentDescription = refreshAllLabel },
                enabled = refreshAllEnabled,
                diameter = sizing.actionChrome,
                shape = QdTheme.shapes.pill,
            ) {
                val rotation = rememberQdRefreshRotation(active = refreshAllBusy)
                QdRefreshIcon(
                    modifier = Modifier.rotate(rotation),
                    tint = colors.textSecondary,
                    size = sizing.iconLg,
                )
            }
        }
        if (syncEntry != null) {
            val openSyncLabel = syncEntry.title ?: stringResource(Res.string.open_sync)
            val dotTone = when (syncEntry.tone) {
                SyncBadgeTone.Online -> QdTone.Success
                SyncBadgeTone.Warning -> QdTone.Warning
                SyncBadgeTone.Offline -> QdTone.Neutral
                SyncBadgeTone.Neutral -> null
            }
            Box {
                QdGlassIconButton(
                    onClick = syncEntry.onOpen,
                    modifier = Modifier.semantics { contentDescription = openSyncLabel },
                    diameter = sizing.actionChrome,
                    shape = QdTheme.shapes.pill,
                ) {
                    if (phoneDashboard) {
                        QdLaptopIcon(tint = colors.textSecondary, size = sizing.iconMd)
                    } else {
                        QdDevicesIcon(tint = colors.textSecondary, size = sizing.iconMd)
                    }
                }
                if (dotTone != null) {
                    QdStatusDot(
                        tone = dotTone,
                        ringColor = colors.background,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }
        }
        val openSettingsLabel = stringResource(Res.string.open_settings)
        QdGlassIconButton(
            onClick = onOpenSettings,
            modifier = Modifier.semantics { contentDescription = openSettingsLabel },
            diameter = sizing.actionChrome,
            shape = QdTheme.shapes.pill,
        ) {
            QdSettingsGearIcon(tint = colors.textSecondary, size = sizing.iconLg)
        }
    }
}

@Composable
private fun AccountSortButton(
    mode: AccountSortMode,
    reversed: Boolean,
    onSelect: (AccountSortMode) -> Unit,
    onSelectReversed: (Boolean) -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val shape = QdTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    var expanded by remember { mutableStateOf(false) }
    val background by animateColorAsState(
        targetValue = when {
            pressed -> colors.surfaceMuted
            hovered -> colors.surfaceHover.copy(alpha = 0.45f)
            else -> colors.surface
        },
        animationSpec = tween(QdTheme.motion.interactiveMs),
    )

    Box {
        Row(
            modifier = Modifier
                .height(sizing.actionChrome)
                .clip(shape)
                .background(background)
                .border(sizing.borderWidth, colors.border, shape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { expanded = true },
                )
                .padding(horizontal = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (reversed) {
                QdSortDescendingIcon(tint = colors.textSecondary, size = sizing.iconSm)
            } else {
                QdSortAscendingIcon(tint = colors.textSecondary, size = sizing.iconSm)
            }
            Text(mode.shortLabel(), style = typo.labelLarge, color = colors.textPrimary)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 240.dp),
        ) {
            AccountSortMode.entries.forEach { option ->
                SortMenuRow(
                    title = option.shortLabel(),
                    hint = option.hint(),
                    selected = option == mode,
                    onClick = {
                        onSelect(option)
                        if (option == AccountSortMode.Manual) expanded = false
                    },
                )
                if (option == mode) {
                    SortDirectionGroup(
                        mode = option,
                        reversed = reversed,
                        onSelectReversed = onSelectReversed,
                    )
                }
            }
        }
    }
}

@Composable
private fun SortDirectionGroup(
    mode: AccountSortMode,
    reversed: Boolean,
    onSelectReversed: (Boolean) -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.sm)
            .padding(bottom = spacing.xs)
            .clip(QdTheme.shapes.sm)
            .background(colors.primaryMuted),
    ) {
        SortDirectionRow(
            title = stringResource(Res.string.sort_order),
            hint = mode.directionHint(reversed = false),
            selected = !reversed,
            onClick = { onSelectReversed(false) },
        )
        SortDirectionRow(
            title = stringResource(Res.string.sort_reverse),
            hint = mode.directionHint(reversed = true),
            selected = reversed,
            onClick = { onSelectReversed(true) },
        )
    }
}

@Composable
private fun SortDirectionRow(
    title: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    val iconSize = QdTheme.sizing.iconMd
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            Text(title, style = typo.bodyMedium, color = colors.textPrimary)
            Text(hint, style = typo.caption, color = colors.textSecondary)
        }
        if (selected) {
            QdCheckIcon(tint = colors.primary, size = iconSize)
        } else {
            Spacer(modifier = Modifier.width(iconSize))
        }
    }
}

@Composable
internal fun ManualReorderBar(hasRemote: Boolean, onDone: () -> Unit) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            stringResource(if (hasRemote) Res.string.reorder_hint_with_shared else Res.string.reorder_hint),
            style = typo.bodyMedium,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        QdButton(
            text = stringResource(Res.string.done),
            onClick = onDone,
            variant = QdButtonVariant.Primary,
            size = QdButtonSize.Small,
        )
    }
}

@Composable
private fun SortMenuRow(
    title: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val iconSize = QdTheme.sizing.iconMd
    DropdownMenuItem(onClick = onClick) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(QdTheme.spacing.xxs),
        ) {
            Text(title, style = typo.bodyMedium, color = colors.textPrimary)
            Text(hint, style = typo.caption, color = colors.textTertiary)
        }
        if (selected) {
            QdCheckIcon(tint = colors.primary, size = iconSize)
        } else {
            Spacer(modifier = Modifier.width(iconSize))
        }
    }
}

@Composable
internal fun AccountsEmptyState(
    isDesktop: Boolean,
    pairedPhone: Boolean,
    onConnectComputer: (() -> Unit)? = null,
) {
    val title = stringResource(Res.string.no_accounts)
    val description = if (pairedPhone) stringResource(Res.string.no_accounts_paired)
        else stringResource(Res.string.no_accounts_add, providerNamesLabel())
    val action: (@Composable () -> Unit)? = onConnectComputer?.let { connect ->
        {
            QdButton(
                text = stringResource(Res.string.connect_my_computer),
                onClick = connect,
                variant = QdButtonVariant.Primary,
                size = QdButtonSize.Small,
                leading = { QdLaptopIcon(tint = QdTheme.colors.onPrimary, size = QdTheme.sizing.iconSm) },
            )
        }
    }
    if (isDesktop) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            QdEmptyState(
                title = title,
                description = description,
                modifier = Modifier.widthIn(max = 640.dp),
                action = action,
            )
        }
        return
    }
    QdEmptyState(
        title = title,
        description = description,
        action = action,
    )
}

@Composable
internal fun ProviderSwitcher(
    accounts: List<DashboardAccount>,
    providers: List<ProviderId>,
    selected: ProviderId?,
    onSelect: (ProviderId?) -> Unit,
) {
    val options: List<Pair<String, ProviderId?>> =
        listOf(stringResource(Res.string.all_providers_count, accounts.size) to null) +
            providers.map { provider ->
                val accountCount = accounts.count { it.provider == provider }
                "${provider.displayName} ($accountCount)" to provider
            }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fadingHorizontalScroll(rememberScrollState()),
    ) {
        QdSegmentedControl(
            options = options,
            selected = selected,
            onSelect = onSelect,
            fillWidth = false,
            autoScrollToSelected = true,
        )
    }
}

@Composable
private fun AccountSortMode.shortLabel(): String = stringResource(
    when (this) {
        AccountSortMode.Name -> Res.string.sort_name
        AccountSortMode.RefreshTime -> Res.string.sort_refresh
        AccountSortMode.Manual -> Res.string.sort_manual
    },
)

@Composable
private fun AccountSortMode.hint(): String = stringResource(
    when (this) {
        AccountSortMode.Name -> Res.string.sort_name_hint
        AccountSortMode.RefreshTime -> Res.string.sort_refresh_hint
        AccountSortMode.Manual -> Res.string.sort_manual_hint
    },
)

@Composable
private fun AccountSortMode.directionHint(reversed: Boolean): String = stringResource(
    when (this) {
        AccountSortMode.Name -> if (reversed) Res.string.sort_name_desc_hint else Res.string.sort_name_asc_hint
        AccountSortMode.RefreshTime -> if (reversed) Res.string.sort_refresh_oldest_hint else Res.string.sort_refresh_newest_hint
        AccountSortMode.Manual -> if (reversed) Res.string.sort_manual_desc_hint else Res.string.sort_manual_asc_hint
    },
)

internal fun sortChangeLabelRes(mode: AccountSortMode, reversed: Boolean) = when (mode) {
    AccountSortMode.Name -> if (reversed) Res.string.sort_changed_name_desc else Res.string.sort_changed_name_asc
    AccountSortMode.RefreshTime -> if (reversed) Res.string.sort_changed_refresh_oldest else Res.string.sort_changed_refresh_newest
    AccountSortMode.Manual -> if (reversed) Res.string.sort_changed_manual_reversed else Res.string.sort_changed_manual
}
