package saien.quotadog

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.isSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import saien.quotadog.hostsync.LocalQuota

enum class ProviderId(val displayName: String) {
    CODEX("Codex"),
    CLAUDE_CODE("Claude Code"),
    GROK("Grok"),
    CURSOR("Cursor"),
    ANTIGRAVITY("Antigravity"),
    DEVIN("Devin"),
    DROID("Droid"),
    AMP("Amp"),
}

enum class AuthState {
    Unknown,
    NotConfigured,
    LoggedIn,
    TokenExpired,
    Unauthorized,
    RateLimited,
    RequiresRelogin,
    Error
}

enum class UsageSource {
    ServerAuthoritative,
    Cached
}

@Serializable
data class AccountKey(
    val providerId: ProviderId,
    val accountId: String
) {
    val isPending: Boolean get() = accountId.startsWith(PENDING_PREFIX)
    val isPendingImport: Boolean get() = accountId == "${PENDING_PREFIX}import"

    companion object {
        private const val PENDING_PREFIX = "pending:"

        fun pending(providerId: ProviderId, state: String): AccountKey {
            return AccountKey(providerId, "$PENDING_PREFIX$state")
        }
    }
}

@Serializable
data class OAuthTokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val idToken: String? = null,
    val accountId: String? = null,
    val email: String? = null,
    val expiresAtEpochMillis: Long,
    val lastRefreshEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
    val apiServerUrl: String? = null,
    // Keep the 1.0.17 storage spelling: existing Devin grants refer to this exact generation.
    @SerialName("devinLoginGeneration") internal val loginGeneration: String? = null,
    internal val quotaIdentityHash: String? = null,
    val principalId: String? = null,
) {
    fun isExpired(bufferMillis: Long = 60_000): Boolean {
        return Clock.System.now().toEpochMilliseconds() + bufferMillis >= expiresAtEpochMillis
    }
}

@Serializable
data class UsageWindow(
    val id: String,
    val label: String,
    val usedRatio: Double,
    val resetsAt: Instant?,
    val source: UsageSource = UsageSource.ServerAuthoritative,
    val durationSeconds: Long? = null
) {
    val remainingRatio: Double = (1.0 - usedRatio).coerceIn(0.0, 1.0)

    /** No quota left in this window. [isQuotaExhausted] decides what that means for the account. */
    val isExhausted: Boolean
        get() = usedRatio.isFinite() && usedRatio >= 1.0
}

@Serializable
data class CodexResetCredit(
    val id: String,
    val status: String,
    val title: String? = null,
    val description: String? = null,
    val resetType: String? = null,
    val source: String? = null,
    val grantedAt: Instant? = null,
    val expiresAt: Instant? = null,
    val redeemedAt: Instant? = null,
) {
    val isAvailable: Boolean
        get() = status.equals("available", ignoreCase = true)
}

@Serializable
data class ProviderUsageSnapshot(
    val providerId: ProviderId,
    val authState: AuthState,
    val windows: List<UsageWindow>,
    val collectedAt: Instant,
    val stale: Boolean = false,
    val accountEmail: String? = null,
    val message: String? = null,
    val planLabel: String? = null,
    val resetCreditsAvailable: Int? = null,
    val resetCreditsApplicable: Int? = null,
    val resetCredits: List<CodexResetCredit> = emptyList(),
    val devinExtraBalanceUsd: Double? = null,
    // A cached reading is never evidence of the login or quota target that produced it.
    @Transient val loginTag: String? = null,
    @Transient val localQuota: LocalQuota? = null,
    @Transient val ampWorkspaceName: String? = null, // Local grant picker only, never a wire label or match key.
    @Transient val quotaTarget: String? = null,
    @Transient val quotaIdentity: String? = localQuota?.matchParts?.let { Json.encodeToString(it) },
    @Transient val cachedPhoneDisplay: PhoneQuotaDisplay? = null,
)

data class StoredToken(
    val accountKey: AccountKey,
    val token: OAuthTokenBundle
)

data class LoginTarget(val key: AccountKey, val generation: String)

internal class LoginTargetChangedException : Exception()

enum class BrowserLoginStatus {
    Starting,
    Waiting,
    BrowserUnavailable,
    PasteCallback,
    Verifying,
    TargetChanged,
    Failed,
}

/** Only a fresh Codex usage response can identify the user and workspace for a new credential. */
class CodexLogin internal constructor(
    internal val token: OAuthTokenBundle,
    internal val target: LoginTarget?,
    internal val reading: ProviderUsageSnapshot?,
    internal val isPending: () -> Boolean = { true },
)

internal fun ProviderUsageSnapshot.scopeHash(): String {
    val scope = Json.encodeToString(listOf(quotaIdentity, quotaTarget))
    return base64UrlNoPadding(sha256(scope.encodeToByteArray()))
}

data class OAuthLoginStart(
    val providerId: ProviderId,
    val authorizationUrl: String,
    val state: String,
    val codeVerifier: String,
    val redirectUri: String,
    val target: LoginTarget? = null,
)

data class DeviceCodeLoginStart(
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String,
) {
    val authorizationUrl: String
        get() = verificationUriComplete.ifBlank { verificationUri }
}

data class AccountUiState(
    val accountKey: AccountKey,
    val providerId: ProviderId = accountKey.providerId,
    val added: Boolean = false,
    val authState: AuthState = AuthState.Unknown,
    val loginStart: OAuthLoginStart? = null,
    val deviceLogin: DeviceCodeLoginStart? = null,
    val snapshot: ProviderUsageSnapshot? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val loginEmail: String? = null, // Device-local display only; not a reading or proof of identity.
    val browserLoginStatus: BrowserLoginStatus? = null,
)

data class DashboardState(
    val accounts: Map<AccountKey, AccountUiState> = emptyMap()
)

class ProviderException(
    val state: AuthState,
    message: String,
    val statusCode: Int? = null
) : Exception(message)

fun safeUserMessage(error: Throwable, fallback: String = "Something went wrong. Please try again."): String {
    return when (error) {
        is ProviderException -> error.message ?: fallback
        else -> fallback
    }
}

private data class OAuthSpec(
    val authUrl: String,
    val tokenUrl: String,
    val clientId: String,
    val redirectUri: String,
    val scope: String
)

private object ProviderSpecs {
    val codex = OAuthSpec(
        authUrl = "https://auth.openai.com/oauth/authorize",
        tokenUrl = "https://auth.openai.com/oauth/token",
        clientId = "app_EMoamEEZ73f0CkXaXp7hrann",
        redirectUri = "http://localhost:1455/auth/callback",
        scope = "openid email profile offline_access"
    )

    val claude = OAuthSpec(
        authUrl = "https://claude.ai/oauth/authorize",
        tokenUrl = "https://api.anthropic.com/v1/oauth/token",
        clientId = "9d1c250a-e61b-44d9-88ed-5944d1962f5e",
        redirectUri = "http://localhost:54545/callback",
        scope = "org:create_api_key user:profile user:inference"
    )

    val antigravity = OAuthSpec(
        authUrl = AntigravityUsageFetcher.OAUTH_AUTH_URL,
        tokenUrl = AntigravityUsageFetcher.OAUTH_TOKEN_URL,
        clientId = AntigravityUsageFetcher.OAUTH_CLIENT_ID,
        redirectUri = AntigravityUsageFetcher.OAUTH_REDIRECT_URI,
        scope = AntigravityUsageFetcher.OAUTH_SCOPE,
    )

    fun forProvider(providerId: ProviderId): OAuthSpec = when (providerId) {
        ProviderId.CODEX -> codex
        ProviderId.CLAUDE_CODE -> claude
        ProviderId.GROK -> throw ProviderException(
            AuthState.NotConfigured,
            "Grok uses xAI device-code sign-in instead of a localhost OAuth callback."
        )
        ProviderId.CURSOR -> throw ProviderException(
            AuthState.NotConfigured,
            "Cursor imports credentials from the local Cursor app or `cursor-agent` CLI instead of browser OAuth."
        )
        ProviderId.ANTIGRAVITY -> antigravity
        ProviderId.DEVIN -> throw ProviderException(
            AuthState.NotConfigured,
            "Devin imports credentials from the Devin CLI credentials file instead of browser OAuth."
        )
        ProviderId.DROID -> throw ProviderException(
            AuthState.NotConfigured,
            "Droid uses device-code sign-in or droid CLI import instead of browser OAuth."
        )
        ProviderId.AMP -> throw ProviderException(
            AuthState.NotConfigured,
            "Amp uses device-code sign-in or Amp CLI import instead of browser OAuth."
        )
    }
}

data class DetectedAccount(
    val accountKey: AccountKey,
    val authState: AuthState,
    val login: String,
)

class QuotaDogClient(
    private val tokenStore: TokenStore = PlatformTokenStore(),
    private val browserLauncher: BrowserLauncher = PlatformBrowserLauncher(),
    private val callbackServer: OAuthCallbackServer = PlatformOAuthCallbackServer(),
    private val httpClient: HttpClient = saien.quotadog.hostsync.providerClient(),
    private val cursorCredentials: () -> OAuthTokenBundle = ::loadCursorCredentialsFromLocalApp,
    private val droidCredentials: () -> OAuthTokenBundle = ::loadDroidCredentialsFromCli,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun detectAccounts(): List<DetectedAccount> {
        return tokenStore.list().map { stored ->
            DetectedAccount(
                accountKey = stored.accountKey,
                authState = if (stored.token.isExpired(bufferMillis = 0)) AuthState.TokenExpired else AuthState.LoggedIn,
                login = checkNotNull(stored.token.loginGeneration),
            )
        }
    }

    fun beginLogin(
        providerId: ProviderId,
        openBrowser: Boolean = true,
        target: LoginTarget? = null,
    ): OAuthLoginStart {
        val spec = ProviderSpecs.forProvider(providerId)
        val verifier = base64UrlNoPadding(secureRandomBytes(32))
        val challenge = base64UrlNoPadding(sha256(verifier.encodeToByteArray()))
        val state = base64UrlNoPadding(secureRandomBytes(24))
        val url = URLBuilder(spec.authUrl).apply {
            parameters.append("client_id", spec.clientId)
            parameters.append("response_type", "code")
            parameters.append("redirect_uri", spec.redirectUri)
            parameters.append("scope", spec.scope)
            parameters.append("state", state)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
            when (providerId) {
                ProviderId.CODEX -> {
                    parameters.append("prompt", "login")
                    parameters.append("id_token_add_organizations", "true")
                    parameters.append("codex_cli_simplified_flow", "true")
                }
                ProviderId.CLAUDE_CODE -> Unit
                ProviderId.ANTIGRAVITY -> {
                    parameters.append("access_type", "offline")
                    parameters.append("prompt", "select_account consent")
                }
                ProviderId.GROK, ProviderId.CURSOR, ProviderId.DEVIN, ProviderId.DROID, ProviderId.AMP -> Unit
            }
        }.buildString()
        if (openBrowser) browserLauncher.open(url)
        return OAuthLoginStart(providerId, url, state, verifier, spec.redirectUri, target)
    }

    fun openAuthorizationUrl(start: OAuthLoginStart): Boolean {
        return browserLauncher.open(start.authorizationUrl)
    }

    fun openUrl(url: String): Boolean {
        return browserLauncher.open(url)
    }

    internal suspend fun startGrokDeviceLogin(): GrokDeviceCode {
        return GrokOAuth.requestDeviceCode(httpClient)
    }

    internal suspend fun completeGrokDeviceLogin(device: GrokDeviceCode): AccountKey {
        val token = GrokOAuth.waitForAuthorization(httpClient, device)
        return tokenStore.save(ProviderId.GROK, token)
    }

    internal suspend fun startDroidDeviceLogin(): DroidDeviceCode {
        return DroidOAuth.requestDeviceCode(httpClient)
    }

    internal suspend fun completeDroidDeviceLogin(device: DroidDeviceCode): AccountKey {
        val token = DroidOAuth.waitForAuthorization(httpClient, device)
        return tokenStore.save(ProviderId.DROID, token)
    }

    internal suspend fun startAmpDeviceLogin(): AmpDeviceCode {
        return AmpOAuth.requestDeviceCode(httpClient)
    }

    internal suspend fun completeAmpDeviceLogin(device: AmpDeviceCode): AccountKey {
        var token = AmpOAuth.waitForAuthorization(httpClient, device)
        if (token.email.isNullOrBlank()) {
            val email = resolveAmpEmail(token)
            if (!email.isNullOrBlank()) {
                token = token.copy(email = email)
            }
        }
        return tokenStore.save(ProviderId.AMP, token)
    }

    suspend fun waitForLocalCallback(providerId: ProviderId, timeoutMillis: Long = 300_000): String? {
        return callbackServer.waitForCallback(providerId, timeoutMillis)
    }

    suspend fun completeLogin(start: OAuthLoginStart, callbackUri: String): AccountKey =
        completeLogin(start, callbackUri) { _, _, _ -> }

    internal suspend fun completeLogin(
        start: OAuthLoginStart,
        callbackUri: String,
        isPending: () -> Boolean = { true },
        publishCodex: (AccountKey, String?, Result<ProviderUsageSnapshot>) -> Unit,
    ): AccountKey {
        val callback = OAuthCallback.parse(callbackUri)
        if (callback.error != null) {
            platformDebugLog("completeLogin callback error provider=${start.providerId.name}")
            throw ProviderException(AuthState.Unauthorized, "Authorization was cancelled or denied")
        }
        val state = callback.state
            ?: throw ProviderException(AuthState.Error, "Callback URL is missing 'state'")
        if (state != start.state) {
            platformDebugLog("completeLogin state mismatch provider=${start.providerId.name}")
            throw ProviderException(AuthState.Error, "OAuth state mismatch, please sign in again")
        }
        val code = callback.code
            ?: throw ProviderException(AuthState.Error, "Callback URL is missing 'code'")
        var token = exchangeCode(start.providerId, code, start.codeVerifier, state)
        if (start.providerId != ProviderId.CODEX) return tokenStore.save(start.providerId, token)

        // Use the normal first quota request to select the row. An unavailable usage API
        // must not lose a successful OAuth exchange or overwrite an unrelated credential.
        val reading = try {
            token = ensureFreshToken(ProviderId.CODEX, token)
            Result.success(fetchCodexUsage(token))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        val loginAttempt = CodexLogin(token, start.target, reading.getOrNull(), isPending)
        return tokenStore.saveCodexLogin(loginAttempt) { key, login ->
            publishCodex(key, token.email, reading.map { it.copy(loginTag = login) })
        }
    }

    suspend fun logout(accountKey: AccountKey) {
        tokenStore.delete(accountKey)
    }

    suspend fun importGrokAccount(): AccountKey {
        val token = loadGrokCredentialsFromCli()
        return tokenStore.save(ProviderId.GROK, token)
    }

    suspend fun importCursorAccount(): AccountKey {
        var token = cursorCredentials()
        if (token.email.isNullOrBlank()) {
            val email = runCatching {
                CursorUsageFetcher.fetchUserEmail(httpClient, token.accessToken)
            }.getOrNull()
            if (!email.isNullOrBlank()) {
                token = token.copy(email = email)
            }
        }
        return tokenStore.save(ProviderId.CURSOR, token)
    }

    suspend fun importAntigravityAccount(): AccountKey {
        var token = loadAntigravityCredentialsFromCli()
        if (token.email.isNullOrBlank()) {
            // Prefer a still-valid access token; otherwise refresh once for identity lookup.
            val accessForIdentity = if (!token.isExpired()) {
                token.accessToken
            } else if (token.refreshToken.isNotBlank()) {
                val refreshed = AntigravityUsageFetcher.refreshAccessToken(httpClient, token.refreshToken)
                    .withIdentityFrom(token, ProviderId.ANTIGRAVITY)
                token = refreshed
                refreshed.accessToken
            } else {
                null
            }
            if (accessForIdentity != null) {
                val email = runCatching {
                    AntigravityUsageFetcher.fetchUserEmail(httpClient, accessForIdentity)
                }.getOrNull()
                if (!email.isNullOrBlank()) {
                    token = token.copy(email = email)
                }
            }
        }
        return tokenStore.save(ProviderId.ANTIGRAVITY, token)
    }

    suspend fun importDevinAccount(): AccountKey {
        var token = loadDevinCredentialsFromCli()
        if (token.email.isNullOrBlank()) {
            val identified = runCatching {
                DevinUsageFetcher.fetch(httpClient, token.accessToken, token.apiServerUrl)
            }.getOrNull()
            if (!identified?.email.isNullOrBlank()) {
                token = token.copy(email = identified.email)
            }
        }
        return tokenStore.save(ProviderId.DEVIN, token)
    }

    suspend fun importDroidAccount(): AccountKey {
        // The CLI keeps renewing this session and retires each refresh token it uses. Never keep one.
        var token = droidCredentials().copy(refreshToken = "")
        if (token.email.isNullOrBlank()) {
            val identified = runCatching {
                DroidUsageFetcher.fetch(httpClient, token.accessToken, token.droidFactoryOrg())
            }.getOrNull()
            if (!identified?.email.isNullOrBlank()) {
                token = token.copy(email = identified.email)
            }
        }
        return tokenStore.save(ProviderId.DROID, token)
    }

    suspend fun importAmpAccount(): AccountKey {
        var token = loadAmpCredentialsFromCli()
        if (token.email.isNullOrBlank()) {
            val email = resolveAmpEmail(token)
            if (!email.isNullOrBlank()) {
                token = token.copy(email = email)
            }
        }
        return tokenStore.save(ProviderId.AMP, token)
    }

    private suspend fun resolveAmpEmail(token: OAuthTokenBundle): String? {
        val fetched = runCatching {
            AmpUsageFetcher.fetch(httpClient, token.accessToken, token.apiServerUrl)
        }
        if (fetched.isSuccess) {
            return fetched.getOrNull()?.email
        }
        return runCatching {
            AmpUsageFetcher.fetchUserEmail(httpClient, token.accessToken, token.apiServerUrl)
        }.getOrNull()
    }

    suspend fun refreshUsage(accountKey: AccountKey): ProviderUsageSnapshot {
        val login = currentLogin(accountKey) ?: throw ProviderException(AuthState.NotConfigured, "Login not found.")
        return collectUsage(accountKey, login) {} ?: throw ProviderException(AuthState.RequiresRelogin, "The login changed during refresh.")
    }

    internal suspend fun currentLogin(key: AccountKey): String? =
        if (key.isPending) null else tokenStore.load(key)?.loginGeneration

    internal suspend fun ifCurrentLogin(key: AccountKey, login: String, commit: (email: String?) -> Unit): Boolean {
        val stored = tokenStore.load(key)?.takeIf { it.loginGeneration == login } ?: return false
        return tokenStore.commitIfCurrent(key, stored) { commit(stored.email) }
    }

    internal suspend fun collectUsage(
        key: AccountKey, login: String, publish: (ProviderUsageSnapshot) -> Unit,
    ): ProviderUsageSnapshot? {
        val stored = tokenStore.load(key)?.takeIf { it.loginGeneration == login } ?: return null
        if (key.providerId == ProviderId.AMP && stored.apiServerUrl != null && AmpAuthParser.cleanServerUrl(stored.apiServerUrl) == null) {
            throw changedTarget() // Never send a custom instance's key to the default service.
        }
        val source = when (key.providerId) {
            ProviderId.CODEX -> stored.withCodexTarget()
            ProviderId.DROID -> stored.withDroidTarget()
            else -> stored
        }
        val token = ensureFreshToken(key.providerId, source)
        // A refresh grant may be single-use. Save the bound renewal even if the quota API is down.
        if (!tokenStore.commitIfCurrent(key, stored, token)) return null

        val reading = when (key.providerId) {
            ProviderId.CODEX -> fetchCodexUsage(token)
            ProviderId.CLAUDE_CODE -> fetchClaudeUsage(token)
            ProviderId.GROK -> fetchGrokUsage(token)
            ProviderId.CURSOR -> fetchCursorUsage(token)
            ProviderId.ANTIGRAVITY -> fetchAntigravityUsage(token)
            ProviderId.DEVIN -> fetchDevinUsage(token)
            ProviderId.DROID -> fetchDroidUsage(token)
            ProviderId.AMP -> fetchAmpUsage(token)
        }
        val droidOrg = if (key.providerId == ProviderId.DROID) token.droidFactoryOrg() else null
        if (droidOrg != null && reading.quotaTarget != null &&
            reading.quotaTarget.substringAfter(':') != droidOrg) throw changedTarget()
        // The locally queried bearer may now see a different effective quota target, or the
        // provider may no longer identify it. Preserve that *new local* observation, but make
        // the old grant unusable before publication. Null/null is itself an observed scope.
        val identityHash = reading.scopeHash()
        val nextLogin = if (stored.quotaIdentityHash != null && identityHash != stored.quotaIdentityHash) {
            base64UrlNoPadding(secureRandomBytes(16))
        } else login
        val snapshot = reading.copy(loginTag = nextLogin)
        val replacement = token.copy(loginGeneration = nextLogin, quotaIdentityHash = identityHash)
        return if (tokenStore.commitIfCurrent(key, token, replacement) { publish(snapshot) }) snapshot else null
    }

    private suspend fun ensureFreshToken(provider: ProviderId, stored: OAuthTokenBundle): OAuthTokenBundle {
        if (!stored.isExpired() || provider == ProviderId.DEVIN) return stored
        // Replaying a copy of the droid CLI's refresh token could sign the CLI out.
        if (provider == ProviderId.DROID && !stored.ownsDroidSession()) return renewFromDroidCli(stored)
        if (stored.refreshToken.isBlank()) throw ProviderException(AuthState.RequiresRelogin,
            "${provider.displayName} credentials expired. Sign in or import this account again.")
        // Cursor delegates renewals to its app. A display email or subscription tier is never
        // proof that its active CLI login is our stored grant. Do not query that bearer's API
        // unless the refresh grant itself and the available target claims match.
        val renewed = if (provider == ProviderId.CURSOR) {
            val candidate = cursorCredentials()
            val claims = listOf("iss", "sub", "team_id", "organization_id")
            if (candidate.isExpired() || candidate.refreshToken != stored.refreshToken || candidate.accountId != stored.accountId ||
                candidate.apiServerUrl != stored.apiServerUrl || claims.any { candidate.accessToken.jwtStringClaim(it) != stored.accessToken.jwtStringClaim(it) }) {
                throw changedTarget()
            }
            candidate
        } else refreshToken(provider, stored)
        return renewed.withIdentityFrom(stored, provider)
    }

    /** A droid CLI login renews only through the CLI, which must still hold the same WorkOS session. */
    private fun renewFromDroidCli(stored: OAuthTokenBundle): OAuthTokenBundle {
        val cli = runCatching { droidCredentials() }.getOrElse { error ->
            throw if (error is ProviderException && error.state == AuthState.NotConfigured) droidCliSignInEnded() else error
        }
        val session = stored.accessToken.jwtStringClaim("sid")
        if (session == null || cli.accessToken.jwtStringClaim("sid") != session) throw droidCliSignInEnded()
        if (cli.isExpired()) throw ProviderException(AuthState.RequiresRelogin,
            "The droid CLI sign-in has expired. Run `droid` once to renew it, then refresh.")
        return cli.withIdentityFrom(stored, ProviderId.DROID).copy(refreshToken = "")
    }

    private suspend fun exchangeCode(
        providerId: ProviderId,
        code: String,
        codeVerifier: String,
        oauthState: String
    ): OAuthTokenBundle {
        val spec = ProviderSpecs.forProvider(providerId)
        return when (providerId) {
            ProviderId.CODEX -> {
                val responseText = httpClient.post(spec.tokenUrl) {
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody(FormDataContent(Parameters.build {
                        append("grant_type", "authorization_code")
                        append("client_id", spec.clientId)
                        append("code", code)
                        append("redirect_uri", spec.redirectUri)
                        append("code_verifier", codeVerifier)
                    }))
                }.expectSuccessBody("Codex token exchange")
                val decoded = json.decodeFromString(CodexTokenResponse.serializer(), responseText)
                decoded.toBundle()
            }
            ProviderId.CLAUDE_CODE -> {
                val responseText = httpClient.post(spec.tokenUrl) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        json.encodeToString(
                            ClaudeTokenRequest.serializer(),
                            ClaudeTokenRequest(
                                code = code.substringBefore("#"),
                                state = code.substringAfter("#", oauthState),
                                grantType = "authorization_code",
                                clientId = spec.clientId,
                                redirectUri = spec.redirectUri,
                                codeVerifier = codeVerifier
                            )
                        )
                    )
                }.expectSuccessBody("Claude token exchange")
                val decoded = json.decodeFromString(ClaudeTokenResponse.serializer(), responseText)
                decoded.toBundle()
            }
            ProviderId.GROK -> throw ProviderException(
                AuthState.NotConfigured,
                "Grok uses xAI device-code sign-in instead of a localhost OAuth callback."
            )
            ProviderId.CURSOR -> throw ProviderException(
                AuthState.NotConfigured,
                "Cursor does not use browser OAuth. Import credentials from the local Cursor app or CLI instead."
            )
            ProviderId.ANTIGRAVITY -> AntigravityUsageFetcher.exchangeAuthorizationCode(
                httpClient = httpClient,
                code = code,
                codeVerifier = codeVerifier,
                redirectUri = spec.redirectUri,
            )
            ProviderId.DEVIN -> throw ProviderException(
                AuthState.NotConfigured,
                "Devin does not use browser OAuth. Import credentials from the Devin CLI instead."
            )
            ProviderId.DROID -> throw ProviderException(
                AuthState.NotConfigured,
                "Droid does not use browser OAuth. Sign in with Factory or import droid CLI credentials instead."
            )
            ProviderId.AMP -> throw ProviderException(
                AuthState.NotConfigured,
                "Amp does not use browser OAuth callbacks. Sign in with Amp or import Amp CLI credentials instead."
            )
        }
    }

    private suspend fun refreshToken(providerId: ProviderId, stored: OAuthTokenBundle): OAuthTokenBundle {
        val refreshToken = stored.refreshToken
        return when (providerId) {
            ProviderId.CODEX -> {
                val spec = ProviderSpecs.forProvider(providerId)
                val responseText = httpClient.post(spec.tokenUrl) {
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody(FormDataContent(Parameters.build {
                        append("client_id", spec.clientId)
                        append("grant_type", "refresh_token")
                        append("refresh_token", refreshToken)
                        append("scope", "openid profile email")
                    }))
                }.expectSuccessBody("Codex token refresh")
                json.decodeFromString(CodexTokenResponse.serializer(), responseText).toBundle()
            }
            ProviderId.CLAUDE_CODE -> {
                val spec = ProviderSpecs.forProvider(providerId)
                val responseText = httpClient.post(spec.tokenUrl) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        json.encodeToString(
                            ClaudeRefreshRequest.serializer(),
                            ClaudeRefreshRequest(spec.clientId, refreshToken)
                        )
                    )
                }.expectSuccessBody("Claude token refresh")
                json.decodeFromString(ClaudeTokenResponse.serializer(), responseText).toBundle()
            }
            ProviderId.GROK -> GrokOAuth.refresh(httpClient, refreshToken)
            ProviderId.CURSOR -> throw ProviderException(
                AuthState.RequiresRelogin,
                "Cursor credentials are refreshed by the Cursor app or CLI. Sign in again, then re-import."
            )
            ProviderId.ANTIGRAVITY -> AntigravityUsageFetcher.refreshAccessToken(httpClient, refreshToken)
            ProviderId.DEVIN -> throw ProviderException(
                AuthState.RequiresRelogin,
                "Devin API keys do not expire. Run `devin auth login`, then re-import."
            )
            ProviderId.DROID -> DroidOAuth.refresh(httpClient, refreshToken, stored.accountId).withDroidTarget()
            ProviderId.AMP -> throw ProviderException(
                AuthState.RequiresRelogin,
                "Amp API keys do not refresh automatically. Sign in with Amp again or re-import from `amp login`."
            )
        }
    }

    private suspend fun fetchCodexUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val text = httpClient.get("https://chatgpt.com/backend-api/wham/usage") {
            applyCodexWhamHeaders(token)
        }.expectSuccessBody("Codex usage")
        val parsed = CodexUsageParser.parseUsage(text)
        checkIdentity(token.accountId, parsed.accountId)
        checkIdentity(token.principalId, parsed.userId)
        val details = if ((parsed.resetCreditsAvailable ?: 0) > 0) {
            runCatching {
                val detailsText = httpClient.get("https://chatgpt.com/backend-api/wham/rate-limit-reset-credits") {
                    applyCodexWhamHeaders(token)
                }.expectSuccessBody("Codex reset credits")
                CodexUsageParser.parseResetCredits(detailsText)
            }.getOrNull()
        } else {
            null
        }
        val merged = CodexUsageParser.mergeResetCredits(
            parsed.resetCreditsAvailable,
            parsed.resetCreditsApplicable,
            details,
        )
        return ProviderUsageSnapshot(
            providerId = ProviderId.CODEX,
            authState = AuthState.LoggedIn,
            windows = parsed.windows,
            collectedAt = Clock.System.now(),
            accountEmail = token.email,
            planLabel = formatCodexPlanLabel(parsed.planType),
            resetCreditsAvailable = merged.availableCount,
            resetCreditsApplicable = merged.applicableCount,
            resetCredits = merged.credits,
            localQuota = parsed.localQuota(token, merged),
            quotaTarget = if (parsed.userId == null && parsed.accountId == null) null
                else Json.encodeToString(listOf(parsed.userId, parsed.accountId)),
        )
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyCodexWhamHeaders(token: OAuthTokenBundle) {
        header("Authorization", "Bearer ${token.accessToken}")
        header("Accept", "application/json")
        header("User-Agent", "codex_cli_rs/0.116.0 (QuotaDog; Kotlin)")
        header("Originator", "codex_cli_rs")
        token.accountId?.let { header("Chatgpt-Account-Id", it) }
    }

    private suspend fun fetchGrokUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val billing = fetchGrokBillingSnapshot(token)
        val tier = billing.subscriptionTier ?: runCatching {
            GrokCreditsProxyFetcher.fetchSubscriptionTier(httpClient, token.accessToken, token.accountId)
        }.getOrNull()
        val label = grokCreditsWindowLabel(billing.resetsAt, periodType = billing.periodType)
        val durationSeconds = inferWindowDurationSeconds("credits", label)
        return ProviderUsageSnapshot(
            providerId = ProviderId.GROK,
            authState = AuthState.LoggedIn,
            windows = listOf(
                UsageWindow(
                    id = "credits",
                    label = label,
                    // Grok billing usedPercent is 0–100 (see GrokBillingTest: 50.0f => 50%).
                    usedRatio = normalizePercent(billing.usedPercent),
                    resetsAt = billing.resetsAt,
                    durationSeconds = durationSeconds,
                )
            ),
            collectedAt = Clock.System.now(),
            accountEmail = token.email,
            message = "Source: xAI billing",
            planLabel = formatGrokPlanLabel(tier),
            localQuota = billing.localQuota,
        )
    }

    private suspend fun fetchGrokBillingSnapshot(token: OAuthTokenBundle): GrokBillingSnapshot {
        val proxyResult = runCatching {
            GrokCreditsProxyFetcher.fetch(httpClient, token.accessToken, token.accountId)
        }
        proxyResult.getOrNull()?.let { return it }
        val proxyError = proxyResult.exceptionOrNull()
        if (proxyError is ProviderException &&
            (proxyError.state == AuthState.RequiresRelogin || proxyError.state == AuthState.Unauthorized)
        ) {
            throw proxyError
        }
        val grpcResult = runCatching {
            GrokBillingFetcher.fetch(httpClient, token.accessToken)
        }
        grpcResult.getOrNull()?.let { return it }
        throw proxyError ?: grpcResult.exceptionOrNull()
            ?: ProviderException(AuthState.Error, "Could not load Grok billing usage.")
    }

    private suspend fun fetchCursorUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val usage = CursorUsageFetcher.fetch(httpClient, token.accessToken)
        val rawPlan = usage.membershipType?.trim()?.takeIf { it.isNotEmpty() }
            ?: token.accountId?.takeIf { it.looksLikePlanCode() }
        val email = token.email
            ?: runCatching { CursorUsageFetcher.fetchUserEmail(httpClient, token.accessToken) }.getOrNull()
        return ProviderUsageSnapshot(
            providerId = ProviderId.CURSOR,
            authState = AuthState.LoggedIn,
            windows = usage.windows,
            collectedAt = Clock.System.now(),
            accountEmail = email,
            message = buildString {
                formatCursorSpend(usage.includedSpendCents, usage.includedLimitCents)?.let { spend ->
                    append(spend)
                    append(" · ")
                }
                append("Source: Cursor (${cursorAuthFileHint()})")
            },
            planLabel = formatCursorPlanLabel(rawPlan),
            localQuota = usage.localQuota,
        )
    }

    private suspend fun fetchAntigravityUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val usage = AntigravityUsageFetcher.fetch(httpClient, token.accessToken)
        return ProviderUsageSnapshot(
            providerId = ProviderId.ANTIGRAVITY,
            authState = AuthState.LoggedIn,
            windows = usage.windows,
            collectedAt = Clock.System.now(),
            accountEmail = usage.email ?: token.email,
            message = "Source: Google Cloud Code",
            planLabel = formatAntigravityPlanLabel(usage.planLabel),
            localQuota = usage.localQuota,
            quotaTarget = usage.projectId,
        )
    }

    private suspend fun fetchDevinUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val usage = DevinUsageFetcher.fetch(httpClient, token.accessToken, token.apiServerUrl)
        if (!usage.localQuota.hasAccountReading) throw ProviderException(AuthState.Error, "Devin did not report quota data for this account.")
        return ProviderUsageSnapshot(
            providerId = ProviderId.DEVIN,
            authState = AuthState.LoggedIn,
            windows = usage.windows,
            collectedAt = Clock.System.now(),
            accountEmail = usage.email ?: token.email,
            message = buildString {
                usage.overageBalanceDollars?.let { dollars ->
                    append("Extra balance: ${formatDevinDollars(dollars)}")
                    append(" · ")
                }
                append("Source: Devin CLI (${devinAuthFileHint()})")
            },
            planLabel = formatSubscriptionPlanLabel(usage.planName),
            devinExtraBalanceUsd = usage.overageBalanceDollars,
            localQuota = usage.localQuota,
        )
    }

    private suspend fun fetchDroidUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val usage = DroidUsageFetcher.fetch(httpClient, token.accessToken, token.droidFactoryOrg())
        return ProviderUsageSnapshot(
            providerId = ProviderId.DROID,
            authState = AuthState.LoggedIn,
            windows = usage.windows,
            collectedAt = Clock.System.now(),
            accountEmail = usage.email ?: token.email,
            message = buildString {
                usage.extraUsageBalanceCents?.takeIf { it > 0 }?.let { cents ->
                    append("Extra usage balance: ${formatDroidCents(cents)}")
                    append(" · ")
                }
                append("Source: droid CLI (${droidAuthFileHint()})")
            },
            planLabel = formatDroidPlanLabel(usage.planLabel),
            localQuota = usage.localQuota,
            quotaTarget = usage.quotaTarget,
        )
    }

    private suspend fun fetchAmpUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val usage = AmpUsageFetcher.fetch(httpClient, token.accessToken, token.apiServerUrl)
        return ProviderUsageSnapshot(
            providerId = ProviderId.AMP,
            authState = AuthState.LoggedIn,
            windows = usage.windows,
            collectedAt = Clock.System.now(),
            accountEmail = usage.email ?: token.email,
            message = buildString {
                usage.individualCreditsDollars?.let { dollars ->
                    append("Individual credits: ${formatDevinDollars(dollars)}")
                    append(" · ")
                }
                usage.workspaceCreditsDollars?.let { dollars ->
                    val label = usage.workspaceName?.let { "$it credits" } ?: "Workspace credits"
                    append("$label: ${formatDevinDollars(dollars)}")
                    append(" · ")
                }
                append("Source: Amp")
            },
            planLabel = formatSubscriptionPlanLabel(usage.planName),
            localQuota = usage.localQuota,
            ampWorkspaceName = usage.workspaceName,
        )
    }

    private suspend fun fetchClaudeUsage(token: OAuthTokenBundle): ProviderUsageSnapshot {
        val text = httpClient.get("https://api.anthropic.com/api/oauth/usage") {
            header("Authorization", "Bearer ${token.accessToken}")
            header("anthropic-beta", "oauth-2025-04-20")
            header("User-Agent", "claude-code/1.0.0")
            header("Content-Type", "application/json")
            header("Accept", "application/json")
        }.expectSuccessBody("Claude usage")
        val root = json.parseToJsonElement(text).jsonObject
        val windows = listOfNotNull(
            parseClaudeWindow("five_hour", "5-hour window", root["five_hour"]),
            parseClaudeWindow("seven_day", "7-day window", root["seven_day"]),
            parseClaudeWindow("seven_day_sonnet", "Sonnet weekly quota", root["seven_day_sonnet"]),
            parseClaudeWindow("seven_day_opus", "Opus weekly quota", root["seven_day_opus"])
        )
        return ProviderUsageSnapshot(
            providerId = ProviderId.CLAUDE_CODE,
            authState = AuthState.LoggedIn,
            windows = windows,
            collectedAt = Clock.System.now(),
            accountEmail = token.email,
            localQuota = claudeLocalQuota(root, token.principalId, token.accountId),
        )
    }

    private suspend fun io.ktor.client.statement.HttpResponse.expectSuccessBody(label: String): String {
        val text = bodyAsText()
        if (status == HttpStatusCode.TooManyRequests) {
            throw ProviderException(AuthState.RateLimited, "$label was rate limited", status.value)
        }
        if (status == HttpStatusCode.Unauthorized) {
            throw ProviderException(AuthState.RequiresRelogin, "$label is unauthorized, please sign in again", status.value)
        }
        if (status == HttpStatusCode.Forbidden) {
            throw ProviderException(AuthState.Unauthorized, "$label was forbidden", status.value)
        }
        if (!status.isSuccess()) {
            throw ProviderException(AuthState.Error, "$label failed: HTTP ${status.value}", status.value)
        }
        return text
    }
}

class QuotaDogStore(
    private val client: QuotaDogClient = QuotaDogClient(),
    private val usageSnapshotStore: SettingsUsageSnapshotStore = SettingsUsageSnapshotStore(),
) {
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refreshMutex = Mutex()
    private val activeRefreshes = mutableMapOf<AccountKey, Pair<String, Deferred<Boolean>>>()
    private var detectStarted = false
    private var grokDeviceLoginJob: Job? = null
    private var droidDeviceLoginJob: Job? = null
    private var ampDeviceLoginJob: Job? = null
    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state

    fun startDetectAll() {
        if (detectStarted) return
        detectStarted = true
        launchSafely("detectAll") { detectAll() }
    }

    fun startSignInAgain(key: AccountKey) {
        if (key.providerId != ProviderId.CODEX || key.isPending) {
            startLogin(key.providerId)
            return
        }
        launchSafely("signInAgain:CODEX") { beginLoginAndWait(ProviderId.CODEX, key) }
    }

    fun startLogin(providerId: ProviderId) {
        when (providerId) {
            ProviderId.GROK -> {
                startGrokDeviceLogin()
                return
            }
            ProviderId.DROID -> {
                startDroidDeviceLogin()
                return
            }
            ProviderId.AMP -> {
                startAmpDeviceLogin()
                return
            }
            else -> Unit
        }
        launchSafely("beginLogin:${providerId.name}") { beginLoginAndWait(providerId) }
    }

    fun startGrokDeviceLogin() {
        grokDeviceLoginJob?.cancel()
        grokDeviceLoginJob = storeScope.launch {
            try {
                beginGrokDeviceLoginAndWait()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                platformDebugLog("store action failed label=grokDeviceLogin")
            }
        }
    }

    fun startDroidDeviceLogin() {
        droidDeviceLoginJob?.cancel()
        droidDeviceLoginJob = storeScope.launch {
            try {
                beginDroidDeviceLoginAndWait()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                platformDebugLog("store action failed label=droidDeviceLogin")
            }
        }
    }

    fun startAmpDeviceLogin() {
        ampDeviceLoginJob?.cancel()
        ampDeviceLoginJob = storeScope.launch {
            try {
                beginAmpDeviceLoginAndWait()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                platformDebugLog("store action failed label=ampDeviceLogin")
            }
        }
    }

    fun startImportGrok() {
        launchSafely("importGrok") { importGrokAccountAndRefresh() }
    }

    fun startImportAntigravity() {
        launchSafely("importAntigravity") { importAntigravityAccountAndRefresh() }
    }

    fun startImportDroid() {
        launchSafely("importDroid") { importDroidAccountAndRefresh() }
    }

    fun startImportAmp() {
        launchSafely("importAmp") { importAmpAccountAndRefresh() }
    }

    fun startCompleteLogin(accountKey: AccountKey, callbackUri: String) {
        launchSafely("completeLogin:${accountKey.providerId.name}") {
            completeLogin(accountKey, callbackUri)
        }
    }

    fun startReopenLogin(accountKey: AccountKey) {
        launchSafely("reopenLogin:${accountKey.providerId.name}") {
            val account = state.value.accounts[accountKey] ?: return@launchSafely
            val deviceLogin = account.deviceLogin
            if (deviceLogin != null) {
                val opened = client.openUrl(deviceLogin.authorizationUrl)
                update(accountKey) {
                    it.copy(
                        message = if (opened) {
                            "Browser opened. Approve access, then return here. Code: ${deviceLogin.userCode}"
                        } else {
                            "Could not open the browser. Visit ${deviceLogin.authorizationUrl} and enter ${deviceLogin.userCode}."
                        }
                    )
                }
                return@launchSafely
            }
            val start = account.loginStart ?: return@launchSafely
            val opened = client.openAuthorizationUrl(start)
            updateBrowserLogin(accountKey) { it.withBrowserResult(opened) }
        }
    }

    fun startRefresh(accountKey: AccountKey) {
        if (accountKey.isPendingImport) {
            when (accountKey.providerId) {
                ProviderId.CURSOR -> launchSafely("importCursor") { importCursorAccountAndRefresh() }
                ProviderId.GROK -> launchSafely("importGrok") { importGrokAccountAndRefresh() }
                ProviderId.ANTIGRAVITY -> launchSafely("importAntigravity") { importAntigravityAccountAndRefresh() }
                ProviderId.DEVIN -> launchSafely("importDevin") { importDevinAccountAndRefresh() }
                ProviderId.DROID -> launchSafely("importDroid") { importDroidAccountAndRefresh() }
                ProviderId.AMP -> launchSafely("importAmp") { importAmpAccountAndRefresh() }
                ProviderId.CODEX, ProviderId.CLAUDE_CODE -> launchSafely("refresh:${accountKey.providerId.name}") {
                    refresh(accountKey)
                }
            }
            return
        }
        launchSafely("refresh:${accountKey.providerId.name}") { refresh(accountKey) }
    }

    /** Refresh every account currently signed in. Used by manual "Refresh all" + auto-refresh. */
    fun startRefreshAll() {
        launchSafely("refreshAll") {
            val accounts = state.value.accounts.values
                .filter { it.added && (it.authState == AuthState.LoggedIn || it.authState == AuthState.TokenExpired) }
                .map { it.accountKey }
            coroutineScope {
                accounts.forEach { accountKey ->
                    launch { refresh(accountKey) }
                }
            }
        }
    }

    fun startDelete(accountKey: AccountKey) {
        launchSafely("delete:${accountKey.providerId.name}") { delete(accountKey) }
    }

    suspend fun detectAll() {
        val accounts = refreshMutex.withLock {
            val found = client.detectAccounts()
            val known = found.map { it.accountKey }.toSet()
            _state.update { current -> current.copy(accounts = current.accounts.filterKeys { it.isPending || it in known }) }
            for (account in found) client.ifCurrentLogin(account.accountKey, account.login) { email ->
                val cached = usageSnapshotStore.load(account.accountKey)?.asCachedSnapshot(account.authState)
                update(account.accountKey) {
                    it.copy(added = true, authState = account.authState, loginEmail = email, message = null,
                        snapshot = it.snapshot?.takeIf { s -> s.loginTag == account.login } ?: cached)
                }
            }
            found
        }
        coroutineScope {
            accounts.forEach { account ->
                if (account.authState == AuthState.LoggedIn || account.authState == AuthState.TokenExpired) {
                    launch { refresh(account.accountKey, account.login) }
                }
            }
        }
    }

    suspend fun beginLoginAndWait(providerId: ProviderId, reauthorize: AccountKey? = null) {
        when (providerId) {
            ProviderId.GROK -> {
                beginGrokDeviceLoginAndWait()
                return
            }
            ProviderId.CURSOR -> {
                importCursorAccountAndRefresh()
                return
            }
            ProviderId.DEVIN -> {
                importDevinAccountAndRefresh()
                return
            }
            ProviderId.DROID -> {
                beginDroidDeviceLoginAndWait()
                return
            }
            ProviderId.AMP -> {
                beginAmpDeviceLoginAndWait()
                return
            }
            ProviderId.CODEX, ProviderId.CLAUDE_CODE, ProviderId.ANTIGRAVITY -> Unit
        }
        var pendingKey: AccountKey? = null
        var callbackReceived = false
        try {
            val target = reauthorize?.let { key ->
                require(providerId == ProviderId.CODEX && key.providerId == providerId && !key.isPending)
                LoginTarget(key, currentLogin(key) ?: return)
            }
            val loginStart = client.beginLogin(providerId, openBrowser = false, target = target)
            val activePendingKey = AccountKey.pending(providerId, loginStart.state)
            pendingKey = activePendingKey
            update(activePendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Unknown,
                    busy = true,
                    loginStart = loginStart,
                    browserLoginStatus = BrowserLoginStatus.Starting,
                )
            }
            val callbackUri = coroutineScope {
                val callback = async { client.waitForLocalCallback(providerId) }
                delay(250)
                if (callback.isCompleted) {
                    callback.await()
                        ?: throw ProviderException(AuthState.Error, "Failed to start local callback listener, please retry")
                }
                val opened = client.openAuthorizationUrl(loginStart)
                updateBrowserLogin(activePendingKey) { it.withBrowserResult(opened) }
                callback.await()
            }
            if (callbackUri == null) {
                updateBrowserLogin(activePendingKey) {
                    it.copy(
                        busy = false,
                        browserLoginStatus = BrowserLoginStatus.PasteCallback,
                    )
                }
                return
            }
            callbackReceived = true
            finishLogin(activePendingKey, loginStart, callbackUri)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            pendingKey?.let { reportLoginFailure(it, error, allowPaste = !callbackReceived) }
        }
    }

    private fun AccountUiState.withBrowserResult(opened: Boolean) = copy(
        browserLoginStatus = if (opened) BrowserLoginStatus.Waiting else BrowserLoginStatus.BrowserUnavailable,
        message = null,
    )

    // A browser callback or timeout can arrive after the user dismissed the pending row.
    private inline fun updateBrowserLogin(key: AccountKey, transform: (AccountUiState) -> AccountUiState): Boolean {
        _state.update { current ->
            val pending = current.accounts[key] ?: return false
            current.copy(accounts = current.accounts + (key to transform(pending)))
        }
        return true
    }

    private fun reportLoginFailure(key: AccountKey, error: Exception, allowPaste: Boolean) {
        val auth = (error as? ProviderException)?.state ?: AuthState.Error
        val changed = error is LoginTargetChangedException
        platformDebugLog("browser login failed provider=${key.providerId.name} state=$auth")
        updateBrowserLogin(key) { pending ->
            pending.copy(
                authState = auth,
                busy = false,
                loginStart = pending.loginStart.takeIf { allowPaste && !changed },
                browserLoginStatus = if (changed) BrowserLoginStatus.TargetChanged else BrowserLoginStatus.Failed,
                message = (error as? ProviderException)?.message,
            )
        }
    }

    private suspend fun beginGrokDeviceLoginAndWait() {
        val pendingKey = AccountKey.pending(ProviderId.GROK, "device")
        var deviceUi: DeviceCodeLoginStart? = null
        try {
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Unknown,
                    busy = true,
                    loginStart = null,
                    deviceLogin = null,
                    message = "Starting xAI sign-in...",
                )
            }
            val device = client.startGrokDeviceLogin()
            deviceUi = DeviceCodeLoginStart(
                userCode = device.userCode,
                verificationUri = device.verificationUri,
                verificationUriComplete = device.verificationUriComplete,
            )
            update(pendingKey) {
                it.copy(
                    added = true,
                    busy = true,
                    deviceLogin = deviceUi,
                    message = "Approve access in the browser. If asked, enter ${device.userCode}.",
                )
            }
            val opened = client.openUrl(device.authorizationUrl)
            if (!opened) {
                update(pendingKey) {
                    it.copy(
                        added = true,
                        busy = true,
                        deviceLogin = deviceUi,
                        message = "Could not open the browser. Visit ${device.authorizationUrl} and enter ${device.userCode}.",
                    )
                }
            }
            val accountKey = client.completeGrokDeviceLogin(device)
            if (state.value.accounts[pendingKey] == null) return
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Sign-in successful, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ProviderException) {
            platformDebugLog("store grokDeviceLogin provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    deviceLogin = deviceUi,
                    message = safeUserMessage(error, "xAI sign-in failed. Please try again."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store grokDeviceLogin unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    deviceLogin = deviceUi,
                    message = safeUserMessage(error, "xAI sign-in failed. Please try again."),
                )
            }
        }
    }

    private suspend fun beginDroidDeviceLoginAndWait() {
        val pendingKey = AccountKey.pending(ProviderId.DROID, "device")
        var deviceUi: DeviceCodeLoginStart? = null
        try {
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Unknown,
                    busy = true,
                    loginStart = null,
                    deviceLogin = null,
                    message = "Starting Factory sign-in...",
                )
            }
            val device = client.startDroidDeviceLogin()
            deviceUi = DeviceCodeLoginStart(
                userCode = device.userCode,
                verificationUri = device.verificationUri,
                verificationUriComplete = device.verificationUriComplete,
            )
            update(pendingKey) {
                it.copy(
                    added = true,
                    busy = true,
                    deviceLogin = deviceUi,
                    message = "Approve access in the browser. If asked, enter ${device.userCode}.",
                )
            }
            val opened = client.openUrl(device.authorizationUrl)
            if (!opened) {
                update(pendingKey) {
                    it.copy(
                        added = true,
                        busy = true,
                        deviceLogin = deviceUi,
                        message = "Could not open the browser. Visit ${device.authorizationUrl} and enter ${device.userCode}.",
                    )
                }
            }
            val accountKey = client.completeDroidDeviceLogin(device)
            if (state.value.accounts[pendingKey] == null) return
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Sign-in successful, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ProviderException) {
            platformDebugLog("store droidDeviceLogin provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    deviceLogin = deviceUi,
                    message = safeUserMessage(error, "Factory sign-in failed. Please try again."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store droidDeviceLogin unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    deviceLogin = deviceUi,
                    message = safeUserMessage(error, "Factory sign-in failed. Please try again."),
                )
            }
        }
    }

    private suspend fun beginAmpDeviceLoginAndWait() {
        val pendingKey = AccountKey.pending(ProviderId.AMP, "device")
        var deviceUi: DeviceCodeLoginStart? = null
        try {
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Unknown,
                    busy = true,
                    loginStart = null,
                    deviceLogin = null,
                    message = "Starting Amp sign-in...",
                )
            }
            val device = client.startAmpDeviceLogin()
            deviceUi = DeviceCodeLoginStart(
                userCode = device.userCode,
                verificationUri = device.verificationUri,
                verificationUriComplete = device.verificationUriComplete,
            )
            update(pendingKey) {
                it.copy(
                    added = true,
                    busy = true,
                    deviceLogin = deviceUi,
                    message = "Approve access in the browser. If asked, enter ${device.userCode}.",
                )
            }
            val opened = client.openUrl(device.authorizationUrl)
            if (!opened) {
                update(pendingKey) {
                    it.copy(
                        added = true,
                        busy = true,
                        deviceLogin = deviceUi,
                        message = "Could not open the browser. Visit ${device.authorizationUrl} and enter ${device.userCode}.",
                    )
                }
            }
            val accountKey = client.completeAmpDeviceLogin(device)
            if (state.value.accounts[pendingKey] == null) return
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Sign-in successful, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ProviderException) {
            platformDebugLog("store ampDeviceLogin provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    deviceLogin = deviceUi,
                    message = safeUserMessage(error, "Amp sign-in failed. Please try again."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store ampDeviceLogin unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    deviceLogin = deviceUi,
                    message = safeUserMessage(error, "Amp sign-in failed. Please try again."),
                )
            }
        }
    }

    private suspend fun importGrokAccountAndRefresh() {
        val pendingKey = AccountKey.pending(ProviderId.GROK, "import")
        update(pendingKey) {
            it.copy(
                added = true,
                authState = AuthState.Unknown,
                busy = true,
                message = "Reading Grok CLI credentials from ${grokAuthFileHint()}...",
            )
        }
        try {
            val accountKey = client.importGrokAccount()
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Imported Grok credentials, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: ProviderException) {
            platformDebugLog("store importGrok provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Grok credentials."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store importGrok unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Grok credentials."),
                )
            }
        }
    }

    private suspend fun importCursorAccountAndRefresh() {
        val pendingKey = AccountKey.pending(ProviderId.CURSOR, "import")
        update(pendingKey) {
            it.copy(
                added = true,
                authState = AuthState.Unknown,
                busy = true,
                message = "Reading Cursor credentials from ${cursorAuthFileHint()}...",
            )
        }
        try {
            val accountKey = client.importCursorAccount()
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Imported Cursor credentials, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: ProviderException) {
            platformDebugLog("store importCursor provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Cursor credentials."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store importCursor unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Cursor credentials."),
                )
            }
        }
    }

    internal suspend fun importAntigravityAccountAndRefresh() {
        val pendingKey = AccountKey.pending(ProviderId.ANTIGRAVITY, "import")
        update(pendingKey) {
            it.copy(
                added = true,
                authState = AuthState.Unknown,
                busy = true,
                message = "Reading Antigravity CLI credentials from ${antigravityAuthHint()}...",
            )
        }
        try {
            val accountKey = client.importAntigravityAccount()
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Imported Antigravity credentials, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: ProviderException) {
            platformDebugLog("store importAntigravity provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Antigravity credentials."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store importAntigravity unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Antigravity credentials."),
                )
            }
        }
    }

    private suspend fun importDevinAccountAndRefresh() {
        val pendingKey = AccountKey.pending(ProviderId.DEVIN, "import")
        update(pendingKey) {
            it.copy(
                added = true,
                authState = AuthState.Unknown,
                busy = true,
                message = "Reading Devin CLI credentials from ${devinAuthFileHint()}...",
            )
        }
        try {
            val accountKey = client.importDevinAccount()
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Imported Devin credentials, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: ProviderException) {
            platformDebugLog("store importDevin provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Devin credentials."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store importDevin unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Devin credentials."),
                )
            }
        }
    }

    private suspend fun importDroidAccountAndRefresh() {
        val pendingKey = AccountKey.pending(ProviderId.DROID, "import")
        update(pendingKey) {
            it.copy(
                added = true,
                authState = AuthState.Unknown,
                busy = true,
                message = "Reading droid CLI credentials from ${droidAuthFileHint()}...",
            )
        }
        try {
            val accountKey = client.importDroidAccount()
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Imported droid credentials, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: ProviderException) {
            platformDebugLog("store importDroid provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    message = safeUserMessage(error, "Could not import droid credentials."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store importDroid unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    message = safeUserMessage(error, "Could not import droid credentials."),
                )
            }
        }
    }

    internal suspend fun importAmpAccountAndRefresh() {
        val pendingKey = AccountKey.pending(ProviderId.AMP, "import")
        update(pendingKey) {
            it.copy(
                added = true,
                authState = AuthState.Unknown,
                busy = true,
                message = "Reading Amp CLI credentials from ${ampAuthFileHint()}...",
            )
        }
        try {
            val accountKey = client.importAmpAccount()
            replacePendingWithAccount(
                pendingKey = pendingKey,
                accountKey = accountKey,
                message = "Imported Amp credentials, refreshing usage...",
            )
            refresh(accountKey)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ProviderException) {
            platformDebugLog("store importAmp provider error state=${error.state} status=${error.statusCode}")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = error.state,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Amp credentials."),
                )
            }
        } catch (error: Throwable) {
            platformDebugLog("store importAmp unexpected error")
            update(pendingKey) {
                it.copy(
                    added = true,
                    authState = AuthState.Error,
                    busy = false,
                    message = safeUserMessage(error, "Could not import Amp credentials."),
                )
            }
        }
    }

    suspend fun completeLogin(accountKey: AccountKey, callbackUri: String) {
        val pending = state.value.accounts[accountKey]
        val start = pending?.loginStart
            ?: throw ProviderException(AuthState.Error, "No pending sign-in flow to complete")
        if (pending.busy) return
        try {
            finishLogin(accountKey, start, callbackUri)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            reportLoginFailure(accountKey, error, allowPaste = true)
        }
    }

    private suspend fun finishLogin(accountKey: AccountKey, start: OAuthLoginStart, callbackUri: String) {
        val active = updateBrowserLogin(accountKey) { pending ->
            if (pending.loginStart != start || pending.browserLoginStatus == BrowserLoginStatus.Verifying) return
            pending.copy(busy = true, browserLoginStatus = BrowserLoginStatus.Verifying, message = null)
        }
        if (!active) return
        val savedKey = client.completeLogin(
            start,
            callbackUri,
            isPending = { state.value.accounts[accountKey]?.loginStart == start },
        ) { key, email, result ->
            val snapshot = result.getOrNull()
            val error = result.exceptionOrNull()
            val account = AccountUiState(
                accountKey = key,
                added = true,
                loginEmail = email,
                snapshot = snapshot,
                authState = snapshot?.authState ?: (error as? ProviderException)?.state ?: AuthState.Error,
                message = (error as? ProviderException)?.message,
            )
            _state.update { current -> current.copy(accounts = (current.accounts - accountKey) + (key to account)) }
            // The credential has already been saved. A cache failure cannot undo the login.
            if (snapshot != null) {
                try {
                    usageSnapshotStore.save(key, snapshot)
                } catch (error: Exception) {
                    platformDebugLog("Could not cache the first Codex usage reading")
                }
            }
        }
        if (start.providerId == ProviderId.CODEX) return
        replacePendingWithAccount(
            pendingKey = accountKey,
            accountKey = savedKey,
            message = "Sign-in successful, refreshing usage..."
        )
        refresh(savedKey)
    }

    suspend fun currentLogin(key: AccountKey): String? = client.currentLogin(key)

    /** Local and authorized remote callers join the same login's query, including its failure. */
    suspend fun refresh(key: AccountKey, sharedLogin: String? = null): Boolean {
        val work = refreshMutex.withLock {
            val login = currentLogin(key) ?: return false
            if (sharedLogin != null && sharedLogin != login) return false
            activeRefreshes[key]?.takeIf { it.first == login }?.let { return@withLock it.second }
            if (!client.ifCurrentLogin(key, login) { email ->
                update(key) { it.copy(added = true, busy = true, loginEmail = email, message = null,
                    snapshot = it.snapshot?.takeIf { s -> s.loginTag == null || s.loginTag == login }) }
            }) return false
            storeScope.async { refreshOnce(key, login) }.also { activeRefreshes[key] = login to it }
        }
        return work.await() && (sharedLogin == null || currentLogin(key) == sharedLogin)
    }

    private suspend fun refreshOnce(key: AccountKey, login: String): Boolean {
        try {
            // State and cache commit under the same token-store guard as renewal and logout.
            return client.collectUsage(key, login) { snapshot ->
                usageSnapshotStore.save(key, snapshot)
                update(key) { it.copy(added = true, authState = snapshot.authState, snapshot = snapshot, busy = false, message = snapshot.message) }
            } != null
        } catch (e: CancellationException) { throw e }
        catch (error: Exception) {
            val auth = (error as? ProviderException)?.state ?: AuthState.Error
            platformDebugLog("store refresh failed provider=${key.providerId.name} state=$auth")
            client.ifCurrentLogin(key, login) { email ->
                update(key) { it.copy(authState = auth, loginEmail = email, busy = false, message = safeUserMessage(error, "Refresh failed. Please try again.")) }
            }
            return false
        } finally {
            withContext(NonCancellable) {
                refreshMutex.withLock {
                    if (activeRefreshes[key]?.first == login) {
                        activeRefreshes.remove(key)
                        if (state.value.accounts[key]?.busy == true) {
                            val current = currentLogin(key)
                            if (current == null) _state.update { it.copy(accounts = it.accounts - key) }
                            else client.ifCurrentLogin(key, current) { email ->
                                update(key) { if (current == login) it.copy(busy = false) else AccountUiState(key, added = true, loginEmail = email) }
                            }
                        }
                    }
                }
            }
        }
    }

    suspend fun delete(accountKey: AccountKey) {
        if (accountKey.isPending) {
            when (accountKey.providerId) {
                ProviderId.GROK -> {
                    grokDeviceLoginJob?.cancel()
                    grokDeviceLoginJob = null
                }
                ProviderId.AMP -> {
                    ampDeviceLoginJob?.cancel()
                    ampDeviceLoginJob = null
                }
                else -> Unit
            }
        }
        refreshMutex.withLock {
            client.logout(accountKey)
            activeRefreshes.remove(accountKey)
            usageSnapshotStore.delete(accountKey)
            _state.update { current -> current.copy(accounts = current.accounts - accountKey) }
        }
    }

    private fun launchSafely(label: String, block: suspend () -> Unit) {
        storeScope.launch {
            try {
                block()
            } catch (error: Throwable) {
                platformDebugLog("store action failed label=$label")
            }
        }
    }

    private suspend fun replacePendingWithAccount(pendingKey: AccountKey, accountKey: AccountKey, message: String) {
        val login = currentLogin(accountKey) ?: return
        client.ifCurrentLogin(accountKey, login) { email ->
            _state.update { current ->
                val merged = AccountUiState(accountKey, added = true, authState = AuthState.LoggedIn, loginEmail = email, busy = true,
                    snapshot = current.accounts[accountKey]?.snapshot?.takeIf { it.loginTag == login }, message = message)
                current.copy(accounts = (current.accounts - pendingKey) + (accountKey to merged))
            }
        }
    }

    private fun update(accountKey: AccountKey, transform: (AccountUiState) -> AccountUiState) {
        _state.update { current ->
            val existing = current.accounts[accountKey] ?: AccountUiState(accountKey)
            current.copy(accounts = current.accounts + (accountKey to transform(existing)))
        }
    }
}

private fun parseClaudeWindow(id: String, label: String, element: JsonElement?): UsageWindow? {
    if (element == null || element is JsonNull) return null
    val obj = element.jsonObject
    val used = obj["utilization"]?.jsonPrimitive?.doubleOrNull ?: return null
    val resetAt = obj["resets_at"]?.jsonPrimitive?.contentOrNull
        ?.let { runCatching { Instant.parse(it) }.getOrNull() }
    return UsageWindow(
        id = id,
        label = label,
        // Claude reports utilization on a 0–100 percent scale (1 means 1%, not full).
        usedRatio = normalizePercent(used),
        resetsAt = resetAt,
        durationSeconds = inferWindowDurationSeconds(id, label)
    )
}

private fun ProviderUsageSnapshot.asCachedSnapshot(authState: AuthState): ProviderUsageSnapshot {
    return copy(
        authState = authState,
        stale = true,
        loginTag = null,
        quotaIdentity = null,
        quotaTarget = null,
        localQuota = null,
        windows = windows.map { it.copy(source = UsageSource.Cached) }
    )
}

/**
 * Normalize a value known to be a 0–100 percent into a 0–1 ratio.
 *
 * Prefer this for provider fields that are documented/named as percent
 * (`used_percent`, `usedPercent`, `totalPercentUsed`, etc.). Using
 * [normalizeUtilization] on those fields mis-classifies 1% as 100%.
 */
fun normalizePercent(value: Double): Double {
    return (value / 100.0).coerceIn(0.0, 1.0)
}

/**
 * Normalize a value that may already be a 0–1 ratio or a 0–100 percent.
 *
 * Values ≤ 1 are treated as ratios. Prefer [normalizePercent] when the
 * field is known to be percent-scaled, since a true 1% (value `1`) cannot
 * be distinguished from a full ratio here.
 */
fun normalizeUtilization(value: Double): Double {
    return (if (value > 1.0) value / 100.0 else value).coerceIn(0.0, 1.0)
}

fun UsageWindow.projectedUsedRatio(at: Instant = Clock.System.now()): Double? {
    val resetAtMillis = resetsAt?.toEpochMilliseconds() ?: return null
    val durationMillis = (durationSeconds ?: inferWindowDurationSeconds(id, label))
        ?.takeIf { it > 0 }
        ?.let { it * 1_000L }
        ?: return null
    val remainingMillis = resetAtMillis - at.toEpochMilliseconds()
    if (remainingMillis <= 0 || remainingMillis >= durationMillis) return null
    val elapsedRatio = (durationMillis - remainingMillis).toDouble() / durationMillis.toDouble()
    if (elapsedRatio <= 0.0) return null
    return (usedRatio / elapsedRatio).coerceIn(usedRatio, 1.0)
}

private fun inferWindowDurationSeconds(id: String, label: String): Long? {
    return when (id) {
        "primary", "five_hour" -> FIVE_HOUR_SECONDS
        "secondary", "seven_day", "seven_day_sonnet", "seven_day_opus" -> SEVEN_DAY_SECONDS
        "plan-usage", "on-demand", "cursor-auto", "cursor-api" -> THIRTY_DAY_SECONDS
        "antigravity-gemini-session",
        "antigravity-claude-gpt-session",
        "antigravity-gemini-argon-session" -> FIVE_HOUR_SECONDS
        "antigravity-gemini-weekly",
        "antigravity-claude-gpt-weekly",
        "antigravity-gemini-argon-weekly" -> SEVEN_DAY_SECONDS
        "amp-free" -> DAY_SECONDS
        "amp-agent", "amp-orb" -> THIRTY_DAY_SECONDS
        "credits" -> when {
            label.contains("weekly", ignoreCase = true) -> SEVEN_DAY_SECONDS
            label.contains("monthly", ignoreCase = true) -> THIRTY_DAY_SECONDS
            else -> null
        }
        else -> when {
            label.contains("5-hour", ignoreCase = true) -> FIVE_HOUR_SECONDS
            label.contains("7-day", ignoreCase = true) -> SEVEN_DAY_SECONDS
            label.contains("weekly", ignoreCase = true) -> SEVEN_DAY_SECONDS
            label.contains("monthly", ignoreCase = true) -> THIRTY_DAY_SECONDS
            else -> null
        }
    }
}

private fun formatCursorSpend(usedCents: Int?, limitCents: Int?): String? {
    if (usedCents == null || limitCents == null || limitCents <= 0) return null
    return "${formatCursorCents(usedCents)} / ${formatCursorCents(limitCents)} included"
}

fun formatDevinDollars(dollars: Double, prefix: String = "$"): String {
    val cents = kotlin.math.round(dollars * 100).toLong()
    val whole = cents / 100
    val remainder = cents % 100
    return "$prefix$whole.${remainder.toString().padStart(2, '0')}"
}

private fun formatDroidCents(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val abs = kotlin.math.abs(cents)
    val dollars = abs / 100
    val remainder = abs % 100
    return if (remainder == 0L) {
        "$sign$$dollars"
    } else {
        "$sign$$dollars.${remainder.toString().padStart(2, '0')}"
    }
}

private fun formatCursorCents(cents: Int): String {
    val sign = if (cents < 0) "-" else ""
    val abs = kotlin.math.abs(cents)
    val dollars = abs / 100
    val remainder = abs % 100
    return if (remainder == 0) {
        "$sign$$dollars"
    } else {
        "$sign$$dollars.${remainder.toString().padStart(2, '0')}"
    }
}

private const val FIVE_HOUR_SECONDS = 5L * 60L * 60L
private const val DAY_SECONDS = 24L * 60L * 60L
private const val SEVEN_DAY_SECONDS = 7L * 24L * 60L * 60L
private const val THIRTY_DAY_SECONDS = 30L * 24L * 60L * 60L

private object OAuthCallback {
    fun parse(raw: String): ParsedOAuthCallback {
        val url = Url(raw)
        val error = url.parameters["error"]
        val code = url.parameters["code"]
        val state = url.parameters["state"]
        return ParsedOAuthCallback(code = code, state = state, error = error)
    }
}

private data class ParsedOAuthCallback(
    val code: String?,
    val state: String?,
    val error: String?
)

@Serializable
private data class CodexTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("id_token") val idToken: String? = null,
    @SerialName("account_id") val accountId: String? = null,
    @SerialName("expires_in") val expiresIn: Int = 3600
) {
    fun toBundle(): OAuthTokenBundle {
        return OAuthTokenBundle(
            accessToken = accessToken,
            refreshToken = refreshToken,
            idToken = idToken,
            accountId = accountId,
            email = idToken?.jwtStringClaim("email"),
            expiresAtEpochMillis = Clock.System.now().plusSeconds(expiresIn.toLong()).toEpochMilliseconds()
        ).withCodexTarget()
    }
}

@Serializable
private data class ClaudeTokenRequest(
    val code: String,
    val state: String,
    @SerialName("grant_type") val grantType: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("redirect_uri") val redirectUri: String,
    @SerialName("code_verifier") val codeVerifier: String
)

@Serializable
private data class ClaudeRefreshRequest(
    @SerialName("client_id") val clientId: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("grant_type") val grantType: String = "refresh_token"
)

@Serializable
private data class ClaudeTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Int = 3600,
    val scope: String? = null,
    val account: ClaudeAccount? = null,
    val organization: ClaudeOrganization? = null,
) {
    fun toBundle(): OAuthTokenBundle {
        // If omitted, OAuth grants the requested scope. A Console/API-key-only grant is not a subscription login.
        if (scope != null && "user:inference" !in scope.split(' ')) {
            throw ProviderException(AuthState.RequiresRelogin, "Sign in to a Claude subscription to read its usage.")
        }
        return OAuthTokenBundle(
            accessToken = accessToken,
            refreshToken = refreshToken,
            email = account?.emailAddress,
            principalId = account?.uuid?.lowercase(),
            accountId = organization?.uuid?.lowercase(),
            expiresAtEpochMillis = Clock.System.now().plusSeconds(expiresIn.toLong()).toEpochMilliseconds()
        )
    }
}

@Serializable
private data class ClaudeAccount(
    @SerialName("email_address") val emailAddress: String? = null,
    val uuid: String? = null,
)

@Serializable private data class ClaudeOrganization(val uuid: String? = null)

private fun Instant.plusSeconds(seconds: Long): Instant {
    return Instant.fromEpochMilliseconds(toEpochMilliseconds() + seconds * 1000)
}

private fun changedTarget() = ProviderException(AuthState.RequiresRelogin,
    "The account or quota target could not be verified. Sign in or import this account again.")

private fun checkIdentity(before: String?, after: String?) {
    if (before != null && after != null && before != after) throw changedTarget()
}

private fun droidCliSignInEnded() = ProviderException(AuthState.RequiresRelogin,
    "The droid CLI is no longer signed in with this login. Run `droid`, sign in, then import again.")

// Factory and WorkOS give an organization different IDs. Factory's own ID is the droid CLI's
// `active_organization_id`, auth/me's `organization.id` and the `X-Factory-Org-Id` header. WorkOS
// uses `org_...`, the bearer's `org_id` claim, and carries the Factory ID as `external_org_id`.
// A Factory sign-in in QuotaDog stores the WorkOS ID of its own session. A droid CLI import stores
// the CLI's Factory ID, which can also name a sub-organization; Factory and auth/me verify that one.
private fun OAuthTokenBundle.withDroidTarget(): OAuthTokenBundle =
    copy(accountId = accountId ?: accessToken.jwtStringClaim("org_id"))

private fun OAuthTokenBundle.ownsDroidSession() = accountId != null && accountId == accessToken.jwtStringClaim("org_id")

private fun OAuthTokenBundle.droidFactoryOrg(): String? =
    if (ownsDroidSession()) accessToken.jwtStringClaim("external_org_id") else accountId

private fun OAuthTokenBundle.withIdentityFrom(previous: OAuthTokenBundle, provider: ProviderId): OAuthTokenBundle {
    checkIdentity(previous.accountId, accountId)
    checkIdentity(previous.principalId, principalId)
    checkIdentity(previous.apiServerUrl, apiServerUrl)
    for (claim in listOf("iss", "sub", "team_id", "org_id", "organization_id")) {
        val before = listOfNotNull(previous.accessToken.jwtStringClaim(claim), previous.idToken?.jwtStringClaim(claim))
        val after = listOfNotNull(accessToken.jwtStringClaim(claim), idToken?.jwtStringClaim(claim))
        if ((before + after).distinct().size > 1) throw changedTarget()
    }
    // A renewed WorkOS credential must confirm the organization the stored grant requested.
    if (provider == ProviderId.DROID && previous.accountId != null && accountId == null) throw changedTarget()
    return copy(
        refreshToken = refreshToken.ifBlank { previous.refreshToken },
        idToken = idToken ?: previous.idToken,
        accountId = accountId ?: previous.accountId,
        // A restored org is a request hint, not evidence. Never combine it with a lone
        // subscriber UUID from a partial refresh to manufacture a Claude subscription match.
        principalId = if (provider == ProviderId.CLAUDE_CODE && previous.principalId == null && accountId == null) null
            else principalId ?: previous.principalId,
        email = email ?: previous.email,
        apiServerUrl = apiServerUrl ?: previous.apiServerUrl,
        loginGeneration = previous.loginGeneration,
        quotaIdentityHash = previous.quotaIdentityHash,
    )
}

/** This is a request selector from the credential obtained at login, not verified quota identity.
 * Never pick an organization out of an available-workspaces list. Conflicting selectors fail closed. */
private fun OAuthTokenBundle.withCodexTarget(): OAuthTokenBundle {
    val selectors = mutableSetOf<String>()
    val users = mutableSetOf<String>()
    accountId?.let(selectors::add)
    principalId?.let(users::add)
    for (jwt in listOfNotNull(idToken, accessToken)) {
        val auth = jwt.jwtClaims()?.get("https://api.openai.com/auth") ?: continue
        if (auth !is JsonObject) throw changedTarget()
        for ((name, values) in listOf("chatgpt_account_id" to selectors, "chatgpt_user_id" to users, "user_id" to users)) {
            val hint = auth[name] ?: continue
            val text = (hint as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: throw changedTarget()
            values.add(text)
        }
    }
    if (selectors.size > 1 || users.size > 1 || (selectors + users).any { it.isBlank() || it.any { c -> c <= ' ' || c == '\u007f' } }) {
        throw changedTarget()
    }
    return copy(accountId = selectors.singleOrNull(), principalId = users.singleOrNull())
}

private fun String.jwtStringClaim(name: String): String? =
    (jwtClaims()?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun String.jwtClaims(): JsonObject? = split('.').takeIf { it.size == 3 }?.let { parts ->
    runCatching {
        Json.parseToJsonElement(Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1]).decodeToString()).jsonObject
    }.getOrNull()
}
