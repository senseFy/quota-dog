package saien.quotadog.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.datetime.Instant
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.AccountUiState
import saien.quotadog.AuthState
import saien.quotadog.DashboardLayout
import saien.quotadog.ProviderId
import saien.quotadog.ProviderUsageSnapshot
import saien.quotadog.UsageDisplayMode
import saien.quotadog.app.components.QdBadge
import saien.quotadog.app.components.QdBanner
import saien.quotadog.app.components.QdButton
import saien.quotadog.app.components.QdButtonSize
import saien.quotadog.app.components.QdButtonVariant
import saien.quotadog.app.components.QdInfoIcon
import saien.quotadog.app.components.QdMenuAction
import saien.quotadog.app.components.QdOverflowMenu
import saien.quotadog.app.components.QdPlanLabel
import saien.quotadog.app.components.QdProgressBar
import saien.quotadog.app.components.QdProviderAvatar
import saien.quotadog.app.components.QdRefreshIconButton
import saien.quotadog.app.components.QdSurfaceGroup
import saien.quotadog.app.components.QdTimestamp
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone
import saien.quotadog.displayPlanLabel
import saien.quotadog.exactLocalTimeLabel
import saien.quotadog.formatDevinDollars
import saien.quotadog.hostsync.Access
import saien.quotadog.hostsync.Hint
import saien.quotadog.hostsync.QuotaDetails
import saien.quotadog.hostsync.QuotaReading
import saien.quotadog.hostsync.QuotaWindow
import saien.quotadog.hostsync.SourceStatus
import saien.quotadog.hostsync.toQuotaReading
import kotlin.math.roundToInt

/** Only a received reading and its peer's action are in scope here: no store, login or delete. */
@Composable
internal fun RemoteSourceContent(
    source: RemoteSource,
    mode: UsageDisplayMode,
    layout: DashboardLayout,
    showRefresh: Boolean = true,
    trailing: @Composable () -> Unit = {},
) {
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val subtitle = if (source.hasReadableLabel) source.label else source.peer.label
    val originNote = if (source.hasReadableLabel) stringResource(Res.string.quota_synced_from, source.peer.label) else null

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SourceHeader(
            provider = source.card.provider,
            subtitle = subtitle,
            plan = source.reading?.plan?.label,
            viewOnly = source.card.access == Access.View,
            trailing = {
                if (showRefresh && source.refreshable) {
                    QdRefreshIconButton(
                        busy = source.busy,
                        onClick = source::refresh,
                        contentDescription = source.peer.refreshLabel,
                        diameter = sizing.actionRegular,
                        iconSize = sizing.iconMd,
                    )
                }
                trailing()
            },
        )
        if (source.uncertainOnly) {
            QdBanner(message = stringResource(Res.string.quota_clock_unverified), tone = QdTone.Warning, compact = true)
        }
        SharedObservation(source.reading, mode, layout, originNote = originNote)
        RemoteStatus(source)
        if (source.clockWarning) {
            QdBanner(message = stringResource(Res.string.quota_clock_diff), tone = QdTone.Warning, compact = true)
        }
    }
}

@Composable
private fun SourceHeader(
    provider: ProviderId,
    subtitle: String,
    plan: String?,
    viewOnly: Boolean,
    trailing: @Composable () -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        QdProviderAvatar(provider, size = QdTheme.sizing.avatarMd)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = provider.displayName,
                    style = QdTheme.typography.caption,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (plan != null) QdPlanLabel(plan)
                if (viewOnly) QdBadge(text = stringResource(Res.string.quota_view_only), tone = QdTone.Neutral)
            }
            Text(
                text = subtitle,
                style = QdTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
private fun SharedObservation(
    reading: QuotaReading?,
    mode: UsageDisplayMode,
    layout: DashboardLayout,
    originNote: String? = null,
) {
    if (reading == null) {
        Hint(stringResource(Res.string.quota_waiting))
        return
    }
    val windows = reading.windows
    var expanded by remember(layout) { mutableStateOf(false) }
    val fold = windows.size > 1 && (layout == DashboardLayout.OneLine ||
        (layout == DashboardLayout.FoldFull && windows.all { (it.used ?: 1.0) <= 1 - QUIET_REMAINING_RATIO }))
    val shown = if (fold && !expanded) listOf(windows.maxBy { it.used ?: -1.0 }) else windows
    for (window in shown) SharedWindowRow(window, mode)
    ReadingAmounts(reading)
    if (fold) {
        QdButton(
            text = if (expanded) stringResource(Res.string.quota_show_less) else stringResource(Res.string.quota_show_all_windows, windows.size),
            onClick = { expanded = !expanded },
            variant = QdButtonVariant.Ghost,
            size = QdButtonSize.Small,
        )
    }
    val collected = Instant.fromEpochMilliseconds(reading.collectedAt)
    QdTimestamp(collected) {
        val stamp = collected.exactLocalTimeLabel().substringBefore('\n')
        val footer = listOfNotNull(originNote, stringResource(Res.string.quota_updated_at, stamp)).joinToString(" · ")
        Text(footer, style = QdTheme.typography.caption, color = QdTheme.colors.textTertiary)
    }
}

@Composable
private fun RemoteStatus(source: RemoteSource) {
    val notice = when (source.card.status) {
        SourceStatus.Ready -> null
        SourceStatus.LoginRequired -> stringResource(Res.string.quota_problem_computer_signin)
        SourceStatus.RateLimited -> stringResource(Res.string.quota_problem_computer_limited)
        SourceStatus.Failed -> stringResource(Res.string.quota_problem_computer_failed)
    }
    if (notice != null) QdBanner(message = notice, tone = QdTone.Warning, compact = true)
    if (!source.peer.online) {
        QdBanner(
            message = stringResource(Res.string.quota_status_offline) +
                if (source.reading != null) " · ${source.peer.label}" else "",
            tone = QdTone.Warning,
            compact = true,
        )
    }
}

@Composable
private fun SharedWindowRow(window: QuotaWindow, mode: UsageDisplayMode) {
    val colors = QdTheme.colors
    val used = window.used
    val displayed = used?.let { if (mode == UsageDisplayMode.Used) it else 1.0 - it }
    val amount = when {
        window.unlimited -> stringResource(Res.string.quota_unlimited)
        displayed == null -> stringResource(Res.string.quota_not_reported)
        else -> stringResource(
            if (mode == UsageDisplayMode.Used) Res.string.quota_used_pct else Res.string.quota_left_pct,
            (100 * displayed).roundToInt(),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(QdTheme.spacing.xxs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(QdTheme.spacing.sm),
        ) {
            Text(
                text = window.label,
                modifier = Modifier.weight(1f),
                style = QdTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = amount,
                style = QdTheme.typography.numeric.copy(fontWeight = FontWeight.SemiBold),
                color = colors.quotaValue(used),
            )
        }
        if (used != null && displayed != null) {
            QdProgressBar(progress = displayed.toFloat(), fill = colors.quotaFill(used))
        }
        window.resetsAt?.let { resetMs ->
            val time = Instant.fromEpochMilliseconds(resetMs)
            QdTimestamp(time) {
                Text(
                    text = stringResource(Res.string.quota_reset_label, time.exactLocalTimeLabel().substringBefore('\n')),
                    style = QdTheme.typography.caption,
                    color = colors.textTertiary,
                )
            }
        }
    }
}

@Composable
private fun ReadingAmounts(reading: QuotaReading) {
    val details = reading.details
    if (details is QuotaDetails.Devin) Hint(stringResource(Res.string.quota_extra_balance, formatDevinDollars(details.extraUsd, "USD ")))
    else reading.detailLines().forEach { Hint(it) }
}

/** The face is one observation, never a splice of the latest windows and balances. Source details
 * stay tucked inside the overflow menu unless explicitly opened. */
@Composable
internal fun MergedAccountContent(
    row: DashboardAccount.Local,
    mode: UsageDisplayMode,
    layout: DashboardLayout,
    projected: Boolean,
    onLocalRefresh: (AccountUiState) -> Unit,
    trailing: @Composable () -> Unit = {},
    localManagement: @Composable () -> Unit = {},
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    var expanded by remember { mutableStateOf(false) }
    val selected = row.displayedRemote
    val target = row.refreshTarget()
    val subtitle = row.account.accountSubtitle() ?: selected?.label ?: stringResource(Res.string.quota_this_device)
    val plan = selected?.trustedReading?.plan?.label ?: row.localObservation?.displayPlanLabel()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SourceHeader(
            provider = row.provider,
            subtitle = subtitle,
            plan = plan,
            viewOnly = selected?.card?.access == Access.View && target == null,
            trailing = {
                if (target != null) {
                    val targetLabel = if (target is DashboardRefresh.Here) stringResource(Res.string.phone_refresh_here) else target.label
                    QdRefreshIconButton(
                        busy = row.busy,
                        onClick = { target.run(onLocalRefresh) },
                        contentDescription = targetLabel,
                        diameter = sizing.actionRegular,
                        iconSize = sizing.iconMd,
                    )
                }
                QdOverflowMenu(
                    actions = listOf(
                        QdMenuAction(
                            label = stringResource(
                                if (expanded) Res.string.quota_hide_source_details else Res.string.quota_source_details,
                            ),
                            icon = { tint, size -> QdInfoIcon(tint = tint, size = size) },
                            onClick = { expanded = !expanded },
                        ),
                    ),
                    contentDescription = stringResource(Res.string.more_actions),
                    diameter = sizing.actionRegular,
                    iconSize = sizing.iconMd,
                )
                trailing()
            },
        )
        if (selected != null) {
            SharedObservation(
                reading = selected.trustedReading,
                mode = mode,
                layout = layout,
                originNote = stringResource(Res.string.quota_synced_from, selected.peer.label),
            )
            RemoteStatus(selected)
        } else {
            LocalObservation(row.localObservation, mode, projected)
        }
        if (row.localClockWarning || row.copies.any { it.clockWarning }) {
            QdBanner(message = stringResource(Res.string.quota_clock_diff), tone = QdTone.Warning, compact = true)
        }
        if (target == null && row.account.authState == AuthState.RateLimited) {
            QdBanner(message = stringResource(Res.string.quota_rate_limited_no_peer), tone = QdTone.Warning, compact = true)
        }
        if (expanded) {
            QdSurfaceGroup(
                shape = QdTheme.shapes.sm,
                padding = PaddingValues(spacing.md),
                spacedBy = spacing.sm,
            ) {
                Text(
                    text = stringResource(Res.string.quota_this_device),
                    style = QdTheme.typography.labelLarge,
                    color = colors.textPrimary,
                )
                if (selected != null) LocalObservation(row.localObservation, mode, projected)
                localManagement()
                for (source in row.copies) key(source.key) {
                    if (source.key != selected?.key) {
                        RemoteSourceContent(source, mode, DashboardLayout.Cards, showRefresh = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalObservation(snapshot: ProviderUsageSnapshot?, mode: UsageDisplayMode, projected: Boolean) {
    if (snapshot == null) {
        Hint(stringResource(Res.string.quota_waiting))
        return
    }
    snapshot.windows.forEach { UsageWindowRow(it, mode, projected) }
    snapshot.toQuotaReading()?.let { ReadingAmounts(it) }
    QdTimestamp(snapshot.collectedAt) {
        val stamp = snapshot.collectedAt.exactLocalTimeLabel().substringBefore('\n')
        Text(
            text = stringResource(Res.string.quota_updated_at, stamp),
            style = QdTheme.typography.caption,
            color = QdTheme.colors.textTertiary,
        )
    }
}
