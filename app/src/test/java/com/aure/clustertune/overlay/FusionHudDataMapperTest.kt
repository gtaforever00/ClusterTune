package com.aure.clustertune.overlay

import com.aure.clustertune.autotune.AdaptiveTuneRuntimeState
import com.aure.clustertune.model.CpuPolicyInfo
import com.aure.clustertune.root.host.HostAutoTelemetry
import com.aure.clustertune.root.host.HostThermalReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FusionHudDataMapperTest {
    private fun policy(id: Int, cpus: List<Int>) = CpuPolicyInfo(
        id = id, policyPath = "/p$id", scalingMaxPath = "/p$id/max", currentMaxFreq = 0,
        selectableMaxFreq = 0, observedMaxFreq = 0, minFreq = 0, supportedFrequencies = emptyList(),
        cpuIds = cpus,
    )

    private val policies = listOf(policy(0, listOf(0, 1, 2, 3)), policy(4, listOf(4, 5, 6)), policy(7, listOf(7)))

    private fun telemetry(
        fpsMilli: Int? = 58_500,
        confidence: Int = 900,
        stale: Boolean = false,
        low1: Int? = 41_000,
    ) = HostAutoTelemetry(
        sequence = 1, timestampNanos = 1, frameBackend = "x", frameConfidencePermille = confidence,
        frameLayer = null, frameCount = 60, fpsMilli = fpsMilli, frameTimeP95Nanos = null,
        slowFrameRatioPermille = null, frameStale = stale,
        cpuLoadPermille = listOf(250, 800, null), cpuClockKHz = listOf(2_000_000L, 2_600_000L, null),
        gpuBusyPermille = 640, gpuClockHz = 848_000_000L,
        thermal = listOf(HostThermalReading("mtktscpu", 61_400), HostThermalReading("battery", 90_000)),
        fps1PercentLowMilli = low1, fps01PercentLowMilli = null,
    )

    @Test
    fun clusterLabelsUseTheNamesShownElsewhere() {
        assertEquals(listOf("CPU 0-3", "CPU 4-6", "CPU 7"), cpuClusterLabels(policies, 8))
        // The host's policies carry only their first CPU.
        val hostPolicies = listOf(policy(0, listOf(0)), policy(4, listOf(4)), policy(7, listOf(7)))
        assertEquals(listOf("CPU 0-3", "CPU 4-6", "CPU 7"), cpuClusterLabels(hostPolicies, 8))
    }

    @Test
    fun monitorTelemetryMapsToHudData() {
        val data = buildFusionHudData(telemetry(), AdaptiveTuneRuntimeState(), policies, HudSystemStats())
        assertEquals(58.5f, data.fps, 0.001f)
        assertEquals(41f, data.low1Fps!!, 0.001f)
        assertNull(data.low01Fps)
        assertEquals(64, data.gpuPercent)
        assertEquals(848, data.gpuClockMhz)
        assertEquals(80, data.cpuPercent)
        assertEquals(2600, data.cpuClockMhz)
        assertEquals(61, data.cpuTempC)
        assertEquals(listOf(25, 80, null), data.clusters.map { it.percent })
        assertEquals(listOf(2000, 2600, null), data.clusters.map { it.clockMhz })
    }

    @Test
    fun staleOrLowConfidenceFramesShowNoFpsAndNoLows() {
        for (t in listOf(telemetry(stale = true), telemetry(confidence = 100))) {
            val data = buildFusionHudData(t, AdaptiveTuneRuntimeState(), policies, HudSystemStats())
            assertEquals(0f, data.fps, 0f)
            assertNull(data.low1Fps)
            assertEquals(64, data.gpuPercent)
        }
    }

    @Test
    fun autoTuneRuntimeIsUsedWhileItIsActive() {
        val runtime = AdaptiveTuneRuntimeState(
            active = true,
            measuredFps = 30.0,
            cpuLoad = mapOf(0 to 0.5, 4 to 0.9, 7 to null),
            cpuClockKHz = mapOf(0 to 1_800_000L, 4 to 2_200_000L, 7 to null),
            gpuBusy = 0.4,
            gpuClockHz = 700_000_000L,
            thermalMilliCelsius = mapOf("mtktscpu" to 70_000L),
        )
        val data = buildFusionHudData(telemetry(), runtime, policies, HudSystemStats())
        assertEquals(30f, data.fps, 0f)
        assertEquals(90, data.cpuPercent)
        assertEquals(2200, data.cpuClockMhz)
        assertEquals(40, data.gpuPercent)
        assertEquals(70, data.cpuTempC)
        assertNull(data.low1Fps)
    }

    @Test
    fun autoTuneShowsEachCoreWhenItCarriesCoreLoads() {
        val runtime = AdaptiveTuneRuntimeState(
            active = true,
            cpuClockKHz = mapOf(0 to 1_800_000L, 4 to 2_200_000L, 7 to 2_600_000L),
            coreLoadPermille = listOf(100, 200, 300, 400, 500, 600, 700, 800),
        )
        val data = buildFusionHudData(null, runtime, policies, HudSystemStats())
        assertEquals(8, data.clusters.size)
        assertEquals(listOf(10, 20, 30, 40, 50, 60, 70, 80), data.clusters.map { it.percent })
    }

    @Test
    fun perCoreRowsReplaceClustersWhenTheHostSendsThem() {
        val loads = listOf(100, 200, 300, 400, 500, 600, 700, 800)
        val rows = coreRows(policies, loads, listOf(2000, 2600, 2700))
        assertEquals((0..7).map { "CPU $it" }, rows.map { it.label })
        assertEquals(listOf(10, 20, 30, 40, 50, 60, 70, 80), rows.map { it.percent })
        assertEquals(listOf(2000, 2000, 2000, 2000, 2600, 2600, 2600, 2700), rows.map { it.clockMhz })
        assertEquals(emptyList<Any>(), coreRows(policies, emptyList(), listOf(1, 2, 3)))
    }

    @Test
    fun vendorModesPassThrough() {
        val data = buildFusionHudData(
            null, AdaptiveTuneRuntimeState(), policies,
            HudSystemStats(performanceMode = "High Performance", fanMode = null),
        )
        assertEquals("High Performance", data.performanceMode)
        assertNull(data.fanMode)
    }

    @Test
    fun noTelemetryGivesAnEmptyHud() {
        val data = buildFusionHudData(null, AdaptiveTuneRuntimeState(), policies, HudSystemStats())
        assertEquals(0f, data.fps, 0f)
        assertNull(data.gpuPercent)
        assertNull(data.cpuTempC)
        assertEquals(3, data.clusters.size)
    }

    @Test
    fun swapComesFromMeminfo() {
        val text = "MemTotal: 1 kB\nSwapTotal:       2097148 kB\nSwapFree:        1048572 kB\n"
        assertEquals(1048576L * 1024 to 2097148L * 1024, parseSwapBytes(text))
        assertNull(parseSwapBytes("SwapTotal: 0 kB\nSwapFree: 0 kB\n"))
        assertNull(parseSwapBytes("MemTotal: 1 kB\n"))
    }

    @Test
    fun wattsAreHiddenWhileChargingOrWithoutCurrent() {
        assertNull(hudWatts(-500_000L, 4.0f, charging = true))
        assertNull(hudWatts(0L, 4.0f, charging = false))
        assertEquals(2f, hudWatts(-500_000L, 4.0f, charging = false)!!, 0.001f)
    }

    @Test
    fun hudStaysOnScreen() {
        assertEquals(0, clampHudPosition(-20, 200, 1920))
        assertEquals(1720, clampHudPosition(1900, 200, 1920))
        assertEquals(300, clampHudPosition(300, 200, 1920))
        assertEquals(0, clampHudPosition(50, 3000, 1920))
    }
}
