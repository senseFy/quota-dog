package saien.quotadog.hostsync

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.russhwolf.settings.MapSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.URLProtocol
import kotlinx.coroutines.runBlocking
import saien.quotadog.*
import saien.quotadog.app.App
import java.io.File
import java.util.UUID

internal fun localProviderHttp() = HttpClient(Java) { followRedirects = false }.also { client ->
    client.plugin(HttpSend).intercept { request ->
        request.url.apply { protocol = URLProtocol.HTTP; host = "127.0.0.1"; port = 18788 }
        execute(request)
    }
}

/** Test-only entry point. Neither the normal token store nor the updater/tray is initialized. */
internal class LocalHost(val directory: File) : AutoCloseable {
    private val vault = PilotKeychain(directory)
    val tokens = SettingsTokenStore(MapSettings())
    val snapshots = SettingsUsageSnapshotStore(MapSettings())
    val preferences = AppPreferences(MapSettings())
    private val upstream = localProviderHttp()
    val store = QuotaDogStore(QuotaDogClient(tokenStore = tokens, httpClient = upstream), snapshots)
    val source = AccountKey(ProviderId.DEVIN, vault.read("source") ?: UUID.randomUUID().toString().also { vault.write("source", it) })
    val host: DesktopHost
    init {
        System.load(requireNotNull(System.getenv("QD_LOCAL_TLS_LIBRARY")))
        val identity = vault.identity // Never create an identity to reclaim an existing route.
        if (hostSyncStaging) directory.resolve("relay-bindings.json").writeText(stagingRelayBindings(vault))
        runBlocking {
            for ((key, tag) in listOf(source to "personal", AccountKey(ProviderId.DEVIN, UUID.randomUUID().toString()) to "unshared")) {
                tokens.save(key, OAuthTokenBundle("fixture-$tag", "", email = "owner@example.invalid", expiresAtEpochMillis = Long.MAX_VALUE, apiServerUrl = "http://127.0.0.1:18788"))
            }
        }
        host = DesktopHost(
            client = HttpClient(Java) { followRedirects = false; install(WebSockets) { maxFrameSize = 65552 } },
            identity = identity,
            vault = vault,
            store = store,
            unifiedPolicy = true,
            deviceNameProvider = { preferences.syncDeviceName.value },
            labelProvider = { key, workspace ->
                store.state.value.accounts[key]?.let { account ->
                    shareLabelFor(account, workspace, preferences.emailPrivacyMode.value)
                }
            },
        )
    }
    suspend fun addProvider(provider: ProviderId, origin: String = "mac"): AccountKey {
        val key = tokens.save(provider, OAuthTokenBundle("fixture-${provider.name.lowercase()}-$origin", "", email = "owner@example.invalid",
            expiresAtEpochMillis = Long.MAX_VALUE))
        store.refresh(key)
        return key
    }
    override fun close() { host.close(); upstream.close(); vault.close() }
    fun deleteFixture() { host.close(); upstream.close(); try { vault.deleteFixture() } finally { vault.close() } }
}

fun main() = application {
    val fixture = remember { LocalHost(File(requireNotNull(System.getenv("QD_LOCAL_PROFILE")))) }
    DisposableEffect(fixture) { onDispose { fixture.close() } }
    Window(onCloseRequest = ::exitApplication, title = "QuotaDog · $hostSyncLabel host sync", state = rememberWindowState(width = 1000.dp, height = 800.dp)) {
        LocalHostDashboard(fixture)
    }
}

@Composable internal fun LocalHostDashboard(f: LocalHost) {
    val s by f.host.state.collectAsState()
    var showSync by remember { mutableStateOf(true) }
    var pendingInvite by remember { mutableStateOf(false) }
    LaunchedEffect(s.online, pendingInvite) {
        if (pendingInvite && s.online && s.qr == null && s.digits == null) {
            pendingInvite = false
            f.host.invite()
        }
    }
    val entry = saien.quotadog.app.SyncHeaderEntry(
        title = "Device sync",
        statusText = if (s.phones.isNotEmpty()) "${s.phones.size} paired" else null,
        tone = when {
            s.saveFailed -> saien.quotadog.app.SyncBadgeTone.Warning
            s.online && s.phones.isNotEmpty() -> saien.quotadog.app.SyncBadgeTone.Online
            s.phones.isNotEmpty() -> saien.quotadog.app.SyncBadgeTone.Offline
            else -> saien.quotadog.app.SyncBadgeTone.Neutral
        },
        onOpen = { showSync = true },
    )
    App(
        preferences = f.preferences,
        store = f.store,
        syncEntry = entry,
        syncPeers = s.dashboardPeers(f.host, f.preferences, "Refresh on phone") { "Phone $it" },
        versionLabel = "$hostSyncLabel host-sync build",
        hostSyncContent = {
            MacSyncModal(
                visible = showSync,
                state = s,
                store = f.store,
                preferences = f.preferences,
                host = f.host,
                issue = null,
                pendingInvite = pendingInvite,
                onStartPairing = {
                    if (!s.enabled) f.host.enable()
                    if (s.online) f.host.invite() else pendingInvite = true
                },
                onCancelPairing = {
                    pendingInvite = false
                    f.host.cancelInvite()
                },
                onToggleSync = { if (s.enabled) f.host.pause() else f.host.enable() },
                onDismiss = { showSync = false },
            )
        },
    )
}
