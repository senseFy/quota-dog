package saien.quotadog.hostsync

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.*
import saien.quotadog.app.DashboardPeer
import saien.quotadog.app.SyncBadgeTone
import saien.quotadog.app.SyncHeaderEntry
import saien.quotadog.app.components.*
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone
import java.nio.file.Files

private val macHostTls by lazy {
    val binary = Files.createTempFile("quotadog-host-sync", ".dylib").toFile()
    binary.deleteOnExit()
    checkNotNull(MacSyncKeychain::class.java.getResourceAsStream("/macos/libquotadog_host_tls.dylib")).use { input ->
        binary.outputStream().use(input::copyTo)
    }
    System.load(binary.absolutePath)
}

internal class MacHostSharing(
    val peers: List<DashboardPeer>,
    val syncEntry: SyncHeaderEntry,
    val overlay: @Composable () -> Unit,
)

internal fun PhoneGrant.displayName(index: Int, alias: String?, fallback: String): String =
    alias?.takeIf { it.isNotBlank() }
        ?: deviceName?.takeIf { it.isNotBlank() }
        ?: fallback

internal fun HostState.dashboardPeers(
    host: DesktopHost,
    preferences: AppPreferences,
    refreshLabel: String,
    fallbackForIndex: (Int) -> String,
): List<DashboardPeer> = phones.mapIndexed { index, phone ->
    val label = phone.displayName(index, preferences.peerAlias(phone.id), fallbackForIndex(index + 1))
    DashboardPeer(
        id = phone.id,
        label = label,
        refreshLabel = refreshLabel,
        online = enabled && online && phone.online,
        cards = phone.cards,
        busyRefs = phone.busyRefs,
        matchFor = { host.matchFor(phone.id, it) },
        refresh = { ref -> host.refreshPhone(phone.id, ref) },
        clockConflict = phone.clockConflict,
    )
}

/** The process keeps one host even when the main window closes. A Mac which never opted in does not open the keychain. */
@Composable
internal fun rememberMacHostSharing(store: QuotaDogStore, preferences: AppPreferences): MacHostSharing {
    val settings = remember { createPreferenceSettings() }
    val optIn = "host_sync_enabled_v1"
    var enabled by remember { mutableStateOf(settings.getBoolean(optIn, false)) }
    var load by remember { mutableStateOf(settings.hasKey(optIn)) }
    var issue by remember { mutableStateOf<String?>(null) }
    var showModal by remember { mutableStateOf(false) }
    var pendingInvite by remember { mutableStateOf(false) }

    val deviceName by preferences.syncDeviceName.collectAsState()
    val privacy by preferences.emailPrivacyMode.collectAsState()
    val aliasVersion by preferences.peerAliasesVersion.collectAsState()
    val keychainError = stringResource(Res.string.sync_keychain_error)
    val libraryError = stringResource(Res.string.sync_library_error)

    val host by produceState<DesktopHost?>(null, load, store) {
        value = null
        if (!load) return@produceState
        try {
            withContext(Dispatchers.IO) {
                macHostTls
                MacSyncKeychain.open().use { vault ->
                    val identity = vault.identity
                    HttpClient(Java) { followRedirects = false; install(WebSockets) { maxFrameSize = 65552 } }.use { client ->
                        DesktopHost(
                            client = client,
                            identity = identity,
                            vault = vault,
                            store = store,
                            onStoragePause = {
                                settings.putBoolean(optIn, false)
                                enabled = false
                                pendingInvite = false
                            },
                            unifiedPolicy = true,
                            deviceNameProvider = { preferences.syncDeviceName.value },
                            labelProvider = { key, workspace ->
                                store.state.value.accounts[key]?.let { account ->
                                    shareLabelFor(account, workspace, preferences.emailPrivacyMode.value)
                                }
                            },
                        ).use { active ->
                            value = active
                            awaitCancellation()
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            issue = keychainError
        } catch (_: LinkageError) {
            issue = libraryError
        }
        settings.putBoolean(optIn, false)
        enabled = false
        load = false
        pendingInvite = false
    }

    LaunchedEffect(host, enabled) {
        if (enabled) host?.enable() else host?.pause()
    }
    LaunchedEffect(host, deviceName, privacy) {
        host?.notifyMetadataChanged()
    }

    val state = host?.state?.collectAsState()?.value ?: HostState(enabled = enabled)

    LaunchedEffect(host, state.online, pendingInvite) {
        if (pendingInvite && host != null && state.online && state.qr == null && state.digits == null) {
            pendingInvite = false
            host?.invite()
        }
    }

    val refreshPhoneLabel = stringResource(Res.string.refresh_on_phone)
    val fallbackNames = List(state.phones.size) { i -> stringResource(Res.string.sync_phone_fallback, i + 1) }
    val peers = remember(host, state, aliasVersion, refreshPhoneLabel, fallbackNames) {
        host?.let {
            state.dashboardPeers(it, preferences, refreshPhoneLabel) { num -> fallbackNames[num - 1] }
        }.orEmpty()
    }

    val onlineCount = state.phones.count { state.enabled && state.online && it.online }
    val statusTone = when {
        issue != null || state.saveFailed -> SyncBadgeTone.Warning
        state.phones.isEmpty() -> SyncBadgeTone.Neutral
        !state.enabled || !state.online -> SyncBadgeTone.Offline
        onlineCount > 0 -> SyncBadgeTone.Online
        else -> SyncBadgeTone.Offline
    }
    val statusText = when {
        issue != null || state.saveFailed -> stringResource(Res.string.sync_status_paused)
        state.phones.isEmpty() -> null
        !state.enabled -> stringResource(Res.string.sync_status_paused)
        !state.online -> stringResource(Res.string.sync_status_connecting)
        onlineCount > 0 -> stringResource(Res.string.sync_status_online_count, onlineCount)
        else -> stringResource(Res.string.sync_status_devices_count, state.phones.size)
    }

    val startPairing: () -> Unit = {
        issue = null
        enabled = true
        settings.putBoolean(optIn, true)
        load = true
        if (host != null && state.online) host?.invite() else pendingInvite = true
    }
    val cancelPairing: () -> Unit = {
        pendingInvite = false
        host?.cancelInvite()
        if (state.phones.isEmpty()) {
            enabled = false
            settings.putBoolean(optIn, false)
        }
    }
    val toggleSync: () -> Unit = {
        if (issue != null) {
            issue = null
            enabled = true
            settings.putBoolean(optIn, true)
            load = true
        } else {
            val next = !enabled
            enabled = next
            settings.putBoolean(optIn, next)
            load = true
        }
    }

    val syncEntry = SyncHeaderEntry(
        title = stringResource(Res.string.sync_devices),
        statusText = statusText,
        tone = statusTone,
        onOpen = { showModal = true },
    )

    return MacHostSharing(peers = peers, syncEntry = syncEntry) {
        MacSyncModal(
            visible = showModal,
            state = state,
            store = store,
            preferences = preferences,
            host = host,
            issue = issue,
            pendingInvite = pendingInvite,
            onStartPairing = startPairing,
            onCancelPairing = cancelPairing,
            onToggleSync = toggleSync,
            onDismiss = {
                if (pendingInvite || state.qr != null || state.digits != null) cancelPairing()
                showModal = false
            },
        )
    }
}

@Composable
internal fun MacSyncModal(
    visible: Boolean,
    state: HostState,
    store: QuotaDogStore,
    preferences: AppPreferences,
    host: DesktopHost?,
    issue: String?,
    pendingInvite: Boolean,
    onStartPairing: () -> Unit,
    onCancelPairing: () -> Unit,
    onToggleSync: () -> Unit,
    onDismiss: () -> Unit,
) {
    var renameThisMac by remember { mutableStateOf(false) }
    var renamingPhone by remember { mutableStateOf<Pair<String, String>?>(null) }
    var removingPhone by remember { mutableStateOf<Pair<String, String>?>(null) }
    val thisDeviceName by preferences.syncDeviceName.collectAsState()

    val headerActionsList = buildList {
        add(
            QdMenuAction(
                label = stringResource(Res.string.sync_rename_this_device),
                icon = { tint, size -> QdPencilIcon(tint = tint, size = size) },
                onClick = { renameThisMac = true },
            ),
        )
        if (state.phones.isNotEmpty() && !state.saveFailed) {
            add(
                QdMenuAction(
                    label = stringResource(if (state.enabled) Res.string.sync_pause else Res.string.sync_resume),
                    icon = { tint, size ->
                        if (state.enabled) QdPauseIcon(tint = tint, size = size) else QdPlayIcon(tint = tint, size = size)
                    },
                    onClick = onToggleSync,
                ),
            )
        }
    }

    QdModalSheet(
        visible = visible,
        title = stringResource(Res.string.sync_devices),
        closeLabel = stringResource(Res.string.close_computer_settings),
        onDismiss = onDismiss,
        modifier = Modifier.testTag("host-sharing"),
        maxWidth = 460.dp,
        maxHeight = 640.dp,
        headerExtra = if (state.phones.isNotEmpty()) {
            {
                val pillTone = when {
                    state.saveFailed || issue != null -> QdTone.Danger
                    !state.enabled -> QdTone.Neutral
                    state.online -> QdTone.Success
                    else -> QdTone.Warning
                }
                val pillLabel = when {
                    state.saveFailed || issue != null -> stringResource(Res.string.sync_status_paused)
                    !state.enabled -> stringResource(Res.string.sync_status_paused)
                    state.online -> stringResource(Res.string.sync_status_connected)
                    else -> stringResource(Res.string.sync_status_connecting)
                }
                QdStatusPill(label = pillLabel, tone = pillTone)
            }
        } else {
            null
        },
        headerActions = {
            QdOverflowMenu(
                actions = headerActionsList,
                contentDescription = stringResource(Res.string.more_actions),
                diameter = QdTheme.sizing.actionChrome,
                iconSize = QdTheme.sizing.iconMd,
                chrome = true,
            )
        },
    ) {
        MacSyncPanelBody(
            state = state,
            store = store,
            preferences = preferences,
            host = host,
            issue = issue,
            pendingInvite = pendingInvite,
            onStartPairing = onStartPairing,
            onCancelPairing = onCancelPairing,
            onRetry = onToggleSync,
            onRenamePhone = { id, current -> renamingPhone = id to current },
            onRequestRemovePhone = { id, label -> removingPhone = id to label },
        )
    }

    QdTextInputDialog(
        visible = renameThisMac,
        title = stringResource(Res.string.sync_rename_this_device),
        description = stringResource(Res.string.sync_device_name_hint),
        initialValue = thisDeviceName,
        label = stringResource(Res.string.sync_device_name_label),
        placeholder = defaultDeviceName(),
        saveLabel = stringResource(Res.string.save),
        cancelLabel = stringResource(Res.string.cancel),
        clearLabel = stringResource(Res.string.clear),
        onSave = { preferences.setSyncDeviceName(it) },
        onDismiss = { renameThisMac = false },
    )

    renamingPhone?.let { (phoneId, currentName) ->
        QdTextInputDialog(
            visible = true,
            title = stringResource(Res.string.sync_rename_device),
            initialValue = preferences.peerAlias(phoneId).orEmpty(),
            label = stringResource(Res.string.sync_device_name_label),
            placeholder = currentName,
            saveLabel = stringResource(Res.string.save),
            cancelLabel = stringResource(Res.string.cancel),
            clearLabel = stringResource(Res.string.clear),
            onSave = { preferences.setPeerAlias(phoneId, it) },
            onDismiss = { renamingPhone = null },
        )
    }

    removingPhone?.let { (phoneId, label) ->
        QdConfirmDialog(
            visible = true,
            title = stringResource(Res.string.sync_remove_device_title, label),
            message = stringResource(Res.string.sync_remove_device_message),
            confirmLabel = stringResource(Res.string.sync_remove_device),
            cancelLabel = stringResource(Res.string.cancel),
            destructive = true,
            onConfirm = {
                host?.revoke(phoneId)
                removingPhone = null
            },
            onDismiss = { removingPhone = null },
        )
    }
}

@Composable
internal fun MacSyncPanelBody(
    state: HostState,
    store: QuotaDogStore,
    preferences: AppPreferences,
    host: DesktopHost?,
    issue: String?,
    pendingInvite: Boolean,
    onStartPairing: () -> Unit,
    onCancelPairing: () -> Unit,
    onRetry: () -> Unit,
    onRenamePhone: (String, String) -> Unit,
    onRequestRemovePhone: (String, String) -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val sizing = QdTheme.sizing
    val local by store.state.collectAsState()
    val privacy by preferences.emailPrivacyMode.collectAsState()
    val aliasVersion by preferences.peerAliasesVersion.collectAsState()
    val workspaceSuffix = stringResource(Res.string.sync_workspace_suffix)
    val items = remember(local, privacy, workspaceSuffix) {
        shareableItems(local.accounts.values, privacy, workspaceSuffix)
    }

    if (issue != null || state.saveFailed) {
        QdBanner(
            message = issue ?: stringResource(Res.string.sync_save_failed),
            tone = QdTone.Danger,
            action = {
                QdButton(
                    text = stringResource(if (state.saveFailed) Res.string.sync_retry_save else Res.string.sync_retry),
                    onClick = { if (state.saveFailed) host?.retrySave() else onRetry() },
                    variant = QdButtonVariant.Secondary,
                    size = QdButtonSize.Small,
                )
            },
        )
        if (state.saveFailed) return
    }

    if (pendingInvite || state.qr != null || state.digits != null) {
        MacPairingWizard(
            qr = state.qr,
            digits = state.digits,
            onApprove = { digits -> host?.approve(digits) },
            onCancel = onCancelPairing,
        )
        return
    }

    if (state.phones.isEmpty()) {
        QdSurfaceGroup(padding = PaddingValues(spacing.xl), spacedBy = spacing.md) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(44.dp)
                    .clip(QdTheme.shapes.pill)
                    .background(colors.primaryMuted),
                contentAlignment = Alignment.Center,
            ) {
                QdDevicesIcon(tint = colors.primary, size = sizing.iconXl)
            }
            Text(
                text = stringResource(Res.string.sync_empty_title),
                style = QdTheme.typography.titleLarge,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(Res.string.sync_empty_desc),
                style = QdTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            QdButton(
                text = stringResource(Res.string.sync_pair_phone),
                onClick = onStartPairing,
                modifier = Modifier.fillMaxWidth(),
                leading = { QdQrCodeIcon(tint = colors.onPrimary, size = sizing.iconSm) },
            )
        }
        return
    }

    // Section 1: Paired Devices
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        QdSectionHeader(
            title = stringResource(Res.string.sync_paired_devices),
            trailing = if (state.phones.size < MAX_PAIRED_PHONES) {
                {
                    QdButton(
                        text = stringResource(Res.string.sync_pair_another),
                        onClick = onStartPairing,
                        variant = QdButtonVariant.Secondary,
                        size = QdButtonSize.Small,
                        leading = { QdPlusIcon(tint = colors.textPrimary, size = sizing.iconSm) },
                    )
                }
            } else {
                null
            },
        )
        QdSurfaceGroup {
            state.phones.forEachIndexed { index, phone ->
                key(phone.id, aliasVersion) {
                    if (index > 0) QdDivider()
                    val fallback = stringResource(Res.string.sync_phone_fallback, index + 1)
                    val label = phone.displayName(index, preferences.peerAlias(phone.id), fallback)
                    val isOnline = state.enabled && state.online && phone.online

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = spacing.md, end = spacing.xs, top = spacing.sm, bottom = spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        QdSmartphoneIcon(
                            tint = if (isOnline) colors.primary else colors.textTertiary,
                            size = sizing.iconLg,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                        ) {
                            Text(
                                text = label,
                                style = QdTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = buildList {
                                add(
                                    stringResource(
                                        when {
                                            !state.enabled -> Res.string.sync_status_paused
                                            isOnline -> Res.string.sync_status_online
                                            else -> Res.string.sync_status_offline
                                        },
                                    ),
                                )
                                if (phone.cards.isNotEmpty()) {
                                    add(stringResource(Res.string.sync_phone_shared_count, phone.cards.size))
                                }
                                if (phone.legacy) {
                                    add(stringResource(Res.string.sync_legacy_phone_hint))
                                }
                            }.joinToString(" · ")
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                QdStatusDot(tone = if (isOnline) QdTone.Success else QdTone.Neutral)
                                Text(
                                    text = subtitle,
                                    style = QdTheme.typography.caption,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        QdOverflowMenu(
                            actions = listOf(
                                QdMenuAction(
                                    label = stringResource(Res.string.sync_rename_device),
                                    icon = { tint, size -> QdPencilIcon(tint = tint, size = size) },
                                    onClick = { onRenamePhone(phone.id, label) },
                                ),
                                QdMenuAction(
                                    label = stringResource(Res.string.sync_remove_device),
                                    destructive = true,
                                    icon = { tint, size -> QdTrashIcon(tint = tint, size = size) },
                                    onClick = { onRequestRemovePhone(phone.id, label) },
                                ),
                            ),
                            contentDescription = stringResource(Res.string.more_actions),
                            diameter = sizing.actionChrome,
                            iconSize = sizing.iconMd,
                        )
                    }
                }
            }
        }
    }

    // Section 2: Unified Sharing Policy
    val policy = state.policy
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        QdSectionHeader(title = stringResource(Res.string.sync_sharing_section))
        QdSurfaceGroup(padding = PaddingValues(spacing.md), spacedBy = spacing.md) {
            QdSegmentedControl(
                options = listOf(
                    stringResource(Res.string.sync_share_all) to ShareMode.All,
                    stringResource(Res.string.sync_share_selected) to ShareMode.Selected,
                    stringResource(Res.string.sync_share_off) to ShareMode.Off,
                ),
                selected = policy.mode,
                onSelect = { nextMode ->
                    if (nextMode == policy.mode) return@QdSegmentedControl
                    val nextPolicy = if (nextMode == ShareMode.Selected && policy.selectedAccounts.isEmpty() && policy.selectedWorkspaces.isEmpty()) {
                        policy.copy(
                            mode = nextMode,
                            selectedAccounts = items.filter { !it.workspace }.mapTo(mutableSetOf()) { it.key },
                            selectedWorkspaces = items.filter { it.workspace }.mapTo(mutableSetOf()) { it.key },
                        )
                    } else {
                        policy.copy(mode = nextMode)
                    }
                    host?.updatePolicy(nextPolicy)
                },
            )

            when (policy.mode) {
                ShareMode.All -> {
                    val count = items.size
                    Hint(
                        if (count > 0) stringResource(Res.string.sync_share_all_hint, count)
                        else stringResource(Res.string.sync_share_all_empty_hint),
                    )
                }
                ShareMode.Selected -> {
                    ShareableAccountChecklist(
                        items = items,
                        policy = policy,
                        onToggle = { key, workspace ->
                            val nextPolicy = if (workspace) {
                                val next = if (key in policy.selectedWorkspaces) policy.selectedWorkspaces - key else policy.selectedWorkspaces + key
                                policy.copy(selectedWorkspaces = next)
                            } else {
                                val next = if (key in policy.selectedAccounts) policy.selectedAccounts - key else policy.selectedAccounts + key
                                policy.copy(selectedAccounts = next)
                            }
                            host?.updatePolicy(nextPolicy)
                        },
                    )
                }
                ShareMode.Off -> Unit
            }

            if (policy.mode != ShareMode.Off) {
                QdDivider()
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = stringResource(Res.string.sync_permissions_label),
                        style = QdTheme.typography.labelLarge,
                        color = colors.textPrimary,
                    )
                    QdSegmentedControl(
                        options = listOf(
                            stringResource(Res.string.sync_perm_refresh) to Access.Refresh,
                            stringResource(Res.string.sync_perm_view) to Access.View,
                        ),
                        selected = if (policy.access == Access.View) Access.View else Access.Refresh,
                        onSelect = { access ->
                            if (access != policy.access) host?.updatePolicy(policy.copy(access = access))
                        },
                    )
                    Hint(
                        stringResource(
                            if (policy.access == Access.View) Res.string.sync_perm_view_hint else Res.string.sync_perm_refresh_hint,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun MacPairingWizard(
    qr: String?,
    digits: String?,
    onApprove: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing

    QdSurfaceGroup(padding = PaddingValues(spacing.xl), spacedBy = spacing.md) {
        if (digits != null) {
            Text(
                text = stringResource(Res.string.sync_wizard_code_title),
                style = QdTheme.typography.titleLarge,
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
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatPairingDigits(digits),
                    style = QdTheme.typography.displayLarge.copy(
                        fontSize = 32.sp,
                        letterSpacing = 4.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.primary,
                )
            }
            Text(
                text = stringResource(Res.string.sync_wizard_code_hint),
                style = QdTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                QdButton(
                    text = stringResource(Res.string.cancel),
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    variant = QdButtonVariant.Secondary,
                )
                QdButton(
                    text = stringResource(Res.string.sync_wizard_approve),
                    onClick = { onApprove(digits) },
                    modifier = Modifier.weight(1f),
                    variant = QdButtonVariant.Primary,
                )
            }
        } else {
            Text(
                text = stringResource(Res.string.sync_wizard_scan_title),
                style = QdTheme.typography.titleLarge,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(204.dp)
                    .clip(QdTheme.shapes.md)
                    .background(Color.White)
                    .border(QdTheme.sizing.borderWidth, colors.border, QdTheme.shapes.md)
                    .padding(spacing.md),
                contentAlignment = Alignment.Center,
            ) {
                if (qr != null) {
                    val matrix = remember(qr) { QRCodeWriter().encode(qr, BarcodeFormat.QR_CODE, 0, 0) }
                    Canvas(Modifier.fillMaxSize().testTag("pairing-qr")) {
                        val unit = (size.width / matrix.width).toInt().coerceAtLeast(1)
                        val inset = ((size.width - unit * matrix.width) / 2).toInt()
                        for (y in 0 until matrix.height) {
                            for (x in 0 until matrix.width) {
                                if (matrix[x, y]) {
                                    drawRect(
                                        Color.Black,
                                        Offset((inset + x * unit).toFloat(), (inset + y * unit).toFloat()),
                                        Size(unit.toFloat(), unit.toFloat()),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(Res.string.sync_status_connecting),
                        style = QdTheme.typography.caption,
                        color = Color.DarkGray,
                    )
                }
            }
            Text(
                text = stringResource(Res.string.sync_wizard_scan_hint),
                style = QdTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(Res.string.sync_wizard_qr_footer),
                style = QdTheme.typography.caption,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                QdButton(
                    text = stringResource(Res.string.cancel),
                    onClick = onCancel,
                    variant = QdButtonVariant.Ghost,
                    size = QdButtonSize.Small,
                )
            }
        }
    }
}

internal fun formatPairingDigits(digits: String): String =
    if (digits.length == 6) "${digits.substring(0, 3)} ${digits.substring(3)}" else digits
