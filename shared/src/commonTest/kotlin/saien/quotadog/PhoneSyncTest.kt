package saien.quotadog

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import saien.quotadog.hostsync.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneSyncTest {
    @Test fun quickReturnCancelsTheHoldAndRepeatedBackgroundDoesNotExtendIt() = runTest {
        val state = MutableStateFlow(PhoneState(paired = true, online = true))
        val hold = PhoneBackgroundHold(this, state)
        val stops = mutableListOf<Long>()
        fun background() = hold.start { stops += currentTime }

        assertTrue(background())
        advanceTimeBy(4_999)
        hold.cancel()
        advanceTimeBy(2_000)
        assertTrue(stops.isEmpty())

        assertTrue(background())
        advanceTimeBy(2_000)
        assertTrue(background())
        advanceTimeBy(3_000)
        assertTrue(stops.isEmpty())
        runCurrent()
        assertEquals(listOf(11_999L), stops)
    }

    @Test fun onlyLiveSessionsAreHeldAndSocketLossEndsTheHoldEarly() = runTest {
        val state = MutableStateFlow(PhoneState(paired = true, note = PhoneNotice.Connecting))
        val hold = PhoneBackgroundHold(this, state)
        var stops = 0
        assertFalse(hold.start { stops++ })
        state.value = PhoneState(paired = true, online = true)
        assertTrue(hold.start { stops++ })
        advanceTimeBy(500)
        state.value = PhoneState(paired = true, note = PhoneNotice.Unavailable)
        runCurrent()
        assertEquals(1, stops)
        advanceTimeBy(6_000)
        assertEquals(1, stops)
    }

    // Stop at the WebSocket upgrade, before a socket, TLS or provider request can be made.
    private fun TestScope.phone(upgrade: suspend () -> Nothing): PhoneSync {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val client = HttpClient {
            engine { dispatcher = testDispatcher }
            install(WebSockets)
        }
        client.plugin(HttpSend).intercept { upgrade() }
        val vault = object : SyncVault {
            var host: String? = """{"route":"${"ab".repeat(16)}","pin":"${"aa".repeat(32)}","token":"${"cc".repeat(32)}",
                "revision":1,"card":{"ref":"${"01".repeat(16)}","access":"Refresh","reading":{"collectedAt":99,
                "daily":{"used":0.4,"resetsAt":null},"weekly":null,"extraUsd":null}}}"""
            override fun read(key: String) = host.takeIf { key == "host" }
            override fun write(key: String, value: String?) { if (key == "host") host = value }
        }
        return PhoneSync(client, DeviceIdentity(byteArrayOf(1)) { error("Unexpected signature") }, vault, dispatcher = testDispatcher)
    }

    @Test fun cachedColdStartAndResumeHaveOneGracePeriodPerNetwork() = runTest {
        var attempts = 0
        phone { attempts++; delay(9_000); error("503") }.use { phone ->
            val state = phone.state
            assertTrue(state.value.connecting)
            val cards = state.value.cards
            assertEquals(99L, cards.single().reading?.collectedAt)
            phone.useNetwork(1)
            advanceTimeBy(2_999)
            assertEquals(PhoneNotice.Connecting, state.value.note)
            assertFalse(state.value.online)
            phone.useNetwork(1)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(PhoneNotice.Unavailable, state.value.note)
            assertEquals(1, attempts)
            phone.pause()
            runCurrent()
            assertEquals(PhoneNotice.Suspended, state.value.note)
            assertFalse(state.value.online)
            phone.useNetwork(1)
            advanceTimeBy(2_500)
            phone.useNetwork(2)
            advanceTimeBy(1_000)
            assertEquals(3, attempts)
            assertEquals(PhoneNotice.Connecting, state.value.note)
            phone.pause()
            advanceTimeBy(10_000)
            assertEquals(PhoneNotice.Suspended, state.value.note)
            assertEquals(cards, state.value.cards)
            assertEquals(3, attempts)
        }
    }

    @Test fun pausingDuringUpgradeCancelsTheRequestBeforeResuming() = runTest {
        var active = 0
        phone {
            active++
            try { awaitCancellation() } finally { active-- }
        }.use { phone ->
            phone.useNetwork(1)
            runCurrent()
            assertEquals(1, active)
            phone.pause()
            runCurrent()
            assertEquals(0, active)
            phone.useNetwork(1)
            runCurrent()
            assertEquals(1, active)
            phone.useNetwork(2)
            runCurrent()
            assertEquals(1, active)
        }
        runCurrent()
        assertEquals(0, active)
    }

    @Test fun networkLossIsImmediateBeforeFirstConnectionAndWhileTheOldRequestIsClosing() = runTest {
        var attempts = 0
        phone {
            attempts++
            try { awaitCancellation() } finally { withContext(NonCancellable) { delay(500) } }
        }.use { phone ->
            phone.useNetwork(null)
            runCurrent()
            assertEquals(PhoneNotice.Unavailable, phone.state.value.note)
            phone.useNetwork(1)
            runCurrent()
            assertTrue(phone.state.value.connecting)
            phone.useNetwork(null)
            runCurrent()
            assertEquals(PhoneNotice.Unavailable, phone.state.value.note)
            assertFalse(phone.state.value.online)
            assertFalse(phone.state.value.connecting)
            phone.useNetwork(2)
            phone.pause()
            advanceTimeBy(1_000)
            assertEquals(PhoneNotice.Suspended, phone.state.value.note)
            assertEquals(1, attempts)
        }
    }

    @Test fun firstFailureEndsGraceAndBackoffDoesNotFlashConnecting() = runTest {
        var attempts = 0
        phone { if (++attempts > 1) delay(5_000); error("503") }.use { phone ->
            phone.useNetwork(1)
            runCurrent()
            assertEquals(PhoneNotice.Unavailable, phone.state.value.note)
            advanceTimeBy(1_500)
            assertEquals(2, attempts)
            assertEquals(PhoneNotice.Unavailable, phone.state.value.note)
            phone.forget()
            advanceTimeBy(10_000)
            assertEquals(PhoneNotice.Disconnected, phone.state.value.note)
            assertTrue(phone.state.value.cards.isEmpty())
        }
    }

    @Test fun rejectionSurvivesTheDeadlineAndSuspensionWithoutErasingCachedReadings() = runTest {
        var attempts = 0
        phone { attempts++; throw RelayTicketRejected() }.use { phone ->
            phone.useNetwork(1)
            advanceTimeBy(5_000)
            phone.pause()
            runCurrent()
            assertEquals(1, attempts)
            assertEquals(PhoneNotice.TicketRejected, phone.state.value.note)
            assertEquals(99L, phone.state.value.cards.single().reading?.collectedAt)
        }
    }
}
