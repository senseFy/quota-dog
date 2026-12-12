package saien.quotadog.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.*
import saien.quotadog.AccountKey
import saien.quotadog.AccountUiState
import saien.quotadog.AuthState
import saien.quotadog.BrowserLoginStatus
import saien.quotadog.CodexResetSummary
import saien.quotadog.DashboardLayout
import saien.quotadog.EmailPrivacyMode
import saien.quotadog.ProviderId
import saien.quotadog.UsageDisplayMode
import saien.quotadog.UsageWindow
import saien.quotadog.app.components.QdBanner
import saien.quotadog.app.components.QdButton
import saien.quotadog.app.components.QdButtonSize
import saien.quotadog.app.components.QdButtonVariant
import saien.quotadog.app.components.QdCard
import saien.quotadog.app.components.QdChevronDownIcon
import saien.quotadog.app.components.QdChevronUpIcon
import saien.quotadog.app.components.QdDivider
import saien.quotadog.app.components.QdIconButton
import saien.quotadog.app.components.QdMenuAction
import saien.quotadog.app.components.QdOverflowMenu
import saien.quotadog.app.components.QdPlanLabel
import saien.quotadog.app.components.QdProviderAvatar
import saien.quotadog.app.components.QdRefreshIconButton
import saien.quotadog.app.components.QdTextField
import saien.quotadog.app.components.QdTrashIcon
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone
import saien.quotadog.codexResetSummary
import saien.quotadog.displayPlanLabel
import saien.quotadog.isQuotaExhausted

private const val EXHAUSTED_ACCOUNT_ALPHA = 0.5f

/** Below this width, One line rows show the tightest window on a second line. */
private val LineInlineMinWidth = 820.dp

@Composable
internal fun AccountCards(
    accounts: List<DashboardAccount>,
    isDesktop: Boolean,
    layout: DashboardLayout,
    phoneTitles: Map<DashboardKey, PhoneAccountTitle>?,
    onRename: (DashboardKey, String) -> Unit,
    revealActionsOnHover: Boolean,
    manualReorder: Boolean,
    usageDisplayMode: UsageDisplayMode,
    showProjectedUsage: Boolean,
    sinkExhaustedAccounts: Boolean,
    emailPrivacyMode: EmailPrivacyMode,
    callbackInput: (AccountKey) -> String,
    onCallbackChange: (AccountKey, String) -> Unit,
    onCompleteLogin: (AccountKey) -> Unit,
    onReopenLogin: (AccountKey) -> Unit,
    onSignInAgain: (AccountKey) -> Unit,
    onRefresh: (AccountUiState) -> Unit,
    onRequestDelete: (AccountKey) -> Unit,
    onMove: (DashboardKey, Int) -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    val dragState = rememberAccountReorderDragState()
    val visibleKeys = accounts.map { it.key }
    val expandedAccounts = remember { mutableStateMapOf<DashboardKey, Boolean>() }
    val itemSpacing = if (layout == DashboardLayout.OneLine) 1.dp else spacing.md
    val phoneClock = if (phoneTitles == null) null else produceState(Clock.System.now()) {
        while (true) { delay(60_000); value = Clock.System.now() }
    }

    @Composable
    fun cardAt(index: Int, row: DashboardAccount, inline: Boolean, modifier: Modifier) {
        val rowKey = row.key
        val reorder = if (manualReorder) {
            AccountReorderControls(
                canMoveUp = index > 0,
                canMoveDown = index < accounts.lastIndex,
                handleModifier = Modifier.accountDragHandle(
                    accountKey = rowKey,
                    dragState = dragState,
                    visibleKeys = visibleKeys,
                    itemSpacing = itemSpacing,
                    onMove = onMove,
                ),
                onMoveUp = { onMove(rowKey, -1) },
                onMoveDown = { onMove(rowKey, 1) },
            )
        } else {
            null
        }
        val cardModifier = if (manualReorder) {
            modifier
                .reportAccountReorderHeight(rowKey, dragState)
                .accountReorderVisual(rowKey, dragState)
        } else {
            modifier
        }
        if (phoneTitles != null && phoneClock != null) {
            PhoneAccountRow(
                row,
                phoneTitles.getValue(rowKey),
                usageDisplayMode,
                showProjectedUsage,
                { onRename(rowKey, it) },
                onRefresh,
                modifier = cardModifier.alpha(if (sinkExhaustedAccounts && row.exhausted) EXHAUSTED_ACCOUNT_ALPHA else 1f),
                now = phoneClock.value,
                reorder = { reorder?.let { AccountReorderButtons(it, compact = true) } },
                onRemove = onRequestDelete,
                signIn = { account ->
                    val key = account.accountKey
                    AccountSignInDetails(
                        account,
                        callbackInput(key),
                        { onCallbackChange(key, it) },
                        { onCompleteLogin(key) },
                        { onReopenLogin(key) },
                        { onSignInAgain(key) },
                    )
                },
            )
            return
        }
        if (row is DashboardAccount.Remote) {
            AccountSurface(layout, cardModifier) {
                RemoteSourceContent(row.source, usageDisplayMode, layout) {
                    reorder?.let { AccountReorderButtons(it, compact = layout != DashboardLayout.Cards) }
                }
            }
            return
        }
        val local = row as DashboardAccount.Local
        val providerState = local.account
        val accountKey = providerState.accountKey
        if (local.copies.isNotEmpty()) {
            AccountSurface(layout, cardModifier) {
                MergedAccountContent(
                    local,
                    usageDisplayMode,
                    layout,
                    showProjectedUsage,
                    onRefresh,
                    trailing = { reorder?.let { AccountReorderButtons(it, compact = layout != DashboardLayout.Cards) } },
                    localManagement = {
                        providerState.displayEmail()?.let { AccountEmailTitle(it, emailPrivacyMode) }
                        AccountSignInDetails(
                            providerState,
                            callbackInput(accountKey),
                            { onCallbackChange(accountKey, it) },
                            { onCompleteLogin(accountKey) },
                            { onReopenLogin(accountKey) },
                            { onSignInAgain(accountKey) },
                        )
                        QdButton(
                            text = stringResource(Res.string.remove_local_account),
                            onClick = { onRequestDelete(accountKey) },
                            variant = QdButtonVariant.Ghost,
                            size = QdButtonSize.Small,
                        )
                    },
                )
            }
            return
        }
        AccountCard(
            state = providerState,
            layout = layout,
            inline = inline,
            expanded = expandedAccounts[rowKey] == true,
            onToggleExpanded = { expandedAccounts[rowKey] = expandedAccounts[rowKey] != true },
            revealActionsOnHover = revealActionsOnHover,
            usageDisplayMode = usageDisplayMode,
            showProjectedUsage = showProjectedUsage,
            sinkExhaustedAccounts = sinkExhaustedAccounts,
            emailPrivacyMode = emailPrivacyMode,
            callbackInput = callbackInput(accountKey),
            onCallbackChange = { onCallbackChange(accountKey, it) },
            onCompleteLogin = { onCompleteLogin(accountKey) },
            onReopenLogin = { onReopenLogin(accountKey) },
            onSignInAgain = { onSignInAgain(accountKey) },
            onRefresh = { onRefresh(providerState) },
            onRequestDelete = { onRequestDelete(accountKey) },
            reorder = reorder,
            modifier = cardModifier,
        )
    }

    if (layout == DashboardLayout.OneLine) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val inline = maxWidth >= LineInlineMinWidth
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(QdTheme.shapes.md)
                    .background(colors.backgroundElevated)
                    .border(QdTheme.sizing.borderWidth, colors.border, QdTheme.shapes.md),
            ) {
                accounts.forEachIndexed { index, providerState ->
                    key(providerState.key) {
                        if (index > 0) QdDivider()
                        cardAt(index, providerState, inline, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        return
    }

    if (!isDesktop || manualReorder) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            accounts.forEachIndexed { index, providerState ->
                key(providerState.key) {
                    cardAt(index, providerState, false, Modifier.fillMaxWidth())
                }
            }
        }
        return
    }

    val spentStart = if (sinkExhaustedAccounts) {
        accounts.indexOfFirst { it.exhausted }
    } else {
        -1
    }
    val usableAccounts = if (spentStart < 0) accounts else accounts.subList(0, spentStart)
    val spentAccounts = if (spentStart < 0) emptyList() else accounts.subList(spentStart, accounts.size)

    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        listOf(0 to usableAccounts, usableAccounts.size to spentAccounts).forEach { (offset, group) ->
            if (group.isEmpty()) return@forEach
            if (layout == DashboardLayout.Cards) {
                group.chunked(2).forEachIndexed { rowIndex, rowAccounts ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        rowAccounts.forEachIndexed { columnIndex, providerState ->
                            key(providerState.key) {
                                cardAt(
                                    offset + rowIndex * 2 + columnIndex,
                                    providerState,
                                    false,
                                    Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                        if (rowAccounts.size == 1) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    for (column in 0..1) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            group.forEachIndexed { index, providerState ->
                                if (index % 2 == column) {
                                    key(providerState.key) {
                                        cardAt(offset + index, providerState, false, Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal data class AccountReorderControls(
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val handleModifier: Modifier,
    val onMoveUp: () -> Unit,
    val onMoveDown: () -> Unit,
)

internal fun foldableRowCount(layout: DashboardLayout, windows: List<UsageWindow>, hasResetSummary: Boolean): Int {
    val hidden = windows.size - 1 + if (hasResetSummary) 1 else 0
    val folds = when (layout) {
        DashboardLayout.FoldFull -> windows.all { it.remainingRatio >= QUIET_REMAINING_RATIO }
        DashboardLayout.OneLine -> true
        DashboardLayout.Cards, DashboardLayout.Compact -> false
    }
    return if (folds && hidden > 0) hidden else 0
}

internal fun Modifier.foldToggle(foldable: Boolean, folded: Boolean, onToggle: () -> Unit): Modifier =
    if (foldable) {
        pointerHoverIcon(PointerIcon.Hand).clickable(
            interactionSource = null,
            indication = null,
            onClickLabel = if (folded) "Show all windows" else "Hide windows",
            role = Role.Button,
            onClick = onToggle,
        )
    } else {
        this
    }

@Composable
private fun AccountCard(
    state: AccountUiState,
    layout: DashboardLayout,
    inline: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    revealActionsOnHover: Boolean,
    usageDisplayMode: UsageDisplayMode,
    showProjectedUsage: Boolean,
    sinkExhaustedAccounts: Boolean,
    emailPrivacyMode: EmailPrivacyMode,
    callbackInput: String,
    onCallbackChange: (String) -> Unit,
    onCompleteLogin: () -> Unit,
    onReopenLogin: () -> Unit,
    onSignInAgain: () -> Unit,
    onRefresh: () -> Unit,
    onRequestDelete: () -> Unit,
    reorder: AccountReorderControls? = null,
    modifier: Modifier = Modifier,
) {
    val spacing = QdTheme.spacing
    var menuExpanded by remember { mutableStateOf(false) }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }

    val windows = state.snapshot?.windows.orEmpty()
    val resetSummary = state.snapshot?.codexResetSummary()
    val hiddenCount = foldableRowCount(layout, windows, resetSummary != null)
    val foldable = hiddenCount > 0
    val folded = foldable && !expanded
    val actionsVisible = !revealActionsOnHover || hovered || focused || menuExpanded || state.busy

    val surfaceModifier = modifier
        .fillMaxWidth()
        .alpha(if (sinkExhaustedAccounts && state.isQuotaExhausted()) EXHAUSTED_ACCOUNT_ALPHA else 1f)
        .hoverable(hover)
        .onFocusChanged { focused = it.hasFocus }
        .focusGroup()
        .foldToggle(foldable, folded, onToggleExpanded)

    AccountSurface(layout, surfaceModifier) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            if (layout == DashboardLayout.Cards) {
                AccountCardHeader(
                    state = state,
                    emailPrivacyMode = emailPrivacyMode,
                    onMenuExpandedChange = { menuExpanded = it },
                    onRefresh = onRefresh,
                    onReopenLogin = onReopenLogin,
                    onRequestDelete = onRequestDelete,
                    reorder = reorder,
                )
                if (windows.isNotEmpty() || resetSummary != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        windows.forEach { UsageWindowRow(it, usageDisplayMode, showProjectedUsage) }
                        resetSummary?.let { CodexResetCreditsBlock(it) }
                    }
                } else {
                    EmptyUsage(state)
                }
            } else {
                val trailing: @Composable () -> Unit = {
                    AccountTrailingControls(
                        state = state,
                        fold = if (foldable) FoldToggleUi(folded, hiddenCount) else null,
                        reserveFoldSpace = layout == DashboardLayout.OneLine,
                        actionsVisible = actionsVisible,
                        onMenuExpandedChange = { menuExpanded = it },
                        onRefresh = onRefresh,
                        onReopenLogin = onReopenLogin,
                        onRequestDelete = onRequestDelete,
                        reorder = reorder,
                    )
                }
                if (inline) {
                    InlineLineAccount(
                        state = state,
                        windows = windows,
                        resetSummary = resetSummary,
                        folded = folded,
                        usageDisplayMode = usageDisplayMode,
                        showProjectedUsage = showProjectedUsage,
                        emailPrivacyMode = emailPrivacyMode,
                        trailing = trailing,
                    )
                } else {
                    AccountHeaderLine(state = state, emailPrivacyMode = emailPrivacyMode, trailing = trailing)
                    CompactWindows(
                        state = state,
                        showStatus = false,
                        windows = windows,
                        resetSummary = resetSummary,
                        folded = folded,
                        usageDisplayMode = usageDisplayMode,
                        showProjectedUsage = showProjectedUsage,
                    )
                }
            }
            AccountSignInDetails(
                state = state,
                callbackInput = callbackInput,
                onCallbackChange = onCallbackChange,
                onCompleteLogin = onCompleteLogin,
                onReopenLogin = onReopenLogin,
                onSignInAgain = onSignInAgain,
            )
        }
    }
}

@Composable
private fun AccountSurface(layout: DashboardLayout, modifier: Modifier, content: @Composable () -> Unit) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    when (layout) {
        DashboardLayout.Cards -> QdCard(
            modifier = modifier,
            padding = PaddingValues(spacing.md),
            background = colors.backgroundElevated,
            content = content,
        )
        DashboardLayout.Compact, DashboardLayout.FoldFull -> QdCard(
            modifier = modifier,
            padding = PaddingValues(horizontal = spacing.md, vertical = spacing.sm),
            background = colors.backgroundElevated,
            content = content,
        )
        DashboardLayout.OneLine -> Box(
            modifier = modifier
                .background(colors.backgroundElevated)
                .padding(horizontal = spacing.md, vertical = spacing.xs),
        ) {
            content()
        }
    }
}

@Composable
private fun AccountCardHeader(
    state: AccountUiState,
    emailPrivacyMode: EmailPrivacyMode,
    onMenuExpandedChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onReopenLogin: () -> Unit,
    onRequestDelete: () -> Unit,
    reorder: AccountReorderControls?,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        QdProviderAvatar(state.providerId, size = QdTheme.sizing.avatarMd)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    state.providerId.displayName,
                    style = typo.caption,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                state.snapshot?.displayPlanLabel()?.let { plan ->
                    QdPlanLabel(plan)
                }
            }
            AccountEmailTitle(state.accountSubtitle() ?: "Account email pending", emailPrivacyMode)
        }

        AccountActionButtons(
            state = state,
            diameter = QdTheme.sizing.actionRegular,
            iconSize = QdTheme.sizing.iconMd,
            onMenuExpandedChange = onMenuExpandedChange,
            onRefresh = onRefresh,
            onReopenLogin = onReopenLogin,
            onRequestDelete = onRequestDelete,
        )
        reorder?.let { AccountReorderButtons(it) }
    }
}

@Composable
internal fun AccountHeaderLine(
    state: AccountUiState,
    emailPrivacyMode: EmailPrivacyMode,
    identityWidth: Dp? = null,
    cells: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CompactActionSize),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        QdProviderAvatar(state.providerId, size = QdTheme.sizing.avatarSm)
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Row(
                modifier = if (identityWidth != null) Modifier.width(identityWidth) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    state.providerId.displayName,
                    style = typo.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                state.snapshot?.displayPlanLabel()?.let { plan ->
                    QdPlanLabel(plan)
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                AccountEmailTitle(
                    state.accountSubtitle() ?: "Account email pending",
                    emailPrivacyMode,
                    style = typo.bodyMedium,
                    color = colors.textTertiary,
                )
            }
        }
        cells?.invoke()
        trailing?.invoke()
    }
}

@Composable
private fun InlineLineAccount(
    state: AccountUiState,
    windows: List<UsageWindow>,
    resetSummary: CodexResetSummary?,
    folded: Boolean,
    usageDisplayMode: UsageDisplayMode,
    showProjectedUsage: Boolean,
    emailPrivacyMode: EmailPrivacyMode,
    trailing: @Composable () -> Unit,
) {
    val spacing = QdTheme.spacing
    val tightest = windows.tightestWindow()
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            AccountHeaderLine(
                state = state,
                emailPrivacyMode = emailPrivacyMode,
                identityWidth = LineIdentityWidth,
                cells = tightest?.let { window ->
                    {
                        CompactUsageWindowRow(
                            window = window,
                            displayMode = usageDisplayMode,
                            showProjectedUsage = showProjectedUsage,
                            label = windows.foldedLabel(window),
                            labelWidth = LineLabelWidth,
                        )
                    }
                },
            )
            if (windows.isEmpty() && resetSummary == null) {
                EmptyUsage(state)
            } else if (!folded) {
                val rest = if (tightest == null || windows.allShareTightest()) windows else windows - tightest
                if (rest.isNotEmpty() || resetSummary != null) {
                    val cellsWidth = LineLabelWidth + CompactBarWidth + CompactPercentWidth +
                        CompactResetWidth + spacing.md * 3
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.weight(1f))
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            rest.forEach { window ->
                                CompactUsageWindowRow(
                                    window = window,
                                    displayMode = usageDisplayMode,
                                    showProjectedUsage = showProjectedUsage,
                                    labelWidth = LineLabelWidth,
                                )
                            }
                            resetSummary?.let { summary ->
                                Box(modifier = Modifier.width(cellsWidth)) { CodexResetCreditsBlock(summary) }
                            }
                        }
                    }
                }
            }
        }
        trailing()
    }
}

@Composable
internal fun CompactWindows(
    state: AccountUiState,
    windows: List<UsageWindow>,
    resetSummary: CodexResetSummary?,
    folded: Boolean,
    usageDisplayMode: UsageDisplayMode,
    showProjectedUsage: Boolean,
    showStatus: Boolean = true,
) {
    if (windows.isEmpty() && resetSummary == null) {
        EmptyUsage(state, showStatus)
        return
    }
    val tightest = windows.tightestWindow()
    Column(verticalArrangement = Arrangement.spacedBy(QdTheme.spacing.xs)) {
        if (folded && tightest != null) {
            CompactUsageWindowRow(
                window = tightest,
                displayMode = usageDisplayMode,
                showProjectedUsage = showProjectedUsage,
                label = windows.foldedLabel(tightest),
            )
        } else {
            windows.forEach { CompactUsageWindowRow(it, usageDisplayMode, showProjectedUsage) }
            resetSummary?.let { CodexResetCreditsBlock(it) }
        }
    }
}

internal class FoldToggleUi(val folded: Boolean, val hiddenCount: Int)

@Composable
internal fun FoldIndicator(fold: FoldToggleUi?, reserveSpace: Boolean) {
    if (fold == null && !reserveSpace) return
    val colors = QdTheme.colors
    Row(
        modifier = if (reserveSpace) Modifier.width(FoldToggleWidth) else Modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(QdTheme.spacing.xxs, Alignment.End),
    ) {
        if (fold != null) {
            if (fold.folded) {
                Text("+${fold.hiddenCount}", style = QdTheme.typography.numeric, color = colors.textTertiary, maxLines = 1)
                QdChevronDownIcon(tint = colors.textTertiary, size = QdTheme.sizing.iconSm)
            } else {
                QdChevronUpIcon(tint = colors.textTertiary, size = QdTheme.sizing.iconSm)
            }
        }
    }
}

@Composable
private fun AccountTrailingControls(
    state: AccountUiState,
    fold: FoldToggleUi?,
    reserveFoldSpace: Boolean,
    actionsVisible: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onReopenLogin: () -> Unit,
    onRequestDelete: () -> Unit,
    reorder: AccountReorderControls?,
) {
    val spacing = QdTheme.spacing
    Row(
        modifier = Modifier.heightIn(min = CompactActionSize),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        if (reorder != null) {
            AccountReorderButtons(reorder, compact = true)
        } else {
            FoldIndicator(fold, reserveFoldSpace)
            Row(
                modifier = Modifier.alpha(if (actionsVisible) 1f else 0f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                AccountActionButtons(
                    state = state,
                    diameter = CompactActionSize,
                    iconSize = QdTheme.sizing.iconSm,
                    onMenuExpandedChange = onMenuExpandedChange,
                    onRefresh = onRefresh,
                    onReopenLogin = onReopenLogin,
                    onRequestDelete = onRequestDelete,
                )
            }
        }
    }
}

@Composable
private fun AccountActionButtons(
    state: AccountUiState,
    diameter: Dp,
    iconSize: Dp,
    onMenuExpandedChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onReopenLogin: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    QdRefreshIconButton(
        busy = state.busy,
        onClick = onRefresh,
        diameter = diameter,
        iconSize = iconSize,
    )
    val actions = buildList {
        if (state.loginStart != null || state.deviceLogin != null) {
            add(QdMenuAction(label = stringResource(Res.string.signin_open), onClick = onReopenLogin))
        }
        add(
            QdMenuAction(
                label = stringResource(Res.string.remove_local_account),
                destructive = true,
                icon = { tint, size -> QdTrashIcon(tint = tint, size = size) },
                onClick = onRequestDelete,
            ),
        )
    }
    QdOverflowMenu(
        actions = actions,
        contentDescription = stringResource(Res.string.more_actions),
        diameter = diameter,
        iconSize = iconSize,
        onExpandedChange = onMenuExpandedChange,
    )
}

@Composable
private fun AccountReorderButtons(reorder: AccountReorderControls, compact: Boolean = false) {
    val colors = QdTheme.colors
    val diameter = if (compact) CompactActionSize else QdTheme.sizing.actionRegular
    val iconSize = if (compact) QdTheme.sizing.iconSm else QdTheme.sizing.iconMd
    QdIconButton(
        onClick = reorder.onMoveUp,
        enabled = reorder.canMoveUp,
        diameter = diameter,
    ) {
        QdChevronUpIcon(
            tint = if (reorder.canMoveUp) colors.textSecondary else colors.textTertiary.copy(alpha = 0.35f),
            size = iconSize,
        )
    }
    QdIconButton(
        onClick = reorder.onMoveDown,
        enabled = reorder.canMoveDown,
        diameter = diameter,
    ) {
        QdChevronDownIcon(
            tint = if (reorder.canMoveDown) colors.textSecondary else colors.textTertiary.copy(alpha = 0.35f),
            size = iconSize,
        )
    }
    QdReorderHandle(modifier = reorder.handleModifier, size = if (compact) CompactActionSize else QdTheme.sizing.actionChrome)
}

@Composable
internal fun AccountSignInDetails(
    state: AccountUiState,
    callbackInput: String,
    onCallbackChange: (String) -> Unit,
    onCompleteLogin: () -> Unit,
    onReopenLogin: () -> Unit,
    onSignInAgain: () -> Unit,
) {
    val colors = QdTheme.colors
    val typo = QdTheme.typography
    val spacing = QdTheme.spacing

    state.deviceLogin?.let { device ->
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                stringResource(Res.string.signin_device_code, device.userCode),
                style = typo.titleMedium,
                color = colors.textPrimary,
            )
            Text(
                device.authorizationUrl,
                style = typo.caption,
                color = colors.textTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!state.busy) {
                QdButton(
                    text = stringResource(Res.string.signin_open),
                    onClick = onReopenLogin,
                    size = QdButtonSize.Small,
                )
            }
        }
    }

    state.loginStart?.let {
        if (!state.busy) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                QdTextField(
                    value = callbackInput,
                    onValueChange = onCallbackChange,
                    label = stringResource(Res.string.signin_callback_label),
                )
                QdButton(
                    text = stringResource(Res.string.signin_finish),
                    onClick = onCompleteLogin,
                    size = QdButtonSize.Small,
                )
            }
        }
    }

    AccountStatusRow(
        state = state,
        onReopenLogin = onReopenLogin,
        onSignInAgain = onSignInAgain,
    )
}

@Composable
private fun EmptyUsage(state: AccountUiState, showStatus: Boolean = false) {
    // The dashboard already renders the status with its action below the quota windows.
    // The compact tray has no action row, so it needs the status here instead.
    val status = state.accountStatus()
    if (status != null && !showStatus) return
    QdBanner(
        message = status?.message ?: stringResource(Res.string.quota_waiting),
        tone = QdTone.Neutral,
        showIcon = false,
    )
}

@Composable
private fun AccountStatusRow(
    state: AccountUiState,
    onReopenLogin: () -> Unit,
    onSignInAgain: () -> Unit,
) {
    val status = state.accountStatus() ?: return
    val action = status.action
    QdBanner(
        message = status.message,
        tone = status.tone,
        showIcon = true,
        action = if (action == null) null else {
            {
                val reopen = action == AccountStatusAction.ReopenLogin
                QdButton(
                    text = stringResource(if (reopen) Res.string.signin_open else Res.string.signin_again),
                    onClick = if (reopen) onReopenLogin else onSignInAgain,
                    variant = QdButtonVariant.Secondary,
                    size = QdButtonSize.Small,
                )
            }
        },
    )
}

@Composable
private fun AccountUiState.accountStatus(): AccountStatusUi? {
    val provider = providerId.displayName
    val step = browserLoginStatus
    val device = deviceLogin
    if (step != null) {
        val text = when (step) {
            BrowserLoginStatus.Starting -> stringResource(Res.string.signin_opening, provider)
            BrowserLoginStatus.Waiting -> stringResource(Res.string.signin_waiting)
            BrowserLoginStatus.BrowserUnavailable -> stringResource(Res.string.signin_browser_unavailable)
            BrowserLoginStatus.PasteCallback -> stringResource(Res.string.signin_paste_callback)
            BrowserLoginStatus.Verifying -> stringResource(Res.string.signin_verifying, provider)
            BrowserLoginStatus.TargetChanged -> stringResource(Res.string.signin_target_changed)
            BrowserLoginStatus.Failed -> if (loginStart != null) {
                stringResource(Res.string.signin_check_callback)
            } else {
                stringResource(Res.string.signin_failed, provider)
            }
        }
        val failed = step == BrowserLoginStatus.Failed || step == BrowserLoginStatus.TargetChanged
        val reopen = loginStart != null && (!busy || step == BrowserLoginStatus.BrowserUnavailable)
        return AccountStatusUi(
            message = text,
            tone = if (failed) QdTone.Danger else QdTone.Neutral,
            action = if (reopen) AccountStatusAction.ReopenLogin else null,
        )
    }
    // Other providers may supply instructions specific to their CLI or device-code flow.
    val detail = message?.takeUnless { providerId == ProviderId.CODEX }
    return when {
        device != null -> AccountStatusUi(
            message = detail ?: stringResource(Res.string.signin_approve, device.userCode),
            tone = QdTone.Neutral,
            action = AccountStatusAction.ReopenLogin,
        )
        busy -> AccountStatusUi(
            message = detail ?: stringResource(Res.string.refreshing_account, provider),
            tone = QdTone.Neutral,
        )
        authState == AuthState.NotConfigured || authState == AuthState.TokenExpired ||
            authState == AuthState.Unauthorized || authState == AuthState.RequiresRelogin -> AccountStatusUi(
                message = detail ?: stringResource(Res.string.signin_required, provider),
                tone = QdTone.Danger,
                action = AccountStatusAction.SignInAgain,
            )
        authState == AuthState.RateLimited -> AccountStatusUi(
            message = detail ?: stringResource(Res.string.account_rate_limited, provider),
            tone = QdTone.Warning,
        )
        authState == AuthState.Error -> AccountStatusUi(
            message = detail ?: stringResource(Res.string.account_refresh_failed, provider),
            tone = QdTone.Danger,
        )
        else -> null
    }
}

private data class AccountStatusUi(
    val message: String,
    val tone: QdTone,
    val action: AccountStatusAction? = null,
)

private enum class AccountStatusAction {
    ReopenLogin,
    SignInAgain,
}
