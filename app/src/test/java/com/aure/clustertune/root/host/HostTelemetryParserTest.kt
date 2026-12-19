package com.aure.clustertune.root.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostTelemetryParserTest {
    @Test
    fun `surface layer matching is bounded deterministic and package exact`() {
        val text = """
            com.game.other/com.game.other.Main#1
            com.game/com.game.Main#2
            SurfaceView[com.game/com.game.Main](BLAST)#3
            com.game.injected/com.game.injected.Main#4
        """.trimIndent()

        val layers = HostTelemetryParsers.surfaceLayers(text, "com.game")

        assertEquals("SurfaceView[com.game/com.game.Main](BLAST)#3", layers.first())
        assertEquals(2, layers.size)
        assertFalse(layers.any { "injected" in it || "other" in it })
        assertTrue(HostTelemetryParsers.surfaceLayers(text, "com.game;id").isEmpty())
    }

    @Test
    fun `surface layer matching expands the old shortlist within the probe deadline bound`() {
        val text = (1..12).joinToString("\n") { index ->
            "SurfaceView[com.game/com.game.View$index](BLAST)#$index"
        }

        val layers = HostTelemetryParsers.surfaceLayers(text, "com.game")

        assertEquals(8, layers.size)
    }

    @Test
    fun `surface latency ignores sentinels and sorts presented timestamps`() {
        val parsed = HostTelemetryParsers.surfaceLatency(
            "16666666\n1 300 4\n1 100 4\n0 0 0\n1 ${Long.MAX_VALUE} 4\n1 300 5\n",
        )

        assertEquals(16_666_666L, parsed.refreshPeriodNanos)
        assertEquals(listOf(100L, 300L), parsed.presentedNanos)
    }

    @Test
    fun `surface latency keeps each frame's ready time and skips sentinels`() {
        val parsed = HostTelemetryParsers.surfaceLatency(
            "16666666\n1 300 250\n1 100 90\n1 200 ${Long.MAX_VALUE}\n1 400 0\n",
        )

        assertEquals(mapOf(100L to 90L, 300L to 250L), parsed.readyNanosByPresented)
    }

    @Test
    fun `repeats are found in an ARMSX2 capture that presents each 17 fps frame twice`() {
        // Silent Hill 3 at a raised resolution, 2026-12-18: ARMSX2's counter read 17.35-18.00.
        val window = HostTelemetryParsers.surfaceLatency(fixture("latency-armsx2-doubled-17fps.txt"))
        val repeats = HostTelemetryParsers.repeatedFrames(window.presentedNanos, window.readyNanosByPresented)
        val game = window.presentedNanos.filterNot(repeats::contains)

        assertEquals(35.0, fps(window.presentedNanos), 0.5)
        assertEquals(17.7, fps(game), 0.4)
    }

    @Test
    fun `repeats are found in an ARMSX2 capture that sends two of every three 30 fps frames twice`() {
        // Silent Hill 3's title menu at native resolution, 2026-12-18: ARMSX2's counter read 29.95.
        // 50 frames a second reach the screen; copies are 40% of the gaps, right at the old limit.
        for (window in twoSecondWindows("latency-armsx2-30fps-copies-3-in-5.txt")) {
            val (presented, ready) = window
            val repeats = HostTelemetryParsers.repeatedFrames(presented, ready)

            assertEquals(50.0, fps(presented), 1.0)
            assertEquals(30.0, fps(presented.filterNot(repeats::contains)), 1.0)
        }
    }

    @Test
    fun `real frames from device captures are all kept`() {
        // 2026-12-18. The ARMSX2 movie runs at 60 by ARMSX2's counter, but its frames are ready in
        // pairs (9 ms, then 14-34 ms), so up to 35% of its gaps look short next to their neighbours.
        val captures = listOf(
            "latency-armsx2-60fps-movie-bunched.txt" to 60.0,
            // Later in the movie the pairs are tight (6-8 ms, then 24-28 ms): 0.36 of the gaps look
            // like copies, but 0.1 of them fall in between, which copies never do.
            "latency-armsx2-60fps-movie-pairs.txt" to 60.0,
            "latency-dolphin-60fps.txt" to 60.0,
            "latency-retroarch-60fps.txt" to 59.5,
            "latency-eden-60fps.txt" to 60.0,
            "latency-eden-19fps.txt" to 19.7,
        )
        for ((name, expectedFps) in captures) {
            for ((presented, ready) in twoSecondWindows(name)) {
                assertTrue(name, HostTelemetryParsers.repeatedFrames(presented, ready).isEmpty())
                assertEquals(name, expectedFps, fps(presented), 1.0)
            }
        }
    }

    @Test
    fun `repeats sent right after the original are found at 30 fps`() {
        // Each 30 fps game frame is ready 4 ms after the last and its copy 29 ms later.
        val (presented, ready) = frames(60) { index -> if (index % 2 == 0) 29_000_000L else 4_300_000L }
        val repeats = HostTelemetryParsers.repeatedFrames(presented, ready)

        assertEquals(30.0, fps(presented.filterNot(repeats::contains)), 1.0)
    }

    @Test
    fun `a steady 60 fps game keeps every frame`() {
        val (presented, ready) = frames(120) { index -> 16_666_667L + (index % 3 - 1) * 1_500_000L }

        assertTrue(HostTelemetryParsers.repeatedFrames(presented, ready).isEmpty())
    }

    @Test
    fun `occasional bunched frames are not treated as repeats`() {
        // Real frames at 60 fps, with a 4 ms frame after a stall every tenth frame.
        val (presented, ready) = frames(120) { index -> if (index % 10 == 0) 4_000_000L else 16_666_667L }

        assertTrue(HostTelemetryParsers.repeatedFrames(presented, ready).isEmpty())
    }

    @Test
    fun `repeats need a ready time for every frame`() {
        val (presented, ready) = frames(60) { index -> if (index % 2 == 0) 29_000_000L else 4_300_000L }

        assertTrue(HostTelemetryParsers.repeatedFrames(presented, ready - presented[10]).isEmpty())
        assertTrue(HostTelemetryParsers.repeatedFrames(presented.take(5), ready).isEmpty())
    }

    @Test
    fun `frame history is limited to rolling two second window`() {
        val latest = 10_000_000_000L
        val values = listOf(latest - 3_000_000_000L, latest - 2_000_000_000L, latest - 1_000_000_000L, latest)

        assertEquals(values.drop(1), HostTelemetryParsers.rollingPresentedNanos(values))
    }

    @Test
    fun `timestats parser tolerates reordered fields and matches package in layer name`() {
        val text = """
            unknownFutureField = ignored
            averageFPS = 59.75
            layerName = SurfaceView[com.game/com.game.Main](BLAST)#3
            totalTimelineFrames = 180
            jankyFrames = 4 (2.0%)
            totalFrames = 200

            packageName = com.other
            totalFrames = 999
            layerName = com.other/com.other.Main#1
            averageFPS = 120
        """.trimIndent()

        val layer = HostTelemetryParsers.matchingTimeStatsLayer(text, "com.game")!!

        assertEquals("SurfaceView[com.game/com.game.Main](BLAST)#3", layer.layerName)
        assertEquals(59_750, layer.averageFpsMilli)
        assertEquals(200L, layer.totalFrames)
        assertEquals(180L, layer.totalTimelineFrames)
        assertEquals(4L, layer.jankyFrames)
    }

    @Test
    fun `timestats matching unions exact package and literal layer matches and aggregates slices`() {
        val text = """
            displayRefreshRate = 60 fps
            layerName = SurfaceView[com.game/com.game.Main](BLAST)#3
            packageName = com.game
            totalFrames = 40
            totalTimelineFrames = 30
            jankyFrames = 2
            averageFPS = 50

            displayRefreshRate = 120 fps
            layerName = SurfaceView[com.game/com.game.Main](BLAST)#3
            packageName = com.game
            totalFrames = 60
            totalTimelineFrames = 50
            jankyFrames = 3
            averageFPS = 100

            layerName = com.game/com.game.Secondary#8
            totalFrames = 12
            totalTimelineFrames = 10
            totalJankyFrames = 1
            averageFPS = 30

            layerName = com.game.injected/com.game.injected.Main#9
            packageName = com.other
            totalFrames = 10000
        """.trimIndent()

        val layers = HostTelemetryParsers.matchingTimeStatsLayers(text, "com.game")

        assertEquals(2, layers.size)
        val surface = layers.first { "SurfaceView" in it.layerName }
        assertEquals(100L, surface.totalFrames)
        assertEquals(80L, surface.totalTimelineFrames)
        assertEquals(5L, surface.jankyFrames)
        assertEquals(80_000, surface.averageFpsMilli)
        val secondary = layers.first { "Secondary" in it.layerName }
        assertEquals(1L, secondary.jankyFrames)
        assertFalse(layers.any { "injected" in it.layerName })
    }

    @Test
    fun `timestats record boundaries prevent global counters leaking into a layer`() {
        val layers = HostTelemetryParsers.surfaceTimeStats(
            """
                totalFrames = 999
                totalTimelineFrames = 888

                layerName = com.game/com.game.Main#1
                packageName = com.game
                jankyFrames = 2
            """.trimIndent(),
        )

        assertNull(layers.single().totalFrames)
        assertNull(layers.single().totalTimelineFrames)
    }

    @Test
    fun `mediatek ged gpu utilization uses the first number as percent`() {
        assertEquals(760, HostTelemetryParsers.gpuBusyPermille(HostTelemetryParsers.gpuBusy("76 0 24\n", percentStyle = true)))
        assertEquals(0, HostTelemetryParsers.gpuBusyPermille(HostTelemetryParsers.gpuBusy("0 0 100", percentStyle = true)))
        assertEquals(1000, HostTelemetryParsers.gpuBusyPermille(HostTelemetryParsers.gpuBusy("100 0 0", percentStyle = true)))
    }

    @Test
    fun `core loads cover every cpu up to the highest and keep gaps null`() {
        val before = HostTelemetryParsers.procStat("cpu 0 0 0 0 0 0 0 0\ncpu0 0 0 0 100 0 0 0 0\ncpu2 0 0 0 100 0 0 0 0\n")
        val after = HostTelemetryParsers.procStat("cpu 0 0 0 0 0 0 0 0\ncpu0 50 0 0 150 0 0 0 0\ncpu2 0 0 0 200 0 0 0 0\n")
        assertEquals(listOf(500, null, 0), HostTelemetryParsers.coreLoadsPermille(before, after))
        assertEquals(emptyList<Int?>(), HostTelemetryParsers.coreLoadsPermille(before, emptyMap()))
    }

    @Test
    fun `proc stat provides aggregate and per cpu deltas`() {
        val before = HostTelemetryParsers.procStat("cpu 10 0 10 80 0 0 0 0\ncpu0 5 0 5 40 0 0 0 0\n")
        val after = HostTelemetryParsers.procStat("cpu 20 0 20 160 0 0 0 0\ncpu0 10 0 10 80 0 0 0 0\n")

        assertEquals(200, HostTelemetryParsers.cpuLoadPermille(before[null], after[null]))
        assertEquals(200, HostTelemetryParsers.cpuLoadPermille(before[0], after[0]))
        assertNull(HostTelemetryParsers.cpuLoadPermille(after[0], before[0]))
        assertEquals(listOf(0, 1, 2, 4), HostTelemetryParsers.cpuList("0-2,4"))
    }

    @Test
    fun `policy load uses only CPUs present in both snapshots`() {
        val previous = HostTelemetryParsers.procStat(
            "cpu 10 0 10 80 0 0 0 0\ncpu0 5 0 5 40 0 0 0 0\n",
        )
        val current = HostTelemetryParsers.procStat(
            "cpu 1020 0 20 980 0 0 0 0\ncpu0 10 0 10 80 0 0 0 0\ncpu1 1000 0 0 900 0 0 0 0\n",
        )

        assertEquals(200, HostTelemetryParsers.cpuPolicyLoadPermille(previous, current, listOf(0, 1)))
    }

    @Test
    fun `gpu busy treats percent and kgsl interval formats as per read ratios`() {
        assertEquals(420, HostTelemetryParsers.gpuBusyPermille(HostTelemetryParsers.gpuBusy("42%", true)))
        assertEquals(250, HostTelemetryParsers.gpuBusyPermille(HostTelemetryParsers.gpuBusy("100 400")))
        assertEquals(300, HostTelemetryParsers.gpuBusyPermille(HostTelemetryParsers.gpuBusy("150 500")))
    }

    @Test
    fun `thermal values normalize degrees and reject implausible readings`() {
        assertEquals(42_000L, HostTelemetryParsers.thermalMilliCelsius("42"))
        assertEquals(42_000L, HostTelemetryParsers.thermalMilliCelsius("420"))
        assertEquals(42_000L, HostTelemetryParsers.thermalMilliCelsius("42000"))
        assertNull(HostTelemetryParsers.thermalMilliCelsius("999999"))
    }

    private fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("surfaceflinger/$name")) { "missing fixture $name" }.readText()

    private fun fps(presented: List<Long>): Double =
        (presented.size - 1) * 1_000_000_000.0 / (presented.last() - presented.first())

    /**
     * Every window of a capture the host would judge: frames from the last 2 s up to each frame,
     * once a full 2 s has passed. Gives presented times and ready times by presented time.
     */
    private fun twoSecondWindows(name: String): List<Pair<List<Long>, Map<Long, Long>>> {
        val capture = HostTelemetryParsers.surfaceLatency(fixture(name))
        val all = capture.presentedNanos
        return all.filter { it - all.first() >= 2_000_000_000L }
            .map { latest -> HostTelemetryParsers.rollingPresentedNanos(all.filter { it <= latest }) }
            .map { window -> window to capture.readyNanosByPresented }
            .also { assertTrue("$name is shorter than 2 s", it.isNotEmpty()) }
    }

    /** Frames presented one per 60 Hz refresh, each ready [readyGap] after the one before. */
    private fun frames(count: Int, readyGap: (Int) -> Long): Pair<List<Long>, Map<Long, Long>> {
        val presented = List(count) { 1_000_000_000L + it * 16_666_667L }
        var ready = 990_000_000L
        val readyByPresented = presented.mapIndexed { index, present ->
            if (index > 0) ready += readyGap(index)
            present to ready
        }.toMap()
        return presented to readyByPresented
    }
}
