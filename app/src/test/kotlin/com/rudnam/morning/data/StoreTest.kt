package com.rudnam.morning.data

import android.app.Application
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.Settings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class StoreTest {
    @Test fun journalAndItsSwitchSync() = runBlocking {
        val store = Store(RuntimeEnvironment.getApplication())
        val day = "2026-12-15"
        suspend fun journal() = store.mornings.first().single().journal!!

        store.write(day, "one", "")
        val sent = store.pending().mornings.single()
        store.write(day, "one two", "")
        // The answer to the first comes back after the second was typed: it is still to send, from there.
        store.sent(sent, sent.copy(journal = sent.journal!!.copy(base = null)))
        assertEquals("one two" to sent.journal!!.at, journal().text to journal().base)
        val again = store.pending().mornings.single()
        store.sent(again, again.copy(journal = again.journal!!.copy(base = null)))
        assertEquals(0, store.pending().mornings.size)
        assertEquals(null, journal().base)

        val stretch = listOf(RoutineItem("r1", "Stretch"))
        store.updateSettings { it.copy(routine = stretch) }
        val s = store.pending().settings
        assertNotNull(s)
        // Settings from a server that has never heard of the routine leave it be.
        store.received(5, emptyList(), Settings(label = "x", updatedAt = s!!.updatedAt + 1), null)
        assertEquals("x" to stretch, store.settingsNow().let { it.label to it.routine })
        store.received(6, emptyList(), Settings(label = "x", updatedAt = s.updatedAt + 2), emptyList())
        assertEquals(emptyList<RoutineItem>(), store.settingsNow().routine)
    }
}
