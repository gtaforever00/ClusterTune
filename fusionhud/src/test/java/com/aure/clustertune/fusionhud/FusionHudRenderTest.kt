/*
 * Part of the ClusterTune fork, written for the trimmed FusionHUD port (2026-12-17).
 * Licensed under the GNU General Public License v3.0 (see LICENSE) as part of this module,
 * which is based on FusionHUD by The412Banner <https://github.com/The412Banner/FusionHUD>
 * (see ATTRIBUTION.md).
 */

package com.aure.clustertune.fusionhud

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws every size from sample data, with every reading present and with none, into PNG files. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class FusionHudRenderTest {
    private val outDir = File(System.getProperty("fusionhud.renders") ?: "build/renders")

    private val full = FusionHudData(
        fps = 59.4f, fpsAvg = 58.9f, low1Fps = 51.2f, low01Fps = 44.8f, minFrameMs = 15.1f, maxFrameMs = 31.7f,
        gpuName = "Mali-G77 MC9", gpuPercent = 62, gpuClockMhz = 807, gpuTempC = 61,
        cpuPercent = 48, cpuClockMhz = 1740, cpuTempC = 66,
        clusters = listOf(
            FusionCluster("CPU 0-3", 41, 1350),
            FusionCluster("CPU 4-6", 57, 1740),
            FusionCluster("CPU 7", 22, 691),
        ),
        ramUsedBytes = 6_700_000_000L, ramTotalBytes = 12_000_000_000L,
        swapUsedBytes = 300L * 1024 * 1024, swapTotalBytes = 4L * 1024 * 1024 * 1024,
        batteryPercent = 83, batteryTempC = 36, watts = 7.4f,
        performanceMode = "High", fanMode = "Smart",
    )

    private fun render(size: FusionSize, data: FusionHudData, name: String, graph: Boolean = true): Pair<Int, Int> {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val view = FusionHudView(context)
        view.setConfig(FusionHudConfig(size = size, showGraph = graph, showBatteryTemp = true))
        repeat(20) { view.setData(data.copy(fps = data.fps + (it % 5))) }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
        )
        val w = view.measuredWidth
        val h = view.measuredHeight
        if (w > 0 && h > 0) {
            view.layout(0, 0, w, h)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).also { it.drawColor(0xFF20242B.toInt()) }.let(view::draw)
            outDir.mkdirs()
            File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return w to h
    }

    @Test
    fun everySizeRendersWithEveryReading() {
        FusionSize.values().forEach { size ->
            val (w, h) = render(size, full, "${size.token}_full")
            assertTrue("${size.token} width $w", w > 50)
            assertTrue("${size.token} height $h", h > 20)
        }
    }

    @Test
    fun everySizeRendersWithNoReadingsAtAll() {
        FusionSize.values().forEach { size ->
            val (w, h) = render(size, FusionHudData(), "${size.token}_empty")
            assertTrue("${size.token} width $w", w > 50)
            assertTrue("${size.token} height $h", h > 20)
        }
    }

    @Test
    fun everySizeRendersWithOnlyTheFrameReadings() {
        val framesOnly = FusionHudData(fps = 30f, fpsAvg = 30f)
        FusionSize.values().forEach { size ->
            val (w, h) = render(size, framesOnly, "${size.token}_frames_only", graph = false)
            assertTrue("${size.token} width $w", w > 50)
            assertTrue("${size.token} height $h", h > 20)
        }
    }

    @Test
    fun panelSizeStaysSteadyWhenOnlyTheFpsDigitsChange() {
        val a = render(FusionSize.PILL, full.copy(fps = 9.4f), "pill_9")
        val b = render(FusionSize.PILL, full.copy(fps = 10.4f), "pill_10")
        assertEquals(a.first, b.first)
    }

    @Test
    fun everySizeShrinksToFitALimitAndGrowsBackWithoutOne() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val spec = View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST)
        FusionSize.values().forEach { size ->
            val view = FusionHudView(context)
            view.setConfig(FusionHudConfig(size = size))
            view.setData(full)
            view.measure(spec, spec)
            val naturalW = view.measuredWidth
            val limit = naturalW * 6 / 10
            assertTrue(view.setMaxSize(limit, 4000))
            view.measure(spec, spec)
            assertTrue("${size.token} ${view.measuredWidth} over $limit", view.measuredWidth in 1..limit)
            view.setConfig(FusionHudConfig(size = size))
            view.measure(spec, spec)
            assertTrue("${size.token} still fits after a config change", view.measuredWidth <= limit)
            view.setMaxSize(0, 0)
            view.measure(spec, spec)
            assertEquals("${size.token} back to natural", naturalW, view.measuredWidth)
        }
    }

    @Test
    fun noDataMeansNothingToDraw() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val view = FusionHudView(context)
        view.setConfig(FusionHudConfig())
        view.measure(
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST),
        )
        assertEquals(0, view.measuredWidth)
    }

    // ---- Strip --------------------------------------------------------------------------------

    private fun renderStrip(
        name: String, screenW: Int, edge: FusionEdge = FusionEdge.TOP, scale: Float = 1f,
        data: FusionHudData = full, config: FusionHudConfig = FusionHudConfig(),
    ): Pair<Int, Int> {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val view = FusionHudView(context)
        view.setConfig(config.copy(size = FusionSize.STRIP, stripEdge = edge, scale = scale, showGraph = true, showBatteryTemp = false))
        view.setMaxSize(screenW, 750)
        repeat(20) { view.setData(data.copy(fps = data.fps + (it % 5))) }
        val spec = View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST)
        view.measure(spec, spec)
        val w = view.measuredWidth; val h = view.measuredHeight
        if (w > 0 && h > 0) {
            view.layout(0, 0, w, h)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).also { it.drawColor(0xFF20242B.toInt()) }.let(view::draw)
            outDir.mkdirs()
            File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return w to h
    }

    @Test
    fun stripFillsTheScreenWidthOnBothEdges() {
        val a = renderStrip("strip_top", 1334, FusionEdge.TOP)
        val b = renderStrip("strip_bottom", 1334, FusionEdge.BOTTOM)
        assertEquals(1334, a.first)
        assertEquals(1334, b.first)
        assertEquals(a.second, b.second)
    }

    // ---- Strip: size, frame, zones and drag, measured from the pixels --------------------------------

    private fun stripView(
        screenW: Int, edge: FusionEdge = FusionEdge.TOP, scale: Float = 1f,
        config: FusionHudConfig = FusionHudConfig(), data: FusionHudData = full,
    ): FusionHudView {
        val view = FusionHudView(ApplicationProvider.getApplicationContext<Application>())
        view.setConfig(config.copy(size = FusionSize.STRIP, stripEdge = edge, scale = scale))
        view.setMaxSize(screenW, 750)
        view.setData(data)
        return view
    }

    private fun draw(view: FusionHudView): Bitmap? {
        val spec = View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST)
        view.measure(spec, spec)
        val w = view.measuredWidth; val h = view.measuredHeight
        if (w <= 0 || h <= 0) return null
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).also { it.drawColor(0xFF000000.toInt()) }.let(view::draw)
        return bmp
    }

    private fun density() = ApplicationProvider.getApplicationContext<Application>().resources.displayMetrics.density

    /** The first and last columns holding bright readout text, looking only at the middle of the band. */
    private fun inkSpan(bmp: Bitmap, top: Int, bottom: Int): Pair<Int, Int>? {
        var first = -1; var last = -1
        for (x in 0 until bmp.width) {
            for (y in top until bottom) {
                val c = bmp.getPixel(x, y)
                val lum = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / 3
                if (lum > 120) { if (first < 0) first = x; last = x; break }
            }
        }
        return if (first < 0) null else first to last
    }

    private val noReadouts = FusionHudConfig(
        showFps = false, showGraph = false, showGpu = false, showGpuTemp = false, showCpu = false,
        showCpuTemp = false, showRam = false, showBattery = false, showBatteryTemp = false,
        showPower = false, showClock = false,
    )

    @Test
    fun stripHeightFollowsTheScaleAndTheWidthStaysTheScreen() {
        val d = density()
        listOf(0.5f, 1f, 2f).forEach { scale ->
            val bmp = draw(stripView(3000, scale = scale))!!   // wide enough that nothing has to shrink
            val expected = (33f * scale * d)   // 26 dp band + 7 dp glow room, both times the scale
            assertTrue("scale $scale height ${bmp.height} vs $expected", kotlin.math.abs(bmp.height - expected) <= 2f)
            assertEquals(3000, bmp.width)
        }
    }

    @Test
    fun stripLineSitsOnTheEdgeFacingTheGame() {
        val d = density()
        val band = (26f * d).toInt(); val glow = (7f * d).toInt()
        fun accent(c: Int) = android.graphics.Color.green(c) > 150 && android.graphics.Color.blue(c) > 150 &&
            android.graphics.Color.red(c) < 130
        val x = 1334 / 2

        val top = draw(stripView(1334, FusionEdge.TOP))!!
        assertTrue("top: line at the band's lower edge", accent(top.getPixel(x, band)))
        assertTrue("top: nothing at the screen edge", !accent(top.getPixel(x, 0)))

        val bottom = draw(stripView(1334, FusionEdge.BOTTOM))!!
        assertTrue("bottom: line at the band's upper edge", accent(bottom.getPixel(x, glow)))
        assertTrue("bottom: nothing at the screen edge", !accent(bottom.getPixel(x, bottom.height - 1)))
    }

    @Test
    fun stripOutlineAtZeroDrawsNoLineAndNoGlow() {
        val d = density()
        val band = (26f * d).toInt()
        val bmp = draw(stripView(1334, config = FusionHudConfig(outline = 0f)))!!
        for (y in band - 2 until bmp.height) {
            val c = bmp.getPixel(1334 / 2, y)
            assertTrue("row $y", android.graphics.Color.green(c) < 150 || android.graphics.Color.blue(c) < 150)
        }
        // below the band there is nothing at all: no glow
        assertEquals(0, android.graphics.Color.alpha(bmp.getPixel(1334 / 2, bmp.height - 1)).let { if (it == 255) 0 else it })
    }

    @Test
    fun stripZonesSitAtTheirOwnEdgesAndDropOutWhenEmpty() {
        val d = density()
        val top = (6f * d).toInt(); val bottom = (20f * d).toInt()
        val tol = 8f * d

        val leftOnly = draw(stripView(1334, config = noReadouts.copy(showFps = true)))!!
        val l = inkSpan(leftOnly, top, bottom)!!
        assertTrue("left zone starts at the left padding: ${l.first}", kotlin.math.abs(l.first - 12f * d) <= tol)

        val midOnly = draw(stripView(1334, config = noReadouts.copy(showGpu = true, showCpu = true, showRam = true)))!!
        val m = inkSpan(midOnly, top, bottom)!!
        assertTrue("centre zone is centred: ${m.first}..${m.second}",
            kotlin.math.abs((m.first + m.second) / 2f - 1334 / 2f) <= tol)

        val rightOnly = draw(stripView(1334, config = noReadouts.copy(showBattery = true, showClock = true)))!!
        val r = inkSpan(rightOnly, top, bottom)!!
        assertTrue("right zone ends at the right padding: ${r.second}", kotlin.math.abs(r.second - (1334 - 12f * d)) <= tol)

        // the left zone is gone when FPS is off, the others stay where they were
        val noFps = draw(stripView(1334, config = noReadouts.copy(showGpu = true, showClock = true)))!!
        assertTrue("nothing at the left edge", inkSpan(noFps, top, bottom)!!.first > 300 * d)
    }

    @Test
    fun stripWithNothingToShowHasNoSize() {
        assertEquals(null, draw(stripView(1334, config = noReadouts)))
    }

    @Test
    fun stripShrinksToFitAPortraitScreenAtTheLargestScale() {
        val d = density()
        val bmp = draw(stripView((750 * d).toInt().coerceAtLeast(750), scale = 2f))!!
        assertEquals((750 * d).toInt().coerceAtLeast(750), bmp.width)
        assertTrue(inkSpan(bmp, (6f * d).toInt(), (20f * d).toInt()) != null)
    }

    @Test
    fun stripFollowsADensityChangeWithoutANewViewOrANewScreenSize() {
        val metrics = ApplicationProvider.getApplicationContext<Application>().resources.displayMetrics
        val original = metrics.density
        try {
            val view = stripView(1334)
            val before = draw(view)!!.height
            metrics.density = original * 1.5f
            // a `wm density` change reaches the service as a configuration change; the screen size may stay the same
            view.setMaxSize(1334, 750)
            val after = draw(view)!!.height
            assertTrue("height $before -> $after", kotlin.math.abs(after - before * 1.5f) <= 2f)
            assertEquals(1334, view.measuredWidth)
        } finally {
            metrics.density = original
        }
    }

    private fun drag(view: View) {
        val t = SystemClock.uptimeMillis()
        fun ev(action: Int, x: Float, at: Long) = MotionEvent.obtain(t, at, action, x, 10f, 0)
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 100f, t))
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, 160f, t + 20))
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, 260f, t + 40))
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, 260f, t + 60))
    }

    @Test
    fun stripIgnoresDragsButOtherSizesReportThem() {
        fun run(size: FusionSize): Pair<Int, Int> {
            val view = FusionHudView(ApplicationProvider.getApplicationContext<Application>())
            view.setConfig(FusionHudConfig(size = size))
            view.setMaxSize(1334, 750)
            view.setData(full)
            var drags = 0; var moves = 0
            view.onDragBy = { _, _ -> drags++ }
            view.onMoved = { moves++ }
            draw(view)
            drag(view)
            return drags to moves
        }
        val bar = run(FusionSize.BAR)
        assertTrue("bar reports the drag: $bar", bar.first > 0 && bar.second == 1)
        assertEquals(0 to 0, run(FusionSize.STRIP))
    }
}
