package saien.quotadog.hostsync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import quotadog.composeapp.generated.resources.Res
import quotadog.composeapp.generated.resources.sync_share_selected_empty
import saien.quotadog.AccountKey
import saien.quotadog.AccountUiState
import saien.quotadog.AuthState
import saien.quotadog.EmailPrivacyMode
import saien.quotadog.ProviderId
import saien.quotadog.ProviderUsageSnapshot
import saien.quotadog.app.attributableSnapshot
import saien.quotadog.app.components.QdCheckbox
import saien.quotadog.app.components.QdDivider
import saien.quotadog.app.components.QdProviderAvatar
import saien.quotadog.app.components.QdSurfaceGroup
import saien.quotadog.app.displayEmail
import saien.quotadog.app.maskEmailPlain
import saien.quotadog.app.theme.QdTheme

// Fallback local discriminator when an account has no readable email or nickname.
internal fun AccountKey.localSourceLabel() = "Account ${accountId.hashCode().toUInt().toString(16).padStart(8, '0').uppercase()}"

internal data class ShareableItem(
    val key: AccountKey,
    val provider: ProviderId,
    val workspace: Boolean,
    val primaryLabel: String,
    val secondaryLabel: String?,
    val snapshot: ProviderUsageSnapshot,
)

/**
 * Computes a clean, human-readable label sent over the end-to-end encrypted channel.
 * Never exposes opaque local record IDs, credential paths, or provider error messages.
 */
internal fun shareLabelFor(
    account: AccountUiState,
    workspace: Boolean,
    privacy: EmailPrivacyMode,
    localAlias: String? = null,
): String? {
    if (workspace) {
        return account.snapshot?.ampWorkspaceName?.trim()?.takeIf { it.isNotEmpty() }?.take(48)
    }
    val raw = localAlias?.trim()?.takeIf { it.isNotEmpty() }
        ?: account.displayEmail()?.trim()?.takeIf { it.isNotEmpty() }
        ?: return null
    val formatted = if (privacy == EmailPrivacyMode.Masked) raw.maskEmailPlain() else raw
    return formatted.take(48)
}

internal fun shareableItems(
    local: Collection<AccountUiState>,
    privacy: EmailPrivacyMode,
    workspaceSuffix: String = "Workspace",
): List<ShareableItem> {
    val raw = buildList {
        for (account in local.sortedWith(compareBy({ it.providerId.displayName }, { it.accountKey.accountId }))) {
            if (account.authState != AuthState.LoggedIn) continue
            val snapshot = account.attributableSnapshot() ?: continue
            val key = account.accountKey
            val email = account.displayEmail()?.let { if (privacy == EmailPrivacyMode.Masked) it.maskEmailPlain() else it }
            if (snapshot.toQuotaReading() != null) {
                add(ShareableItem(key, account.providerId, false, account.providerId.displayName, email, snapshot))
            }
            val workspace = snapshot.ampWorkspaceName?.takeIf { it.isNotBlank() }
            if (workspace != null && key.providerId == ProviderId.AMP && snapshot.toQuotaReading(workspace = true) != null) {
                add(ShareableItem(key, account.providerId, true, "${account.providerId.displayName} · $workspaceSuffix", workspace, snapshot))
            }
        }
    }
    val groups = raw.groupBy { Triple(it.provider, it.workspace, it.secondaryLabel?.lowercase()) }
    return raw.map { item ->
        val group = groups.getValue(Triple(item.provider, item.workspace, item.secondaryLabel?.lowercase()))
        if (group.size <= 1) item else {
            val suffix = "#${item.key.accountId.hashCode().toUInt().toString(16).padStart(4, '0').take(4).uppercase()}"
            val sub = if (item.secondaryLabel.isNullOrBlank()) suffix else "${item.secondaryLabel} · $suffix"
            item.copy(secondaryLabel = sub)
        }
    }
}

/** Compact checklist shown only when the user opts into selecting specific accounts to sync. */
@Composable
internal fun ShareableAccountChecklist(
    items: List<ShareableItem>,
    policy: SharePolicy,
    onToggle: (AccountKey, Boolean) -> Unit,
) {
    val colors = QdTheme.colors
    val spacing = QdTheme.spacing
    if (items.isEmpty()) {
        Hint(stringResource(Res.string.sync_share_selected_empty))
        return
    }
    QdSurfaceGroup(background = colors.backgroundElevated, shape = QdTheme.shapes.sm) {
        items.forEachIndexed { index, item ->
            key(item.key, item.workspace) {
                if (index > 0) QdDivider()
                val checked = if (item.workspace) item.key in policy.selectedWorkspaces else item.key in policy.selectedAccounts
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { onToggle(item.key, item.workspace) }
                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    QdProviderAvatar(item.provider, size = QdTheme.sizing.iconLg)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                        Text(
                            text = item.secondaryLabel ?: item.primaryLabel,
                            style = QdTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.secondaryLabel != null) {
                            Text(
                                text = item.primaryLabel,
                                style = QdTheme.typography.caption,
                                color = colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    QdCheckbox(checked = checked)
                }
            }
        }
    }
}
