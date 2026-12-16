package com.example.audioplay.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lock on hidden songs: what runs at once, what waits for the phone's screen lock, and what never runs. */
class HidingLockTest {

    private var prompts = 0
    private val ran = mutableListOf<String>()

    private fun lock(on: Boolean, screenLockSet: Boolean = true) = HidingLock().apply {
        this.on = on
        this.screenLockSet = screenLockSet
        prompt = { prompts++ }
    }

    @Test fun `while off, guarded actions run at once without asking`() {
        val lock = lock(on = false)
        assertTrue(lock.isOpen)
        lock.guard { ran += "open" }
        assertEquals(listOf("open"), ran)
        assertEquals(0, prompts)
    }

    @Test fun `while on, a guarded action waits for the screen lock`() {
        val lock = lock(on = true)
        assertFalse(lock.isOpen)
        lock.guard { ran += "open" }
        assertEquals(emptyList<String>(), ran)
        assertEquals(1, prompts)
        lock.unlockedNow()
        assertEquals(listOf("open"), ran)
        assertTrue(lock.isOpen)
    }

    @Test fun `once unlocked, guarded actions run at once until locked again`() {
        val lock = lock(on = true)
        lock.guard { ran += "first" }
        lock.unlockedNow()
        lock.guard { ran += "second" }
        assertEquals(listOf("first", "second"), ran)
        assertEquals(1, prompts)
        // The app left the screen.
        lock.unlocked = false
        lock.guard { ran += "third" }
        assertEquals(2, prompts)
        assertEquals(listOf("first", "second"), ran)
    }

    @Test fun `a cancelled prompt runs nothing, then or later`() {
        val lock = lock(on = true)
        lock.guard { ran += "open" }
        lock.cancelled()
        assertEquals(emptyList<String>(), ran)
        assertFalse(lock.isOpen)
        // A later unlock (for something else) doesn't run the cancelled action.
        lock.guard { ran += "other" }
        lock.unlockedNow()
        assertEquals(listOf("other"), ran)
    }

    @Test fun `a second guarded action asked while the prompt is up replaces the first`() {
        val lock = lock(on = true)
        lock.guard { ran += "first" }
        lock.guard { ran += "second" }
        lock.unlockedNow()
        assertEquals(listOf("second"), ran)
    }

    @Test fun `an action runs once, not again on a later unlock`() {
        val lock = lock(on = true)
        lock.guard { ran += "open" }
        lock.unlockedNow()
        lock.unlocked = false
        lock.unlockedNow()
        assertEquals(listOf("open"), ran)
    }

    @Test fun `with no screen lock on the phone, everything stays open even while on`() {
        val lock = lock(on = true, screenLockSet = false)
        assertTrue(lock.isOpen)
        assertFalse(lock.available)
        lock.guard { ran += "open" }
        assertEquals(listOf("open"), ran)
        assertEquals(0, prompts)
    }

    @Test fun `turning the lock on or off always asks for the screen lock first`() {
        for (on in listOf(false, true)) {
            val lock = lock(on = on)
            lock.confirm { ran += "switch $on" }
            assertEquals(emptyList<String>(), ran.filter { it.endsWith("$on") })
            lock.unlockedNow()
        }
        assertEquals(listOf("switch false", "switch true"), ran)
        assertEquals(2, prompts)
    }

    @Test fun `without a screen lock, the lock can't be switched at all`() {
        val lock = lock(on = false, screenLockSet = false)
        lock.confirm { ran += "switch" }
        lock.unlockedNow()
        assertEquals(emptyList<String>(), ran)
        assertEquals(0, prompts)
    }

    @Test fun `the lock is offered only on a phone with a screen lock`() {
        assertTrue(lock(on = false).available)
        assertFalse(lock(on = false, screenLockSet = false).available)
    }
}
