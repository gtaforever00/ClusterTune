/*
 * Part of the ClusterTune fork, written for the trimmed FusionHUD port (2026-12-17).
 * Licensed under the GNU General Public License v3.0 (see LICENSE) as part of this module,
 * which is based on FusionHUD by The412Banner <https://github.com/The412Banner/FusionHUD>
 * (see ATTRIBUTION.md).
 */

package com.aure.clustertune.fusionhud

import java.util.Locale

/** One CPU cluster row (Mega size). */
data class FusionCluster(
    val label: String,
    val percent: Int?,
    val clockMhz: Int?,
)

/**
 * Everything the HUD shows, as plain values. A missing reading is null, and the view draws it as a
 * dash or leaves the readout out. The caller fills it; this module reads nothing from the device.
 */
data class FusionHudData(
    /** Frames per second now; 0 or less when no frames are coming in. */
    val fps: Float = 0f,
    val fpsAvg: Float? = null,
    val low1Fps: Float? = null,
    val low01Fps: Float? = null,
    /** Fastest and slowest frame, in milliseconds (Full and Tiles show them when present). */
    val minFrameMs: Float? = null,
    val maxFrameMs: Float? = null,
    val gpuName: String? = null,
    val gpuPercent: Int? = null,
    val gpuClockMhz: Int? = null,
    val gpuTempC: Int? = null,
    val cpuPercent: Int? = null,
    val cpuClockMhz: Int? = null,
    val cpuTempC: Int? = null,
    val clusters: List<FusionCluster> = emptyList(),
    val ramUsedBytes: Long = 0L,
    val ramTotalBytes: Long = 0L,
    val swapUsedBytes: Long? = null,
    val swapTotalBytes: Long? = null,
    val batteryPercent: Int? = null,
    val batteryTempC: Int? = null,
    /** Battery power in watts. Null while charging or unknown; not shown at 0 or below. */
    val watts: Float? = null,
    /** Vendor performance and fan mode names (Retroid, AYN); null hides the row. Mega shows them. */
    val performanceMode: String? = null,
    val fanMode: String? = null,
) {
    val wattsShown: Float? get() = watts?.takeIf { it > 0f }
    /** False until the caller has a memory reading; the RAM readout is then left out. */
    val hasRam: Boolean get() = ramTotalBytes > 0L
    val ramPercent: Float
        get() = if (ramTotalBytes > 0L) ramUsedBytes * 100f / ramTotalBytes else 0f
    val ramUsedText: String get() = FusionFormat.bytes(ramUsedBytes)
    val ramTotalText: String get() = FusionFormat.bytes(ramTotalBytes)
    val swapUsedText: String? get() = swapUsedBytes?.let(FusionFormat::bytes)
    val swapTotalText: String? get() = swapTotalBytes?.let(FusionFormat::bytes)
}

/** Text and colour rules, kept apart from drawing so they can be tested. */
object FusionFormat {
    const val TEMP_OK = 0xFF66BB6A.toInt()
    const val TEMP_AMBER = 0xFFFFB74D.toInt()
    const val TEMP_RED = 0xFFEF5350.toInt()

    /** Red point in degrees C per sensor; amber sits at 88% of it. */
    fun redPointC(sensor: FusionSensor): Int = when (sensor) {
        FusionSensor.CPU -> 90
        FusionSensor.GPU -> 90
        FusionSensor.BATTERY -> 48
    }

    fun tempColor(celsius: Int, sensor: FusionSensor): Int {
        val red = redPointC(sensor)
        val amber = Math.round(red * 0.88f)
        return when {
            celsius >= red -> TEMP_RED
            celsius >= amber -> TEMP_AMBER
            else -> TEMP_OK
        }
    }

    /** "1.5GiB", or "512MiB" below one gibibyte. */
    fun bytes(value: Long): String {
        val gib = value / (1024.0 * 1024.0 * 1024.0)
        return if (gib >= 1.0) String.format(Locale.US, "%.1fGiB", gib) else "${value / (1024L * 1024L)}MiB"
    }

    /** One decimal, or null when there is no value (a low needs enough frames first). */
    fun low(value: Float?): String? =
        if (value == null || !value.isFinite() || value <= 0f) null else String.format(Locale.US, "%.1f", value)

    fun fps(value: Float, decimal: Boolean): String =
        if (decimal) String.format(Locale.US, "%.1f", value) else Math.round(value).toString()

    /** Splits "0.2GiB", "75%" or "1938MHz" into the number and its unit. */
    fun splitUnit(text: String): Pair<String, String> {
        val i = text.indexOfFirst { !(it.isDigit() || it == '.' || it == '-') }
        return if (i <= 0) Pair(text, "") else Pair(text.substring(0, i), text.substring(i))
    }
}
