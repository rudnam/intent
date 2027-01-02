package com.rudnam.morning.data

import android.app.Application
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.Settings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import com.rudnam.morning.model.Morning
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class StoreTest {
    private val store = Store(RuntimeEnvironment.getApplication())

    @Test fun whatWasWrittenAboutADayIsKept() = runBlocking {
        val day = "2026-12-15"
        val entry = Json.parseToJsonElement("""{"text":"one","mood":4,"at":5}""").jsonObject
        store.received(1, listOf(Morning(day, journal = entry)), null, null)
        store.tick(day, "r1", true)
        val sent = store.pending().mornings.single()
        assertEquals(entry, sent.journal)
        store.tick(day, "r2", true)
        // The answer to the first comes back after the second: the tick is still to send, the entry as the server has it.
        val newer = Json.parseToJsonElement("""{"text":"one two","at":6}""").jsonObject
        store.sent(sent, sent.copy(journal = newer))
        val again = store.pending().mornings.single()
        assertEquals(newer to setOf("r1", "r2"), again.journal to again.routine.keys)
        store.sent(again, again)
        assertEquals(0, store.pending().mornings.size)
    }

    /** A phone updated from before habits dropped what it didn't know of them. */
    @Test fun anUpdatedPhoneAsksForItsHabitsAgain() = runBlocking {
        val old = listOf(Habit("g", "Gym"))
        val full = listOf(Habit("g", "Gym", times = 3))
        store.updateSettings { Settings(label = "a", updatedAt = 7) }
        store.received(9, emptyList(), null, null)
        store.updateSettings { it.copy(label = "b", updatedAt = 8) }
        assertEquals(0L to 0, store.pending().let { it.rev to it.settings!!.v })
        store.settingsSent(8)
        // The server's are no newer, but whole.
        store.received(9, emptyList(), Settings(label = "b", updatedAt = 8), full)
        assertEquals(full, store.settingsNow().routine)
        assertEquals(9L to null, store.pending().let { it.rev to it.settings })
        store.received(10, emptyList(), Settings(label = "b", updatedAt = 8), old)
        assertEquals(full, store.settingsNow().routine)
    }

    @Test fun settingsWithoutHabitsLeaveThemBe() = runBlocking {
        val stretch = listOf(Habit("r1", "Stretch"))
        store.updateSettings { it.copy(routine = stretch) }
        val s = store.pending().settings
        assertNotNull(s)
        // Settings from a server that has never heard of the routine leave it be.
        store.received(5, emptyList(), Settings(label = "x", updatedAt = s!!.updatedAt + 1), null)
        assertEquals("x" to stretch, store.settingsNow().let { it.label to it.routine })
        store.received(6, emptyList(), Settings(label = "x", updatedAt = s.updatedAt + 2), emptyList())
        assertEquals(emptyList<Habit>(), store.settingsNow().routine)
    }
}
