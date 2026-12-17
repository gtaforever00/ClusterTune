/*
 * Part of the ClusterTune fork, written for the trimmed FusionHUD port (2026-12-17).
 * Licensed under the GNU General Public License v3.0 (see LICENSE) as part of this module,
 * which is based on FusionHUD by The412Banner <https://github.com/The412Banner/FusionHUD>
 * (see ATTRIBUTION.md).
 */

package com.aure.clustertune.fusionhud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FusionHudDataTest {
    @Test
    fun bytesUseGibibytesFromOneGibAndMebibytesBelow() {
        assertEquals("1.5GiB", FusionFormat.bytes(1_610_612_736L))
        assertEquals("14.8GiB", FusionFormat.bytes((14.8 * 1024 * 1024 * 1024).toLong()))
        assertEquals("512MiB", FusionFormat.bytes(512L * 1024 * 1024))
        assertEquals("0MiB", FusionFormat.bytes(0L))
    }

    @Test
    fun lowsShowNoValueForMissingOrNonPositiveNumbers() {
        assertNull(FusionFormat.low(null))
        assertNull(FusionFormat.low(0f))
        assertNull(FusionFormat.low(-1f))
        assertNull(FusionFormat.low(Float.NaN))
        assertEquals("27.5", FusionFormat.low(27.46f))
    }

    @Test
    fun fpsHonoursTheDecimalSwitch() {
        assertEquals("59.6", FusionFormat.fps(59.64f, decimal = true))
        assertEquals("60", FusionFormat.fps(59.64f, decimal = false))
    }

    @Test
    fun temperatureColourChangesAtAmberAndRed() {
        assertEquals(FusionFormat.TEMP_OK, FusionFormat.tempColor(78, FusionSensor.CPU))
        assertEquals(FusionFormat.TEMP_AMBER, FusionFormat.tempColor(79, FusionSensor.CPU))
        assertEquals(FusionFormat.TEMP_RED, FusionFormat.tempColor(90, FusionSensor.CPU))
        // battery: red at 48, amber at 42
        assertEquals(FusionFormat.TEMP_OK, FusionFormat.tempColor(41, FusionSensor.BATTERY))
        assertEquals(FusionFormat.TEMP_AMBER, FusionFormat.tempColor(42, FusionSensor.BATTERY))
        assertEquals(FusionFormat.TEMP_RED, FusionFormat.tempColor(48, FusionSensor.BATTERY))
    }

    @Test
    fun splitUnitSeparatesNumberAndUnit() {
        assertEquals("0.2" to "GiB", FusionFormat.splitUnit("0.2GiB"))
        assertEquals("75" to "%", FusionFormat.splitUnit("75%"))
        assertEquals("1938" to "MHz", FusionFormat.splitUnit("1938MHz"))
        assertEquals("—" to "", FusionFormat.splitUnit("—"))
        assertEquals("42" to "", FusionFormat.splitUnit("42"))
    }

    @Test
    fun dataDerivesRamAndWattsText() {
        val d = FusionHudData(
            ramUsedBytes = 6L * 1024 * 1024 * 1024, ramTotalBytes = 12L * 1024 * 1024 * 1024,
            swapUsedBytes = 256L * 1024 * 1024, swapTotalBytes = 4L * 1024 * 1024 * 1024,
            watts = 5.25f,
        )
        assertEquals(50f, d.ramPercent, 0.01f)
        assertEquals("6.0GiB", d.ramUsedText)
        assertEquals("12.0GiB", d.ramTotalText)
        assertEquals("256MiB", d.swapUsedText)
        assertEquals("4.0GiB", d.swapTotalText)
        assertEquals(5.25f, d.wattsShown)
    }

    @Test
    fun missingReadingsStayMissing() {
        val d = FusionHudData(watts = 0f)
        assertNull(d.wattsShown)
        assertNull(FusionHudData(watts = -2f).wattsShown)
        assertNull(FusionHudData().wattsShown)
        assertNull(d.swapUsedText)
        assertEquals(0f, d.ramPercent, 0f)
        assertTrue(!d.hasRam)
        assertTrue(FusionHudData(ramUsedBytes = 1L, ramTotalBytes = 2L).hasRam)
    }

    @Test
    fun sizeCycleVisitsAllSevenAndReturns() {
        var s = FusionSize.FULL
        val seen = mutableListOf(s)
        repeat(7) { s = s.next(); seen += s }
        assertEquals(
            listOf("full", "tiles", "pill", "minimal", "mega", "bar", "strip", "full"),
            seen.map { it.token },
        )
    }

    @Test
    fun unknownSizeTokenFallsBackToPill() {
        assertEquals(FusionSize.PILL, FusionSize.from(null))
        assertEquals(FusionSize.PILL, FusionSize.from("huge"))
        assertEquals(FusionSize.MEGA, FusionSize.from("MEGA"))
    }

    @Test
    fun everySizeSupportsFpsAndClockAndOnlyMegaHasClusters() {
        FusionSize.values().forEach {
            assertTrue(it.label, it.supports(FusionReadout.FPS))
            assertTrue(it.label, it.supports(FusionReadout.CLOCK))
        }
        assertEquals(listOf(FusionSize.MEGA), FusionSize.values().filter { it.supports(FusionReadout.CLUSTERS) })
        assertTrue(!FusionSize.MINIMAL.supports(FusionReadout.GPU))
    }

    @Test
    fun stripIsTheOnlyDockedSizeAndDrawsBarsReadouts() {
        assertEquals(listOf(FusionSize.STRIP), FusionSize.values().filter { it.isDocked })
        assertEquals("strip", FusionSize.STRIP.token)
        assertEquals(FusionSize.STRIP, FusionSize.from("strip"))
        FusionReadout.values().forEach {
            assertEquals(it.name, FusionSize.BAR.supports(it), FusionSize.STRIP.supports(it))
        }
        assertTrue(!FusionSize.STRIP.supports(FusionReadout.GPU_NAME))
    }

    @Test
    fun stripEdgeDefaultsToTop() {
        assertEquals(FusionEdge.TOP, FusionHudConfig().stripEdge)
    }
}
