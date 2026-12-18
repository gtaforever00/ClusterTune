package com.aure.clustertune.root.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostTelemetrySourceTest {
    @Test
    fun `frame target accepts every positive Int and rejects non-positive values`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(1_000L, 1_001L))
                else -> error("unexpected command: $arguments")
            }
        }

        listOf(1, Int.MAX_VALUE).forEach { targetFps ->
            val source = source(runner, FakeClock(1_000L))

            assertTrue(source.begin("com.game", targetFps).isSuccess)
            source.end()
        }
        listOf(0, -1, Int.MIN_VALUE).forEach { targetFps ->
            val source = source(runner, FakeClock(1_000L))

            assertTrue(source.begin("com.game", targetFps).isFailure)
        }
    }

    @Test
    fun `huge target keeps latency budget at least one nanosecond`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(1_000L, 1_001L))
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, FakeClock(1_000L))

        source.begin("com.game", Int.MAX_VALUE).getOrThrow()
        val sample = source.sample()

        assertEquals(0, sample.slowFrameRatioPermille)
    }

    @Test
    fun `latency baseline excludes buffered frames from before the session`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        val clock = FakeClock(10_000_000_000L)
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(8_000_000_000L, 9_000_000_000L))
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, clock)

        source.begin("com.game", 60).getOrThrow()
        val sample = source.sample()

        assertEquals("surfaceflinger-latency", sample.frameBackend)
        assertEquals(0, sample.frameCount)
        assertTrue(sample.frameStale)
    }

    @Test
    fun `stale latency backend transitions to advancing timestats`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        val initialTimeStats = timeStats(
            """
                layerName = $layer
                packageName = com.game
                totalFrames = 10
                totalTimelineFrames = 8
                jankyFrames = 1
            """,
        )
        val updatedTimeStats = timeStats(
            """
                layerName = $layer
                packageName = com.game
                totalFrames = 16
                totalTimelineFrames = 14
                jankyFrames = 2
            """,
        )
        var dumps = 0
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(900_000_000L))
                arguments.last() == "-dump" -> success(
                    if (dumps++ == 0) initialTimeStats else updatedTimeStats,
                )
                arguments.last() == "-enable" -> success("")
                else -> error("unexpected command: $arguments")
            }
        }
        val clock = FakeClock(1_000_000_000L)
        val source = source(runner, clock)

        source.begin("com.game", 60).getOrThrow()
        repeat(3) {
            assertEquals("surfaceflinger-latency", source.sample().frameBackend)
        }

        val transition = source.sample()
        assertEquals("surfaceflinger-timestats", transition.frameBackend)
        assertTrue(transition.frameStale)
        assertEquals(1, runner.commands.count { it.last() == "-enable" })

        clock.now = 2_000_000_000L
        val recovered = source.sample()
        assertEquals("surfaceflinger-timestats", recovered.frameBackend)
        assertEquals(6, recovered.frameCount)
        assertEquals(6_000, recovered.fpsMilli)
        assertEquals(166, recovered.slowFrameRatioPermille)
        assertFalse(recovered.frameStale)
    }

    @Test
    fun `timestats fallback returns to latency once the game layer is presenting`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        var gameRunning = false
        val clock = FakeClock(100_000_000_000L)
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(if (gameRunning) layer else "")
                "--latency" in arguments -> success(
                    latency(
                        clock.now - 300_000_000L,
                        clock.now - 200_000_000L,
                        clock.now - 100_000_000L,
                        clock.now,
                    ),
                )
                arguments.last() == "-dump" -> success("")
                arguments.last() == "-enable" -> success("")
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, clock)

        source.begin("com.game", 60).getOrThrow()
        repeat(5) {
            clock.now += 1_000_000_000L
            assertEquals("surfaceflinger-timestats", source.sample().frameBackend)
        }
        gameRunning = true
        var backend = ""
        repeat(10) {
            clock.now += 1_000_000_000L
            backend = source.sample().frameBackend.orEmpty()
        }

        assertEquals("surfaceflinger-latency", backend)
    }

    @Test
    fun `latency selection probes candidates beyond four before choosing the freshest`() {
        val layers = (1..6).map { index ->
            "SurfaceView[com.game/com.game.View$index](BLAST)#$index"
        }
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layers.joinToString("\n"))
                "--latency" in arguments -> {
                    val index = Regex("View([0-9]+)").find(arguments.last())!!.groupValues[1].toLong()
                    success(latency(index * 100L))
                }
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, FakeClock(1_000L))

        source.begin("com.game", 60).getOrThrow()

        val probed = runner.commands.filter { "--latency" in it }.map { it.last() }
        assertEquals(layers.toSet(), probed.toSet())
        assertEquals(6, probed.size)
        assertEquals(layers.last(), source.sample().frameLayer)
    }

    @Test
    fun `latency selection prefers the layer presenting at game rate over a fresher slow UI layer`() {
        // Captured on the RP4 Pro in Eden on 2026-12-17: the activity layer showed 2.2 FPS with
        // gaps of 50-800 ms, while the SurfaceView (BLAST) layer showed 42-55 FPS. The activity
        // layer's newest frame was 50 ms newer than the game's, which used to win the selection.
        val game = "SurfaceView[dev.eden.eden_emulator/org.yuzu.yuzu_emu.activities.EmulationActivity](BLAST)#508"
        val ui = "dev.eden.eden_emulator/org.yuzu.yuzu_emu.activities.EmulationActivity#503"
        val end = 6_265_485_548_142L
        val gameFrames = LongArray(120) { end - (119 - it) * 16_666_667L }
        val uiGapsMs = longArrayOf(650, 350, 450, 550, 250, 750, 50, 800, 166, 633, 366)
        val uiFrames = uiGapsMs.runningFold(end + 50_000_000L - uiGapsMs.sum() * 1_000_000L) { at, gap ->
            at + gap * 1_000_000L
        }.toLongArray()
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success("$ui\n$game")
                arguments.last() == game -> success(latency(*gameFrames))
                arguments.last() == ui -> success(latency(*uiFrames))
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, FakeClock(1_000L))

        source.begin("dev.eden.eden_emulator", 60).getOrThrow()
        val sample = source.sample()

        assertEquals(game, sample.frameLayer)
        assertTrue("fps ${sample.fpsMilli}", sample.fpsMilli!! in 55_000..65_000)
    }

    @Test
    fun `latency layer is rechecked so a game layer that appears later replaces a slow one`() {
        val game = "SurfaceView[com.game/com.game.Main](BLAST)#2"
        val ui = "com.game/com.game.Main#1"
        var gameVisible = false
        var at = 20_000_000_000L
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(if (gameVisible) "$ui\n$game" else ui)
                arguments.last() == game -> success(latency(*LongArray(120) { at - (119 - it) * 16_666_667L }))
                arguments.last() == ui -> success(latency(at - 800_000_000L, at - 10_000_000L))
                else -> error("unexpected command: $arguments")
            }
        }
        val clock = FakeClock(10_000_000_000L)
        val source = source(runner, clock)
        source.begin("com.game", 60).getOrThrow()
        assertEquals(ui, source.sample().frameLayer)

        gameVisible = true
        var layer: String? = null
        repeat(20) {
            at += 1_000_000_000L
            clock.now += 1_000_000_000L
            layer = source.sample().frameLayer
        }

        assertEquals(game, layer)
    }

    @Test
    fun `frame lows stay unavailable until the slowest slice holds a whole frame`() {
        val tracker = HostFrameLowsTracker()
        tracker.addFrames(List(60) { it * 16_666_667L })

        assertEquals(null, tracker.fps1PercentLowMilli())
        assertEquals(null, tracker.fps01PercentLowMilli())
    }

    @Test
    fun `frame lows average the slowest one percent and tenth of a percent`() {
        // 1100 intervals: 1089 of 16.667 ms, ten of 33.333 ms and one of 100 ms.
        val gaps = List(1089) { 16_666_667L } + List(10) { 33_333_333L } + 100_000_000L
        val frames = gaps.runningFold(0L) { at, gap -> at + gap }
        val tracker = HostFrameLowsTracker()
        // Delivered in the overlapping 2 s windows the host sees, so duplicates must be ignored.
        frames.windowed(120, 60, partialWindows = true).forEach(tracker::addFrames)

        // 1%: the slowest 11 intervals are ten at 33.333 ms and one at 100 ms: mean 39.39 ms.
        assertEquals(25_385.0, tracker.fps1PercentLowMilli()!!.toDouble(), 5.0)
        // 0.1%: the slowest single interval is 100 ms.
        assertEquals(10_000, tracker.fps01PercentLowMilli())
    }

    @Test
    fun `frame lows forget intervals older than the window and restart on reset`() {
        val tracker = HostFrameLowsTracker(windowNanos = 10_000_000_000L)
        tracker.addFrames(List(300) { it * 33_333_333L })
        tracker.addFrames(List(1200) { 10_000_000_000L + it * 16_666_667L })
        assertEquals(60_000.0, tracker.fps1PercentLowMilli()!!.toDouble(), 100.0)

        tracker.reset()
        assertEquals(null, tracker.fps1PercentLowMilli())
    }

    @Test
    fun `latency sample counts a frame presented twice once`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        val clock = FakeClock(1_000L)
        // 120 refreshes at 60 Hz; each 30 fps game frame is ready 4 ms after the copy before it.
        val dump = buildString {
            append("16666667\n")
            var ready = 1_000_000_000L
            repeat(120) { index ->
                ready += if (index % 2 == 0) 29_000_000L else 4_300_000L
                append("1 ${2_000_000_000L + index * 16_666_667L} $ready\n")
            }
        }
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(dump)
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, clock)
        source.begin("com.game", 30).getOrThrow()

        val sample = source.sample()

        assertEquals(30_000.0, sample.fpsMilli!!.toDouble(), 600.0)
        assertEquals(120, sample.frameCount)
        // Every game frame takes two refreshes, which is on target at 30 FPS.
        assertEquals(0, sample.slowFrameRatioPermille)
    }

    @Test
    fun `latency sample reports lows once a minute of frames has been seen`() {
        val layer = "SurfaceView[com.game/com.game.Main](BLAST)#1"
        val clock = FakeClock(1_000L)
        var at = 2_000_000_000L
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(*LongArray(60) { at - (59 - it) * 16_666_667L }))
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, clock)
        source.begin("com.game", 60).getOrThrow()

        var sample = source.sample()
        assertEquals(null, sample.fps1PercentLowMilli)
        repeat(12) {
            at += 1_000_000_000L
            clock.now += 1_000_000_000L
            sample = source.sample()
        }

        // 13 s at 60 FPS is about 780 intervals: enough for the 1% low but not the 0.1% low.
        assertEquals(60_000.0, sample.fps1PercentLowMilli!!.toDouble(), 100.0)
        assertEquals(null, sample.fps01PercentLowMilli)
    }

    @Test
    fun `timestats sessions always re-enable and never disable a global owner`() {
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success("")
                arguments.last() == "-dump" -> success("")
                arguments.last() == "-enable" -> success("")
                else -> error("unexpected command: $arguments")
            }
        }
        val source = source(runner, FakeClock(1_000L))

        source.begin("com.game", 60).getOrThrow()
        source.end()
        source.begin("com.game", 60).getOrThrow()
        source.end()

        assertEquals(2, runner.commands.count { it.last() == "-enable" })
        assertFalse(runner.commands.any { it.last() == "-disable" })
    }

    @Test
    fun `timestats chooses advancing layer and uses timeline delta for jank`() {
        val initial = timeStats(
            """
                layerName = SurfaceView[com.game/com.game.Stale](BLAST)#1
                packageName = com.game
                totalFrames = 1000
                totalTimelineFrames = 900
                jankyFrames = 90
            """,
            """
                displayRefreshRate = 60 fps
                layerName = SurfaceView[com.game/com.game.Game](BLAST)#2
                totalFrames = 60
                totalTimelineFrames = 50
                jankyFrames = 5
            """,
            """
                displayRefreshRate = 120 fps
                layerName = SurfaceView[com.game/com.game.Game](BLAST)#2
                totalFrames = 40
                totalTimelineFrames = 30
                jankyFrames = 3
            """,
        )
        val updated = timeStats(
            """
                layerName = SurfaceView[com.game/com.game.Stale](BLAST)#1
                packageName = com.game
                totalFrames = 1000
                totalTimelineFrames = 900
                jankyFrames = 90
            """,
            """
                displayRefreshRate = 60 fps
                layerName = SurfaceView[com.game/com.game.Game](BLAST)#2
                totalFrames = 90
                totalTimelineFrames = 70
                jankyFrames = 8
            """,
            """
                displayRefreshRate = 120 fps
                layerName = SurfaceView[com.game/com.game.Game](BLAST)#2
                totalFrames = 60
                totalTimelineFrames = 40
                jankyFrames = 6
            """,
        )
        var dumps = 0
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success("")
                arguments.last() == "-dump" -> {
                    val complete = if (dumps++ == 0) initial else updated
                    HostCommandResult(
                        exitCode = 0,
                        stdout = "$complete\n\nlayerName = truncated.partial",
                        truncated = true,
                    )
                }
                arguments.last() == "-enable" -> success("")
                else -> error("unexpected command: $arguments")
            }
        }
        val clock = FakeClock(1_000_000_000L)
        val source = source(runner, clock)

        source.begin("com.game", 60).getOrThrow()
        clock.now = 2_000_000_000L
        val sample = source.sample()

        assertTrue(sample.frameLayer.orEmpty().contains("Game"))
        assertEquals(50, sample.frameCount)
        assertEquals(50_000, sample.fpsMilli)
        assertEquals(200, sample.slowFrameRatioPermille)
        assertFalse(sample.frameStale)
    }

    @Test
    fun `timestats timeline count is used when total frames is absent`() {
        var dumps = 0
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success("")
                arguments.last() == "-dump" -> success(
                    if (dumps++ == 0) {
                        timeStats(
                            """
                                layerName = com.game/com.game.Main#1
                                totalTimelineFrames = 10
                                totalJankyFrames = 1
                            """,
                        )
                    } else {
                        timeStats(
                            """
                                layerName = com.game/com.game.Main#1
                                totalTimelineFrames = 14
                                totalJankyFrames = 2
                            """,
                        )
                    },
                )
                arguments.last() == "-enable" -> success("")
                else -> error("unexpected command: $arguments")
            }
        }
        val clock = FakeClock(1_000_000_000L)
        val source = source(runner, clock)

        source.begin("com.game", 60).getOrThrow()
        clock.now = 2_000_000_000L
        val sample = source.sample()

        assertEquals(4, sample.frameCount)
        assertEquals(4_000, sample.fpsMilli)
        assertEquals(250, sample.slowFrameRatioPermille)
    }

    @Test
    fun `mediatek ged gpu load is read from gpu_utilization`() {
        val layer = "com.game/com.game.Main#1"
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(1_100_000_000L))
                else -> error("unexpected command: $arguments")
            }
        }
        val fs = FakeFs(
            mutableMapOf(
                "/proc/stat" to "cpu 10 0 0 90 0 0 0 0",
                "/sys/kernel/ged/hal/gpu_utilization" to "76 0 24",
            ),
        )
        val gpu = GpuDomain(
            id = "mali",
            minPath = "/sys/kernel/ged/hal/custom_boost_gpu_freq",
            maxPath = "/sys/kernel/ged/hal/custom_upbound_gpu_freq",
            curPath = null,
        )
        val source = source(runner, FakeClock(1_000_000_000L), fs, HostCapabilities(emptyList(), gpu))

        source.begin("com.game", 60).getOrThrow()
        assertEquals(760, source.sample().gpuBusyPermille)
    }

    @Test
    fun `kgsl busy values are sampled as direct per-read ratios`() {
        val layer = "com.game/com.game.Main#1"
        val runner = RecordingRunner { arguments ->
            when {
                arguments.last() == "--list" -> success(layer)
                "--latency" in arguments -> success(latency(1_100_000_000L))
                else -> error("unexpected command: $arguments")
            }
        }
        val fs = FakeFs(
            mutableMapOf(
                "/proc/stat" to "cpu 10 0 0 90 0 0 0 0",
                "/sys/class/kgsl/kgsl-3d0/gpubusy" to "150 500",
            ),
        )
        val gpu = GpuDomain(
            id = "kgsl-3d0",
            minPath = null,
            maxPath = "/sys/class/kgsl/kgsl-3d0/max_gpuclk",
            curPath = null,
        )
        val source = source(runner, FakeClock(1_000_000_000L), fs, HostCapabilities(emptyList(), gpu))

        source.begin("com.game", 60).getOrThrow()
        val sample = source.sample()

        assertEquals(300, sample.gpuBusyPermille)
    }

    @Test
    fun `broken Retroid thermal zones are never read`() {
        // Every zone type on the Retroid Pocket 4 Pro; the second list returned -127000.
        val working = listOf("mtktsbattery", "mtktsAP", "mtktsbtsmdpa", "mtktsbtsnrpa", "mtktscpu", "mtktspmic", "mtktswmt", "battery")
        val broken = listOf("mtktspa", "mtktscharger") + (0..12).filter { it != 2 }.map { "tzimgs$it" }
        val paths = (working + broken).associateWith { "/thermal/$it/temp" }
        val fs = FakeFs((paths.values.associateWith { "45000" } + ("/proc/stat" to "cpu 10 0 0 90 0 0 0 0")).toMutableMap())
        val source = source(RecordingRunner { success("") }, FakeClock(1_000L), fs, thermalZones = paths.toList())

        val readings = source.sample().thermal

        assertEquals(working, readings.map { it.type })
        broken.forEach { assertFalse(it, paths.getValue(it) in fs.reads) }
    }

    private fun source(
        runner: HostCommandRunner,
        clock: HostMonotonicClock,
        fs: HostFilesystem = FakeFs(mutableMapOf("/proc/stat" to "cpu 10 0 0 90 0 0 0 0")),
        capabilities: HostCapabilities = HostCapabilities(emptyList(), null),
        thermalZones: List<Pair<String, String>> = emptyList(),
    ) = SystemHostTelemetrySource(
        fs = fs,
        hostCapabilities = capabilities,
        runner = runner,
        clock = clock,
        thermalZones = thermalZones,
        dumpsys = "/bin/true",
    )

    private fun success(stdout: String) = HostCommandResult(exitCode = 0, stdout = stdout)

    private fun latency(vararg presented: Long): String = buildString {
        append("16666666\n")
        presented.forEach { timestamp -> append("1 $timestamp 1\n") }
    }

    private fun timeStats(vararg records: String): String =
        records.joinToString("\n\n") { it.trimIndent().trim() }

    private class FakeClock(var now: Long) : HostMonotonicClock {
        override fun nanoTime(): Long = now
    }

    private class RecordingRunner(
        private val response: (List<String>) -> HostCommandResult,
    ) : HostCommandRunner {
        val commands = mutableListOf<List<String>>()

        override fun run(arguments: List<String>): HostCommandResult {
            commands += arguments
            return response(arguments)
        }
    }

    private class FakeFs(
        private val values: MutableMap<String, String>,
    ) : HostFilesystem {
        val reads = mutableListOf<String>()
        override fun read(path: String): String? {
            reads += path
            return values[path]
        }
        override fun write(path: String, value: String): Boolean = false
        override fun mode(path: String): Int? = null
        override fun chmod(path: String, mode: Int): Boolean = false
        override fun exists(path: String): Boolean = path in values
    }
}
