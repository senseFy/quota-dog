package saien.quotadog

import com.russhwolf.settings.MapSettings
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import saien.quotadog.hostsync.Access
import saien.quotadog.hostsync.LocalShares
import saien.quotadog.hostsync.ShareMode
import saien.quotadog.hostsync.SharePolicy
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharePolicyReconcileTest {
    private val pair = "aa".repeat(32)

    @Test
    fun reconcileEnforcesUnifiedPolicyPreservesRefsAndMintsFreshRefsAfterWithdrawal() = runBlocking {
        val api = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        api.createContext("/exa.seat_management_pb.SeatManagementService/GetUserStatus") { exchange ->
            val request = exchange.requestBody.bufferedReader().use { it.readText() }
            val remaining = if ("acct-a" in request) 70 else 40
            val body = """{"userStatus":{"planStatus":{"dailyQuotaRemainingPercent":$remaining}}}""".encodeToByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        api.start()
        try {
            createHttpClient().use { http ->
                val tokens = SettingsTokenStore(MapSettings())
                val snapshots = SettingsUsageSnapshotStore(MapSettings())
                val store = QuotaDogStore(QuotaDogClient(tokenStore = tokens, httpClient = http), snapshots)
                val origin = "http://127.0.0.1:${api.address.port}"
                val a = tokens.save(ProviderId.DEVIN, OAuthTokenBundle("acct-a", "", email = "a@work.io", expiresAtEpochMillis = Long.MAX_VALUE, apiServerUrl = origin))
                val b = tokens.save(ProviderId.DEVIN, OAuthTokenBundle("acct-b", "", email = "b@home.io", expiresAtEpochMillis = Long.MAX_VALUE, apiServerUrl = origin))
                store.detectAll()

                // 1. All accounts + Refresh -> both accounts automatically granted.
                val allRefresh = SharePolicy(mode = ShareMode.All, access = Access.Refresh)
                val s1 = LocalShares().reconcile(pair, allRefresh, store)
                assertEquals(1L, s1.revision)
                assertEquals(setOf(a, b), s1.entries.map { it.key }.toSet())
                assertTrue(s1.entries.all { it.access == Access.Refresh })
                val refA = s1.entries.single { it.key == a }.ref
                val refB = s1.entries.single { it.key == b }.ref

                // 2. Idempotent reconcile keeps refs and revision stable.
                val s2 = s1.reconcile(pair, allRefresh, store)
                assertEquals(s1.revision, s2.revision)
                assertEquals(s1.entries, s2.entries)

                // 3. Labels are populated only when labelFor is supplied.
                val labeled = s2.cards(store) { key, _ -> if (key == a) "a@work.io" else "b@home.io" }
                assertEquals(setOf("a@work.io", "b@home.io"), labeled.map { it.label }.toSet())
                val unlabeled = s2.cards(store, labelFor = null)
                assertTrue(unlabeled.all { it.label == null })

                // 4. Switching Refresh -> View keeps refs and increments revision.
                val s3 = s2.reconcile(pair, allRefresh.copy(access = Access.View), store)
                assertEquals(s2.revision + 1, s3.revision)
                assertEquals(refA, s3.entries.single { it.key == a }.ref)
                assertEquals(refB, s3.entries.single { it.key == b }.ref)
                assertTrue(s3.entries.all { it.access == Access.View })

                // 5. Switching to Selected(a) drops b while keeping a's ref.
                val s4 = s3.reconcile(pair, SharePolicy(mode = ShareMode.Selected, access = Access.Refresh, selectedAccounts = setOf(a)), store)
                assertEquals(s3.revision + 1, s4.revision)
                assertEquals(listOf(a), s4.entries.map { it.key })
                assertEquals(refA, s4.entries.single().ref)
                assertEquals(Access.Refresh, s4.entries.single().access)

                // 6. Turning Off removes all grants; re-enabling mints brand new refs.
                val s5 = s4.reconcile(pair, SharePolicy(mode = ShareMode.Off), store)
                assertEquals(s4.revision + 1, s5.revision)
                assertTrue(s5.entries.isEmpty())

                val s6 = s5.reconcile(pair, allRefresh, store)
                assertEquals(s5.revision + 1, s6.revision)
                assertEquals(setOf(a, b), s6.entries.map { it.key }.toSet())
                assertNotEquals(refA, s6.entries.single { it.key == a }.ref)
                assertNotEquals(refB, s6.entries.single { it.key == b }.ref)

                // 7. Deleting local account b drops its grant automatically.
                store.delete(b)
                val s7 = s6.reconcile(pair, allRefresh, store)
                assertEquals(s6.revision + 1, s7.revision)
                assertEquals(listOf(a), s7.entries.map { it.key })
                assertNull(s7.entries.find { it.key == b })
            }
        } finally {
            api.stop(0)
        }
    }
}
