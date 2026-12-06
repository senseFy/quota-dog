package saien.quotadog.app.components

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.DashboardLayout
import saien.quotadog.EmailPrivacyMode
import saien.quotadog.ThemeMode
import saien.quotadog.UsageDisplayMode
import saien.quotadog.app.SyncBadgeTone
import saien.quotadog.app.SyncHeaderEntry
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone

/**
 * Full-height settings panel built on [QdModalSheet]. Stays bottom-anchored on phones and
 * switches to a centered modal on desktop windows.
 */
@Composable
fun QdSettingsSheet(
    visible: Boolean,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    dashboardLayout: DashboardLayout?,
    onDashboardLayoutChange: (DashboardLayout) -> Unit,
    usageDisplayMode: UsageDisplayMode,
    onUsageDisplayModeChange: (UsageDisplayMode) -> Unit,
    showProjectedUsage: Boolean,
    onShowProjectedUsageChange: (Boolean) -> Unit,
    sinkExhaustedAccounts: Boolean,
    onSinkExhaustedAccountsChange: (Boolean) -> Unit,
    emailPrivacyMode: EmailPrivacyMode,
    onEmailPrivacyModeChange: (EmailPrivacyMode) -> Unit,
    autoRefreshMinutes: Int,
    onAutoRefreshChange: (Int) -> Unit,
    refreshAllBusy: Boolean,
    refreshAllEnabled: Boolean,
    onRefreshAll: () -> Unit,
    onDismiss: () -> Unit,
    versionLabel: String,
    platformSettings: (@Composable () -> Unit)? = null,
    syncEntry: SyncHeaderEntry? = null,
) {
    val colors = QdTheme.colors

    QdModalSheet(
        visible = visible,
        title = stringResource(Res.string.settings),
        closeLabel = stringResource(Res.string.close_settings),
        onDismiss = onDismiss,
    ) {
        if (syncEntry != null) {
            QdNavigationRow(
                title = syncEntry.title ?: stringResource(Res.string.sync_devices),
                description = syncEntry.statusText ?: stringResource(Res.string.sync_devices_hint),
                leading = { QdDevicesIcon(tint = colors.primary, size = QdTheme.sizing.iconLg) },
                statusTone = when (syncEntry.tone) {
                    SyncBadgeTone.Online -> QdTone.Success
                    SyncBadgeTone.Warning -> QdTone.Warning
                    SyncBadgeTone.Offline -> QdTone.Neutral
                    SyncBadgeTone.Neutral -> null
                },
                onClick = syncEntry.onOpen,
            )
        }

        // Appearance.
        QdSettingsRow(
            title = stringResource(Res.string.settings_appearance),
            control = {
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.settings_theme_system) to ThemeMode.System,
                        stringResource(Res.string.settings_theme_light) to ThemeMode.Light,
                        stringResource(Res.string.settings_theme_dark) to ThemeMode.Dark,
                    ),
                    selected = themeMode,
                    onSelect = onThemeChange,
                )
            },
        )

        // Only desktop has multiple dashboard layouts.
        if (dashboardLayout != null) QdSettingsRow(
            title = stringResource(Res.string.settings_layout),
            description = stringResource(Res.string.settings_layout_desc),
            control = {
                QdSegmentedControl(
                    options = DashboardLayout.entries.map { it.localizedLabel() to it },
                    selected = dashboardLayout,
                    onSelect = onDashboardLayoutChange,
                )
            },
        )

        // Quota display.
        QdSettingsRow(
            title = stringResource(Res.string.settings_quota_display),
            description = stringResource(Res.string.settings_quota_display_desc),
            control = {
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.settings_used) to UsageDisplayMode.Used,
                        stringResource(Res.string.settings_remaining) to UsageDisplayMode.Remaining,
                    ),
                    selected = usageDisplayMode,
                    onSelect = onUsageDisplayModeChange,
                )
            },
        )

        // Usage estimate.
        QdSettingsRow(
            title = stringResource(Res.string.settings_usage_estimate),
            description = stringResource(Res.string.settings_usage_estimate_desc),
            control = {
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.settings_off) to false,
                        stringResource(Res.string.settings_on) to true,
                    ),
                    selected = showProjectedUsage,
                    onSelect = onShowProjectedUsageChange,
                )
            },
        )

        // Spent accounts.
        QdSettingsRow(
            title = stringResource(Res.string.settings_spent_accounts),
            description = stringResource(Res.string.settings_spent_accounts_desc),
            control = {
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.settings_off) to false,
                        stringResource(Res.string.settings_on) to true,
                    ),
                    selected = sinkExhaustedAccounts,
                    onSelect = onSinkExhaustedAccountsChange,
                )
            },
        )

        // Email privacy.
        QdSettingsRow(
            title = stringResource(Res.string.settings_email_privacy),
            description = stringResource(Res.string.settings_email_privacy_desc),
            control = {
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.settings_visible) to EmailPrivacyMode.Visible,
                        stringResource(Res.string.settings_masked) to EmailPrivacyMode.Masked,
                    ),
                    selected = emailPrivacyMode,
                    onSelect = onEmailPrivacyModeChange,
                )
            },
        )

        // Auto refresh.
        QdSettingsRow(
            title = stringResource(Res.string.settings_auto_refresh),
            description = stringResource(Res.string.settings_auto_refresh_desc),
            control = {
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.settings_off) to 0,
                        "5 m" to 5,
                        "15 m" to 15,
                        "30 m" to 30,
                        "1 h" to 60,
                    ),
                    selected = autoRefreshMinutes,
                    onSelect = onAutoRefreshChange,
                )
            },
        )

        // Manual refresh.
        QdSettingsRow(
            title = stringResource(Res.string.settings_refresh_now),
            trailing = {
                QdButton(
                    text = stringResource(if (refreshAllBusy) Res.string.settings_refreshing else Res.string.settings_refresh_all),
                    onClick = onRefreshAll,
                    variant = QdButtonVariant.Secondary,
                    size = QdButtonSize.Small,
                    enabled = refreshAllEnabled,
                    leading = {
                        QdRefreshIcon(tint = colors.textPrimary, size = QdTheme.sizing.iconSm)
                    },
                )
            },
        )

        platformSettings?.invoke()
        QdSettingsRow(
            title = stringResource(Res.string.settings_about),
            description = "QuotaDog $versionLabel",
        )
    }
}

/** Localized layout name shown in settings and confirmation messages. */
@Composable
fun DashboardLayout.localizedLabel(): String = stringResource(labelRes())

fun DashboardLayout.labelRes() = when (this) {
    DashboardLayout.Cards -> Res.string.settings_layout_cards
    DashboardLayout.Compact -> Res.string.settings_layout_compact
    DashboardLayout.FoldFull -> Res.string.settings_layout_fold_full
    DashboardLayout.OneLine -> Res.string.settings_layout_one_line
}

/** Fallback English name for non-composable callers. */
val DashboardLayout.label: String
    get() = when (this) {
        DashboardLayout.Cards -> "Cards"
        DashboardLayout.Compact -> "Compact"
        DashboardLayout.FoldFull -> "Fold full"
        DashboardLayout.OneLine -> "One line"
    }
