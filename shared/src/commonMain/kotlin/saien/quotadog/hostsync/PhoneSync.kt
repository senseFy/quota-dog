package saien.quotadog.hostsync

import io.ktor.client.HttpClient
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import saien.quotadog.AccountKey
import saien.quotadog.ProviderUsageSnapshot
import saien.quotadog.QuotaDogStore
import kotlin.random.Random

/** An outer 403 is an admission failure, not an authenticated instruction to erase a cache. */
class RelayTicketRejected : IOException()

@Serializable private data class SavedHost(val route: String, val pin: String, val token: String,
    val revision: Long = -1, val card: SharedDevin? = null, val confirmed: Boolean = revision >= 0,
    val incoming: ReceivedShares? = null, val outgoing: LocalShares = LocalShares(),
    val policy: SharePolicy = SharePolicy(mode = ShareMode.Off)) {
    val pair get() = digest(token.encodeToByteArray())
    val cards get() = incoming?.cards ?: listOfNotNull(card?.toCard())
}

enum class PhoneNotice {
    Connect, Suspended, Connecting, Paused, ForgetFailed, Disconnected, NetworkRequired, InvalidQr, Verifying, PairingFailed,
    TicketRejected, UpdateRequired, LegacyConnected, Compare, Connected, Updated, Denied, Busy, Failed,
    Revoked, Unavailable, PairingUnconfirmed, Refreshing, RefreshUnconfirmed,
}

data class PhoneState(
    val paired: Boolean = false,
    val online: Boolean = false,
    val digits: String? = null,
    val cards: List<SharedCard> = emptyList(),
    val busyRefs: Set<String> = emptySet(),
    val note: PhoneNotice = PhoneNotice.Connect,
    val pairId: String? = null,
    val peerName: String? = null,
    val grants: Map<AccountKey, GrantPermission> = emptyMap(),
    val workspaceGrants: Map<AccountKey, GrantPermission> = emptyMap(),
    val policy: SharePolicy = SharePolicy(mode = ShareMode.Off),
    val legacy: Boolean = false,
    val clockConflict: Boolean = false,
    // Timed-out request ID → grant ref. Kept only for this session so a late reply can settle it.
    val unconfirmed: Map<String, String> = emptyMap(),
) {
    // The first frame after resume can precede the platform's initial path callback.
    val connecting get() = note == PhoneNotice.Suspended || note == PhoneNotice.Connecting
}

/** Main-thread lifecycle window. Keep an existing session, never a retry loop or a new connection. */
internal class PhoneBackgroundHold(private val scope: CoroutineScope, private val state: StateFlow<PhoneState>) {
    private var timer: Job? = null

    fun start(onTimeout: () -> Unit): Boolean {
        if (!state.value.online) return false
        if (timer == null) timer = scope.launch {
            withTimeoutOrNull(5_000) { state.first { !it.online } }
            onTimeout()
        }
        return true
    }

    fun cancel() {
        timer?.cancel()
        timer = null
    }
}

// This device-local record contains only opaque grant refs and permission levels. It is writable
// independently of the sealed pairing. Neither record alone authorizes a phone-owned source.
const val PHONE_GRANT_LIMITS = "phone-grant-limits-v1"

class PhoneSync(
    private val client: HttpClient,
    private val identity: DeviceIdentity,
    private val vault: SyncVault,
    private var unifiedPolicy: Boolean = false,
    private var deviceNameProvider: (() -> String?)? = null,
    private var labelProvider: ((AccountKey, Boolean) -> String?)? = null,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher.limitedParallelism(1))
    private var saved = vault.read("host")?.let { syncJson.decodeFromString<SavedHost>(it) }
    private val ui = MutableStateFlow(savedState())
    val state = ui.asStateFlow()
    private val background = PhoneBackgroundHold(CoroutineScope(scope.coroutineContext + Dispatchers.Main), state)
    private var running: Job? = null
    private var network: Long? = null
    private var suspended = true
    private var session: SecureChannel? = null
    private var stream: ShareStream? = null
    private var store: QuotaDogStore? = null
    private var observer: Job? = null
    private var storagePaused = false

    init {
        saved?.takeIf { it.outgoing.entries.isNotEmpty() }?.let { host ->
            val limits = vault.read(PHONE_GRANT_LIMITS)?.let { syncJson.decodeFromString<Map<String, Access>>(it) }.orEmpty()
            val capped = host.outgoing.entries.mapNotNull { grant ->
                val access = minOf(grant.access, limits[grant.ref] ?: Access.Off)
                grant.copy(access = access).takeUnless { access == Access.Off }
            }
            val migratedPolicy = when {
                capped.isEmpty() -> host.policy.copy(mode = ShareMode.Off)
                // Upgrade from 1.0.21 where outgoing grants existed before SharePolicy was persisted.
                host.policy.mode == ShareMode.Off -> SharePolicy(
                    mode = ShareMode.Selected,
                    access = if (capped.all { it.access == Access.View }) Access.View else Access.Refresh,
                    selectedAccounts = capped.filter { !it.workspace }.mapTo(mutableSetOf()) { it.key },
                    selectedWorkspaces = capped.filter { it.workspace }.mapTo(mutableSetOf()) { it.key },
                )
                else -> host.policy
            }
            if (capped != host.outgoing.entries) {
                saveGrants(host.copy(policy = migratedPolicy), LocalShares(host.outgoing.revision + 1, capped))
            } else if (migratedPolicy != host.policy) {
                saveGrants(host.copy(policy = migratedPolicy), host.outgoing)
            }
        }
    }

    private fun savedState() = PhoneState(paired = saved?.confirmed == true, cards = saved?.cards.orEmpty(),
        note = if (saved?.confirmed == true) PhoneNotice.Suspended else PhoneNotice.Connect,
        pairId = saved?.pair, peerName = saved?.incoming?.deviceName,
        grants = saved?.outgoing?.permissions(false).orEmpty(), workspaceGrants = saved?.outgoing?.permissions(true).orEmpty(),
        policy = saved?.policy ?: SharePolicy(mode = ShareMode.Off),
        clockConflict = saved?.incoming?.clockConflict == true)

    fun bindSyncConfig(
        unified: Boolean = true,
        deviceName: (() -> String?)? = null,
        labelFor: ((AccountKey, Boolean) -> String?)? = null,
    ) { scope.launch {
        unifiedPolicy = unified
        deviceNameProvider = deviceName
        labelProvider = labelFor
        publishLocal()
    } }

    fun notifyMetadataChanged() { scope.launch { publishLocal() } }

    fun bindStore(value: QuotaDogStore) { scope.launch {
        if (value === store) return@launch
        observer?.cancel(); store = value
        observer = scope.launch { value.state.collect { publishLocal() } }
    } }

    fun matchFor(snapshot: ProviderUsageSnapshot): String? = saved?.let { matchForPair(it.pair, snapshot) }

    private suspend fun publishLocal() {
        val host = saved ?: return
        if (storagePaused) return
        val local = store ?: run {
            if (host.outgoing.entries.isEmpty()) stream?.publish(host.outgoing, null, deviceNameProvider?.invoke(), labelProvider)
            return
        }
        val valid = if (unifiedPolicy) host.outgoing.reconcile(host.pair, host.policy, local) else host.outgoing.valid(local)
        val latest = saved ?: return
        if (storagePaused || latest.token != host.token || latest.outgoing !== host.outgoing) return
        if (valid !== host.outgoing && !saveGrants(latest, valid)) return
        stream?.publish(valid, local, deviceNameProvider?.invoke(), labelProvider)
    }

    private fun saveGrants(host: SavedHost, shares: LocalShares): Boolean {
        val candidate = host.copy(outgoing = shares)
        val limitsSaved = if (!storagePaused && host.outgoing.revision == shares.revision && host.policy == candidate.policy) true else try {
            vault.write(PHONE_GRANT_LIMITS, syncJson.encodeToString(shares.entries.associate { it.ref to it.access })); true
        } catch (_: Exception) { false }
        // Attempt both writes. If either one fails, a withdrawal in the other still caps a cold start.
        val pairingSaved = try { save(candidate); true } catch (_: Exception) { false }
        if (!limitsSaved || !pairingSaved) {
            saved = candidate // Unrelated edits and reconnects must retry this intent, not the old permissions.
            storagePaused = true; running?.cancel()
            ui.value = savedState().copy(note = PhoneNotice.Paused)
            return false
        }
        storagePaused = false
        ui.value = ui.value.copy(grants = shares.permissions(false), workspaceGrants = shares.permissions(true), policy = candidate.policy)
        return true
    }

    fun updatePolicy(pairId: String?, nextPolicy: SharePolicy) { scope.launch {
        if (storagePaused) running?.join()
        val latest = saved?.takeIf { it.confirmed && it.pair == pairId } ?: return@launch
        val local = store
        val nextShares = if (local != null) latest.outgoing.reconcile(latest.pair, nextPolicy, local)
            else if (nextPolicy.mode == ShareMode.Off || nextPolicy.access == Access.Off) {
                if (latest.outgoing.entries.isEmpty()) latest.outgoing else LocalShares(latest.outgoing.revision + 1)
            } else latest.outgoing
        if (latest.policy == nextPolicy && nextShares === latest.outgoing && !storagePaused) return@launch
        if (!saveGrants(latest.copy(policy = nextPolicy), nextShares)) return@launch
        publishLocal(); reconnect()
    } }

    fun setAccess(pairId: String?, edit: GrantEdit) { scope.launch {
        if (storagePaused) running?.join()
        val source = edit.checkedSource(store)
        val latest = saved?.takeIf { it.confirmed && it.pair == pairId } ?: return@launch
        val next = latest.outgoing.change(latest.pair, edit, source)
        if (next === latest.outgoing && !storagePaused || !saveGrants(latest, next)) return@launch
        publishLocal(); reconnect()
    } }

    private fun save(host: SavedHost?) {
        vault.write("host", host?.let { syncJson.encodeToString(it) }); saved = host
    }

    fun holdInBackground(onTimeout: () -> Unit) = background.start(onTimeout)

    /** Null is a real loss of connectivity. A different default network needs a fresh TLS session. */
    fun useNetwork(handle: Long?) { changeNetwork(handle, suspendSync = false) }

    fun pause() = changeNetwork(null, suspendSync = true)

    private fun changeNetwork(handle: Long?, suspendSync: Boolean): Job {
        background.cancel()
        return scope.launch {
            if (network == handle && suspended == suspendSync) return@launch
            network = handle
            suspended = suspendSync
            // Revoke the old session's controls immediately, even if closing its socket takes time.
            if (handle == null) disconnected()
            else if (ui.value.online) ui.value = savedState().copy(note = PhoneNotice.Connecting)

            val old = running
            old?.cancelAndJoin()
            if (running !== old) return@launch
            running = null
            if (saved == null && old != null) ui.value = PhoneState()
            reconnect() // A newer path or pause can arrive during cancellation. Use the latest.
        }
    }

    private suspend fun clearPairing(note: PhoneNotice): Boolean {
        running?.cancelAndJoin(); running = null
        saved?.takeIf { it.outgoing.entries.isNotEmpty() || storagePaused }?.let {
            if (!saveGrants(it, LocalShares(it.outgoing.revision + 1))) return false
        }
        try { save(null) } catch (_: Exception) {
            ui.value = savedState().copy(note = PhoneNotice.ForgetFailed)
            return false
        }
        storagePaused = false
        ui.value = PhoneState(note = note)
        return true
    }
    fun forget() { scope.launch { clearPairing(PhoneNotice.Disconnected) } }
    fun cancelPairing() { scope.launch {
        if (saved?.confirmed == true) return@launch
        clearPairing(PhoneNotice.Connect)
    } }
    fun pair(qr: String) { scope.launch {
        if (saved?.confirmed == true || (saved == null && running?.isActive == true)) return@launch
        if (network == null) { ui.value = PhoneState(note = PhoneNotice.NetworkRequired); return@launch }
        val invite = Invite.parse(qr)
        if (invite == null) { ui.value = PhoneState(note = PhoneNotice.InvalidQr); return@launch }
        if (saved != null) {
            if (!clearPairing(PhoneNotice.Connect)) return@launch // Replace an unfinished ticket.
            if (network == null) { ui.value = PhoneState(note = PhoneNotice.NetworkRequired); return@launch }
        }
        running = scope.launch {
            ui.value = PhoneState(note = PhoneNotice.Verifying)
            try { withTimeout(300_000) { talk(invite, null) } }
            catch (e: Exception) { currentCoroutineContext().ensureActive(); localFailure("enrollment", e) }
            if (saved == null) ui.value = PhoneState(note = PhoneNotice.PairingFailed)
            running = null
            reconnect()
        }
    } }

    private fun reconnect() {
        val pending = saved ?: return
        if (network == null || running?.isCompleted == false) return
        if (storagePaused && !saveGrants(pending, pending.outgoing)) return
        ui.value = savedState().copy(note = if (pending.confirmed) PhoneNotice.Connecting else PhoneNotice.PairingUnconfirmed)
        running = scope.launch {
            var wait = 1_000L
            while (isActive) {
                val host = saved ?: break
                try { talk(null, host) { wait = 1_000 } }
                catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    if (host.confirmed && generateSequence<Throwable>(e) { it.cause }.any { it is RelayTicketRejected }) {
                        ui.value = savedState().copy(note = PhoneNotice.TicketRejected)
                        break
                    }
                    localFailure("reconnect", e)
                }
                if (saved == null) break
                disconnected()
                delay(wait + Random.nextInt(400)); wait = (wait * 2).coerceAtMost(60_000)
            }
        }
    }

    private suspend fun talk(invite: Invite?, host: SavedHost?, connected: () -> Unit = {}): Unit = coroutineScope {
        // Only the first attempt gets a presentation grace period. A slow handshake can still succeed.
        val grace = if (ui.value.note == PhoneNotice.Connecting) launch {
            delay(3_000)
            disconnected()
        } else null
        val ws = withTimeout(10_000) { client.connect(invite?.route ?: host!!.route, if (invite == null) "device" else "enroll", host?.token) }
        try {
            SecureChannel(false, identity, invite?.pin ?: host!!.pin) { ws.emit(Frame.Binary(true, it)) }.use { tls ->
                suspend fun read(): List<Msg> {
                    val frame = ws.incoming.receive() as? Frame.Binary ?: error("Expected relay data")
                    return tls.receive(frame.data)
                }
                tls.flush()
                withTimeout(10_000) { while (tls.peer == null) check(read().isEmpty()) }
                if (invite != null) tls.send(Msg.Enroll(invite.secret)) else {
                    tls.send(Msg.Sync)
                    tls.send(Msg.Refresh(CAPABILITIES, "1", -1))
                }
                val link = ShareStream(tls, initialSequence = 2L)
                var legacy: Msg.Manifest? = null
                var legacyOnly = false
                var receivedManifest = false
                var compared = false
                var metaNegotiated = false
                fun withGrants(cards: List<SharedCard>): PhoneState {
                    val allowed = cards.filter { it.access == Access.Refresh }.mapTo(mutableSetOf()) { it.ref }
                    link.pending.values.retainAll(allowed)
                    if (legacyPending?.second !in allowed) legacyPending = null
                    return ui.value.copy(
                        cards = cards,
                        busyRefs = ui.value.busyRefs.intersect(allowed),
                        unconfirmed = ui.value.unconfirmed.filterValues { it in allowed },
                    )
                }
                fun receiveLegacy(msg: Msg.Manifest) {
                    val old = checkNotNull(saved)
                    if (old.incoming != null) {
                        // A downgraded Mac cannot withdraw the v2 list. Keep the cache and don't
                        // send a v2 request to an endpoint that can't interpret its permissions.
                        grace?.cancel()
                        ui.value = savedState().copy(note = PhoneNotice.UpdateRequired, legacy = true)
                        receivedManifest = true; return
                    }
                    if (msg.revision < old.revision) return
                    val incoming = msg.card
                    check(incoming == null || (incoming.ref.isHex(16) && incoming.access != Access.Off))
                    val prior = old.card?.takeIf { it.ref == incoming?.ref }?.reading
                    val reading = if (prior != null && prior.collectedAt >= (incoming?.reading?.collectedAt ?: Long.MIN_VALUE)) prior else incoming?.reading
                    val card = incoming?.copy(reading = reading)
                    if (!old.confirmed || old.card != card || old.revision != msg.revision) save(old.copy(revision = msg.revision, card = card, confirmed = true))
                    grace?.cancel()
                    if (!receivedManifest) connected()
                    receivedManifest = true; session = tls
                    ui.value = withGrants(saved!!.cards).copy(paired = true, online = true, legacy = true, note = PhoneNotice.LegacyConnected)
                }
                while (true) {
                    val messages = if (invite == null && !receivedManifest) withTimeout(10_000) { read() } else read()
                    for (msg in messages) {
                        if (invite != null) when (msg) {
                            is Msg.Compare -> {
                                check(!compared && msg.digits.matches(Regex("[0-9]{6}")))
                                compared = true; ui.value = PhoneState(digits = msg.digits, note = PhoneNotice.Compare)
                            }
                            is Msg.Grant -> {
                                check(compared && saved == null && msg.token.isHex(32))
                                save(SavedHost(invite.route, invite.pin, msg.token)); tls.send(Msg.Stored)
                            }
                            Msg.Paired -> { save(checkNotNull(saved).copy(confirmed = true)); return@coroutineScope }
                            else -> error("No account data during enrollment")
                        } else when (msg) {
                            is Msg.Manifest -> {
                                check(stream == null); legacy = msg
                                if (legacyOnly) receiveLegacy(msg)
                            }
                            Msg.Ready -> {
                                check(legacy != null && !receivedManifest && stream == null)
                                stream = link
                                tls.send(Msg.Refresh(CAPABILITIES_META, "2", -1))
                                publishLocal()
                            }
                            is Msg.Sources -> {
                                check(stream === link)
                                val old = checkNotNull(saved)
                                val received = old.incoming ?: ReceivedShares(cards = old.cards)
                                check(msg.revision >= received.revision || receivedManifest)
                                val next = received.manifest(msg)
                                if (old.incoming != next || !old.confirmed) save(old.copy(card = null, revision = -1, incoming = next, confirmed = true))
                                val note = if (!receivedManifest || received.revision != next.revision) PhoneNotice.Connected else ui.value.note
                                grace?.cancel()
                                if (!receivedManifest) connected()
                                receivedManifest = true; link.receivedManifest = true; session = tls
                                ui.value = withGrants(next.cards).copy(paired = true, online = true, digits = null, note = note, legacy = false,
                                    peerName = next.deviceName, clockConflict = next.clockConflict)
                            }
                            is Msg.Observation -> {
                                check(stream === link && receivedManifest)
                                val old = checkNotNull(saved); val current = checkNotNull(old.incoming)
                                val next = current.observation(msg)
                                if (next !== current) { save(old.copy(incoming = next)); ui.value = ui.value.copy(cards = next.cards, clockConflict = next.clockConflict) }
                            }
                            is Msg.Refresh -> {
                                check(stream === link && receivedManifest); link.checkSequence(msg)
                                launch {
                                    val status = refreshGranted(store, msg) { saved?.outgoing?.takeIf { stream === link && !storagePaused && session === tls } }
                                    if (stream === link && !storagePaused) publishLocal()
                                    if (stream === link && !storagePaused && session === tls) tls.send(Msg.Result(msg.id, status))
                                }
                            }
                            is Msg.Result -> if (!receivedManifest && msg.id == "1" && msg.status == RefreshStatus.Denied && stream == null) {
                                legacyOnly = true; receiveLegacy(checkNotNull(legacy))
                            } else if (stream === link && !metaNegotiated && msg.id == "2") {
                                metaNegotiated = true
                                if (msg.status == RefreshStatus.Updated) {
                                    link.sendMetadata = true
                                    publishLocal()
                                }
                            } else if (receivedManifest) {
                                val ref = link.pending.remove(msg.id) ?: legacyPending?.takeIf { it.first == msg.id }?.second
                                    ?: ui.value.unconfirmed[msg.id] ?: continue
                                if (legacyPending?.first == msg.id) legacyPending = null
                                ui.value = ui.value.copy(
                                    busyRefs = ui.value.busyRefs - ref,
                                    unconfirmed = ui.value.unconfirmed - msg.id,
                                    note = when (msg.status) {
                                        RefreshStatus.Updated -> PhoneNotice.Updated
                                        RefreshStatus.Denied -> PhoneNotice.Denied
                                        RefreshStatus.Busy -> PhoneNotice.Busy
                                        RefreshStatus.Failed -> PhoneNotice.Failed
                                    },
                                )
                            }
                            Msg.Revoked -> { save(null); ui.value = PhoneState(note = PhoneNotice.Revoked); return@coroutineScope }
                            else -> error("Unexpected sync message")
                        }
                    }
                }
            }
        } finally {
            coroutineContext.cancelChildren()
            session = null; stream = null; legacyPending = null
            // Darwin needs a Close frame to retire the native socket. Cancellation alone can leave it live.
            withContext(NonCancellable) {
                withTimeoutOrNull(500) { ws.close(); ws.coroutineContext.job.join() }
            }
            ws.cancel()
        }
    }

    private fun disconnected() {
        val host = saved ?: return
        val note = when {
            storagePaused -> PhoneNotice.Paused
            ui.value.note in setOf(PhoneNotice.TicketRejected, PhoneNotice.UpdateRequired, PhoneNotice.ForgetFailed) -> ui.value.note
            suspended && host.confirmed -> PhoneNotice.Suspended
            host.confirmed -> PhoneNotice.Unavailable
            else -> PhoneNotice.PairingUnconfirmed
        }
        ui.value = savedState().copy(note = note)
    }

    private var legacySequence = 1L
    private var legacyPending: Pair<String, String>? = null // request ID → ref, one outstanding on a v1 host
    fun refresh(ref: String) { scope.launch {
        if (!ui.value.online || running?.isActive != true) return@launch
        val card = ui.value.cards.find { it.ref == ref && it.access == Access.Refresh } ?: return@launch
        val ch = session ?: return@launch
        val host = saved ?: return@launch
        val link = stream
        val id = if (link == null) {
            if (!ui.value.legacy || legacyPending != null) return@launch
            (++legacySequence).toString().also { ch.send(Msg.Refresh(ref, it, host.revision)); legacyPending = it to ref }
        } else link.request(card, host.incoming?.revision ?: return@launch) ?: return@launch
        ui.value = ui.value.copy(
            busyRefs = ui.value.busyRefs + ref,
            unconfirmed = ui.value.unconfirmed.filterValues { it != ref },
            note = PhoneNotice.Refreshing,
        )
        delay(30_000)
        if (session === ch && (link?.pending?.remove(id) != null || legacyPending?.first == id)) {
            if (legacyPending?.first == id) legacyPending = null
            ui.value = ui.value.copy(
                busyRefs = ui.value.busyRefs - ref,
                unconfirmed = ui.value.unconfirmed + (id to ref),
                note = PhoneNotice.RefreshUnconfirmed,
            )
        }
    } }
    override fun close() { scope.cancel(); client.close() }
}
