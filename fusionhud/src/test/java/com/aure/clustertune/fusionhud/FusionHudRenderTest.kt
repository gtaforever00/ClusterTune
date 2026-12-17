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
}
