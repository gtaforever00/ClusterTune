package com.aure.clustertune.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HudFpsAverageTest {
    @Test
    fun `averages samples and skips empty ones`() {
        val avg = HudFpsAverage()
        assertNull(avg.add(0f, "a"))
        avg.add(60f, "a")
        avg.add(0f, "a")
        assertEquals(50f, avg.add(40f, "a")!!, 0.001f)
    }

    @Test
    fun `window drops the oldest samples`() {
        val avg = HudFpsAverage(window = 2)
        avg.add(10f, "a")
        avg.add(20f, "a")
        assertEquals(25f, avg.add(30f, "a")!!, 0.001f)
    }

    @Test
    fun `a new key starts again`() {
        val avg = HudFpsAverage()
        avg.add(60f, "a")
        assertNull(avg.add(0f, "b"))
        assertEquals(30f, avg.add(30f, "b")!!, 0.001f)
    }
}
