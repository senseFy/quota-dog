package saien.quotadog.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.PropertiesSettings
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import saien.quotadog.AccountKey
import saien.quotadog.AccountUiState
import saien.quotadog.AppPreferences
import saien.quotadog.AuthState
import saien.quotadog.BrowserLoginStatus
import saien.quotadog.DashboardLayout
import saien.quotadog.EmailPrivacyMode
import saien.quotadog.ProviderId
import saien.quotadog.ProviderUsageSnapshot
import saien.quotadog.QuotaDogStore
import saien.quotadog.UsageDisplayMode
import saien.quotadog.UsageWindow
import saien.quotadog.app.theme.QuotaDogTheme
import saien.quotadog.hostsync.*
import java.util.Locale
import java.util.Properties
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SharedDashboardUiTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var priorLocale: Locale

    @Before fun setEnglishLocale() {
        priorLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
    }

    @After fun restoreLocale() {
        Locale.setDefault(priorLocale)
    }

    @Test
    fun signInAgainTargetsTheClickedCodexRowWhenEmailsMatch() {
        val keys = listOf("one", "two").map { AccountKey(ProviderId.CODEX, it) }
        val accounts = keys.map {
            AccountUiState(it, added = true, authState = AuthState.RequiresRelogin, loginEmail = "owner@example.test")
        }
        var selected: AccountKey? = null
        compose.setContent {
            QuotaDogTheme(darkTheme = true) {
                AccountCards(
                    accounts = dashboardAccounts(accounts, emptyList()),
                    isDesktop = true,
                    layout = DashboardLayout.OneLine,
                    phoneTitles = null,
                    onRename = { _, _ -> },
                    revealActionsOnHover = true,
                    manualReorder = false,
                    usageDisplayMode = UsageDisplayMode.Remaining,
                    showProjectedUsage = false,
                    sinkExhaustedAccounts = false,
                    emailPrivacyMode = EmailPrivacyMode.Visible,
                    callbackInput = { "" },
                    onCallbackChange = { _, _ -> },
                    onCompleteLogin = {},
                    onReopenLogin = {},
                    onSignInAgain = { selected = it },
                    onRefresh = {},
                    onRequestDelete = {},
                    onMove = { _, _ -> },
                )
            }
        }
        compose.onAllNodesWithText("Sign in again")[1].performClick()
        compose.runOnIdle { assertEquals(keys.last(), selected) }
    }

    @Test
    fun codexSignInActionsAndStaleLoginWarningUseChineseResources() {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val account = AccountUiState(
            accountKey = AccountKey(ProviderId.CODEX, "one"),
            authState = AuthState.RequiresRelogin,
            message = "Codex usage is unauthorized, please sign in again",
        )
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                Column {
                    val changed = account.copy(
                        authState = AuthState.Error,
                        browserLoginStatus = BrowserLoginStatus.TargetChanged,
                    )
                    AccountSignInDetails(account, "", {}, {}, {}, {})
                    AccountSignInDetails(changed, "", {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithText("重新登录").assertIsDisplayed()
        compose.onNodeWithText("请重新登录以刷新 Codex 用量。").assertIsDisplayed()
        compose.onNodeWithText("所选账号已变更或移除，请重新发起登录。").assertIsDisplayed()
    }

    @Test fun phoneCardShowsClearHierarchyAndTucksNicknameIntoOverflowMenu() {
        val email = "riley@example.test"
        val id = ProviderId.CODEX
        val snapshot = ProviderUsageSnapshot(id, AuthState.LoggedIn, emptyList(), Instant.fromEpochMilliseconds(100), accountEmail = email)
        val account = AccountUiState(AccountKey(id, "opaque-record"), added = true, authState = AuthState.LoggedIn, snapshot = snapshot)
        val row = dashboardAccounts(listOf(account), emptyList()).single()
        val privacy = mutableStateOf(EmailPrivacyMode.Visible)
        val names = PhoneAccountNames(AppPreferences(PropertiesSettings(Properties())))
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                val title = names.titles(listOf(row), privacy.value).getValue(row.key)
                PhoneAccountRow(row, title, UsageDisplayMode.Used, false, { names.rename(row.key, it) }, {}, onRemove = {}, signIn = {})
            }
        }
        compose.onNodeWithText("Codex").assertIsDisplayed()
        compose.onNodeWithText(email).assertIsDisplayed()
        compose.runOnIdle { privacy.value = EmailPrivacyMode.Masked }
        compose.onNodeWithText("ri...st").assertIsDisplayed()
        compose.onAllNodes(hasText(email, substring = true) or hasContentDescription(email, substring = true),
            useUnmergedTree = true).assertCountEquals(0)

        // Open details sheet: low-frequency nickname action must NOT be persistently displayed.
        compose.onNodeWithContentDescription("Open Codex details · ri...st").performClick()
        compose.onAllNodesWithText("Add nickname").assertCountEquals(0)
        compose.onAllNodesWithText("Remove account").assertCountEquals(0)

        // Open overflow menu -> Add nickname -> modal dialog -> Save.
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Add nickname").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Studio")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Studio · ri...st").assertExists()
        compose.onNodeWithContentDescription("Close details").performClick()
        compose.onNodeWithText("Studio").assertIsDisplayed()
    }

    @Test fun remotePhoneCardDisplaysSyncedReadableLabelAndRespectsPrivacyMode() {
        val ref = "abcd0123".repeat(4)
        val source = SharedSource(ref, ProviderId.CLAUDE_CODE, Access.Refresh, label = "work@acme.io")
        val reading = QuotaReading(ProviderId.CLAUDE_CODE, 1000,
            listOf(QuotaWindow(QuotaWindowKind.ClaudeFiveHour, 0.42, resetsAt = 9_000_000)), plan = QuotaPlan.Max)
        val peer = DashboardPeer("mac", "Studio MacBook Pro", "Refresh on computer", true, listOf(SharedCard(source, reading)), emptySet(), { null }, {})
        val row = dashboardAccounts(emptyList(), listOf(peer)).single()
        val privacy = mutableStateOf(EmailPrivacyMode.Visible)
        val names = PhoneAccountNames(AppPreferences(PropertiesSettings(Properties())))
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                val title = names.titles(listOf(row), privacy.value).getValue(row.key)
                PhoneAccountRow(row, title, UsageDisplayMode.Used, false, { names.rename(row.key, it) }, {}, onRemove = {}, signIn = {})
            }
        }
        compose.onNodeWithText("Claude Code").assertIsDisplayed()
        compose.onNodeWithText("Max").assertIsDisplayed()
        compose.onNodeWithText("work@acme.io").assertIsDisplayed()
        compose.onNodeWithText("42% used").assertIsDisplayed()
        compose.onAllNodesWithText("ABCD0123", substring = true).assertCountEquals(0)

        compose.runOnIdle { privacy.value = EmailPrivacyMode.Masked }
        compose.onNodeWithText("wo...io").assertIsDisplayed()
        compose.onAllNodes(hasText("work@acme.io", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun phoneReconnectKeepsReadingsAndDisabledControlsUntilTheNewGrantArrives() {
        val source = SharedSource("ab".repeat(16), ProviderId.CLAUDE_CODE, Access.Refresh, label = "Studio")
        val reading = QuotaReading(source.provider, 1_000, listOf(QuotaWindow(QuotaWindowKind.ClaudeFiveHour, .42)))
        val prefs = AppPreferences(PropertiesSettings(Properties())).apply { setUsageDisplayMode(UsageDisplayMode.Used) }
        val requests = mutableListOf<String>()
        val state = mutableStateOf(PhoneState(paired = true, note = PhoneNotice.Connecting))
        compose.setContent {
            val peer = DashboardPeer("mac", "Work Mac", "Refresh on computer", state.value.online,
                listOf(SharedCard(source, reading)), emptySet(), { null }, requests::add, connecting = state.value.connecting)
            Column(Modifier.width(390.dp)) {
                App(preferences = prefs, manageBackgroundEffects = false, phoneDashboard = true, syncPeers = listOf(peer))
            }
        }
        val all = compose.onNodeWithContentDescription("Refresh all")
        val row = compose.onNodeWithContentDescription("Refresh on computer · Claude Code · Studio")
        all.assertIsDisplayed().assertIsNotEnabled()
        row.assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("42% used").assertIsDisplayed()
        compose.onNodeWithText("Computer offline").assertDoesNotExist()
        compose.onNodeWithText("Cached", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Open Claude Code details · Studio").performClick()
        compose.onNodeWithContentDescription("Refresh on computer").assertIsNotEnabled()
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Source details").performClick()
        compose.onNodeWithText("Connecting…").assertExists()
        compose.onNodeWithContentDescription("Close details").performClick()

        compose.runOnIdle { state.value = PhoneState(paired = true, online = true, note = PhoneNotice.Connected) }
        row.assertIsEnabled().performClick()
        all.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(source.ref, source.ref), requests)
            state.value = PhoneState(paired = true, note = PhoneNotice.Unavailable)
        }
        row.assertDoesNotExist()
        all.assertDoesNotExist()
        compose.onNodeWithText("Computer offline").assertIsDisplayed()
        compose.onNodeWithText("Cached", substring = true).assertIsDisplayed()
        compose.onNodeWithText("42% used").assertIsDisplayed()
    }

    @Test fun matchingPhoneTitlesStayDistinctAfterMaskingAndReordering() {
        val provider = ProviderId.CODEX
        val first = AccountUiState(AccountKey(provider, "Aa"), added = true, authState = AuthState.Error, loginEmail = "alex@one.com")
        val second = first.copy(accountKey = AccountKey(provider, "BB"), loginEmail = "alice@two.com")
        val accounts = mutableStateOf(listOf(first, second))
        val privacy = mutableStateOf(EmailPrivacyMode.Visible)
        val names = PhoneAccountNames(AppPreferences(PropertiesSettings(Properties())))
        val refreshed = mutableListOf<AccountKey>()
        compose.setContent {
            val rows = dashboardAccounts(accounts.value, emptyList())
            val titles = names.titles(rows, privacy.value)
            QuotaDogTheme(darkTheme = false) {
                Column(Modifier.width(300.dp)) {
                    rows.forEach { row -> key(row.key) {
                        PhoneAccountRow(row, titles.getValue(row.key), UsageDisplayMode.Used, false, { names.rename(row.key, it) },
                            { refreshed += it.accountKey }, onRemove = {}, signIn = {})
                    } }
                }
            }
        }
        compose.onNodeWithContentDescription("Open Codex details · alex@one.com").assertExists()
        compose.runOnIdle { accounts.value = listOf(first, second.copy(loginEmail = first.loginEmail)) }
        fun actions(email: String) = compose.onAllNodes(hasContentDescription("Refresh on this device · Codex · $email · #", substring = true))
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
        val same = actions("alex@one.com")
        assertEquals(2, same.size)
        assertNotEquals(same[0], same[1])
        compose.onNodeWithContentDescription(same.first()).performClick()
        compose.runOnIdle { accounts.value = listOf(second, first); privacy.value = EmailPrivacyMode.Masked }
        val masked = actions("al...om")
        assertEquals(same.reversed().map { it.substringAfterLast('#') }, masked.map { it.substringAfterLast('#') })
        compose.onNodeWithContentDescription(masked.first()).performClick()
        compose.runOnIdle { assertEquals(listOf(first.accountKey, second.accountKey), refreshed) }
        for (email in listOf(first.loginEmail!!, second.loginEmail!!)) {
            compose.onAllNodes(hasText(email, substring = true) or hasContentDescription(email, substring = true),
                useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test fun receivedCardShowsReadableLabelActionAmountsAndStates() {
        val ref = "abcd0123".repeat(4)
        val grants = SharedSource(ref, ProviderId.DEVIN, Access.Refresh, label = "dev@team.io")
        val observation = QuotaReading(ProviderId.DEVIN, 1000,
            listOf(QuotaWindow(QuotaWindowKind.DevinDaily, 0.25, resetsAt = 2000)), QuotaDetails.Devin(2.50))
        val value = mutableStateOf(SharedCard(grants, observation))
        val online = mutableStateOf(true)
        val mode = mutableStateOf(UsageDisplayMode.Used)
        val requests = mutableListOf<String>()
        compose.setContent {
            val card = value.value
            val peer = DashboardPeer("computer", "Work Mac", "Refresh on computer", online.value, listOf(card),
                emptySet(), { null }, { requests += it })
            QuotaDogTheme(darkTheme = true) {
                Column(Modifier.width(360.dp)) { RemoteSourceContent(RemoteSource(peer, card), mode.value, DashboardLayout.Compact) }
            }
        }
        listOf("Daily quota", "25% used", "Extra balance · USD 2.50", "dev@team.io").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithText("Synced from Work Mac", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Refresh on computer").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ref), requests)
            online.value = false
            mode.value = UsageDisplayMode.Remaining
            value.value = SharedCard(grants.copy(access = Access.View, status = SourceStatus.LoginRequired), observation)
        }
        listOf("75% left", "View only", "Sign-in needed on computer").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onNodeWithText("Offline · Work Mac").assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Refresh on computer")).assertCountEquals(0)

        compose.runOnIdle { value.value = SharedCard(grants, null) }
        compose.onNodeWithText("Waiting for first reading").assertIsDisplayed()

        val uncertain = observation.copy(windows = listOf(QuotaWindow(QuotaWindowKind.DevinWeekly, 0.9)))
        compose.runOnIdle { value.value = SharedCard(grants, observation, uncertain) }
        compose.onNodeWithText("Device clocks differ", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Daily quota").assertIsDisplayed()
        compose.onAllNodesWithText("Weekly quota").assertCountEquals(0)

        compose.runOnIdle { value.value = SharedCard(grants, null, uncertain) }
        compose.onNodeWithText("Unverified source time").assertIsDisplayed()
        compose.onNodeWithText("Weekly quota").assertIsDisplayed()
    }

    @Test fun mergedFaceShowsOneObservationAndTucksSourceDetailsIntoOverflowMenu() {
        val provider = ProviderId.CODEX
        val key = AccountKey(provider, "local-codex")
        val first = ProviderUsageSnapshot(provider, AuthState.LoggedIn,
            listOf(UsageWindow("primary", "Local quota", 0.5, null)), Instant.fromEpochMilliseconds(100),
            accountEmail = "me@work.io", loginTag = "generation", quotaIdentity = "verified-local-principal-and-scope")
        val account = mutableStateOf(AccountUiState(key, added = true, authState = AuthState.LoggedIn, snapshot = first))
        val source = SharedSource("abcd1234", provider, Access.View, match = "proof", label = "me@work.io")
        val value = QuotaReading(provider, 200, listOf(QuotaWindow(QuotaWindowKind.CodexSecondary, 0.25)), QuotaDetails.Codex(2, 1))
        val shared = mutableStateOf(SharedCard(source, value))
        val calls = mutableListOf<String>()
        compose.setContent {
            val history = remember { DashboardReadingHistory() }
            val peer = DashboardPeer("mac", "Studio Mac", "Refresh on computer", true, listOf(shared.value), emptySet(),
                { "proof" }, { calls += "remote:$it" })
            val row = dashboardAccounts(listOf(account.value), listOf(peer), 1000, history).single() as DashboardAccount.Local
            QuotaDogTheme(darkTheme = false) {
                Column(Modifier.width(360.dp)) {
                    MergedAccountContent(row, UsageDisplayMode.Used, DashboardLayout.Cards, false, { calls += "local:${it.accountKey.accountId}" })
                }
            }
        }
        listOf("me@work.io", "25% used", "Resets available: 2").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onAllNodesWithText("50% used").assertCountEquals(0)
        compose.onAllNodesWithText("Source details").assertCountEquals(0)

        compose.onNodeWithContentDescription("Refresh on this device").performClick()
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Source details").performClick()
        compose.onNodeWithText("50% used").assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Refresh on computer")).assertCountEquals(0)
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Hide source details").performClick()
        compose.onAllNodesWithText("50% used").assertCountEquals(0)

        compose.runOnIdle {
            assertEquals(listOf("local:local-codex"), calls)
            account.value = account.value.copy(authState = AuthState.RequiresRelogin, snapshot = first.copy(collectedAt = Instant.fromEpochMilliseconds(300)))
            shared.value = SharedCard(source.copy(access = Access.Refresh), value)
        }
        compose.onNodeWithContentDescription("Refresh on computer").performClick()
        compose.runOnIdle {
            assertEquals(listOf("local:local-codex", "remote:abcd1234"), calls)
            account.value = account.value.copy(authState = AuthState.RateLimited)
            shared.value = shared.value.copy(uncertain = value.copy(collectedAt = 600_000))
        }
        compose.onNodeWithText("Device clocks differ", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Rate limited locally", substring = true).assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Refresh on computer")).assertCountEquals(0)
    }

    @Test fun unifiedShareChecklistTogglesAccountsAndWorkspacesCleanly() {
        val source = AccountKey(ProviderId.AMP, "local")
        val snapshot = ProviderUsageSnapshot(ProviderId.AMP, AuthState.LoggedIn, emptyList(), Instant.fromEpochMilliseconds(100))
        val items = listOf(
            ShareableItem(source, ProviderId.AMP, false, "Amp", "alice@amp.dev", snapshot),
            ShareableItem(source, ProviderId.AMP, true, "Amp · Workspace", "Acme Team", snapshot),
        )
        val policy = mutableStateOf(SharePolicy(mode = ShareMode.Selected, access = Access.Refresh, selectedAccounts = setOf(source)))
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                Column(Modifier.width(360.dp)) {
                    ShareableAccountChecklist(items, policy.value) { key, workspace ->
                        val p = policy.value
                        policy.value = if (workspace) {
                            p.copy(selectedWorkspaces = if (key in p.selectedWorkspaces) p.selectedWorkspaces - key else p.selectedWorkspaces + key)
                        } else {
                            p.copy(selectedAccounts = if (key in p.selectedAccounts) p.selectedAccounts - key else p.selectedAccounts + key)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("alice@amp.dev").assertIsDisplayed()
        compose.onNodeWithText("Acme Team").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(setOf(source), policy.value.selectedAccounts)
            assertEquals(setOf(source), policy.value.selectedWorkspaces)
        }
        compose.onNodeWithText("alice@amp.dev").performClick()
        compose.runOnIdle {
            assertEquals(emptySet(), policy.value.selectedAccounts)
            assertEquals(setOf(source), policy.value.selectedWorkspaces)
        }
    }

    @Test fun desktopSyncPanelShowsMinimalistUnifiedPolicyAcrossMultiplePhones() {
        val prefs = AppPreferences(PropertiesSettings(Properties()))
        val store = QuotaDogStore()
        val state = mutableStateOf(
            HostState(
                enabled = true,
                online = true,
                phones = listOf(
                    PhoneGrant("p1", emptyMap(), emptyMap(), emptyList(), online = true, legacy = false, busyRefs = emptySet(), clockConflict = false, deviceName = "iPhone 16 Pro"),
                    PhoneGrant("p2", emptyMap(), emptyMap(), emptyList(), online = false, legacy = false, busyRefs = emptySet(), clockConflict = false, deviceName = "Pixel 9"),
                ),
                policy = SharePolicy(mode = ShareMode.All, access = Access.Refresh),
            ),
        )
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                Column(Modifier.width(420.dp)) {
                    MacSyncPanelBody(
                        state = state.value,
                        store = store,
                        preferences = prefs,
                        host = null,
                        issue = null,
                        pendingInvite = false,
                        onStartPairing = {},
                        onCancelPairing = {},
                        onRetry = {},
                        onRenamePhone = { _, _ -> },
                        onRequestRemovePhone = { _, _ -> },
                    )
                }
            }
        }
        // Both paired phones display readable names, and there is only ONE unified sharing section.
        compose.onNodeWithText("iPhone 16 Pro").assertIsDisplayed()
        compose.onNodeWithText("Pixel 9").assertIsDisplayed()
        compose.onAllNodesWithText("Shared from this Mac").assertCountEquals(1)
        compose.onAllNodesWithText("All accounts").assertCountEquals(1)
        compose.onAllNodesWithText("Allow refresh").assertCountEquals(1)
        compose.onAllNodesWithText("View only").assertCountEquals(1)

        // Switching to pairing digits shows focused verification UI with spaced digits.
        compose.runOnIdle { state.value = state.value.copy(digits = "482910") }
        compose.onNodeWithText("482 910").assertIsDisplayed()
        compose.onNodeWithText("Approve & connect").assertIsDisplayed()
    }
}
