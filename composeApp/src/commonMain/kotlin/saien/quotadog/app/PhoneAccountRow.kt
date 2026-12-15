package saien.quotadog.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.*
import saien.quotadog.app.components.*
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone
import saien.quotadog.hostsync.*
import kotlin.math.roundToInt

internal data class PhoneAccountTitle(val name: String, val email: String?, val alias: String?, val suffix: String? = null) {
    val label: String get() = if (suffix == null) name else "$name · $suffix"
}

/** Resolve names across the whole dashboard, before filtering, sorting or choosing an action. */
internal class PhoneAccountNames(private val prefs: AppPreferences) {
    private val aliases = mutableMapOf<DashboardKey, MutableState<String?>>()
    private fun entry(key: DashboardKey) = aliases.getOrPut(key) { mutableStateOf(prefs.phoneAlias(key.aliasScope())) }

    @Composable
    fun titles(rows: List<DashboardAccount>, privacy: EmailPrivacyMode): Map<DashboardKey, PhoneAccountTitle> {
        fun String.privateLabel() = if (privacy == EmailPrivacyMode.Masked) maskEmailPlain() else this
        val titles = rows.associate { row ->
            val alias = entry(row.key).value
            val account = (row as? DashboardAccount.Local)?.account
            val email = account?.phoneEmail()?.privateLabel()
            val remoteLabel = (row as? DashboardAccount.Remote)?.source?.card?.label?.takeIf { it.isNotBlank() }?.privateLabel()
            val name = alias?.privateLabel() ?: email ?: remoteLabel ?: when (row) {
                is DashboardAccount.Remote -> if (row.source.card.workspace) {
                    stringResource(Res.string.phone_shared_workspace)
                } else {
                    row.source.peer.label.takeIf { it.isNotBlank() } ?: stringResource(Res.string.phone_shared_account)
                }
                is DashboardAccount.Local -> when {
                    row.account.accountKey.isPending -> stringResource(Res.string.phone_sign_in)
                    else -> row.localObservation?.takeIf { it.providerId == ProviderId.AMP }?.phoneQuotaDisplay()
                        ?.workspaceOnlyName?.takeIf { it.isNotBlank() && '@' !in it }
                        ?: stringResource(Res.string.phone_account, row.key.shortCode().take(6))
                }
            }
            row.key to PhoneAccountTitle(name, email ?: remoteLabel, alias)
        }
        val distinct = titles.toMutableMap()
        for (group in rows.groupBy { it.provider to titles.getValue(it.key).name.lowercase() }.values) {
            if (group.size == 1) continue
            val codes = group.associate { it.key to it.key.shortCode() }
            val length = (4..64).first { n -> codes.values.distinctBy { it.take(n) }.size == group.size }
            for ((key, code) in codes) distinct[key] = titles.getValue(key).copy(suffix = "#${code.take(length)}")
        }
        return distinct
    }

    // A current reading can refine the stored email. A disk cache cannot override a newer login.
    private fun AccountUiState.phoneEmail() = snapshot?.takeUnless { it.stale }?.accountEmail?.takeIf(String::isNotBlank)
        ?: loginEmail?.takeIf(String::isNotBlank) ?: displayEmail()

    private fun DashboardKey.shortCode() = sha256(aliasScope().encodeToByteArray()).toHexString().uppercase()

    fun rename(key: DashboardKey, input: String) {
        prefs.setPhoneAlias(key.aliasScope(), input)
        entry(key).value = prefs.phoneAlias(key.aliasScope())
    }
}

private data class RowAlert(val message: String, val tone: QdTone)

/** Both phone apps use this card, including before pairing. Refresh never opens the detail sheet. */
@Composable
internal fun PhoneAccountRow(
    row: DashboardAccount, title: PhoneAccountTitle, mode: UsageDisplayMode, projected: Boolean,
    onRename: (String) -> Unit, onRefresh: (AccountUiState) -> Unit, modifier: Modifier = Modifier,
    now: Instant = Clock.System.now(), reorder: @Composable () -> Unit = {}, onRemove: (AccountKey) -> Unit,
    signIn: @Composable (AccountUiState) -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val local = row as? DashboardAccount.Local
    val peer = row.readingSource
    var open by remember(row.key) { mutableStateOf(false) }
    val target = row.refreshTarget(retryStandalone = true)
    val reading = remember(row) { row.phoneReading() }
    val refresh = { if (!row.busy) target?.run(onRefresh); Unit }
    val pendingLogin = local?.account?.accountKey?.isPending == true
    val sources = when (row) {
        is DashboardAccount.Local -> row.copies
        is DashboardAccount.Remote -> listOf(row.source)
    }

    val timeout = stringResource(Res.string.phone_refresh_unconfirmed)
    val unconfirmed = sources.any { it.card.ref in it.peer.unconfirmedRefs }
    val clockNote = when {
        peer?.uncertainOnly == true -> stringResource(Res.string.quota_clock_unverified)
        peer?.clockWarning == true || local?.localClockWarning == true || local?.copies.orEmpty().any { it.clockWarning } ->
            stringResource(Res.string.quota_clock_diff)
        else -> null
    }

    val primaryAlert: RowAlert? = when {
        local?.account?.authState == AuthState.RateLimited ->
            RowAlert(stringResource(Res.string.quota_problem_local_limited), QdTone.Warning)
        local?.account?.authState in setOf(AuthState.Unauthorized, AuthState.RequiresRelogin, AuthState.NotConfigured) ->
            RowAlert(stringResource(Res.string.quota_problem_local_signin), QdTone.Danger)
        local?.account?.authState == AuthState.Error ->
            RowAlert(
                stringResource(if (pendingLogin) Res.string.quota_problem_signin_failed else Res.string.quota_problem_local_failed),
                QdTone.Danger,
            )
        peer?.card?.status == SourceStatus.LoginRequired ->
            RowAlert(stringResource(Res.string.quota_problem_computer_signin), QdTone.Danger)
        peer?.card?.status == SourceStatus.RateLimited ->
            RowAlert(stringResource(Res.string.quota_problem_computer_limited), QdTone.Warning)
        peer?.card?.status == SourceStatus.Failed ->
            RowAlert(stringResource(Res.string.quota_problem_computer_failed), QdTone.Danger)
        unconfirmed ->
            RowAlert(timeout, QdTone.Warning)
        clockNote != null ->
            RowAlert(clockNote, QdTone.Warning)
        peer != null && peer.peer.offline ->
            RowAlert(stringResource(Res.string.computer_unavailable), QdTone.Warning)
        else -> null
    }

    val footerLine: String? = reading?.let { current ->
        val stamp = current.collected.shortTime(now)
        when {
            peer != null && peer.peer.offline -> "${peer.peer.label} · ${stringResource(Res.string.quota_cached_at, stamp)}"
            peer != null -> "${peer.peer.label} · $stamp"
            local?.localObservation?.stale == true -> stringResource(Res.string.quota_cached_at, stamp)
            else -> stringResource(Res.string.quota_updated_at, stamp)
        }
    }

    val viewOnlyRemote = peer != null && peer.card.access == Access.View && local == null
    val shape = QdTheme.shapes.md

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.backgroundElevated)
            .border(sizing.borderWidth, colors.border, shape),
    ) {
        val openLabel = stringResource(Res.string.phone_open_details, row.provider.displayName, title.label)
        Box(
            Modifier
                .matchParentSize()
                .semantics { contentDescription = openLabel }
                .clickable(role = Role.Button) { open = true },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                QdProviderAvatar(row.provider, size = sizing.avatarLg)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = row.provider.displayName,
                            style = QdTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        reading?.plan?.let { QdPlanLabel(it) }
                        if (viewOnlyRemote) {
                            QdBadge(text = stringResource(Res.string.quota_view_only), tone = QdTone.Neutral)
                        }
                    }
                    Text(
                        text = title.label,
                        style = QdTheme.typography.caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                reorder()
                if (target != null) {
                    val action = stringResource(Res.string.phone_refresh_action, target.phoneLabel(), row.provider.displayName, title.label)
                    QdRefreshIconButton(
                        busy = row.busy,
                        enabled = target.enabled,
                        tint = if (target.enabled) colors.textSecondary else colors.textTertiary,
                        onClick = refresh,
                        contentDescription = action,
                        diameter = 36.dp,
                        iconSize = sizing.iconMd,
                        activeTint = colors.primary,
                    )
                }
            }

            val amountFirst = reading != null && reading.amounts.isNotEmpty() && reading.windows.none { it.used != null || it.unlimited }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                when {
                    pendingLogin -> PhoneNote(stringResource(Res.string.quota_open_for_signin))
                    amountFirst -> PhoneAmount(reading.amounts.first())
                    reading == null -> PhoneNote(stringResource(Res.string.quota_waiting))
                    reading.summary.isEmpty() -> PhoneNote(stringResource(Res.string.quota_not_reported))
                    else -> reading.summary.forEach { window ->
                        PhoneQuotaMeter(window, mode, now, detail = false)
                    }
                }
                if (reading != null && reading.moreCritical > 0) {
                    Text(
                        text = stringResource(Res.string.quota_more_critical, reading.moreCritical),
                        style = QdTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.danger,
                    )
                }
            }

            if (primaryAlert != null) {
                QdBanner(message = primaryAlert.message, tone = primaryAlert.tone, compact = true, maxLines = 2)
            }
            if (footerLine != null) {
                Text(
                    text = footerLine,
                    style = QdTheme.typography.caption,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (open) {
        PhoneAccountDetailSheet(
            row = row,
            title = title,
            reading = reading,
            mode = mode,
            projected = projected,
            now = now,
            target = target,
            sources = sources,
            primaryAlert = primaryAlert,
            clockNote = clockNote,
            timeout = timeout,
            onRefresh = refresh,
            onRename = onRename,
            onRemove = { key -> open = false; onRemove(key) },
            onClose = { open = false },
            signIn = signIn,
        )
    }
}

@Composable
private fun PhoneAccountDetailSheet(
    row: DashboardAccount,
    title: PhoneAccountTitle,
    reading: PhoneReading?,
    mode: UsageDisplayMode,
    projected: Boolean,
    now: Instant,
    target: DashboardRefresh?,
    sources: List<RemoteSource>,
    primaryAlert: RowAlert?,
    clockNote: String?,
    timeout: String,
    onRefresh: () -> Unit,
    onRename: (String) -> Unit,
    onRemove: (AccountKey) -> Unit,
    onClose: () -> Unit,
    signIn: @Composable (AccountUiState) -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val local = row as? DashboardAccount.Local
    val peer = row.readingSource
    val pendingLogin = local?.account?.accountKey?.isPending == true

    var showRenameDialog by remember { mutableStateOf(false) }
    var showSourceDetails by remember { mutableStateOf(false) }

    val underlyingEmail = title.email?.takeUnless { it.equals(title.name, ignoreCase = true) }
    val overflowActions = buildList {
        if (!pendingLogin) {
            add(
                QdMenuAction(
                    label = stringResource(if (title.alias == null) Res.string.nickname_add else Res.string.nickname_edit),
                    icon = { tint, size -> QdPencilIcon(tint = tint, size = size) },
                    onClick = { showRenameDialog = true },
                ),
            )
        }
        if (sources.isNotEmpty()) {
            add(
                QdMenuAction(
                    label = stringResource(if (showSourceDetails) Res.string.quota_hide_source_details else Res.string.quota_source_details),
                    icon = { tint, size -> QdInfoIcon(tint = tint, size = size) },
                    onClick = { showSourceDetails = !showSourceDetails },
                ),
            )
        }
        if (local != null) {
            add(
                QdMenuAction(
                    label = stringResource(Res.string.remove_local_account),
                    destructive = true,
                    icon = { tint, size -> QdTrashIcon(tint = tint, size = size) },
                    onClick = { onRemove(local.account.accountKey) },
                ),
            )
        }
    }

    QdPhoneSheet(
        closeLabel = stringResource(Res.string.close_details),
        onClose = onClose,
        header = {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                QdProviderAvatar(row.provider, size = 28.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = row.provider.displayName,
                            style = QdTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        reading?.plan?.let { QdPlanLabel(it) }
                    }
                    val subtitle = listOfNotNull(title.label, underlyingEmail).joinToString(" · ")
                    Text(
                        text = subtitle,
                        style = QdTheme.typography.caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (target != null) {
                QdRefreshIconButton(
                    busy = row.busy,
                    enabled = target.enabled,
                    tint = if (target.enabled) colors.textSecondary else colors.textTertiary,
                    onClick = onRefresh,
                    contentDescription = target.phoneLabel(),
                    diameter = sizing.actionTouch,
                    iconSize = 17.dp,
                    activeTint = colors.primary,
                )
            }
            QdOverflowMenu(
                actions = overflowActions,
                contentDescription = stringResource(Res.string.more_actions),
                diameter = sizing.actionTouch,
                iconSize = 17.dp,
            )
        },
    ) {
        if (primaryAlert != null) {
            QdBanner(message = primaryAlert.message, tone = primaryAlert.tone, compact = true)
        }
        if (local != null) {
            signIn(local.account)
        }

        if (reading == null) {
            QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.md) {
                PhoneNote(stringResource(Res.string.quota_waiting))
            }
        } else {
            if (reading.windows.isNotEmpty() || reading.amounts.isEmpty()) {
                QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.md) {
                    if (reading.windows.isEmpty()) {
                        PhoneNote(stringResource(Res.string.quota_not_reported))
                    } else {
                        reading.windows.forEachIndexed { index, window ->
                            if (index > 0) QdDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                PhoneQuotaMeter(window, mode, now, hideReset = reading.commonReset != null, detail = true)
                                if (projected && clockNote == null) {
                                    reading.estimatedAtReset(window, now)?.let { est ->
                                        Text(
                                            text = stringResource(Res.string.quota_estimated_reset, (est * 100).roundToInt()),
                                            style = QdTheme.typography.caption,
                                            color = colors.textTertiary,
                                        )
                                    }
                                }
                            }
                        }
                        reading.commonReset?.let { reset ->
                            QdDivider()
                            QdFactRow(stringResource(Res.string.quota_all_windows_reset), reset.exactTime())
                        }
                    }
                }
            }

            if (reading.amounts.isNotEmpty()) {
                QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.md) {
                    reading.amounts.forEachIndexed { index, line ->
                        if (index > 0) QdDivider()
                        PhoneAmount(line)
                    }
                }
            }

            val origin = if (peer != null) {
                stringResource(Res.string.quota_synced_from, peer.peer.label)
            } else {
                stringResource(Res.string.quota_this_device)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = "$origin · ${stringResource(Res.string.quota_updated_at, reading.collected.exactTime())}",
                    style = QdTheme.typography.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.weight(1f),
                )
                if (peer?.card?.access == Access.View && target == null) {
                    QdBadge(text = stringResource(Res.string.quota_view_only), tone = QdTone.Neutral)
                }
            }
        }

        if (showSourceDetails) {
            QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.md) {
                Text(
                    text = stringResource(Res.string.quota_source_details),
                    style = QdTheme.typography.labelLarge,
                    color = colors.textPrimary,
                )
                if (local != null) {
                    val localStatus = stringResource(
                        when {
                            local.account.authState == AuthState.RateLimited -> Res.string.quota_status_rate_limited
                            target is DashboardRefresh.Here -> Res.string.quota_status_can_refresh
                            local.account.authState in setOf(
                                AuthState.Unauthorized,
                                AuthState.RequiresRelogin,
                                AuthState.TokenExpired,
                                AuthState.NotConfigured,
                            ) -> Res.string.quota_status_signin_needed
                            else -> Res.string.quota_status_unavailable
                        },
                    )
                    QdFactRow(stringResource(Res.string.quota_this_device), localStatus)
                }
                for (source in sources) {
                    val statusParts = buildList {
                        if (source.peer.connecting) add(stringResource(Res.string.sync_status_connecting))
                        if (source.peer.offline) add(stringResource(Res.string.quota_status_offline))
                        if (source.card.access == Access.View) add(stringResource(Res.string.quota_view_only))
                        else if (source.peer.online) add(stringResource(Res.string.quota_status_can_refresh))
                    }.joinToString(" · ")
                    QdFactRow(source.peer.label, statusParts)
                    source.problemRes()?.let { PhoneNote(stringResource(it)) }
                    if (source.card.ref in source.peer.unconfirmedRefs) PhoneNote(timeout)
                }
            }
        }
    }

    QdTextInputDialog(
        visible = showRenameDialog,
        title = stringResource(Res.string.nickname_dialog_title),
        description = stringResource(Res.string.nickname_dialog_hint),
        initialValue = title.alias.orEmpty(),
        label = stringResource(Res.string.nickname_label),
        placeholder = title.email ?: title.name,
        saveLabel = stringResource(Res.string.nickname_save),
        cancelLabel = stringResource(Res.string.cancel),
        clearLabel = stringResource(Res.string.clear),
        onSave = onRename,
        onDismiss = { showRenameDialog = false },
    )
}

@Composable
private fun DashboardRefresh.phoneLabel() = when (this) {
    is DashboardRefresh.Here -> stringResource(Res.string.phone_refresh_here)
    is DashboardRefresh.There -> source.peer.refreshLabel
}

private fun RemoteSource.problemRes() = when (card.status) {
    SourceStatus.Ready -> null
    SourceStatus.LoginRequired -> Res.string.quota_problem_computer_signin
    SourceStatus.RateLimited -> Res.string.quota_problem_computer_limited
    SourceStatus.Failed -> Res.string.quota_problem_computer_failed
}

private fun Instant.exactTime() = exactLocalTimeLabel().substringBefore('\n')
private fun Instant.shortTime(now: Instant): String {
    val stamp = exactTime()
    return if (stamp.take(10) == now.exactTime().take(10)) stamp.substring(11, 16) else stamp.take(16)
}

@Composable
private fun PhoneQuotaMeter(
    w: PhoneWindow,
    mode: UsageDisplayMode,
    now: Instant,
    hideReset: Boolean = false,
    detail: Boolean = false,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val used = w.used
    val value = used?.let { if (mode == UsageDisplayMode.Used) it else 1 - it }
    val amount = when {
        w.unlimited -> stringResource(Res.string.quota_unlimited)
        value == null -> stringResource(Res.string.quota_not_reported)
        else -> stringResource(
            if (mode == UsageDisplayMode.Used) Res.string.quota_used_pct else Res.string.quota_left_pct,
            (value * 100).roundToInt(),
        )
    }
    val resetShort = w.reset?.let { end ->
        val minutes = ((end - now).inWholeSeconds + 30) / 60
        when {
            end <= now -> stringResource(Res.string.quota_reset_due)
            minutes < 60 -> stringResource(Res.string.quota_reset_in_m, minutes.coerceAtLeast(1).toInt())
            minutes < 1440 -> stringResource(Res.string.quota_reset_in_h, ((minutes + 30) / 60).toInt())
            else -> stringResource(Res.string.quota_reset_in_d, ((minutes + 720) / 1440).toInt())
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = w.label,
                modifier = Modifier.weight(1f),
                style = QdTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = if (detail) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = amount,
                style = QdTheme.typography.numeric.copy(fontWeight = FontWeight.SemiBold),
                color = colors.quotaValue(used),
                textAlign = TextAlign.End,
                maxLines = 1,
            )
            if (!detail && !hideReset && resetShort != null) {
                Text(
                    text = "· $resetShort",
                    style = QdTheme.typography.caption,
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
        }
        if (value != null) {
            QdProgressBar(
                progress = value.toFloat(),
                modifier = Modifier.fillMaxWidth(),
                height = QdTheme.sizing.barRegular,
                fill = colors.quotaFill(used),
            )
        }
        if (detail && !hideReset) {
            w.reset?.let { resetTime ->
                QdTimestamp(resetTime) {
                    val exact = resetTime.exactTime()
                    val text = if (resetShort != null) "$resetShort · $exact" else exact
                    Text(
                        text = text,
                        style = QdTheme.typography.caption,
                        color = colors.textTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneAmount(line: String) {
    if (": " in line) QdFactRow(line.substringBefore(": "), line.substringAfter(": ")) else PhoneNote(line)
}

@Composable
private fun PhoneNote(text: String) = Text(text, style = QdTheme.typography.caption, color = QdTheme.colors.textSecondary)
