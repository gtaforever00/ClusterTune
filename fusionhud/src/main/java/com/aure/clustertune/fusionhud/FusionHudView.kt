/*
 * FusionHUD — a lightweight in-game performance HUD for Android / Winlator overlays.
 * Copyright (C) The412Banner  <https://github.com/The412Banner>
 *
 * Licensed under the GNU General Public License v3.0 (see LICENSE), with an
 * ADDITIONAL attribution requirement under GPL-3.0 §7(b) (see ATTRIBUTION.md):
 * any use, fork, or distribution must preserve credit to "The412Banner" and a
 * link to https://github.com/The412Banner/FusionHUD in the project documentation
 * AND in the in-app credits/about screen.
 *
 * Kept source-compatible with the upstream Bannerlator HUD so fixes sync by copy;
 * only this header is added on top of the original file.
 *
 * Modified for ClusterTune on 2026-12-17:
 *  - package changed to com.aure.clustertune.fusionhud;
 *  - the view no longer reads the device or refreshes itself: it draws the FusionHudData it is
 *    given (HudMetrics, FpsCounter, KeyValueSet, Container, NeuralScale and AppThemeState are gone);
 *  - settings come from FusionHudConfig instead of a key/value string;
 *  - removed readouts: API/engine, DXVK/VKD3D/DX version, Wine/Proton, wrapper, X11/Wayland, HDR,
 *    GPU spoof name, frame generation, NeuralScale, game core mask, VRAM, network, resolution,
 *    session time and the 0.01% low;
 *  - Mega shows one row per CPU cluster instead of one per core;
 *  - temperatures are degrees C only, with fixed amber and red points;
 *  - added the docked Strip size (2026-12-17): buildStrip, publishStrip, renderStripFrame and the
 *    shared gpu/cpu/ram/bat section helpers that Bar now uses too;
 *  - the display density is read again when it changes (wm density).
 */

package com.aure.clustertune.fusionhud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fusion HUD: one colour-coded look drawn at six sizes (Full, Tiles, Pill, Minimal, Mega, Bar). Pure
 * Canvas drawing. The caller pushes readings with [setData] (any rate, main thread) and the look with
 * [setConfig]; the view draws on each new reading and runs no loop of its own.
 *
 * Gestures go through [HudLockController]: a long press toggles the position lock, a tap cycles the
 * size and a drag repositions; tap and drag are frozen while locked.
 */
class FusionHudView(context: Context) : View(context) {

    // Read again when the display density changes (wm density, a new display size), so the HUD keeps its
    // size in dp instead of the pixel size it was first built at.
    private var density = resources.displayMetrics.density
    private fun syncDensity(): Boolean {
        val now = resources.displayMetrics.density
        if (now == density) return false
        density = now
        return true
    }

    // ---- Config -----------------------------------------------------------
    private var size = FusionSize.PILL
    private var scale = 1f
    // Extra shrink so the HUD fits the screen (ClusterTune change, 2026-12-17); 1 when it already fits.
    private var fitFactor = 1f
    private var maxWidthPx = 0
    private var maxHeightPx = 0
    private var stripEdge = FusionEdge.TOP
    private var bgOpacity = 0.8f
    private var outlineIntensity = 0.4f
    private var outlineFollowAccent = true
    private var accentColor = 0xFF4DD0E1.toInt()
    private var colorIntensity = 1f

    private var showFPS = true
    private var showGpuModel = true
    private var showCPU = true
    private var showGPU = true
    private var showCpuTemp = true
    private var showGpuTemp = true
    private var showRAM = true
    private var showBattery = true
    private var showPower = true
    private var showModes = true
    private var showBatteryTemp = false
    private var showGraph = false
    private var fpsDecimal = true
    private var showClockTime = true
    private var showPerCore = true   // one row per CPU cluster (Mega)
    private var showSwap = true

    // ---- Live data (set by setData, read on draw) -------------------------
    private var snap: FusionHudData? = null
    private var fpsNow = 0f
    private val graphSamples = ArrayDeque<Float>()

    // ---- Colors -----------------------------------------------------------
    private val colGpu = 0xFF5EE08A.toInt()
    private val colCpu = 0xFF58A6FF.toInt()
    private val colVram = 0xFFC98BFF.toInt()
    private val colRam = 0xFFFF7BC0.toInt()
    private val colBat = 0xFFFFAB5E.toInt()
    private val colFps = 0xFFFF6B6B.toInt()
    private val colGraph = 0xFF5EE08A.toInt()
    private val colValue = 0xFFF2F5F9.toInt()
    private val colDim = 0xFF9AA4B2.toInt()

    // ---- Paints -----------------------------------------------------------
    // Bold sans for every size (the neon look).
    private val hudFace: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = hudFace }
    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = hudFace }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val graphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = colGraph
    }

    // ---- Built geometry ---------------------------------------------------
    private class Glyph(val x: Float, val baseline: Float, val text: String, val color: Int, val sizePx: Float)
    private class Span(val text: String, val color: Int, val sizePx: Float)
    /**
     * A "label + value-run" row for the aligned grid sizes (Full / Mega). When [inline] is true the row
     * opts OUT of the shared label column, so a long label can't widen the column and shove every value right.
     */
    private class HudRow(val label: Span, val vals: List<Span>, val inline: Boolean = false)
    private val glyphs = ArrayList<Glyph>()
    private var graphRect: RectF? = null
    private var contentW = 0f
    private var contentH = 0f

    // ---- Listeners --------------------------------------------------------
    /** Called while an unlocked drag moves, with the pixels moved since the last call. Move the window here. */
    var onDragBy: ((Float, Float) -> Unit)? = null
    /** Called when a drag ends, so the caller can save the position. */
    var onMoved: (() -> Unit)? = null
    /** Called when a tap changes the size, so the caller can save it and pass it back in [setConfig]. */
    var onSizeCycled: ((FusionSize) -> Unit)? = null
    /** Called when a long press locks or unlocks the position. */
    var onLockChanged: ((Boolean) -> Unit)? = null

    private val lockController = HudLockController(context, this, object : HudLockController.Callbacks {
        override fun onTap() { cycleSize() }
        override fun onDragBy(dx: Float, dy: Float) { if (!size.isDocked) this@FusionHudView.onDragBy?.invoke(dx, dy) }
        override fun onMoved() { if (!size.isDocked) this@FusionHudView.onMoved?.invoke() }
        override fun onLockChanged(locked: Boolean) { this@FusionHudView.onLockChanged?.invoke(locked) }
    })

    private fun cycleSize() {
        size = size.next()
        onSizeCycled?.invoke(size)
        rebuildAndInvalidate()
    }

    /** Applies the look and the readout switches. */
    fun setConfig(config: FusionHudConfig) {
        size = config.size
        stripEdge = config.stripEdge
        scale = config.scale.coerceIn(0.5f, 2f)
        bgOpacity = config.opacity.coerceIn(0f, 1f)
        outlineIntensity = config.outline.coerceIn(0f, 1f)
        accentColor = config.accentColor
        colorIntensity = config.colorIntensity.coerceIn(0f, 1f)
        fpsDecimal = config.fpsDecimal
        showFPS = config.showFps
        showGraph = config.showGraph
        showGPU = config.showGpu
        showGpuTemp = config.showGpuTemp
        showCPU = config.showCpu
        showCpuTemp = config.showCpuTemp
        showPerCore = config.showClusters
        showRAM = config.showRam
        showSwap = config.showSwap
        showBattery = config.showBattery
        showBatteryTemp = config.showBatteryTemp
        showPower = config.showPower
        showModes = config.showModes
        showGpuModel = config.showGpuName
        showClockTime = config.showClock
        lockController.setLocked(config.locked)
        rebuildAndInvalidate()
    }

    /** Draws a new reading. Also adds one point to the frame-time graph. Main thread. */
    fun setData(data: FusionHudData) {
        snap = data
        fpsNow = if (data.fps.isFinite()) data.fps.coerceAtLeast(0f) else 0f
        appendGraphSample(1000f / max(fpsNow, 1f))
        rebuildAndInvalidate()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
        super.onConfigurationChanged(newConfig)
        if (syncDensity()) rebuildAndInvalidate()
    }

    override fun onDetachedFromWindow() {
        neonFrame = null; neonFrameKey = null
        super.onDetachedFromWindow()
    }

    private fun appendGraphSample(ms: Float) {
        if (graphSamples.size >= GRAPH_CAP) graphSamples.removeFirst()
        graphSamples.addLast(if (ms.isFinite() && ms > 0f) ms else Float.NaN)
    }

    /**
     * Largest size the HUD may take, normally the screen. A HUD wider or taller than this is drawn
     * smaller to fit; 0 means no limit. Returns true when the limit changed. Main thread.
     */
    fun setMaxSize(widthPx: Int, heightPx: Int): Boolean {
        val densityChanged = syncDensity()
        if (widthPx == maxWidthPx && heightPx == maxHeightPx && !densityChanged) return false
        maxWidthPx = widthPx
        maxHeightPx = heightPx
        rebuildAndInvalidate()
        return true
    }

    private fun rebuildAndInvalidate() {
        fitFactor = 1f
        rebuild()
        // Text widths do not scale exactly, so a few passes settle on a size that fits.
        repeat(3) {
            val over = max(
                if (maxWidthPx > 0 && contentW > maxWidthPx) contentW / maxWidthPx else 1f,
                if (maxHeightPx > 0 && contentH > maxHeightPx) contentH / maxHeightPx else 1f,
            )
            if (over <= 1f) return@repeat
            fitFactor = (fitFactor / over * 0.99f).coerceAtLeast(0.2f)
            rebuild()
        }
        requestLayout()
        invalidate()
    }

    // ---- Text helpers -----------------------------------------------------
    private fun blend(color: Int): Int {
        val i = colorIntensity.coerceIn(0f, 1f)
        if (i >= 0.999f) return color
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[1] *= i
        return Color.HSVToColor(Color.alpha(color), hsv)
    }

    private fun sp(v: Float) = v * density * scale * fitFactor
    private fun measure(text: String, sizePx: Float): Float { measurePaint.textSize = sizePx; return measurePaint.measureText(text) }
    private fun lineH(sizePx: Float): Float { measurePaint.textSize = sizePx; val fm = measurePaint.fontMetrics; return fm.descent - fm.ascent }
    private fun ascent(sizePx: Float): Float { measurePaint.textSize = sizePx; return measurePaint.fontMetrics.ascent }

    private fun runWidth(spans: List<Span>): Float {
        var w = 0f
        for (s in spans) w += measure(s.text, s.sizePx)
        return w
    }

    private fun placeRun(startX: Float, baseline: Float, spans: List<Span>): Float {
        var x = startX
        for (s in spans) {
            glyphs.add(Glyph(x, baseline, s.text, blend(s.color), s.sizePx))
            x += measure(s.text, s.sizePx)
        }
        return x
    }

    private fun one(v: Float): String = FusionFormat.fps(v, fpsDecimal)
    private fun fpsText(v: Float): String = one(v)

    private fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)
    private fun lowText(v: Float?): String? = FusionFormat.low(v)

    // number (white, or "—" muted when null) + unit (muted, smaller)
    private fun numUnit(num: String?, unit: String, numPx: Float, unitPx: Float): List<Span> =
        if (num == null) listOf(Span("—", colDim, numPx), Span(unit, colDim, unitPx))
        else listOf(Span(num, colValue, numPx), Span(unit, colDim, unitPx))

    // "0.2GiB"/"75%"/"1938MHz" → white number + muted suffix
    private fun valueUnit(text: String, numPx: Float, unitPx: Float): List<Span> {
        val i = text.indexOfFirst { !(it.isDigit() || it == '.' || it == '-') }
        return if (i <= 0) listOf(Span(text, colValue, numPx))
        else listOf(Span(text.substring(0, i), colValue, numPx), Span(text.substring(i), colDim, unitPx))
    }

    private fun tempSpans(c: Int?, sensor: FusionSensor, numPx: Float, unitPx: Float): List<Span> {
        if (c == null) return emptyList()
        val col = FusionFormat.tempColor(c, sensor)
        return listOf(Span(c.toString(), col, numPx), Span("°C", colDim, unitPx))
    }

    private val inkRect = android.graphics.Rect()
    /** Height of a digit at [px] (cap-height based spacing keeps the Pill's left column tight). */
    private fun capH(px: Float): Float {
        measurePaint.textSize = px
        measurePaint.getTextBounds("8", 0, 1, inkRect)
        return -inkRect.top.toFloat()
    }

    // ---- Layout builders --------------------------------------------------
    private fun rebuild() {
        glyphs.clear(); graphRect = null; neonPanel = null; neonClocks = emptyList(); neonBars = emptyList()
        neonStyleNow = neonStyle()
        val s = snap
        if (s == null) { contentW = 0f; contentH = 0f; return }
        when (size) {
            FusionSize.FULL -> buildFull(s)
            FusionSize.TILES -> buildTiles(s)
            FusionSize.PILL -> buildPill(s)
            FusionSize.MINIMAL -> buildMinimal(s)
            FusionSize.MEGA -> buildMega(s)
            FusionSize.BAR -> buildBar(s)
            FusionSize.STRIP -> buildStrip(s)
        }
    }

    private fun clockTimeString(): String = DateFormat.getTimeFormat(context).format(Date())

    // ==== Neon look (user mockups 2026-12-15): every size is a cut-corner neon panel ==============
    // The frame (background, glow, stripes, dividers, lines under headers, tile boxes) is drawn once
    // into [neonFrame] on a software canvas, so the blur also works on Android 8/9, and is redrawn only
    // when its geometry or the look settings change. Text, clock icons, core bars and the graph are
    // drawn live on top. Everything is in PANEL coordinates; the panel sits [NeonPanel.inset] in from the
    // view's edges so the glow has room.
    private data class NSeg(val x0: Float, val y0: Float, val x1: Float, val y1: Float)
    private data class NTile(val l: Float, val t: Float, val r: Float, val b: Float, val color: Int)
    private data class NStripe(val x: Float, val top: Boolean)
    private data class NBar(val l: Float, val t: Float, val r: Float, val b: Float, val frac: Float, val color: Int)
    private data class NeonPanel(
        val inset: Float, val w: Float, val h: Float, val chamfer: Float,
        val dividers: List<NSeg>, val underlines: List<NSeg>, val stripes: List<NStripe>,
        val accents: List<NSeg>, val tiles: List<NTile>,
        /** Non-null for the docked Strip: the screen edge it sits on. */
        val dock: FusionEdge? = null,
    ) {
        /** Where the panel's own (0, 0) sits in the view. A docked panel is flush with its edge. */
        val offX: Float get() = if (dock != null) 0f else inset
        val offY: Float get() = if (dock == FusionEdge.TOP) 0f else inset
        val bmpW: Float get() = if (dock != null) w else w + 2f * inset
        val bmpH: Float get() = if (dock != null) h + inset else h + 2f * inset
    }
    private data class NeonStyle(val bgAlpha: Int, val strokeW: Float, val colA: Int, val colB: Int)
    /** A stripe set to place: [anchor] = STRIPE_AT (v = content x, moves with the content),
     *  STRIPE_LEFT / STRIPE_RIGHT (next to a cut corner), STRIPE_MID (v = fraction of the width),
     *  STRIPE_BEFORE_ACCENT (bottom edge, left of the thick bottom-right accent). */
    private data class StripeAt(val top: Boolean, val anchor: Int, val v: Float = 0f)

    /** What a size's builder collects while it lays out; [publishNeon] turns it into the panel. */
    private class NeonDraft {
        val dividers = ArrayList<NSeg>(); val underlines = ArrayList<NSeg>(); val accents = ArrayList<NSeg>()
        val tiles = ArrayList<NTile>(); val bars = ArrayList<NBar>(); val clocks = ArrayList<FloatArray>()
        val stripes = ArrayList<StripeAt>()
        var graph: RectF? = null
    }

    private var neonPanel: NeonPanel? = null
    private var neonClocks: List<FloatArray> = emptyList()   // cx, cy, r
    private var neonBars: List<NBar> = emptyList()
    private var neonStyleNow: NeonStyle? = null
    private var neonFrame: Bitmap? = null
    private var neonFrameKey: Pair<NeonPanel, NeonStyle>? = null
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun neonStyle(): NeonStyle {
        val strokeW = if (outlineIntensity > 0f) sp(1.1f) + outlineIntensity * sp(1.6f) else 0f
        // "Outline color: accent" = the app theme accent, fading into a second shade of it along the
        // bottom (user 2026-12-15: "follow the app theme accent, 2 toned"); "grey" = a grey frame.
        val a: Int; val b: Int
        if (outlineFollowAccent) {
            a = accentColor or 0xFF000000.toInt()
            b = secondTone(a)
        } else {
            a = Color.rgb(200, 200, 200); b = Color.rgb(165, 165, 165)
        }
        return NeonStyle((bgOpacity.coerceIn(0f, 1f) * 255f).roundToInt(), strokeW, blend(a), blend(b))
    }

    /** The accent's second shade: hue turned 35° (cyan -> green, blue -> cyan, purple -> blue), kept
     *  saturated and bright enough for the fade to show. A grey accent stays grey. */
    private fun secondTone(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[0] = (hsv[0] - 35f + 360f) % 360f
        if (hsv[1] > 0.08f) hsv[1] = max(hsv[1], 0.55f)
        hsv[2] = max(hsv[2], 0.85f)
        return Color.HSVToColor(hsv)
    }

    private fun neonChamfer(h: Float): Float = min(h * 0.2f, sp(24f))

    /** How far in from the left/right edge anything in the band [top, bottom] must start so it clears
     *  the cut corners, the inner line and a small margin (panel height [h]). */
    private fun neonNeed(top: Float, bottom: Float, h: Float, chamfer: Float): Float {
        val clear = (neonStyleNow?.strokeW ?: 0f) + sp(3f) + sp(2.5f)
        val d = min(top, h - bottom)
        return max(clear, chamfer + clear * 1.4142f - d)
    }

    /** Shifts everything placed so far right until it clears the corners, and widens to match.
     *  Returns (shift, final panel width). Things placed after this are not moved. */
    private fun fitNeon(d: NeonDraft, w0: Float, h: Float, chamfer: Float): Pair<Float, Float> {
        val boxes = ArrayList<RectF>()
        for (g in glyphs) {
            measurePaint.textSize = g.sizePx
            measurePaint.getTextBounds(g.text, 0, g.text.length, inkRect)
            if (inkRect.isEmpty) continue
            boxes += RectF(g.x + inkRect.left, g.baseline + inkRect.top, g.x + inkRect.right, g.baseline + inkRect.bottom)
        }
        for (c in d.clocks) boxes += RectF(c[0] - c[2], c[1] - c[2], c[0] + c[2], c[1] + c[2])
        for (t in d.tiles) boxes += RectF(t.l, t.t, t.r, t.b)
        for (b in d.bars) boxes += RectF(b.l, b.t, b.r, b.b)
        d.graph?.let { boxes += RectF(it) }
        var shift = 0f
        for (b in boxes) shift = max(shift, neonNeed(b.top, b.bottom, h, chamfer) - b.left)
        var w = w0 + shift
        for (b in boxes) w = max(w, b.right + shift + neonNeed(b.top, b.bottom, h, chamfer))
        if (shift > 0f) {
            val moved = glyphs.map { Glyph(it.x + shift, it.baseline, it.text, it.color, it.sizePx) }
            glyphs.clear(); glyphs.addAll(moved)
            for (c in d.clocks) c[0] += shift
            d.tiles.replaceAll { it.copy(l = it.l + shift, r = it.r + shift) }
            d.bars.replaceAll { it.copy(l = it.l + shift, r = it.r + shift) }
            d.dividers.replaceAll { it.copy(x0 = it.x0 + shift, x1 = it.x1 + shift) }
            d.underlines.replaceAll { it.copy(x0 = it.x0 + shift, x1 = it.x1 + shift) }
            d.graph?.offset(shift, 0f)
            d.stripes.replaceAll { if (it.anchor == STRIPE_AT) it.copy(v = it.v + shift) else it }
        }
        return Pair(shift, w)
    }

    private fun publishNeon(d: NeonDraft, w: Float, h: Float, chamfer: Float) {
        val sw = stripesWidth()
        val stripes = d.stripes.map { s ->
            val x = when (s.anchor) {
                STRIPE_AT -> s.v
                STRIPE_LEFT -> chamfer + sp(10f)
                STRIPE_RIGHT -> w - chamfer - sp(10f) - sw
                STRIPE_MID -> w * s.v
                else -> w - chamfer - w * 0.2f - sp(12f) - sw
            }
            NStripe(x, s.top)
        }.filter { it.x >= chamfer + sp(4f) && it.x + sw <= w - chamfer - sp(4f) }
        val inset = sp(7f)
        neonPanel = NeonPanel(inset, w, h, chamfer, d.dividers.toList(), d.underlines.toList(), stripes,
            d.accents.toList(), d.tiles.toList())
        neonClocks = d.clocks.toList()
        neonBars = d.bars.toList()
        graphRect = d.graph
        contentW = w + 2f * inset
        contentH = h + 2f * inset
    }

    // ---- shared pieces ----
    private fun clockW(px: Float): Float = 2f * px * 0.4f + sp(5f) + measure(clockTimeString(), px)
    /** Clock icon + time, left edge at [x], on [baseline]. */
    private fun placeClock(d: NeonDraft, x: Float, baseline: Float, px: Float) {
        val r = px * 0.4f
        d.clocks += floatArrayOf(x + r, baseline - capH(px) / 2f, r)
        placeRun(x + 2f * r + sp(5f), baseline, listOf(Span(clockTimeString(), colValue, px)))
    }
    /** Right edge for something in the band [top, bottom] of a panel w x h (keeps [minPad] at least). */
    private fun rightEdge(w: Float, h: Float, chamfer: Float, top: Float, bottom: Float, minPad: Float): Float =
        w - max(minPad, neonNeed(top, bottom, h, chamfer))

    /** "Adreno 830 · 4.8W": GPU name and watts, the header line of the bigger sizes. */
    private fun headerSpans(s: FusionHudData, px: Float, watts: Boolean = false, compact: Boolean = false): List<Span>? {
        val l = ArrayList<Span>()
        val name = s.gpuName
        if (showGpuModel && !name.isNullOrBlank()) l += Span(name, colValue, px)
        val w = s.wattsShown
        if (watts && showPower && w != null) {
            if (l.isNotEmpty()) l += Span(" · ", colDim, px)
            l += Span("${fmt1(w)}W", colValue, px)
        }
        return l.ifEmpty { null }
    }
    /** "5.2W" beside the battery percentage; empty while charging, with no reading or switched off. */
    private fun wattsSpans(s: FusionHudData, px: Float): List<Span> {
        val w = s.wattsShown
        return if (showPower && w != null) listOf(Span("${fmt1(w)}W", colValue, px)) else emptyList()
    }
    private fun joinDot(a: List<Span>, b: List<Span>, px: Float): List<Span> =
        if (a.isEmpty()) b else if (b.isEmpty()) a else a + Span(" · ", colDim, px) + b
    private fun pctSpans(v: Int?, col: Int, px: Float): List<Span> = listOf(Span("${v ?: "—"}%", col, px))
    private fun mhzSpans(v: Int?, px: Float): List<Span> =
        if (v == null || v <= 0) listOf(Span("—", colDim, px))
        else listOf(Span(v.toString(), colValue, px), Span("MHz", colDim, px * 0.7f))
    /** Frame time; no frames coming in = a dash, not "1000.0ms". */
    private fun msSpans(px: Float, unitPx: Float = px * 0.8f): List<Span> =
        if (fpsNow > 0f) listOf(Span(fmt1(1000f / fpsNow), colValue, px), Span("ms", colValue, unitPx))
        else listOf(Span("—", colDim, px), Span(" ms", colDim, unitPx))

    /** Temperatures: the unit takes the number's colour, a little smaller. */
    private fun pillTemp(c: Int?, sensor: FusionSensor, px: Float, unitPx: Float): List<Span> {
        val t = tempSpans(c, sensor, px, unitPx)
        return if (t.size == 2) listOf(t[0], Span(t[1].text, t[0].color, t[1].sizePx)) else t
    }

    /**
     * A row of the aligned grid (Full / Mega): a label, then cells. Cell 0 (the %) is right-aligned,
     * the rest left-aligned, with a dim dot before every cell that follows another. A row's last cell
     * may run past its column, so a long one (RAM "6.3/14.8GiB") doesn't push every row's next column
     * right. A [free] row puts its one run straight after the label column.
     */
    private class GridRow(val label: Span, val cells: List<List<Span>?>, val free: Boolean = false)

    private fun layoutGrid(rows: List<GridRow>, x: Float, y0: Float, px: Float, rowGap: Float, cellGap: Float): Pair<Float, Float> {
        if (rows.isEmpty()) return Pair(y0, x)
        val labelW = rows.maxOf { measure(it.label.text, px) }
        val nCols = rows.maxOf { if (it.free) 0 else it.cells.size }
        val colW = FloatArray(nCols)
        val used = BooleanArray(nCols)
        for (r in rows) if (!r.free) {
            val last = r.cells.indexOfLast { it != null }
            for ((i, c) in r.cells.withIndex()) if (c != null) {
                used[i] = true
                if (i == 0 || i < last) colW[i] = max(colW[i], runWidth(c))
            }
        }
        if (nCols > 0 && used[0]) colW[0] = max(colW[0], measure("100%", px))
        val dotW = measure("·", px)
        val colX = FloatArray(nCols)          // column 0: its right edge; the others: their left edge
        var cx = x + labelW + cellGap
        for (i in 0 until nCols) {
            if (!used[i]) { colX[i] = cx; continue }
            if (i == 0) { cx += colW[0]; colX[0] = cx }
            else { cx += cellGap + dotW + cellGap; colX[i] = cx; cx += colW[i] }
        }
        val lh = lineH(px); val asc = ascent(px)
        var y = y0; var right = x
        for (r in rows) {
            val base = y - asc
            placeRun(x, base, listOf(r.label))
            if (r.free) {
                r.cells.firstOrNull { it != null }?.let { right = max(right, placeRun(x + labelW + cellGap, base, it)) }
            } else {
                var any = false
                for ((i, c) in r.cells.withIndex()) {
                    if (c == null) continue
                    if (i == 0) right = max(right, placeRun(colX[0] - runWidth(c), base, c))
                    else {
                        if (any) placeRun(colX[i] - cellGap - dotW, base, listOf(Span("·", colDim, px)))
                        right = max(right, placeRun(colX[i], base, c))
                    }
                    any = true
                }
            }
            y += lh + rowGap
        }
        return Pair(y - rowGap, right)
    }

    /** GPU / CPU grid rows: %, temperature (when on), clock. */
    private fun gpuCpuRows(s: FusionHudData, px: Float, unitPx: Float): List<GridRow> {
        val rows = ArrayList<GridRow>()
        if (showGPU) rows += GridRow(Span("GPU", colGpu, px), listOf(pctSpans(s.gpuPercent, colGpu, px),
            if (showGpuTemp) pillTemp(s.gpuTempC, FusionSensor.GPU, px, unitPx).ifEmpty { null } else null,
            mhzSpans(s.gpuClockMhz, px)))
        if (showCPU) rows += GridRow(Span("CPU", colCpu, px), listOf(pctSpans(s.cpuPercent, colCpu, px),
            if (showCpuTemp) pillTemp(s.cpuTempC, FusionSensor.CPU, px, unitPx).ifEmpty { null } else null,
            mhzSpans(s.cpuClockMhz, px)))
        return rows
    }

    /** "6.3/14.8GiB" */
    private fun usedTotal(used: String, total: String?, px: Float, unitPx: Float): List<Span> {
        val l = ArrayList<Span>()
        val u = valueUnit(used, px, unitPx)
        if (total == null) return u
        // drop the unit after the used figure when both share it ("6.3/14.8GiB")
        val t = valueUnit(total, px, unitPx)
        if (u.size == 2 && t.size == 2 && u[1].text == t[1].text) l += u[0] else l += u
        l += Span("/", colDim, px); l += t
        return l
    }

    /**
     * The big FPS block of Full and Mega: API caption, big FPS, frame time; the AVG / 1% / 0.1% / 0.01%
     * column to its right. Returns (bottom, right, x of the gap between the two) — top-left at [x], [y].
     */
    private fun fpsBlock(s: FusionHudData, x: Float, y: Float, px: Float, bigPx: Float, lowPx: Float): Triple<Float, Float, Float> {
        var yy = y
        var blockR = x
        yy += capH(bigPx)
        var e = placeRun(x, yy, listOf(Span(fpsText(fpsNow), colValue, bigPx)))
        e = placeRun(e, yy, listOf(Span(" fps", colDim, bigPx * 0.36f)))
        blockR = max(blockR, e)
        yy += sp(6f) + capH(px)
        blockR = max(blockR, placeRun(x, yy, msSpans(px)))
        val lowRows = listOf("AVG" to lowText(s.fpsAvg), "1%" to lowText(s.low1Fps), "0.1%" to lowText(s.low01Fps))
        val keyW = lowRows.maxOf { measure(it.first, lowPx) }
        val gapX = blockR + sp(11f)
        val lx = blockR + sp(22f)
        val lh = lineH(lowPx); val lasc = ascent(lowPx)
        var ly = y; var right = lx
        for ((k, v) in lowRows) {
            val base = ly - lasc
            placeRun(lx, base, listOf(Span(k, colDim, lowPx)))
            val vs = if (v == null) listOf(Span("—", colDim, lowPx)) else listOf(Span(v, colValue, lowPx), Span("fps", colDim, lowPx * 0.7f))
            right = max(right, placeRun(lx + keyW + sp(8f), base, vs))
            ly += lh + sp(2.5f)
        }
        return Triple(max(yy + sp(3f), ly - sp(2.5f)), right, gapX)
    }

    // ---- Minimal ----------------------------------------------------------------------------------
    private fun buildMinimal(s: FusionHudData) {
        val bigPx = sp(40f); val bigUnitPx = bigPx * 0.32f; val px = sp(11.5f); val lowPx = sp(10.5f)
        val pad = sp(14f); val gh = sp(20f)
        val fpsRun = listOf(Span(fpsText(fpsNow), colValue, bigPx), Span(" fps", colDim, bigUnitPx))
        val low = ArrayList<Span>()
        fun addLow(k: String, v: Float?) {
            if (low.isNotEmpty()) low += Span("  ·  ", colDim, lowPx)
            low += Span("$k ", colDim, lowPx); low += Span(lowText(v) ?: "—", colFps, lowPx)
        }
        addLow("1%", s.low1Fps); addLow("0.1%", s.low01Fps)
        val foot = msSpans(px)

        // vertical layout first (the corners depend on the height)
        val capS = capH(px)
        var y = pad + sp(2f)
        y += capH(fpsRun[0].sizePx); val yFps = y
        y += sp(10f) + capH(lowPx); val yLow = y
        var gTop = -1f
        if (showGraph) { y += sp(8f); gTop = y; y += gh }
        y += sp(8f); val yDiv = y
        y += sp(6f) + capS; val yFoot = y
        val h = y + pad
        val chamfer = neonChamfer(h)

        val gx0 = chamfer * 0.6f + sp(8f)
        val fx = max(gx0 + sp(4f), neonNeed(yFoot - capS - sp(2f), yFoot + sp(3f), h, chamfer))
        val footW = runWidth(foot) + (if (showClockTime) sp(14f) + clockW(px) else 0f)
        val innerW = maxOf(runWidth(fpsRun), runWidth(low), if (showGraph) sp(150f) else 0f)
        val w = max(innerW + 2f * pad + sp(24f), 2f * fx + footW)

        val d = NeonDraft()
        val cx = w / 2f
        placeRun(cx - runWidth(fpsRun) / 2f, yFps, fpsRun)
        placeRun(cx - runWidth(low) / 2f, yLow, low)
        if (gTop >= 0f) d.graph = RectF(gx0, gTop, w - gx0, gTop + gh)
        d.dividers += NSeg(gx0, yDiv, w - gx0, yDiv)
        placeRun(fx, yFoot, foot)
        if (showClockTime) placeClock(d, w - fx - clockW(px), yFoot, px)
        d.stripes += StripeAt(true, STRIPE_LEFT); d.stripes += StripeAt(false, STRIPE_RIGHT)
        publishNeon(d, w, h, chamfer)
    }

    // ---- Full -------------------------------------------------------------------------------------
    private fun buildFull(s: FusionHudData) {
        val px = sp(11.5f); val unitPx = px * 0.7f; val lowPx = sp(10.5f); val bigPx = sp(30f); val smallPx = sp(9.5f)
        val padX = sp(21f); val padY = sp(17f); val rowGap = sp(3.5f); val cellGap = sp(7f); val gh = sp(26f)
        val lh = lineH(px); val asc = ascent(px)
        val d = NeonDraft()
        var y = padY
        var right = padX + sp(150f)
        headerSpans(s, px)?.let { hd ->
            val end = placeRun(padX, y - asc, hd); right = max(right, end)
            d.underlines += NSeg(padX, y + lh + sp(2f), end, y + lh + sp(2f))
            y += lh + sp(4f) + rowGap
        }
        val rows = ArrayList<GridRow>(gpuCpuRows(s, px, unitPx))
        if (showRAM && s.hasRam) rows += GridRow(Span("RAM", colRam, px), listOf(
            listOf(Span("${s.ramPercent.roundToInt()}%", colRam, px)), usedTotal(s.ramUsedText, s.ramTotalText, px, unitPx)))
        run {
            val bp = if (showBattery) s.batteryPercent else null
            val bt = if (showBatteryTemp) pillTemp(s.batteryTempC, FusionSensor.BATTERY, px, unitPx) else emptyList()
            val bw = wattsSpans(s, px)
            if (bp != null || bt.isNotEmpty() || bw.isNotEmpty())
                rows += GridRow(Span("BAT", colBat, px), listOf(bp?.let { pctSpans(it, colBat, px) }, (joinDot(bt, bw, px)).ifEmpty { null }))
        }
        if (rows.isNotEmpty()) { val (b, r) = layoutGrid(rows, padX, y, px, rowGap, cellGap); y = b + rowGap; right = max(right, r) }
        val fullDivs = ArrayList<Float>()
        if (showFPS) {
            val divY = y + sp(2f); fullDivs += divY; y = divY + sp(9f)
            val (bottom, r, gapX) = fpsBlock(s, padX, y, px, bigPx, lowPx)
            d.dividers += NSeg(gapX, y + sp(1f), gapX, bottom)
            right = max(right, r)
            y = bottom + sp(9f)
        }
        val minMs = s.minFrameMs; val maxMs = s.maxFrameMs
        val stat = if (minMs != null && maxMs != null)
            listOf(Span("min ${fmt1(minMs)} · max ${fmt1(maxMs)} ", colDim, smallPx), Span("ms", colDim, smallPx * 0.8f))
        else emptyList()
        var gTop = -1f; var ftBase = 0f
        if (showFPS && showGraph) {
            ftBase = y + capH(smallPx)
            placeRun(padX, ftBase, listOf(Span("Frametime", colFps, smallPx)))
            right = max(right, padX + measure("Frametime", smallPx) + sp(16f) + runWidth(stat))
            y = ftBase + sp(5f); gTop = y; y += gh + sp(8f)
        }
        var clockBase = -1f
        if (showClockTime) { clockBase = y + capH(px); y = clockBase; right = max(right, padX + clockW(px)) }
        else y -= sp(6f)
        val h = y + padY
        val chamfer = neonChamfer(h)
        val (shift, w) = fitNeon(d, right + padX, h, chamfer)
        val x0 = padX + shift
        for (dy in fullDivs) d.dividers += NSeg(x0, dy, w - padX, dy)
        if (gTop >= 0f) {
            d.graph = RectF(x0, gTop, w - padX, gTop + gh)
            placeRun(w - padX - runWidth(stat), ftBase, stat)
        }
        if (clockBase >= 0f) {
            val re = rightEdge(w, h, chamfer, clockBase - capH(px) - sp(2f), clockBase + sp(3f), padX)
            placeClock(d, re - clockW(px), clockBase, px)
        }
        d.stripes += StripeAt(true, STRIPE_MID, 0.5f); d.stripes += StripeAt(false, STRIPE_LEFT)
        d.accents += NSeg(w, h * 0.55f, w, h * 0.75f)
        publishNeon(d, w, h, chamfer)
    }

    // ---- Tiles ------------------------------------------------------------------------------------
    private fun frameRange(s: FusionHudData): String? {
        val lo = s.minFrameMs; val hi = s.maxFrameMs
        return if (lo != null && hi != null) "${fmt1(lo)} – ${fmt1(hi)} ms" else null
    }

    private fun buildTiles(s: FusionHudData) {
        val keyPx = sp(9f); val valPx = sp(17f); val subPx = sp(9.5f); val px = sp(11.5f)
        val pad = sp(17f); val tileGap = sp(7f); val innerPad = sp(9f)

        class T(val key: String, val col: Int, val value: List<Span>, val sub: List<Span>?, val wide: Boolean = false)
        fun subOf(text: String?): List<Span>? = text?.let { listOf(Span(it, colDim, subPx)) }
        fun dotJoin(parts: List<List<Span>>): List<Span>? {
            if (parts.isEmpty()) return null
            val l = ArrayList<Span>()
            for (p in parts) { if (l.isNotEmpty()) l += Span("  ·  ", colDim, subPx); l += p }
            return l
        }
        val tiles = ArrayList<T>()
        if (showFPS) {
            tiles += T("FPS", colFps, listOf(Span(fpsText(fpsNow), colValue, valPx), Span(" fps", colDim, valPx * 0.5f)),
                subOf("${lowText(s.fpsAvg) ?: "—"} avg · ${lowText(s.low1Fps) ?: "—"} 1%"))
            tiles += T("FRAME", colDim, msSpans(valPx, valPx * 0.5f), subOf(frameRange(s)))
        }
        if (showGPU) tiles += T("GPU", colGpu, numUnit(s.gpuPercent?.toString(), "%", valPx, valPx * 0.5f), dotJoin(listOfNotNull(
            if (showGpuTemp) pillTemp(s.gpuTempC, FusionSensor.GPU, subPx, subPx * 0.8f).ifEmpty { null } else null,
            s.gpuClockMhz?.let { listOf(Span("${it}MHz", colDim, subPx)) })))
        if (showCPU) tiles += T("CPU", colCpu, numUnit(s.cpuPercent?.toString(), "%", valPx, valPx * 0.5f), dotJoin(listOfNotNull(
            if (showCpuTemp) pillTemp(s.cpuTempC, FusionSensor.CPU, subPx, subPx * 0.8f).ifEmpty { null } else null,
            s.cpuClockMhz?.let { listOf(Span("${it}MHz", colDim, subPx)) })))
        if (showRAM && s.hasRam) tiles += T("RAM", colRam, numUnit(s.ramPercent.roundToInt().toString(), "%", valPx, valPx * 0.5f),
            subOf("${s.ramUsedText} / ${s.ramTotalText}"))
        run {
            val bp = if (showBattery) s.batteryPercent else null
            val bt = if (showBatteryTemp) pillTemp(s.batteryTempC, FusionSensor.BATTERY, subPx, subPx * 0.8f) else emptyList()
            val bw = if (showPower && s.wattsShown != null) listOf(Span("${fmt1(s.wattsShown ?: 0f)}W", colDim, subPx)) else null
            if (bp != null || bt.isNotEmpty() || bw != null)
                tiles += T("BAT", colBat, numUnit(bp?.toString(), "%", valPx, valPx * 0.5f), dotJoin(listOfNotNull(bt.ifEmpty { null }, bw)))
        }
        // The GPU name heads the panel (the watts live in the BAT tile here).
        val header = headerSpans(s, px, watts = false)
        if (tiles.isEmpty() && header == null) { contentW = 0f; contentH = 0f; return }

        fun tileW(t: T) = max(max(measure(t.key, keyPx), runWidth(t.value)), t.sub?.let { runWidth(it) } ?: 0f) + innerPad * 2
        var normalW = sp(100f)
        for (t in tiles) normalW = if (t.wide) max(normalW, (tileW(t) - tileGap) / 2f) else max(normalW, tileW(t))
        val fullW = normalW * 2 + tileGap
        val tileH = sp(8f) + capH(keyPx) + sp(8f) + capH(valPx) + sp(7f) + capH(subPx) + sp(9f)

        val d = NeonDraft()
        val lh = lineH(px)
        var y = pad
        var right = pad + fullW
        if (header != null) {
            val end = placeRun(pad + sp(4f), y - ascent(px), header); right = max(right, end)
            d.underlines += NSeg(pad + sp(4f), y + lh + sp(2f), end, y + lh + sp(2f))
            y += lh + sp(9f)
        }
        fun place(t: T, tx: Float, ty: Float, tw: Float) {
            d.tiles += NTile(tx, ty, tx + tw, ty + tileH, t.col)
            var b = ty + sp(8f) + capH(keyPx)
            placeRun(tx + innerPad, b, listOf(Span(t.key, t.col, keyPx)))
            b += sp(8f) + capH(valPx)
            placeRun(tx + innerPad, b, t.value)
            t.sub?.let { b += sp(7f) + capH(subPx); placeRun(tx + innerPad, b, it) }
        }
        var x = pad; var col = 0
        for (t in tiles) {
            if (t.wide) {
                if (col != 0) { y += tileH + tileGap; col = 0; x = pad }
                place(t, pad, y, fullW)
                y += tileH + tileGap
            } else {
                place(t, x, y, normalW)
                col++; x += normalW + tileGap
                if (col == 2) { col = 0; x = pad; y += tileH + tileGap }
            }
        }
        if (col != 0) y += tileH + tileGap
        y -= tileGap
        var clockBase = -1f
        if (showClockTime) { y += sp(9f); clockBase = y + capH(px); y = clockBase; right = max(right, pad + clockW(px)) }
        val h = y + pad + sp(2f)
        val chamfer = neonChamfer(h)
        val (_, w) = fitNeon(d, right + pad, h, chamfer)
        if (clockBase >= 0f) {
            val re = rightEdge(w, h, chamfer, clockBase - capH(px) - sp(2f), clockBase + sp(3f), pad)
            placeClock(d, re - clockW(px), clockBase, px)
        }
        d.stripes += StripeAt(true, STRIPE_RIGHT); d.stripes += StripeAt(false, STRIPE_LEFT)
        d.accents += NSeg(w, h * 0.3f, w, h * 0.42f)
        publishNeon(d, w, h, chamfer)
    }

    // ---- Pill -------------------------------------------------------------------------------------
    // Left: big FPS, clock with an icon. Right, past a divider: GPU name · watts over a thin line,
    // then GPU / CPU / BAT as aligned columns (name, %, ·, temperature), then the frame time.
    // RAM stays in the other sizes.
    private class PillCell(val label: Span, val value: Span?, val temp: List<Span>)

    private fun buildPill(s: FusionHudData) {
        val bigPx = sp(36f); val bigUnitPx = bigPx * 0.36f; val stkPx = sp(11.5f)
        val tempUnitPx = stkPx * 0.7f
        val padX = sp(14f); val padY = sp(11f)
        val colGap = sp(13f); val rowGap = sp(3.5f); val cellGap = sp(6f); val lineGapL = sp(7f)
        val underGap = sp(4f)
        val stkH = lineH(stkPx); val stkAsc = ascent(stkPx)

        // ---- left column: API caption / big FPS / clock ----
        val fpsPx = bigPx
        val unitPx = bigUnitPx
        val fpsStr = fpsText(fpsNow)
        val fpsUnit = Span(" fps", colDim, unitPx)
        // A floor under the number's width so the panel does not twitch as the FPS goes 9 -> 10 -> 9.
        val fpsFloor = measure(if (fpsDecimal) "88.8" else "88", fpsPx)
        val fpsW = max(measure(fpsStr, fpsPx), fpsFloor) + measure(fpsUnit.text, unitPx)
        val capStk = capH(stkPx); val capBig = capH(fpsPx)
        var leftH = capBig
        if (showClockTime) leftH += lineGapL + capStk
        val leftW = maxOf(fpsW, if (showClockTime) clockW(stkPx) else 0f)

        // ---- right column ----
        val header = headerSpans(s, stkPx, compact = true)
        val grid = ArrayList<PillCell>()
        if (showGPU || (showGpuTemp && s.gpuTempC != null)) grid += PillCell(
            Span("GPU", colGpu, stkPx),
            if (showGPU) Span("${s.gpuPercent ?: "—"}%", colGpu, stkPx) else null,
            if (showGpuTemp) pillTemp(s.gpuTempC, FusionSensor.GPU, stkPx, tempUnitPx) else emptyList())
        if (showCPU || (showCpuTemp && s.cpuTempC != null)) grid += PillCell(
            Span("CPU", colCpu, stkPx),
            if (showCPU) Span("${s.cpuPercent ?: "—"}%", colCpu, stkPx) else null,
            if (showCpuTemp) pillTemp(s.cpuTempC, FusionSensor.CPU, stkPx, tempUnitPx) else emptyList())
        val batPct = if (showBattery) s.batteryPercent else null
        val batTemp = if (showBatteryTemp) s.batteryTempC else null
        val batWatts = wattsSpans(s, stkPx)
        if (batPct != null || batTemp != null || batWatts.isNotEmpty()) grid += PillCell(
            Span("BAT", colBat, stkPx),
            batPct?.let { Span("$it%", colBat, stkPx) },
            joinDot(pillTemp(batTemp, FusionSensor.BATTERY, stkPx, tempUnitPx), batWatts, stkPx))
        val tail = ArrayList<List<Span>>()
        tail += msSpans(stkPx)

        // grid columns: name | % (right-aligned) | · | temperature
        val dot = "·"
        val labelW = grid.maxOfOrNull { measure(it.label.text, stkPx) } ?: 0f
        val hasVal = grid.any { it.value != null }
        val valW = if (!hasVal) 0f else max(grid.maxOf { c -> c.value?.let { measure(it.text, stkPx) } ?: 0f }, measure("100%", stkPx))
        val hasTemp = grid.any { it.temp.isNotEmpty() }
        val tempFloor = runWidth(listOf(Span("88", 0, stkPx), Span("°C", 0, tempUnitPx)))
        val tempW = if (!hasTemp) 0f else max(grid.maxOf { runWidth(it.temp) }, tempFloor)
        val xValR = labelW + cellGap + valW
        val xDot = (if (hasVal) xValR else labelW) + cellGap
        val xTemp = xDot + measure(dot, stkPx) + cellGap
        val gridW = when { hasTemp -> xTemp + tempW; hasVal -> xValR; else -> labelW }
        val statsW = max(gridW, tail.maxOfOrNull { runWidth(it) } ?: 0f)
        val headerW = header?.let { runWidth(it) } ?: 0f
        // A GPU name much wider than the stats would stretch the panel around empty space:
        // it gets a line across the top.
        val nameOnTop = header != null && headerW > statsW * 1.25f
        val headerInColumn = header != null && !nameOnTop
        val rightW = if (headerInColumn) max(statsW, headerW) else statsW
        val rows = grid.size + tail.size + (if (headerInColumn) 1 else 0)
        var rightH = rows * stkH + (rows - 1).coerceAtLeast(0) * rowGap
        if (headerInColumn) rightH += underGap
        val topLineH = if (nameOnTop) stkH + underGap + rowGap else 0f

        val innerH = max(leftH, rightH)
        val h = padY + topLineH + innerH + padY
        val chamfer = neonChamfer(h)
        val leftX = padX
        val dividerX = leftX + leftW + colGap
        val rightX = dividerX + colGap
        var w = rightX + rightW + padX
        if (nameOnTop) w = max(w, padX + headerW + padX)
        val d = NeonDraft()

        // ---- place the left column ----
        var y = padY + topLineH + (innerH - leftH) / 2f
        y += capBig
        val afterNum = placeRun(leftX, y, listOf(Span(fpsStr, colValue, fpsPx)))
        placeRun(afterNum, y, listOf(fpsUnit))
        if (showClockTime) { y += lineGapL + capStk; placeClock(d, leftX, y, stkPx) }

        // ---- place the right column ----
        var topUnderY = -1f
        if (nameOnTop) header?.let {
            placeRun(padX, padY - stkAsc, it)
            topUnderY = padY + stkH + underGap * 0.5f
        }
        var ry = padY + topLineH + (innerH - rightH) / 2f
        if (headerInColumn) header?.let {
            placeRun(rightX, ry - stkAsc, it)
            val uy = ry + stkH + underGap * 0.5f
            d.underlines += NSeg(rightX, uy, rightX + headerW, uy)
            ry += stkH + underGap + rowGap
        }
        for (cell in grid) {
            val base = ry - stkAsc
            placeRun(rightX, base, listOf(cell.label))
            cell.value?.let { v -> placeRun(rightX + xValR - measure(v.text, stkPx), base, listOf(v)) }
            if (cell.value != null && cell.temp.isNotEmpty()) placeRun(rightX + xDot, base, listOf(Span(dot, colDim, stkPx)))
            if (cell.temp.isNotEmpty()) placeRun(rightX + xTemp, base, cell.temp)
            ry += stkH + rowGap
        }
        for (l in tail) { placeRun(rightX, ry - stkAsc, l); ry += stkH + rowGap }

        d.dividers += NSeg(dividerX, topLineH + padY * 0.6f, dividerX, h - padY * 0.6f)
        d.stripes += StripeAt(true, STRIPE_AT, dividerX - sp(8f) - stripesWidth())
        d.stripes += StripeAt(false, STRIPE_LEFT)
        val (shift, wFit) = fitNeon(d, w, h, chamfer)
        if (topUnderY >= 0f) d.underlines += NSeg(padX + shift, topUnderY, wFit - padX, topUnderY)
        publishNeon(d, wFit, h, chamfer)
    }

    // ---- Mega -------------------------------------------------------------------------------------
    private fun buildMega(s: FusionHudData) {
        val px = sp(11.5f); val unitPx = px * 0.7f; val corePx = sp(10.5f); val lowPx = sp(10.5f)
        val bigPx = sp(30f)
        val padX = sp(22f); val padY = sp(19f); val rowGap = sp(3.2f); val cellGap = sp(6f); val colGap = sp(13f)
        val gh = sp(26f)
        val lh = lineH(px); val asc = ascent(px)
        val d = NeonDraft()
        var y = padY
        val header = headerSpans(s, px)
        var headerEnd = padX
        var underY = -1f
        if (header != null) {
            headerEnd = placeRun(padX, y - asc, header)
            underY = y + lh + sp(2f)
            y += lh + sp(4f) + rowGap
        }
        val top = y

        // ---- left: GPU / CPU, then one row per CPU cluster with a usage bar each ----
        var ly = top; var leftR = padX
        val grid = gpuCpuRows(s, px, unitPx)
        if (grid.isNotEmpty()) { val (b, r) = layoutGrid(grid, padX, ly, px, rowGap, cellGap); ly = b + rowGap + sp(3f); leftR = max(leftR, r) }
        var clusterRows = 0
        if (showPerCore) {
            clusterRows = s.clusters.size
            val ch = lineH(corePx); val ca = ascent(corePx)
            val labW = s.clusters.maxOfOrNull { measure(it.label, corePx) } ?: 0f
            val barW = sp(34f); val pctW = measure("100%", corePx)
            for (c in s.clusters) {
                val base = ly - ca
                placeRun(padX, base, listOf(Span(c.label, colCpu, corePx)))
                val bx = padX + labW + sp(6f)
                val p = c.percent?.takeIf { it >= 0 }
                d.bars += NBar(bx, ly + ch * 0.29f, bx + barW, ly + ch * 0.71f, ((p ?: 0) / 100f).coerceIn(0f, 1f), colCpu)
                val pr = if (p != null) listOf(Span("$p", colValue, corePx), Span("%", colDim, corePx * 0.7f)) else listOf(Span("—", colDim, corePx))
                val pctEnd = bx + barW + sp(6f) + pctW
                placeRun(pctEnd - runWidth(pr), base, pr)
                val mhz = c.clockMhz?.takeIf { it > 0 }
                val mz = if (mhz != null) listOf(Span("$mhz", colValue, corePx), Span("MHz", colDim, corePx * 0.7f))
                         else listOf(Span("—", colDim, corePx))
                leftR = max(leftR, placeRun(pctEnd + sp(7f), base, mz))
                ly += ch + sp(1.6f)
            }
        }
        val hasLeft = grid.isNotEmpty() || clusterRows > 0

        // ---- right: RAM, SWP, BAT, then the FPS block ----
        val divX = leftR + colGap
        val rx = if (hasLeft) leftR + colGap * 2 else padX
        val rrows = ArrayList<HudRow>()
        if (showRAM && s.hasRam) rrows += HudRow(Span("RAM", colRam, px), usedTotal(s.ramUsedText, s.ramTotalText, px, unitPx) +
            listOf(Span("  ", colDim, px), Span("${s.ramPercent.roundToInt()}", colValue, px), Span("%", colDim, unitPx)))
        if (showSwap) s.swapUsedText?.let { rrows += HudRow(Span("SWP", colVram, px), usedTotal(it, s.swapTotalText, px, unitPx)) }
        if (showModes) {
            s.performanceMode?.let { rrows += HudRow(Span("PERF", colCpu, px), listOf(Span(it, colValue, px))) }
            s.fanMode?.let { rrows += HudRow(Span("FAN", colGpu, px), listOf(Span(it, colValue, px))) }
        }
        run {
            val v = ArrayList<Span>()
            if (showBattery) s.batteryPercent?.let { v += Span("$it%", colBat, px) }
            if (showBatteryTemp) pillTemp(s.batteryTempC, FusionSensor.BATTERY, px, unitPx).let {
                if (it.isNotEmpty()) { if (v.isNotEmpty()) v += Span(" · ", colDim, px); v += it }
            }
            // The watts head the panel with the GPU name; with no header line they stay here.
            val w = s.wattsShown
            if (showPower && w != null) { if (v.isNotEmpty()) v += Span(" · ", colDim, px); v += Span("${fmt1(w)}W", colValue, px) }
            if (v.isNotEmpty()) rrows += HudRow(Span("BAT", colBat, px), v)
        }
        var ry = top; var rightR = rx
        if (rrows.isNotEmpty()) { val (b, r) = layoutColumn(rrows, rx, ry, px, rowGap, sp(10f)); ry = b + rowGap; rightR = max(rightR, r) }
        if (showFPS) {
            val divY = ry + sp(2f)
            val (bottom, r, _) = fpsBlock(s, rx, divY + sp(8f), px, bigPx, lowPx)
            rightR = max(rightR, r)
            if (rrows.isNotEmpty()) d.dividers += NSeg(rx, divY, rightR, divY)
            ry = bottom + sp(3f)
        }
        if (hasLeft && (rrows.isNotEmpty() || showFPS)) d.dividers += NSeg(divX, top, divX, max(ly, ry) - sp(4f))

        // ---- bottom: the graph and the clock ----
        var yb = max(ly, ry) + sp(6f)
        var bottomDivY = -1f
        if (showGraph || showClockTime) { bottomDivY = yb; yb += sp(7f) }
        var gTop = -1f
        if (showGraph) { gTop = yb; yb += gh + sp(8f) }
        var lineBase = -1f
        if (showClockTime) { lineBase = yb + capH(px); yb = lineBase } else yb -= sp(6f)
        val h = yb + padY
        var w0 = maxOf(leftR, rightR, padX + sp(220f), padX + (if (showClockTime) clockW(px) else 0f)) + padX
        w0 = max(w0, headerEnd + padX)
        val chamfer = neonChamfer(h)
        if (hasLeft) d.stripes += StripeAt(true, STRIPE_AT, divX - sp(8f) - stripesWidth())
        val (shift, w) = fitNeon(d, w0, h, chamfer)
        val x0 = padX + shift; val x1 = w - padX
        val underEnd = headerEnd + shift
        if (underY >= 0f && underEnd > x0) d.underlines += NSeg(x0, underY, underEnd, underY)
        if (bottomDivY >= 0f) d.dividers += NSeg(x0, bottomDivY, x1, bottomDivY)
        if (gTop >= 0f) d.graph = RectF(x0, gTop, x1, gTop + gh)
        if (showClockTime && lineBase >= 0f) {
            val re = rightEdge(w, h, chamfer, lineBase - capH(px) - sp(2f), lineBase + sp(3f), padX)
            placeClock(d, re - clockW(px), lineBase, px)
        }
        d.stripes += StripeAt(false, STRIPE_LEFT); d.stripes += StripeAt(false, STRIPE_BEFORE_ACCENT)
        publishNeon(d, w, h, chamfer)
    }

    // ---- Bar --------------------------------------------------------------------------------------
    // One thin strip with every reading in a line, sections split by dividers (user 2026-12-15:
    // "short size, metrics selectable as usual to be full as well"). Shares the switches of the other
    // sizes. Order: FPS · ms | graph | GPU | CPU | RAM | BAT | clock.
    // Sections shared by Bar and Strip; null when the readout is off or has nothing to show.
    private fun gpuSection(s: FusionHudData, px: Float, unitPx: Float): List<Span>? {
        if (!(showGPU || (showGpuTemp && s.gpuTempC != null))) return null
        return ArrayList<Span>().apply {
            add(Span("GPU ", colGpu, px))
            if (showGPU) add(Span("${s.gpuPercent ?: "—"}%", colGpu, px))
            if (showGpuTemp) pillTemp(s.gpuTempC, FusionSensor.GPU, px, unitPx).let {
                if (it.isNotEmpty()) { if (showGPU) add(Span(" · ", colDim, px)); addAll(it) }
            }
        }
    }
    private fun cpuSection(s: FusionHudData, px: Float, unitPx: Float): List<Span>? {
        if (!(showCPU || (showCpuTemp && s.cpuTempC != null))) return null
        return ArrayList<Span>().apply {
            add(Span("CPU ", colCpu, px))
            if (showCPU) add(Span("${s.cpuPercent ?: "—"}%", colCpu, px))
            if (showCpuTemp) pillTemp(s.cpuTempC, FusionSensor.CPU, px, unitPx).let {
                if (it.isNotEmpty()) { if (showCPU) add(Span(" · ", colDim, px)); addAll(it) }
            }
        }
    }
    private fun ramSection(s: FusionHudData, px: Float, unitPx: Float): List<Span>? =
        if (showRAM && s.hasRam) listOf(Span("RAM ", colRam, px)) + usedTotal(s.ramUsedText, s.ramTotalText, px, unitPx) else null
    private fun batSection(s: FusionHudData, px: Float, unitPx: Float): List<Span>? {
        val l = ArrayList<Span>()
        if (showBattery) s.batteryPercent?.let { l += Span("$it%", colBat, px) }
        if (showBatteryTemp) pillTemp(s.batteryTempC, FusionSensor.BATTERY, px, unitPx).let {
            if (it.isNotEmpty()) { if (l.isNotEmpty()) l += Span(" · ", colDim, px); l += it }
        }
        if (showPower && s.wattsShown != null) { if (l.isNotEmpty()) l += Span(" · ", colDim, px); l += Span("${fmt1(s.wattsShown ?: 0f)}W", colValue, px) }
        return if (l.isEmpty()) null else listOf(Span("BAT ", colBat, px)) + l
    }

    // ---- Strip (docked, full width) -----------------------------------------------------------------
    /**
     * Strip: a flat band across the whole screen width, docked to the top or bottom edge. Three
     * zones: FPS, graph and lows at the left edge; GPU, CPU and RAM in the centre; battery and clock
     * at the right edge. A zone with nothing to show is left out. If the zones do not fit, they first
     * close up to a small gap, then the fit factor shrinks everything.
     */
    private fun buildStrip(s: FusionHudData) {
        val px = sp(11.5f); val unitPx = px * 0.7f; val bigPx = sp(19f)
        val h = sp(26f); val pad = sp(12f); val sgap = sp(9f); val graphW = sp(56f)
        val minGap = sp(12f); val roomyGap = sp(24f)
        val clockSec: List<Span> = ArrayList()   // a marker of its own (compared by identity)

        val left = ArrayList<List<Span>?>()
        if (showFPS) {
            left += listOf(Span(fpsText(fpsNow), colValue, bigPx), Span(" fps", colDim, sp(9.5f)),
                Span("   ", colDim, px)) + msSpans(px)
            if (showGraph) left += null
            left += listOf(Span("1% ", colDim, px), Span(lowText(s.low1Fps) ?: "—", colFps, px),
                Span("   ", colDim, px), Span("0.1% ", colDim, px), Span(lowText(s.low01Fps) ?: "—", colFps, px))
        }
        val mid = ArrayList<List<Span>?>()
        gpuSection(s, px, unitPx)?.let { mid += it }
        cpuSection(s, px, unitPx)?.let { mid += it }
        ramSection(s, px, unitPx)?.let { mid += it }
        val right = ArrayList<List<Span>?>()
        batSection(s, px, unitPx)?.let { right += it }
        if (showClockTime) right += clockSec
        if (left.isEmpty() && mid.isEmpty() && right.isEmpty()) { contentW = 0f; contentH = 0f; return }

        fun secW(sec: List<Span>?): Float = when {
            sec == null -> graphW
            sec === clockSec -> clockW(px)
            else -> runWidth(sec)
        }
        fun zoneW(z: List<List<Span>?>): Float =
            if (z.isEmpty()) 0f else z.sumOf { secW(it).toDouble() }.toFloat() + (z.size - 1) * 2f * sgap
        val wl = zoneW(left); val wm = zoneW(mid); val wr = zoneW(right)
        val zones = listOf(left, mid, right).count { it.isNotEmpty() }
        val need = 2f * pad + wl + wm + wr + (zones - 1) * minGap
        val natural = need + (zones - 1) * (roomyGap - minGap)
        val w = if (maxWidthPx > 0) max(maxWidthPx.toFloat(), need) else natural

        val d = NeonDraft()
        fun placeZone(x0: Float, z: List<List<Span>?>) {
            var x = x0
            for ((i, sec) in z.withIndex()) {
                when {
                    sec == null -> { d.graph = RectF(x, h * 0.2f, x + graphW, h * 0.8f); x += graphW }
                    sec === clockSec -> { placeClock(d, x, h / 2f + capH(px) / 2f, px); x += clockW(px) }
                    else -> {
                        val big = sec.maxOfOrNull { it.sizePx } ?: px
                        x = placeRun(x, h / 2f + capH(big) / 2f, sec)
                    }
                }
                if (i < z.size - 1) {
                    x += sgap
                    d.dividers += NSeg(x, h * 0.22f, x, h * 0.78f)
                    x += sgap
                }
            }
        }
        if (left.isNotEmpty()) placeZone(pad, left)
        val rightX = w - pad - wr
        if (right.isNotEmpty()) placeZone(rightX, right)
        if (mid.isNotEmpty()) {
            val lo = if (left.isNotEmpty()) pad + wl + minGap else pad
            val hi = (if (right.isNotEmpty()) rightX - minGap else w - pad) - wm
            placeZone((w / 2f - wm / 2f).coerceIn(lo, max(lo, hi)), mid)
        }
        publishStrip(d, w, h)
    }

    /** Like [publishNeon] for the docked band: no cut corners, no side inset, glow room only on the
     *  edge that faces the game. */
    private fun publishStrip(d: NeonDraft, w: Float, h: Float) {
        val glowRoom = sp(7f)
        neonPanel = NeonPanel(glowRoom, w, h, 0f, d.dividers.toList(), emptyList(), emptyList(),
            emptyList(), emptyList(), dock = stripEdge)
        neonClocks = d.clocks.toList()
        neonBars = d.bars.toList()
        graphRect = d.graph
        contentW = w
        contentH = h + glowRoom
    }

    private fun buildBar(s: FusionHudData) {
        val px = sp(11.5f); val unitPx = px * 0.7f; val bigPx = sp(19f)
        val h = sp(34f); val chamfer = h * 0.36f
        val pad = sp(14f) + chamfer * 0.5f; val sgap = sp(9f); val graphW = sp(56f)
        // a section is text, the graph (null spans) or the clock (empty spans)
        val secs = ArrayList<List<Span>?>()
        val clockSec: List<Span> = ArrayList()   // a marker of its own (compared by identity)
        if (showFPS) {
            secs += listOf(Span(fpsText(fpsNow), colValue, bigPx), Span(" fps", colDim, sp(9.5f)),
                Span("   ", colDim, px)) + msSpans(px)
            if (showGraph) secs += null
        }
        gpuSection(s, px, unitPx)?.let { secs += it }
        cpuSection(s, px, unitPx)?.let { secs += it }
        ramSection(s, px, unitPx)?.let { secs += it }
        batSection(s, px, unitPx)?.let { secs += it }
        if (showClockTime) secs += clockSec
        if (secs.isEmpty()) { contentW = 0f; contentH = 0f; return }

        val d = NeonDraft()
        var x = pad
        for ((i, sec) in secs.withIndex()) {
            when {
                sec == null -> {
                    d.graph = RectF(x, h * 0.2f, x + graphW, h * 0.8f)
                    x += graphW
                }
                sec === clockSec -> {
                    placeClock(d, x, h / 2f + capH(px) / 2f, px)
                    x += clockW(px)
                }
                else -> {
                    val big = sec.maxOfOrNull { it.sizePx } ?: px
                    x = placeRun(x, h / 2f + capH(big) / 2f, sec)
                }
            }
            if (i < secs.size - 1) {
                x += sgap
                d.dividers += NSeg(x, h * 0.22f, x, h * 0.78f)
                x += sgap
            }
        }
        d.stripes += StripeAt(true, STRIPE_LEFT); d.stripes += StripeAt(false, STRIPE_RIGHT)
        val (_, w) = fitNeon(d, x + pad, h, chamfer)
        publishNeon(d, w, h, chamfer)
    }

    /** Places a column of "label + value" rows; returns (bottomY, rightX). Appends glyphs. Rows flagged
     *  [HudRow.inline] opt out of the shared label column (value follows the label directly). */
    private fun layoutColumn(rows: List<HudRow>, x: Float, y0: Float,
                             rowPx: Float, lineGap: Float, lvGap: Float): Pair<Float, Float> {
        if (rows.isEmpty()) return Pair(y0, x)
        var labelCol = 0f
        for (r in rows) if (!r.inline) labelCol = max(labelCol, measure(r.label.text, rowPx))
        val h = lineH(rowPx); val asc = ascent(rowPx)
        var y = y0; var right = x
        for (r in rows) {
            val baseline = y - asc
            placeRun(x, baseline, listOf(r.label))
            val valX = if (r.inline) x + measure(r.label.text, rowPx) + lvGap
                       else x + labelCol + lvGap
            val end = placeRun(valX, baseline, r.vals)
            right = max(right, end)
            y += h + lineGap
        }
        return Pair(y - lineGap, right)
    }

    /** Places wrapping " · "-separated info fragments within maxWidth; returns (bottomY, rightX). */
    private fun layoutWrap(fragments: List<List<Span>>, x: Float, y0: Float, maxWidth: Float,
                           px: Float, lineGap: Float): Pair<Float, Float> {
        if (fragments.isEmpty()) return Pair(y0, x)
        val h = lineH(px); val asc = ascent(px)
        val sepW = measure(" · ", px)
        var cx = x; var y = y0; var right = x; var firstOnLine = true
        for (frag in fragments) {
            val w = runWidth(frag)
            if (!firstOnLine && (cx + sepW + w - x) > maxWidth) { y += h + lineGap; cx = x; firstOnLine = true }
            if (!firstOnLine) { placeRun(cx, y - asc, listOf(Span(" · ", colDim, px))); cx += sepW }
            val end = placeRun(cx, y - asc, frag)
            cx = end; right = max(right, end); firstOnLine = false
        }
        return Pair(y + h, right)
    }

    // ---- frame drawing ----------------------------------------------------------------------------
    private fun octagon(l: Float, t: Float, r: Float, b: Float, c: Float): Path = Path().apply {
        moveTo(l + c, t); lineTo(r - c, t); lineTo(r, t + c); lineTo(r, b - c)
        lineTo(r - c, b); lineTo(l + c, b); lineTo(l, b - c); lineTo(l, t + c); close()
    }

    /** Four slanted bars ("////") from [x0] along the edge at [edgeY]; they straddle the edge. */
    private fun addStripes(path: Path, x0: Float, edgeY: Float, top: Boolean) {
        val sw = sp(6.5f); val sg = sp(3.2f); val sh = sp(4.5f); val slant = sh * 0.9f
        val yt = if (top) edgeY - sh * 0.4f else edgeY - sh * 0.6f
        val yb = yt + sh
        for (i in 0 until 4) {
            val x = x0 + i * (sw + sg)
            path.moveTo(x, yb); path.lineTo(x + slant, yt); path.lineTo(x + slant + sw, yt); path.lineTo(x + sw, yb); path.close()
        }
    }
    private fun stripesWidth(): Float = 4 * sp(6.5f) + 3 * sp(3.2f) + sp(4.5f) * 0.9f
    private fun withAlpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    private fun renderNeonFrame(np: NeonPanel, st: NeonStyle): Bitmap {
        val bmp = Bitmap.createBitmap(
            kotlin.math.ceil(np.bmpW).toInt().coerceAtLeast(1),
            kotlin.math.ceil(np.bmpH).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(np.offX, np.offY)
        if (np.dock != null) { renderStripFrame(c, np, st); return bmp }
        val w = np.w; val h = np.h; val ch = np.chamfer
        val outer = octagon(0f, 0f, w, h, ch)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // background, with a faint tint of the accent at the top
        p.style = Paint.Style.FILL
        p.color = Color.argb(st.bgAlpha, 3, 8, 12)
        c.drawPath(outer, p)
        if (st.bgAlpha > 0) {
            p.shader = LinearGradient(0f, 0f, 0f, h * 0.6f, withAlpha(st.colA, st.bgAlpha * 22 / 255),
                Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawPath(outer, p)
            p.shader = null
        }

        // tile boxes (Tiles): faint fill, outline in the tile's colour, a bright tick on the top edge
        for (t in np.tiles) {
            val box = octagon(t.l, t.t, t.r, t.b, sp(5f))
            p.style = Paint.Style.FILL
            p.color = Color.argb((st.bgAlpha * 14 / 255).coerceAtLeast(6), 255, 255, 255)
            c.drawPath(box, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, sp(0.9f)); p.color = withAlpha(t.color, 110)
            c.drawPath(box, p)
            p.strokeWidth = sp(1.8f); p.color = withAlpha(t.color, 235)
            c.drawLine(t.l + sp(5f), t.t, t.l + sp(5f) + min(sp(18f), (t.r - t.l) * 0.25f), t.t, p)
        }

        // lines under the header names, fading out to the right
        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, sp(0.9f))
        for (u in np.underlines) {
            if (u.x1 <= u.x0) continue
            p.shader = LinearGradient(u.x0, 0f, u.x1, 0f, Color.argb(150, 225, 236, 245), Color.argb(0, 225, 236, 245),
                Shader.TileMode.CLAMP)
            c.drawLine(u.x0, u.y0, u.x1, u.y1, p)
        }
        p.shader = null

        // dividers
        p.strokeWidth = max(1f, sp(1f))
        p.color = if (st.strokeW > 0f) withAlpha(st.colA, 95) else Color.argb(70, 200, 200, 200)
        for (dv in np.dividers) c.drawLine(dv.x0, dv.y0, dv.x1, dv.y1, p)

        if (st.strokeW <= 0f) return bmp   // outline slider at 0: no frame, no glow

        val shader = LinearGradient(0f, 0f, w * 0.35f, h,
            intArrayOf(st.colA, st.colA, st.colB), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        val stripes = Path()
        for (s in np.stripes) addStripes(stripes, s.x, if (s.top) 0f else h, s.top)

        // glow (blurred, under everything)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = st.strokeW * 2.4f; strokeJoin = Paint.Join.MITER
            this.shader = shader; alpha = 170; maskFilter = BlurMaskFilter(sp(4.5f), BlurMaskFilter.Blur.NORMAL)
        }
        c.drawPath(outer, glow)
        glow.style = Paint.Style.FILL; glow.alpha = 140
        c.drawPath(stripes, glow)

        // crisp frame
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = st.strokeW; strokeJoin = Paint.Join.MITER; this.shader = shader
        }
        c.drawPath(outer, line)
        // brighter, thicker accents: left edge under the top corner, bottom edge before the right corner
        val thick = Paint(line).apply { strokeWidth = st.strokeW * 2.4f; strokeCap = Paint.Cap.BUTT }
        c.drawLine(0f, ch + sp(3f), 0f, ch + h * 0.22f, thick)
        c.drawLine(w - ch - w * 0.2f, h, w - ch - sp(3f), h, thick)
        for (a in np.accents) c.drawLine(a.x0, a.y0, a.x1, a.y1, thick)
        // thin inner line
        val ii = st.strokeW + sp(3f)
        val innerLine = Paint(line).apply { strokeWidth = max(1f, st.strokeW * 0.45f); alpha = 120 }
        c.drawPath(octagon(ii, ii, w - ii, h - ii, max(0f, ch - ii * 0.5858f)), innerLine)
        // stripes
        c.drawPath(stripes, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.shader = shader })
        return bmp
    }

    /** The Strip's frame, drawn into [c] (already moved to the panel origin): a flat band, a faint accent
     *  tint at the screen edge, the dividers, and one two-tone line with a glow on the edge facing the game. */
    private fun renderStripFrame(c: Canvas, np: NeonPanel, st: NeonStyle) {
        val w = np.w; val h = np.h
        val top = np.dock == FusionEdge.TOP
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.color = Color.argb(st.bgAlpha, 3, 8, 12)
        c.drawRect(0f, 0f, w, h, p)
        if (st.bgAlpha > 0) {
            val y0 = if (top) 0f else h; val y1 = if (top) h * 0.7f else h * 0.3f
            p.shader = LinearGradient(0f, y0, 0f, y1, withAlpha(st.colA, st.bgAlpha * 22 / 255),
                Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, sp(1f))
        p.color = if (st.strokeW > 0f) withAlpha(st.colA, 95) else Color.argb(70, 200, 200, 200)
        for (dv in np.dividers) c.drawLine(dv.x0, dv.y0, dv.x1, dv.y1, p)

        if (st.strokeW <= 0f) return   // outline slider at 0: no line, no glow

        val lineY = if (top) h else 0f
        val shader = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(st.colA, st.colA, st.colB), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = st.strokeW * 2.4f
            this.shader = shader; alpha = 170; maskFilter = BlurMaskFilter(sp(4.5f), BlurMaskFilter.Blur.NORMAL)
        }
        c.drawLine(0f, lineY, w, lineY, glow)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = st.strokeW; this.shader = shader
        }
        c.drawLine(0f, lineY, w, lineY, line)
    }

    private fun drawNeon(canvas: Canvas, np: NeonPanel) {
        val st = neonStyleNow ?: neonStyle()
        val key = Pair(np, st)
        val frame = neonFrame?.takeIf { neonFrameKey == key }
            ?: renderNeonFrame(np, st).also { neonFrame = it; neonFrameKey = key }
        canvas.drawBitmap(frame, 0f, 0f, null)
        canvas.save()
        canvas.translate(np.offX, np.offY)
        // core usage bars (Mega)
        for (b in neonBars) {
            fillPaint.color = Color.argb(22, 255, 255, 255)
            canvas.drawRect(b.l, b.t, b.r, b.b, fillPaint)
            if (b.frac > 0f) {
                fillPaint.color = withAlpha(blend(b.color), 230)
                canvas.drawRect(b.l, b.t, b.l + (b.r - b.l) * b.frac, b.b, fillPaint)
            }
        }
        graphRect?.let { drawGraph(canvas, it) }
        for (g in glyphs) {
            drawPaint.textSize = g.sizePx
            drawPaint.color = g.color
            canvas.drawText(g.text, g.x, g.baseline, drawPaint)
        }
        iconPaint.color = blend(colValue)
        for (ck in neonClocks) {
            val cx = ck[0]; val cy = ck[1]; val r = ck[2]
            iconPaint.strokeWidth = max(1f, r * 0.22f)
            canvas.drawCircle(cx, cy, r - iconPaint.strokeWidth / 2f, iconPaint)
            canvas.drawLine(cx, cy, cx, cy - r * 0.55f, iconPaint)
            canvas.drawLine(cx, cy, cx + r * 0.42f, cy, iconPaint)
        }
        canvas.restore()
    }

    // ---- Measure / draw ---------------------------------------------------
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Always ask for the full content size. resolveSize() would clip a wide HUD to the 320 dp
        // preferred width Android first offers a WRAP_CONTENT window (ClusterTune change, 2026-12-17).
        setMeasuredDimension(contentW.roundToInt(), contentH.roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        val np = neonPanel
        if (contentW > 0f && contentH > 0f && np != null) drawNeon(canvas, np)
        lockController.drawBadge(canvas)
    }

    /** Frame-time graph: fixed 0-50 ms like MangoHud (longer frames are clipped at the top), faint
     *  guide lines, a soft fill under the line and a glow. */
    private fun drawGraph(canvas: Canvas, rect: RectF) {
        val values = graphSamples.toList().filter { it.isFinite() }
        fillPaint.color = Color.argb(18, 255, 255, 255)
        for (k in 0..2) {
            val gy = rect.top + rect.height() * k / 2f
            canvas.drawRect(rect.left, gy, rect.right, gy + max(1f, sp(0.6f)), fillPaint)
        }
        if (values.size < 2) return
        val step = rect.width() / (values.size - 1)
        val path = Path()
        for (i in values.indices) {
            val px = rect.left + i * step
            val py = rect.bottom - (values[i] / GRAPH_MAX_MS).coerceIn(0f, 1f) * rect.height()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        val col = blend(colGraph)
        val fill = Path(path).apply { lineTo(rect.right, rect.bottom); lineTo(rect.left, rect.bottom); close() }
        fillPaint.color = withAlpha(col, 46)
        canvas.drawPath(fill, fillPaint)
        graphPaint.color = withAlpha(col, 70); graphPaint.strokeWidth = sp(3.6f)
        canvas.drawPath(path, graphPaint)
        graphPaint.color = col; graphPaint.strokeWidth = sp(1.6f)
        canvas.drawPath(path, graphPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = lockController.onTouchEvent(event)

    private companion object {
        const val GRAPH_CAP = 60
        const val GRAPH_MAX_MS = 50f
        // StripeAt anchors
        const val STRIPE_AT = 0
        const val STRIPE_LEFT = 1
        const val STRIPE_RIGHT = 2
        const val STRIPE_MID = 3
        const val STRIPE_BEFORE_ACCENT = 4
    }
}
