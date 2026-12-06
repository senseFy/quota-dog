package saien.quotadog.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.Res
import quotadog.composeapp.generated.resources.quota_left_pct
import quotadog.composeapp.generated.resources.quota_used_pct
import saien.quotadog.AccountUiState
import saien.quotadog.AuthState
import saien.quotadog.CodexResetSummary
import saien.quotadog.EmailPrivacyMode
import saien.quotadog.UsageDisplayMode
import saien.quotadog.UsageWindow
import saien.quotadog.app.components.QdProgressBar
import saien.quotadog.app.components.QdTimestamp
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.expiryLabel
import saien.quotadog.hostsync.localSourceLabel
import saien.quotadog.isExpiringSoon
import saien.quotadog.projectedUsedRatio

/** A window with at least this much left reads as untouched: gray in compact rows, folded in Fold full. */
internal const val QUIET_REMAINING_RATIO = 0.9

internal val CompactActionSize = 24.dp
internal val CompactBarWidth = 96.dp
internal val CompactPercentWidth = 70.dp
internal val CompactResetWidth = 52.dp
internal val FoldToggleWidth = 40.dp
internal val LineIdentityWidth = 190.dp
internal val LineLabelWidth = 160.dp

@Composable
internal fun AccountEmailTitle(
    value: String,
    privacyMode: EmailPrivacyMode,
    style: TextStyle = QdTheme.typography.titleMedium,
    color: Color = QdTheme.colors.textPrimary,
) {
    val colors = QdTheme.colors
    if (privacyMode == EmailPrivacyMode.Visible || !value.canMaskEmail()) {
        Text(
            value,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }

    val fullStop = value.maskFullStop()
    Box(modifier = Modifier.clipToBounds()) {
        Text(
            value,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(QdTheme.shapes.xs)
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            fullStop to colors.surfaceMuted,
                            0.5f to colors.surfaceMuted,
                            (1f - fullStop) to colors.surfaceMuted,
                            1f to Color.Transparent,
                        ),
                    ),
                )
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            fullStop to colors.surface.copy(alpha = 0.22f),
                            0.5f to colors.surface.copy(alpha = 0.16f),
                            (1f - fullStop) to colors.surface.copy(alpha = 0.22f),
                            1f to Color.Transparent,
                        ),
                    ),
                ),
        )
    }
}

@Composable
internal fun UsageWindowRow(window: UsageWindow, displayMode: UsageDisplayMode, showProjectedUsage: Boolean) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val progress = window.displayRatio(displayMode)
    val progressFill = colors.quotaFill(window.riskRatio(displayMode))
    val pct = (progress * 100).toInt()
    val projectedPct = if (showProjectedUsage) {
        window.projectedUsedRatio()?.let { (it * 100).toInt() }
    } else {
        null
    }
    Column(verticalArrangement = Arrangement.spacedBy(QdTheme.spacing.xxs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                window.infoLabel(),
                style = typo.caption,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                QdTimestamp(window.resetsAt) {
                    Text(
                        window.remainingTime(),
                        style = typo.numeric,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    " · ",
                    style = typo.numeric,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        when (displayMode) {
                            UsageDisplayMode.Used -> Res.string.quota_used_pct
                            UsageDisplayMode.Remaining -> Res.string.quota_left_pct
                        },
                        pct,
                    ),
                    style = typo.numeric.copy(fontWeight = FontWeight.SemiBold),
                    color = progressFill,
                    maxLines = 1,
                )
                if (projectedPct != null) {
                    Text(
                        " est $projectedPct%",
                        style = typo.numeric,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        QdProgressBar(
            progress = progress.toFloat(),
            fill = progressFill,
        )
    }
}

/**
 * One line per window for the denser layouts: label, a short bar, the value, and the reset.
 * [labelWidth] fixes the label column so One line rows line up; otherwise it takes the slack.
 */
@Composable
internal fun CompactUsageWindowRow(
    window: UsageWindow,
    displayMode: UsageDisplayMode,
    showProjectedUsage: Boolean,
    label: String = window.infoLabel(),
    labelWidth: Dp? = null,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val progress = window.displayRatio(displayMode)
    val riskRatio = window.riskRatio(displayMode)
    val pct = (progress * 100).toInt()
    val projectedPct = if (showProjectedUsage) {
        window.projectedUsedRatio()?.let { (it * 100).toInt() }
    } else {
        null
    }
    val quiet = window.remainingRatio >= QUIET_REMAINING_RATIO
    Row(
        modifier = if (labelWidth == null) Modifier.fillMaxWidth() else Modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(QdTheme.spacing.md),
    ) {
        Row(
            modifier = if (labelWidth == null) Modifier.weight(1f) else Modifier.width(labelWidth),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = typo.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (projectedPct != null) {
                Text(
                    " est $projectedPct%",
                    style = typo.numeric,
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
        }
        QdProgressBar(
            progress = progress.toFloat(),
            modifier = Modifier.width(CompactBarWidth),
            fill = colors.quotaFill(riskRatio),
        )
        Text(
            stringResource(
                when (displayMode) {
                    UsageDisplayMode.Used -> Res.string.quota_used_pct
                    UsageDisplayMode.Remaining -> Res.string.quota_left_pct
                },
                pct,
            ),
            style = typo.numeric.copy(fontWeight = if (quiet) FontWeight.Medium else FontWeight.SemiBold),
            color = colors.quotaValue(riskRatio, quiet = quiet),
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(CompactPercentWidth),
        )
        QdTimestamp(window.resetsAt) {
            Text(
                if (window.resetsAt == null) "" else window.remainingTime(),
                style = typo.numeric,
                color = colors.textTertiary,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.width(CompactResetWidth),
            )
        }
    }
}

@Composable
internal fun CodexResetCreditsBlock(summary: CodexResetSummary) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val accent = if (summary.expiringSoon) colors.warning else colors.success
    Column(verticalArrangement = Arrangement.spacedBy(QdTheme.spacing.xxs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Reset",
                style = typo.caption,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (summary.credits.isEmpty()) summary.compactLabel() else summary.availabilityLabel(),
                style = typo.numeric.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                maxLines = 1,
            )
        }
        summary.credits.take(4).forEach { credit ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    credit.title ?: "Banked reset",
                    style = typo.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                QdTimestamp(credit.expiresAt) {
                    Text(
                        credit.expiryLabel(),
                        style = typo.numeric,
                        color = if (credit.isExpiringSoon()) colors.warning else colors.textTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
        val shown = minOf(4, summary.credits.size)
        val extra = summary.availableCount - shown
        if (extra > 0) {
            Text(
                "+$extra more",
                style = typo.caption,
                color = colors.textTertiary,
            )
        }
    }
}

// Indexed legacy accounts may still use their email as the key. New record IDs aren't user labels.
internal fun AccountUiState.displayEmail() = snapshot?.accountEmail?.takeIf(String::isNotBlank)
    ?: accountKey.accountId.takeIf { !accountKey.isPending && '@' in it }

internal fun AccountUiState.accountTitle(emailPrivacyMode: EmailPrivacyMode = EmailPrivacyMode.Visible): String {
    val email = displayEmail()
    val displayEmail = if (emailPrivacyMode == EmailPrivacyMode.Masked) email?.maskEmailPlain() else email
    return if (displayEmail == null) providerId.displayName else "${providerId.displayName} ($displayEmail)"
}

internal fun AccountUiState.accountSubtitle() = displayEmail()
    ?: accountKey.takeUnless { it.isPending || it.accountId == "default" }?.localSourceLabel()

internal fun AccountUiState.shouldShowAccount(): Boolean {
    return added ||
        (authState != AuthState.NotConfigured && authState != AuthState.Unknown) ||
        snapshot != null ||
        loginStart != null ||
        deviceLogin != null ||
        busy
}

internal fun AccountUiState.canRefreshUsage(): Boolean {
    return added && (authState == AuthState.LoggedIn || authState == AuthState.TokenExpired)
}

private fun String.canMaskEmail(): Boolean = contains("@") && length > 4

private fun String.maskFullStop(): Float {
    val last = lastIndex
    if (last <= 0) return 0.5f
    return (2f / last.toFloat()).coerceIn(0.08f, 0.45f)
}

internal fun String.maskEmailPlain(): String {
    if (!canMaskEmail()) return this
    return "${take(2)}...${takeLast(2)}"
}

private fun UsageWindow.displayRatio(mode: UsageDisplayMode): Double = when (mode) {
    UsageDisplayMode.Used -> usedRatio
    UsageDisplayMode.Remaining -> remainingRatio
}

private fun UsageWindow.riskRatio(mode: UsageDisplayMode): Double = when (mode) {
    UsageDisplayMode.Used -> usedRatio
    UsageDisplayMode.Remaining -> 1.0 - remainingRatio
}

private fun UsageWindow.remainingPercent(): Int = (remainingRatio * 100).toInt()

/** The window with the least left, and of those the one that resets first. */
internal fun List<UsageWindow>.tightestWindow(): UsageWindow? = minWithOrNull(
    compareBy<UsageWindow> { it.remainingPercent() }.thenBy { it.resetsAt ?: Instant.DISTANT_FUTURE },
)

internal fun List<UsageWindow>.allShareTightest(): Boolean =
    size > 1 && all { it.remainingPercent() == first().remainingPercent() }

/** Label of a folded account's only row; equal windows read as one. */
internal fun List<UsageWindow>.foldedLabel(tightest: UsageWindow): String =
    if (allShareTightest()) "All $size windows" else tightest.infoLabel()

internal fun AccountUiState.emptyStatusText(): String {
    val statusMessage = message?.takeIf { it.isNotBlank() }
    return when {
        statusMessage != null -> statusMessage
        deviceLogin != null && busy ->
            "Approve access in the browser, then return here."
        deviceLogin != null ->
            "xAI sign-in is waiting. Reopen the authorization page or sign in again."
        loginStart == null ->
            "No usage data yet - tap refresh to fetch the latest."
        busy ->
            "Authorization page opened - waiting for the automatic callback."
        else ->
            "Automatic callback not received. Use the manual fallback below."
    }
}

private fun UsageWindow.infoLabel(): String = when (id) {
    "primary", "five_hour" -> "Session"
    "secondary", "seven_day" -> "Weekly"
    "seven_day_sonnet" -> "Weekly Sonnet"
    "seven_day_opus" -> "Weekly Opus"
    "credits" -> "Credits"
    "plan-usage" -> "Included"
    "cursor-auto" -> "Auto"
    "cursor-api" -> "API"
    "on-demand" -> "On-demand"
    else -> label
}

internal fun UsageWindow.remainingTime(): String {
    val resetAtMillis = resetsAt?.toEpochMilliseconds() ?: return "-"
    val remainingMillis = (resetAtMillis - Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0)
    return remainingMillis.formatCompactDuration()
}

private fun Long.formatCompactDuration(): String {
    val totalMinutes = (this / 60_000).coerceAtLeast(0)
    if (totalMinutes < 60) return "${totalMinutes}m"
    val totalHours = totalMinutes / 60
    val minutes = totalMinutes % 60
    if (totalHours < 24) {
        return if (minutes == 0L) "${totalHours}h" else "${totalHours}h${minutes}m"
    }
    val days = totalHours / 24
    val hours = totalHours % 24
    return if (hours == 0L) "${days}d" else "${days}d${hours}h"
}
