package saien.quotadog.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.AccountKey
import saien.quotadog.AccountSortMode
import saien.quotadog.AppPreferences
import saien.quotadog.DashboardLayout
import saien.quotadog.EmailPrivacyMode
import saien.quotadog.ProviderId
import saien.quotadog.QuotaDogStore
import saien.quotadog.SettingsUsageSnapshotStore
import saien.quotadog.ThemeMode
import saien.quotadog.UsageDisplayMode
import saien.quotadog.app.components.QdBottomSheet
import saien.quotadog.app.components.QdConfirmDialog
import saien.quotadog.app.components.QdSettingsSheet
import saien.quotadog.app.components.QdSnackbarHost
import saien.quotadog.app.components.QdSnackbarTone
import saien.quotadog.app.components.labelRes
import saien.quotadog.app.components.rememberQdSnackbarController
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QuotaDogTheme
import saien.quotadog.app.theme.rememberSystemDarkTheme
import saien.quotadog.ampAuthFileHint
import saien.quotadog.ampCliImportAvailable
import saien.quotadog.antigravityAuthHint
import saien.quotadog.antigravityCliImportAvailable
import saien.quotadog.droidAuthFileHint
import saien.quotadog.droidCliImportAvailable
import saien.quotadog.grokAuthFileHint
import saien.quotadog.grokCliImportAvailable
import saien.quotadog.spentWindowResetAt
import kotlin.time.Duration.Companion.minutes

@Composable
fun App(
    preferences: AppPreferences = remember { AppPreferences() },
    store: QuotaDogStore? = null,
    // The desktop tray owns detection and refresh while the main window is hidden.
    manageBackgroundEffects: Boolean = true,
    versionLabel: String = "v1.0.0",
    platformSettings: (@Composable () -> Unit)? = null,
    // Pointer platforms show each account's refresh and menu only while it is hovered in the
    // denser layouts. Touch platforms keep them visible.
    revealActionsOnHover: Boolean = false,
    hostSyncContent: (@Composable (QuotaDogStore) -> Unit)? = null,
    syncEntry: SyncHeaderEntry? = null,
    syncPeers: List<DashboardPeer> = emptyList(),
    phoneDashboard: Boolean = false,
    usageSnapshotStore: SettingsUsageSnapshotStore = remember { SettingsUsageSnapshotStore() },
) {
    val activeStore = store ?: remember { QuotaDogStore(usageSnapshotStore = usageSnapshotStore) }
    val themeMode by preferences.themeMode.collectAsState()
    val systemDark = rememberSystemDarkTheme()
    val effectiveDark = when (themeMode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    QuotaDogTheme(darkTheme = effectiveDark) {
        ApplyPlatformSystemBars(darkAppearance = effectiveDark)
        if (manageBackgroundEffects) {
            QuotaDogBackgroundEffects(store = activeStore, preferences = preferences)
        }
        QuotaDogScreen(
            activeStore, preferences, versionLabel, platformSettings,
            revealActionsOnHover = revealActionsOnHover,
            hostSyncContent = hostSyncContent,
            syncEntry = syncEntry,
            syncPeers = syncPeers,
            phoneDashboard = phoneDashboard,
        )
    }
}

@Composable
fun QuotaDogBackgroundEffects(
    store: QuotaDogStore,
    preferences: AppPreferences,
) {
    val autoRefreshMinutes by preferences.autoRefreshMinutes.collectAsState()
    val state by store.state.collectAsState()
    val nextSpentReset = state.accounts.values
        .filter { it.canRefreshUsage() }
        .mapNotNull { it.spentWindowResetAt() }
        .minOrNull()

    LaunchedEffect(Unit) {
        store.startDetectAll()
    }

    LaunchedEffect(autoRefreshMinutes) {
        val minutes = autoRefreshMinutes
        if (minutes <= 0) return@LaunchedEffect
        val intervalMs = minutes * 60_000L
        while (true) {
            delay(intervalMs)
            store.startRefreshAll()
        }
    }

    LaunchedEffect(nextSpentReset) {
        val resetAt = nextSpentReset ?: return@LaunchedEffect
        delay(resetAt - Clock.System.now() + SPENT_RESET_REFRESH_GRACE)
        val now = Clock.System.now()
        store.state.value.accounts.values
            .filter { account ->
                val accountResetAt = account.spentWindowResetAt()
                account.canRefreshUsage() && !account.busy && accountResetAt != null && accountResetAt <= now
            }
            .forEach { store.startRefresh(it.accountKey) }
    }
}

/** Gives the provider time to roll a window over before the post-reset refresh. */
private val SPENT_RESET_REFRESH_GRACE = 1.minutes

@Composable
private fun QuotaDogScreen(
    store: QuotaDogStore,
    preferences: AppPreferences,
    versionLabel: String,
    platformSettings: (@Composable () -> Unit)?,
    revealActionsOnHover: Boolean,
    hostSyncContent: (@Composable (QuotaDogStore) -> Unit)?,
    syncEntry: SyncHeaderEntry?,
    syncPeers: List<DashboardPeer>,
    phoneDashboard: Boolean,
) {
    val state by store.state.collectAsState()
    val themeMode by preferences.themeMode.collectAsState()
    val autoRefreshMinutes by preferences.autoRefreshMinutes.collectAsState()
    val usageDisplayMode by preferences.usageDisplayMode.collectAsState()
    val showProjectedUsage by preferences.showProjectedUsage.collectAsState()
    val sinkExhaustedAccounts by preferences.sinkExhaustedAccounts.collectAsState()
    val emailPrivacyMode by preferences.emailPrivacyMode.collectAsState()
    val dashboardLayout by preferences.dashboardLayout.collectAsState()
    val accountSortMode by preferences.accountSortMode.collectAsState()
    val accountSortReversed by preferences.accountSortReversed.collectAsState()
    val accountManualOrder by preferences.accountManualOrder.collectAsState()
    val callbackInputs = remember { mutableStateMapOf<AccountKey, String>() }
    var showProviderPicker by remember { mutableStateOf(false) }
    var showGrokMethodPicker by remember { mutableStateOf(false) }
    var showAntigravityMethodPicker by remember { mutableStateOf(false) }
    var showDroidMethodPicker by remember { mutableStateOf(false) }
    var showAmpMethodPicker by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var manualReorderEditing by remember { mutableStateOf(false) }
    var selectedProvider by remember { mutableStateOf<ProviderId?>(null) }
    var pendingDelete by remember { mutableStateOf<AccountKey?>(null) }
    val snackbar = rememberQdSnackbarController()
    val scope = rememberCoroutineScope()

    val colors = QdTheme.colors
    val spacing = QdTheme.spacing

    val localAccounts = remember(state) { state.accounts.values.filter { it.shouldShowAccount() } }
    val history = remember(store) { DashboardReadingHistory() }
    val rows = remember(localAccounts, syncPeers, history) { dashboardAccounts(localAccounts, syncPeers, history = history) }
    var sessionOrder by remember { mutableStateOf(emptyList<DashboardKey>()) }
    val phoneNames = if (phoneDashboard) remember(preferences) { PhoneAccountNames(preferences) } else null
    val phoneTitles = phoneNames?.titles(rows, emailPrivacyMode)
    fun accountLabel(key: AccountKey) = phoneTitles?.get(DashboardKey.Local(key))?.let { "${key.providerId.displayName} · ${it.label}" }
        ?: state.accounts[key]?.accountTitle(emailPrivacyMode) ?: key.providerId.displayName
    val sortName: (DashboardAccount) -> String = {
        if (phoneTitles == null) it.sortName else "${it.provider.displayName} · ${phoneTitles.getValue(it.key).label}".lowercase()
    }
    val accounts = rows.inDashboardOrder(accountSortMode, accountManualOrder, sessionOrder, accountSortReversed, sortName)
    val availableProviders = accounts.map { it.provider }.distinct().sortedBy { it.ordinal }
    val refreshAll = rows.refreshAllTargets(retryStandalone = phoneDashboard)
    val refreshAllBusy = rows.any { it.busy }
    val refreshAllEnabled = refreshAll.isNotEmpty()
    val showRefreshAll = refreshAllEnabled || refreshAllBusy ||
        (phoneDashboard && rows.any { it.refreshTarget(retryStandalone = true) != null })

    LaunchedEffect(availableProviders) {
        if (selectedProvider != null && selectedProvider !in availableProviders) {
            selectedProvider = null
        }
    }

    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val safeTop = safeInsets.calculateTopPadding()
    val safeBottom = safeInsets.calculateBottomPadding()
    val refreshAllAction: () -> Unit = {
        refreshAll.forEach { target -> target.run { store.startRefresh(it.accountKey) } }
        val res = if (refreshAllBusy) Res.string.snackbar_refreshing_remaining else Res.string.snackbar_refreshing_all
        scope.launch { snackbar.show(text = getString(res), tone = QdSnackbarTone.Info) }
    }
    val selectSortMode = { mode: AccountSortMode ->
        if (mode == AccountSortMode.Manual && accountManualOrder.isEmpty() && sessionOrder.isEmpty()) {
            val displayed = accounts.map { it.key }
            sessionOrder = if (accountSortReversed) displayed.asReversed() else displayed
            preferences.setAccountManualOrder(sessionOrder.filterIsInstance<DashboardKey.Local>().map { it.key })
        }
        if (mode != accountSortMode) {
            preferences.setAccountSortMode(mode)
            scope.launch { snackbar.show(text = getString(sortChangeLabelRes(mode, accountSortReversed)), tone = QdSnackbarTone.Success) }
        }
        manualReorderEditing = mode == AccountSortMode.Manual
    }
    val selectSortReversed = { reversed: Boolean ->
        if (reversed != accountSortReversed) {
            preferences.setAccountSortReversed(reversed)
            scope.launch { snackbar.show(text = getString(sortChangeLabelRes(accountSortMode, reversed)), tone = QdSnackbarTone.Success) }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        val isDesktop = maxWidth >= 900.dp
        val activeProvider = selectedProvider?.takeIf { it in availableProviders }
        val contentMaxWidth = if (isDesktop) 1080.dp else maxWidth
        val horizontalPadding = if (isDesktop) spacing.xxl else spacing.lg

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = contentMaxWidth)
                .fillMaxSize()
                .padding(top = safeTop, bottom = safeBottom + if (isDesktop) 0.dp else 72.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding)
                .padding(top = if (isDesktop) spacing.xl else spacing.lg, bottom = if (isDesktop) spacing.xxxl else spacing.lg),
            verticalArrangement = Arrangement.spacedBy(if (isDesktop) spacing.lg else spacing.md),
        ) {
            DashboardHeader(
                isDesktop = isDesktop,
                phoneDashboard = phoneDashboard,
                showRefreshAll = showRefreshAll,
                refreshAllBusy = refreshAllBusy,
                refreshAllEnabled = refreshAllEnabled,
                onRefreshAll = refreshAllAction,
                onAddAccount = { showProviderPicker = true },
                sortMode = accountSortMode,
                sortReversed = accountSortReversed,
                showSort = accounts.isNotEmpty(),
                onSelectSort = selectSortMode,
                onSelectSortReversed = selectSortReversed,
                syncEntry = syncEntry,
                onOpenSettings = { showSettings = true },
            )

            if (accounts.isEmpty()) {
                AccountsEmptyState(
                    isDesktop = isDesktop,
                    pairedPhone = phoneDashboard && syncPeers.isNotEmpty(),
                    onConnectComputer = syncEntry?.takeIf { phoneDashboard && syncPeers.isEmpty() }?.onOpen,
                )
            } else {
                ProviderSwitcher(
                    accounts = accounts,
                    providers = availableProviders,
                    selected = activeProvider,
                    onSelect = { selectedProvider = it },
                )
                if (manualReorderEditing) {
                    ManualReorderBar(
                        hasRemote = accounts.any { it is DashboardAccount.Remote },
                        onDone = { manualReorderEditing = false },
                    )
                }
                val filteredAccounts = activeProvider?.let { selected ->
                    accounts.filter { it.provider == selected }
                } ?: accounts
                val visibleAccounts = if (manualReorderEditing || !sinkExhaustedAccounts) {
                    filteredAccounts
                } else {
                    filteredAccounts.sortedBy { it.exhausted }
                }
                val moveVisibleAccount = { key: DashboardKey, delta: Int ->
                    val reversed = preferences.accountSortReversed.value
                    val full = rows.inDashboardOrder(AccountSortMode.Manual, preferences.accountManualOrder.value, sessionOrder, reversed, sortName)
                    val moved = moveDashboardKey(full, activeProvider, key, delta)
                    sessionOrder = if (reversed) moved.asReversed() else moved
                    preferences.setAccountManualOrder(sessionOrder.filterIsInstance<DashboardKey.Local>().map { it.key })
                }
                AccountCards(
                    accounts = visibleAccounts,
                    isDesktop = isDesktop,
                    layout = if (phoneDashboard) DashboardLayout.Cards else dashboardLayout,
                    phoneTitles = phoneTitles,
                    onRename = { key, alias -> phoneNames?.rename(key, alias) },
                    revealActionsOnHover = revealActionsOnHover,
                    manualReorder = manualReorderEditing,
                    usageDisplayMode = usageDisplayMode,
                    showProjectedUsage = showProjectedUsage,
                    sinkExhaustedAccounts = sinkExhaustedAccounts,
                    emailPrivacyMode = emailPrivacyMode,
                    callbackInput = { callbackInputs[it].orEmpty() },
                    onCallbackChange = { accountKey, value -> callbackInputs[accountKey] = value },
                    onCompleteLogin = { accountKey -> store.startCompleteLogin(accountKey, callbackInputs[accountKey].orEmpty()) },
                    onReopenLogin = { accountKey -> store.startReopenLogin(accountKey) },
                    onSignInAgain = store::startSignInAgain,
                    onRefresh = { providerState ->
                        val label = accountLabel(providerState.accountKey)
                        store.startRefresh(providerState.accountKey)
                        scope.launch { snackbar.show(getString(Res.string.refreshing_account, label)) }
                    },
                    onRequestDelete = { accountKey -> pendingDelete = accountKey },
                    onMove = moveVisibleAccount,
                )
            }
        }

        if (!isDesktop) {
            AddAccountButton(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeBottom + spacing.xxl),
                onClick = { showProviderPicker = true },
            )
        }

        QdSnackbarHost(
            controller = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = safeBottom + if (isDesktop) spacing.xxl else 84.dp),
        )

        val openingBrowser = stringResource(Res.string.signin_opening, ProviderId.CODEX.displayName)
        QdBottomSheet(
            visible = showProviderPicker,
            onDismiss = { showProviderPicker = false },
        ) {
            ProviderPickerContent(
                onConnectComputer = syncEntry?.takeIf { phoneDashboard && syncPeers.isEmpty() }?.let { entry -> { showProviderPicker = false; entry.onOpen() } },
                onSelect = { provider ->
                    if (provider == ProviderId.GROK && grokCliImportAvailable()) {
                        showProviderPicker = false; showGrokMethodPicker = true
                    } else if (provider == ProviderId.ANTIGRAVITY && antigravityCliImportAvailable()) {
                        showProviderPicker = false; showAntigravityMethodPicker = true
                    } else if (provider == ProviderId.DROID && droidCliImportAvailable()) {
                        showProviderPicker = false; showDroidMethodPicker = true
                    } else if (provider == ProviderId.AMP && ampCliImportAvailable()) {
                        showProviderPicker = false; showAmpMethodPicker = true
                    } else {
                        showProviderPicker = false
                        store.startLogin(provider)
                        snackbar.show(
                            text = when (provider) {
                                ProviderId.CODEX -> openingBrowser
                                ProviderId.GROK -> "Opening xAI sign-in..."
                                ProviderId.DROID -> "Opening Factory sign-in..."
                                ProviderId.AMP -> "Opening Amp sign-in..."
                                ProviderId.CURSOR -> "Importing Cursor app or CLI credentials..."
                                ProviderId.ANTIGRAVITY -> "Opening Google sign-in for Antigravity..."
                                ProviderId.DEVIN -> "Importing Devin CLI credentials..."
                                else -> "Opening browser for ${provider.displayName}..."
                            },
                            tone = QdSnackbarTone.Info,
                        )
                    }
                },
            )
        }

        QdBottomSheet(visible = showGrokMethodPicker, onDismiss = { showGrokMethodPicker = false }) {
            AuthMethodPickerContent(
                title = "Add Grok",
                description = "Sign in with xAI, or import credentials from the Grok CLI on this computer.",
                oauthTitle = "Sign in with xAI",
                oauthSubtitle = "Same device-code login as Grok CLI and CLI Proxy API",
                importTitle = "Import from Grok CLI",
                importSubtitle = "Read credentials from ${grokAuthFileHint()}",
                onSelectOauth = {
                    showGrokMethodPicker = false
                    store.startGrokDeviceLogin()
                    snackbar.show(text = "Opening xAI sign-in...", tone = QdSnackbarTone.Info)
                },
                onSelectCliImport = {
                    showGrokMethodPicker = false
                    store.startImportGrok()
                    snackbar.show(text = "Importing Grok CLI credentials...", tone = QdSnackbarTone.Info)
                },
            )
        }

        QdBottomSheet(visible = showAntigravityMethodPicker, onDismiss = { showAntigravityMethodPicker = false }) {
            AuthMethodPickerContent(
                title = "Add Antigravity",
                description = "Sign in with Google, or import credentials from the Antigravity CLI on this Mac.",
                oauthTitle = "Sign in with Google",
                oauthSubtitle = "Browser OAuth sign-in for Antigravity quota windows",
                importTitle = "Import from Antigravity CLI",
                importSubtitle = "Read credentials from ${antigravityAuthHint()}",
                onSelectOauth = {
                    showAntigravityMethodPicker = false
                    store.startLogin(ProviderId.ANTIGRAVITY)
                    snackbar.show(text = "Opening Google sign-in for Antigravity...", tone = QdSnackbarTone.Info)
                },
                onSelectCliImport = {
                    showAntigravityMethodPicker = false
                    store.startImportAntigravity()
                    snackbar.show(text = "Importing Antigravity CLI credentials...", tone = QdSnackbarTone.Info)
                },
            )
        }

        QdBottomSheet(visible = showDroidMethodPicker, onDismiss = { showDroidMethodPicker = false }) {
            AuthMethodPickerContent(
                title = "Add Droid",
                description = "Sign in with Factory, or import credentials from the droid CLI on this computer.",
                oauthTitle = "Sign in with Factory",
                oauthSubtitle = "Same device-code login as the droid CLI",
                importTitle = "Import from droid CLI",
                importSubtitle = "Read credentials from ${droidAuthFileHint()}",
                onSelectOauth = {
                    showDroidMethodPicker = false
                    store.startDroidDeviceLogin()
                    snackbar.show(text = "Opening Factory sign-in...", tone = QdSnackbarTone.Info)
                },
                onSelectCliImport = {
                    showDroidMethodPicker = false
                    store.startImportDroid()
                    snackbar.show(text = "Importing droid CLI credentials...", tone = QdSnackbarTone.Info)
                },
            )
        }

        QdBottomSheet(visible = showAmpMethodPicker, onDismiss = { showAmpMethodPicker = false }) {
            AuthMethodPickerContent(
                title = "Add Amp",
                description = "Sign in with Amp, or import credentials from the Amp CLI on this computer.",
                oauthTitle = "Sign in with Amp",
                oauthSubtitle = "Same device-code login as `amp login --oauth`",
                importTitle = "Import from Amp CLI",
                importSubtitle = "Read credentials from ${ampAuthFileHint()}",
                onSelectOauth = {
                    showAmpMethodPicker = false
                    store.startAmpDeviceLogin()
                    snackbar.show(text = "Opening Amp sign-in...", tone = QdSnackbarTone.Info)
                },
                onSelectCliImport = {
                    showAmpMethodPicker = false
                    store.startImportAmp()
                    snackbar.show(text = "Importing Amp CLI credentials...", tone = QdSnackbarTone.Info)
                },
            )
        }

        QdSettingsSheet(
            visible = showSettings,
            themeMode = themeMode,
            onThemeChange = {
                preferences.setThemeMode(it)
                val themeRes = when (it) {
                    ThemeMode.System -> Res.string.settings_theme_system
                    ThemeMode.Light -> Res.string.settings_theme_light
                    ThemeMode.Dark -> Res.string.settings_theme_dark
                }
                scope.launch { snackbar.show(getString(Res.string.snackbar_theme_set, getString(themeRes))) }
            },
            dashboardLayout = dashboardLayout.takeUnless { phoneDashboard },
            onDashboardLayoutChange = {
                preferences.setDashboardLayout(it)
                scope.launch { snackbar.show(text = getString(Res.string.snackbar_layout_set, getString(it.labelRes())), tone = QdSnackbarTone.Success) }
            },
            usageDisplayMode = usageDisplayMode,
            onUsageDisplayModeChange = {
                preferences.setUsageDisplayMode(it)
                val modeRes = if (it == UsageDisplayMode.Used) Res.string.settings_used else Res.string.settings_remaining
                scope.launch { snackbar.show(text = getString(Res.string.snackbar_quota_display_set, getString(modeRes)), tone = QdSnackbarTone.Success) }
            },
            showProjectedUsage = showProjectedUsage,
            onShowProjectedUsageChange = {
                preferences.setShowProjectedUsage(it)
                scope.launch {
                    snackbar.show(
                        text = getString(if (it) Res.string.snackbar_estimate_on else Res.string.snackbar_estimate_off),
                        tone = QdSnackbarTone.Success,
                    )
                }
            },
            sinkExhaustedAccounts = sinkExhaustedAccounts,
            onSinkExhaustedAccountsChange = {
                preferences.setSinkExhaustedAccounts(it)
                scope.launch {
                    snackbar.show(
                        text = getString(if (it) Res.string.snackbar_spent_on else Res.string.snackbar_spent_off),
                        tone = QdSnackbarTone.Success,
                    )
                }
            },
            emailPrivacyMode = emailPrivacyMode,
            onEmailPrivacyModeChange = {
                preferences.setEmailPrivacyMode(it)
                scope.launch {
                    snackbar.show(
                        text = getString(if (it == EmailPrivacyMode.Masked) Res.string.snackbar_privacy_on else Res.string.snackbar_privacy_off),
                        tone = QdSnackbarTone.Success,
                    )
                }
            },
            autoRefreshMinutes = autoRefreshMinutes,
            onAutoRefreshChange = {
                preferences.setAutoRefreshMinutes(it)
                scope.launch {
                    val msg = if (it == 0) getString(Res.string.snackbar_auto_refresh_off) else getString(Res.string.snackbar_auto_refresh_every, it)
                    snackbar.show(text = msg, tone = QdSnackbarTone.Success)
                }
            },
            refreshAllBusy = refreshAllBusy,
            refreshAllEnabled = refreshAllEnabled,
            onRefreshAll = refreshAllAction,
            onDismiss = { showSettings = false },
            versionLabel = versionLabel,
            platformSettings = platformSettings,
            syncEntry = syncEntry?.let { entry -> entry.copy(onOpen = { showSettings = false; entry.onOpen() }) },
        )

        hostSyncContent?.invoke(store)

        val deleteLabel = pendingDelete?.let(::accountLabel).orEmpty()
        val removedMessage = stringResource(Res.string.account_removed, deleteLabel)
        QdConfirmDialog(
            visible = pendingDelete != null,
            title = stringResource(Res.string.remove_login_title),
            message = stringResource(Res.string.remove_login_message, deleteLabel),
            confirmLabel = stringResource(Res.string.remove),
            cancelLabel = stringResource(Res.string.cancel),
            destructive = true,
            onConfirm = {
                pendingDelete?.let {
                    phoneNames?.rename(DashboardKey.Local(it), "")
                    store.startDelete(it)
                    snackbar.show(removedMessage, tone = QdSnackbarTone.Success)
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
