package saien.quotadog.hostsync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.AppPreferences
import saien.quotadog.AuthState
import saien.quotadog.QuotaDogStore
import saien.quotadog.SettingsUsageSnapshotStore
import saien.quotadog.app.App
import saien.quotadog.app.DashboardKey
import saien.quotadog.app.DashboardPeer
import saien.quotadog.app.SyncBadgeTone
import saien.quotadog.app.SyncHeaderEntry
import saien.quotadog.app.aliasScope
import saien.quotadog.app.components.*
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone

@Composable
fun PhoneDashboard(phone: PhoneSync?, onScan: () -> Unit, onOpenImage: () -> Unit, version: String, store: QuotaDogStore? = null) {
    val prefs = remember { AppPreferences() }
    val s = phone?.state?.collectAsState()?.value
    val pilot = hostSyncLabel != "QuotaDog"
    var showComputer by rememberSaveable { mutableStateOf(false) }
    val defaultComputer = stringResource(Res.string.my_computer)
    val computerName = s?.peerName?.takeIf { it.isNotBlank() } ?: defaultComputer
    val refresh = stringResource(Res.string.refresh_on_computer)

    val deviceName by prefs.syncDeviceName.collectAsState()
    val privacy by prefs.emailPrivacyMode.collectAsState()
    val phoneAliasesVersion by prefs.phoneAliasesVersion.collectAsState()
    LaunchedEffect(phone, deviceName, privacy, phoneAliasesVersion) {
        phone?.notifyMetadataChanged()
    }

    val peers = remember(phone, s, computerName, refresh) {
        if (phone == null || s?.paired != true) emptyList() else listOf(
            DashboardPeer(
                id = s.pairId ?: return@remember emptyList(),
                label = computerName,
                refreshLabel = refresh,
                online = s.online,
                connecting = s.connecting,
                cards = s.cards,
                busyRefs = s.busyRefs,
                unconfirmedRefs = s.unconfirmed.values.toSet(),
                matchFor = phone::matchFor,
                refresh = phone::refresh,
                clockConflict = s.clockConflict,
            ),
        )
    }

    val syncEntry = if (phone != null) {
        val tone = when {
            s == null || !s.paired || s.connecting -> SyncBadgeTone.Neutral
            s.note in setOf(PhoneNotice.Paused, PhoneNotice.TicketRejected, PhoneNotice.Revoked, PhoneNotice.UpdateRequired, PhoneNotice.ForgetFailed) ->
                SyncBadgeTone.Warning
            s.online -> SyncBadgeTone.Online
            else -> SyncBadgeTone.Offline
        }
        val statusText = when {
            s?.paired != true -> stringResource(Res.string.my_computer_hint)
            s.connecting -> "$computerName · ${stringResource(Res.string.sync_status_connecting)}"
            s.online -> "$computerName · ${stringResource(Res.string.computer_connected)}"
            else -> "$computerName · ${stringResource(Res.string.sync_status_offline)}"
        }
        SyncHeaderEntry(
            title = stringResource(Res.string.sync_devices),
            statusText = statusText,
            tone = tone,
            onOpen = { showComputer = true },
        )
    } else {
        null
    }

    App(
        store = store,
        preferences = prefs,
        versionLabel = if (pilot) "$hostSyncLabel host-sync build" else version,
        usageSnapshotStore = remember { SettingsUsageSnapshotStore(phoneDisplay = true) },
        phoneDashboard = true,
        syncPeers = peers,
        syncEntry = syncEntry,
        hostSyncContent = { activeStore ->
            LaunchedEffect(phone, activeStore) {
                phone?.bindStore(activeStore)
                phone?.bindSyncConfig(
                    unified = true,
                    deviceName = { prefs.syncDeviceName.value },
                    labelFor = { key, workspace ->
                        val alias = prefs.phoneAlias(DashboardKey.Local(key).aliasScope())
                        activeStore.state.value.accounts[key]?.let { account ->
                            shareLabelFor(account, workspace, prefs.emailPrivacyMode.value, alias)
                        }
                    },
                )
            }
            if (showComputer) {
                PhoneComputerSheet(s, phone, activeStore, onScan, onOpenImage) { showComputer = false }
            }
        },
    )
}

@Composable
internal fun PhoneComputerSheet(
    state: PhoneState?,
    phone: PhoneSync?,
    store: QuotaDogStore,
    onScan: () -> Unit,
    onOpenImage: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    var confirmForget by remember(state?.paired) { mutableStateOf(false) }
    var startedPairing by rememberSaveable(state?.paired) { mutableStateOf(false) }

    val defaultComputer = stringResource(Res.string.my_computer)
    val peerName = state?.peerName?.takeIf { it.isNotBlank() } ?: defaultComputer
    val headerTitle = stringResource(Res.string.sync_devices)

    QdPhoneSheet(
        closeLabel = stringResource(Res.string.close_computer_settings),
        onClose = {
            if (startedPairing && state?.paired != true) phone?.cancelPairing()
            onClose()
        },
        header = {
            Text(
                text = headerTitle,
                modifier = Modifier.weight(1f),
                style = QdTheme.typography.titleLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (phone != null && state?.paired == true) {
                QdOverflowMenu(
                    actions = listOf(
                        QdMenuAction(
                            label = stringResource(Res.string.forget_computer),
                            destructive = true,
                            icon = { tint, size -> QdTrashIcon(tint = tint, size = size) },
                            onClick = { confirmForget = true },
                        ),
                    ),
                    contentDescription = stringResource(Res.string.more_actions),
                    diameter = sizing.actionTouch,
                    iconSize = 17.dp,
                )
            }
        },
        overlay = {
            QdConfirmDialog(
                visible = confirmForget,
                title = stringResource(Res.string.forget_computer_title),
                message = stringResource(Res.string.forget_computer_hint),
                confirmLabel = stringResource(Res.string.remove_from_phone),
                cancelLabel = stringResource(Res.string.cancel),
                destructive = true,
                onConfirm = {
                    confirmForget = false
                    phone?.forget()
                },
                onDismiss = { confirmForget = false },
            )
        },
    ) {
        if (phone == null) {
            Text(
                text = stringResource(Res.string.pairing_unavailable),
                style = QdTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            return@QdPhoneSheet
        }

        if (state?.paired != true) {
            val digits = state?.digits
            if (digits != null) {
                QdSurfaceGroup(padding = PaddingValues(spacing.xl), spacedBy = spacing.md) {
                    Text(
                        text = stringResource(Res.string.pairing_compare),
                        style = QdTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clip(QdTheme.shapes.md)
                            .background(colors.primaryMuted)
                            .padding(horizontal = spacing.xxl, vertical = spacing.md),
                    ) {
                        val formatted = if (digits.length == 6) "${digits.substring(0, 3)} ${digits.substring(3)}" else digits
                        Text(
                            text = formatted,
                            style = QdTheme.typography.displayLarge.copy(
                                fontSize = 32.sp,
                                letterSpacing = 4.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.primary,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.pairing_compare_hint),
                        style = QdTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        QdButton(
                            text = stringResource(Res.string.cancel),
                            onClick = {
                                startedPairing = false
                                phone.cancelPairing()
                            },
                            variant = QdButtonVariant.Ghost,
                            size = QdButtonSize.Small,
                        )
                    }
                }
                return@QdPhoneSheet
            }

            val note = state?.note
            if (note != null && note != PhoneNotice.Connect) {
                val isError = note in setOf(
                    PhoneNotice.InvalidQr,
                    PhoneNotice.PairingFailed,
                    PhoneNotice.TicketRejected,
                    PhoneNotice.Revoked,
                    PhoneNotice.ForgetFailed,
                )
                QdBanner(
                    message = stringResource(note.resource()),
                    tone = if (isError) QdTone.Danger else QdTone.Warning,
                )
            }

            QdSurfaceGroup(padding = PaddingValues(spacing.xl), spacedBy = spacing.md) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(44.dp)
                        .clip(QdTheme.shapes.pill)
                        .background(colors.primaryMuted),
                    contentAlignment = Alignment.Center,
                ) {
                    QdLaptopIcon(tint = colors.primary, size = sizing.iconXl)
                }
                Text(
                    text = stringResource(Res.string.pairing_connect),
                    style = QdTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(Res.string.pairing_instructions),
                    style = QdTheme.typography.caption,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    QdButton(
                        text = stringResource(Res.string.scan_qr),
                        onClick = { startedPairing = true; onScan() },
                        modifier = Modifier.fillMaxWidth(),
                        leading = { QdQrCodeIcon(tint = colors.onPrimary, size = sizing.iconMd) },
                    )
                    QdButton(
                        text = stringResource(Res.string.open_qr_image),
                        onClick = { startedPairing = true; onOpenImage() },
                        modifier = Modifier.fillMaxWidth(),
                        variant = QdButtonVariant.Secondary,
                        leading = { QdImageIcon(tint = colors.textPrimary, size = sizing.iconMd) },
                    )
                }
            }
            return@QdPhoneSheet
        }

        // Paired State: Hero Status Card
        val dotTone = when {
            state.note in setOf(PhoneNotice.Paused, PhoneNotice.TicketRejected, PhoneNotice.Revoked, PhoneNotice.UpdateRequired, PhoneNotice.ForgetFailed) ->
                QdTone.Danger
            state.online -> QdTone.Success
            else -> QdTone.Neutral
        }
        val statusLabel = when {
            state.online -> stringResource(Res.string.computer_connected)
            else -> stringResource(state.note.resource())
        }
        val syncedSummary = when (state.cards.size) {
            0 -> stringResource(Res.string.no_shared_accounts)
            1 -> stringResource(Res.string.synced_account_single)
            else -> stringResource(Res.string.synced_accounts_count, state.cards.size)
        }

        QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.sm) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(QdTheme.shapes.sm)
                        .background(if (state.online) colors.primaryMuted else colors.surfaceMuted),
                    contentAlignment = Alignment.Center,
                ) {
                    QdLaptopIcon(
                        tint = if (state.online) colors.primary else colors.textTertiary,
                        size = sizing.iconLg,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    Text(
                        text = peerName,
                        style = QdTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        QdStatusDot(tone = dotTone)
                        Text(
                            text = statusLabel,
                            style = QdTheme.typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            QdDivider()
            Text(
                text = syncedSummary,
                style = QdTheme.typography.caption,
                color = colors.textSecondary,
            )
        }

        if (state.legacy) {
            QdBanner(message = stringResource(Res.string.update_for_sharing), tone = QdTone.Warning, compact = true)
        }

        val local by store.state.collectAsState()
        val hasLocalAccounts = remember(local) {
            local.accounts.values.any { it.added && !it.accountKey.isPending && it.authState == AuthState.LoggedIn }
        }
        val activeReverseAccess = when {
            state.policy.mode == ShareMode.Off -> Access.Off
            state.policy.access == Access.View -> Access.View
            else -> Access.Refresh
        }
        val showReverseSection = !state.legacy && (hasLocalAccounts || activeReverseAccess != Access.Off || state.grants.isNotEmpty() || state.workspaceGrants.isNotEmpty())
        if (showReverseSection) {
            QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.sm) {
                Text(
                    text = stringResource(Res.string.share_from_phone),
                    style = QdTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Hint(stringResource(Res.string.phone_grants_hint))
                QdSegmentedControl(
                    options = listOf(
                        stringResource(Res.string.sync_share_off) to Access.Off,
                        stringResource(Res.string.sync_perm_view) to Access.View,
                        stringResource(Res.string.sync_perm_refresh) to Access.Refresh,
                    ),
                    selected = activeReverseAccess,
                    onSelect = { next ->
                        val nextPolicy = if (next == Access.Off) {
                            SharePolicy(mode = ShareMode.Off, access = Access.Refresh)
                        } else {
                            SharePolicy(mode = ShareMode.All, access = next)
                        }
                        phone.updatePolicy(state.pairId, nextPolicy)
                    },
                )
            }
        }
    }
}

private fun PhoneNotice.resource() = when (this) {
    PhoneNotice.Connect -> Res.string.pairing_connect
    PhoneNotice.Suspended, PhoneNotice.Connecting -> Res.string.sync_status_connecting
    PhoneNotice.Paused -> Res.string.sharing_paused
    PhoneNotice.ForgetFailed -> Res.string.forget_failed
    PhoneNotice.Disconnected -> Res.string.computer_disconnected
    PhoneNotice.NetworkRequired -> Res.string.pairing_network_required
    PhoneNotice.InvalidQr -> Res.string.pairing_invalid_qr
    PhoneNotice.Verifying -> Res.string.pairing_verifying
    PhoneNotice.PairingFailed -> Res.string.pairing_failed
    PhoneNotice.TicketRejected -> Res.string.pairing_rejected
    PhoneNotice.UpdateRequired -> Res.string.update_to_resume
    PhoneNotice.LegacyConnected -> Res.string.update_for_more_accounts
    PhoneNotice.Compare -> Res.string.pairing_compare
    PhoneNotice.Connected -> Res.string.computer_connected
    PhoneNotice.Updated -> Res.string.computer_updated
    PhoneNotice.Denied -> Res.string.refresh_denied
    PhoneNotice.Busy -> Res.string.computer_busy
    PhoneNotice.Failed -> Res.string.computer_refresh_failed
    PhoneNotice.Revoked -> Res.string.pairing_revoked
    PhoneNotice.Unavailable -> Res.string.computer_unavailable
    PhoneNotice.PairingUnconfirmed -> Res.string.pairing_unconfirmed
    PhoneNotice.Refreshing -> Res.string.computer_refreshing
    PhoneNotice.RefreshUnconfirmed -> Res.string.phone_refresh_unconfirmed
}

@Composable internal fun Hint(text: String) {
    Text(text, style = QdTheme.typography.caption, color = QdTheme.colors.textSecondary)
}
