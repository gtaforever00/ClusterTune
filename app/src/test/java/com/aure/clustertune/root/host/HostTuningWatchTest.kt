package com.aure.clustertune.root.host

import org.junit.Assert.*
import org.junit.Test

class HostTuningWatchTest {
    private val second = 1_000_000_000L
    private fun watch() = HostTuningWatch(2 * second, 30 * second)

    @Test fun `no tuning wanted means no check and no timer`() {
        val w = watch()
        assertNull(w.deadline(0, false))
        assertFalse(w.isDue(100 * second))
    }

    @Test fun `with tuning wanted the check comes every interval`() {
        val w = watch()
        assertEquals(2 * second, w.deadline(0, true))
        assertEquals(2 * second, w.deadline(1 * second, true)) // A transaction in between keeps the deadline.
        assertFalse(w.isDue(1 * second))
        assertTrue(w.isDue(2 * second))
        w.checked(2 * second, true)
        assertEquals(4 * second, w.deadline(2 * second, true))
        assertFalse(w.isDue(3 * second))
    }

    @Test fun `a failed check waits for the back-off`() {
        val w = watch()
        w.deadline(0, true)
        w.checked(2 * second, false)
        assertEquals(32 * second, w.deadline(2 * second, true))
        assertFalse(w.isDue(31 * second))
        assertTrue(w.isDue(32 * second))
    }

    @Test fun `stock drops the pending check and the next profile starts a new interval`() {
        val w = watch()
        w.deadline(0, true)
        assertNull(w.deadline(1 * second, false))
        assertFalse(w.isDue(10 * second))
        assertEquals(12 * second, w.deadline(10 * second, true))
    }
}
