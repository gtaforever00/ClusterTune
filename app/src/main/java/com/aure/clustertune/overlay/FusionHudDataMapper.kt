package com.aure.clustertune.overlay

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.aure.clustertune.autotune.AdaptiveTuneRuntimeState
import com.aure.clustertune.fusionhud.FusionCluster
import com.aure.clustertune.fusionhud.FusionHudData
import com.aure.clustertune.model.CpuPolicyInfo
import com.aure.clustertune.root.host.HostAutoTelemetry
import java.io.File

/** Memory and battery readings the app can take without the privileged host. */
internal data class HudSystemStats(
    val ramUsedBytes: Long = 0L,
    val ramTotalBytes: Long = 0L,
    val swapUsedBytes: Long? = null,
    val swapTotalBytes: Long? = null,
    val batteryPercent: Int? = null,
    val batteryTempC: Int? = null,
    /** Null while charging or unknown: the battery current is not usable on USB. */
    val watts: Float? = null,
    val performanceMode: String? = null,
    val fanMode: String? = null,
)

internal class HudSystemReader(context: Context) {
    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)
    private val batteryManager = appContext.getSystemService(BatteryManager::class.java)
    private val vendorModes = HudVendorModesReader(appContext)

    fun read(): HudSystemStats {
        val memory = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
        val swap = runCatching { parseSwapBytes(File("/proc/meminfo").readText()) }.getOrNull()
        val battery = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val tenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING
        val volts = (battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f
        val modes = vendorModes.read()
        val microAmps = batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0L
        return HudSystemStats(
            ramUsedBytes = (memory.totalMem - memory.availMem).coerceAtLeast(0L),
            ramTotalBytes = memory.totalMem,
            swapUsedBytes = swap?.first,
            swapTotalBytes = swap?.second,
            batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            batteryTempC = tenths.takeIf { it != Int.MIN_VALUE }?.let { it / 10 },
            watts = hudWatts(microAmps, volts, charging),
            performanceMode = modes.performanceMode,
            fanMode = modes.fanMode,
        )
    }
}

/** (used, total) swap in bytes from /proc/meminfo, or null when there is no swap. */
internal fun parseSwapBytes(meminfo: String): Pair<Long, Long>? {
    fun kib(name: String): Long? = meminfo.lineSequence()
        .firstOrNull { it.startsWith("$name:") }
        ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()
    val total = kib("SwapTotal")?.takeIf { it > 0L } ?: return null
    val free = kib("SwapFree") ?: return null
    return ((total - free).coerceAtLeast(0L) * 1024L) to (total * 1024L)
}

/** Battery power in watts; null while charging or when the current reading is missing. */
internal fun hudWatts(currentMicroAmps: Long, volts: Float, charging: Boolean): Float? {
    if (charging || currentMicroAmps == 0L || volts <= 0f) return null
    return (kotlin.math.abs(currentMicroAmps) / 1_000_000f) * volts
}

/**
 * "CPU 0-3", "CPU 7": the name ClusterTune uses for a CPU policy. The host's policies carry only
 * their first CPU, so a policy spans up to the CPU before the next policy ([cpuCount] closes the last).
 */
internal fun cpuClusterLabels(policies: List<CpuPolicyInfo>, cpuCount: Int): List<String> {
    val starts = policies.map { it.id }
    return policies.mapIndexed { i, policy ->
        val own = policy.cpuIds.sorted()
        val first = own.firstOrNull() ?: policy.id
        val last = if (own.size > 1) own.last() else (starts.sorted().firstOrNull { it > policy.id }?.minus(1) ?: (cpuCount - 1))
        if (last <= first) "CPU $first" else "CPU $first-$last"
    }
}

private const val MIN_FRAME_CONFIDENCE_PERMILLE = 250

/**
 * Builds what the HUD shows. While Auto Tune runs it owns the telemetry, so frames, load and clocks
 * come from [autoTune]; otherwise they come from the HUD's own read-only [telemetry] session.
 * Auto Tune does not report lows, so they are null then.
 */
internal fun buildFusionHudData(
    telemetry: HostAutoTelemetry?,
    autoTune: AdaptiveTuneRuntimeState,
    policies: List<CpuPolicyInfo>,
    system: HudSystemStats,
): FusionHudData {
    val base = FusionHudData(
        ramUsedBytes = system.ramUsedBytes,
        ramTotalBytes = system.ramTotalBytes,
        swapUsedBytes = system.swapUsedBytes,
        swapTotalBytes = system.swapTotalBytes,
        batteryPercent = system.batteryPercent,
        batteryTempC = system.batteryTempC,
        watts = system.watts,
        performanceMode = system.performanceMode,
        fanMode = system.fanMode,
    )
    return if (autoTune.active) {
        val loads = policies.map { autoTune.cpuLoad[it.id]?.let { v -> (v * 100).toInt().coerceIn(0, 100) } }
        val clocks = policies.map { autoTune.cpuClockKHz[it.id]?.let { khz -> (khz / 1000).toInt() } }
        base.copy(
            fps = autoTune.measuredFps?.takeUnless { autoTune.frameStale }
                ?.takeIf { it.isFinite() && it > 0.0 }?.toFloat() ?: 0f,
            gpuPercent = autoTune.gpuBusy?.let { (it * 100).toInt().coerceIn(0, 100) },
            gpuClockMhz = autoTune.gpuClockHz?.let { (it / 1_000_000L).toInt() },
            cpuPercent = loads.filterNotNull().maxOrNull(),
            cpuClockMhz = clocks.filterNotNull().maxOrNull(),
            cpuTempC = cpuTemperatureCelsius(autoTune.thermalMilliCelsius),
            clusters = coreRows(policies, autoTune.coreLoadPermille, clocks).ifEmpty { clusters(policies, loads, clocks) },
        )
    } else {
        val usable = telemetry?.takeIf { it.frameConfidencePermille >= MIN_FRAME_CONFIDENCE_PERMILLE && !it.frameStale }
        val loads = policies.indices.map { i ->
            telemetry?.cpuLoadPermille?.getOrNull(i)?.let { (it / 10).coerceIn(0, 100) }
        }
        val clocks = policies.indices.map { i ->
            telemetry?.cpuClockKHz?.getOrNull(i)?.let { (it / 1000).toInt() }
        }
        val cores = coreRows(policies, telemetry?.coreLoadPermille.orEmpty(), clocks)
        base.copy(
            fps = usable?.fpsMilli?.takeIf { it > 0 }?.let { it / 1000f } ?: 0f,
            low1Fps = usable?.fps1PercentLowMilli?.let { it / 1000f },
            low01Fps = usable?.fps01PercentLowMilli?.let { it / 1000f },
            gpuPercent = telemetry?.gpuBusyPermille?.let { (it / 10).coerceIn(0, 100) },
            gpuClockMhz = telemetry?.gpuClockHz?.let { (it / 1_000_000L).toInt() },
            cpuPercent = loads.filterNotNull().maxOrNull(),
            cpuClockMhz = clocks.filterNotNull().maxOrNull(),
            cpuTempC = cpuTemperatureCelsius(
                telemetry?.thermal.orEmpty().associate { it.type to it.temperatureMilliCelsius },
            ),
            clusters = cores.ifEmpty { clusters(policies, loads, clocks) },
        )
    }
}

/**
 * One row per CPU core with its own load. A core shows the clock of the policy it belongs to,
 * since the clock is set per cluster. Empty when the host sent no per-core loads.
 */
internal fun coreRows(
    policies: List<CpuPolicyInfo>,
    coreLoadPermille: List<Int?>,
    policyClocksMhz: List<Int?>,
): List<FusionCluster> {
    if (coreLoadPermille.isEmpty() || policies.isEmpty()) return emptyList()
    val starts = policies.map { it.id }
    return coreLoadPermille.mapIndexed { core, permille ->
        val policyIndex = starts.indexOfLast { it <= core }.coerceAtLeast(0)
        FusionCluster("CPU $core", permille?.let { (it / 10).coerceIn(0, 100) }, policyClocksMhz.getOrNull(policyIndex))
    }
}

private fun clusters(policies: List<CpuPolicyInfo>, loads: List<Int?>, clocks: List<Int?>): List<FusionCluster> =
    cpuClusterLabels(policies, Runtime.getRuntime().availableProcessors())
        .mapIndexed { i, label -> FusionCluster(label, loads[i], clocks[i]) }

/** The CPU sensor (`mtktscpu` on the RP4 Pro) when present, else the hottest CPU-like zone. */
internal fun cpuTemperatureCelsius(readings: Map<String, Long>): Int? {
    val direct = readings.entries.firstOrNull { it.key.equals("mtktscpu", ignoreCase = true) }
        ?.value?.takeIf { it in -20_000L..150_000L }
    return (direct?.div(1000.0) ?: maxRelevantTemperatureCelsius(readings))?.toInt()
}

private val relevantThermalTokens = listOf(
    "cpu", "gpu", "soc", "ap", "cluster", "little", "big", "silver", "gold",
)

/** The hottest plausible CPU, GPU or SoC reading, in degrees C. */
internal fun maxRelevantTemperatureCelsius(readings: Map<String, Long>): Double? {
    val valid = readings.filterValues { value -> value in -20_000L..150_000L }
    val relevant = valid.filterKeys { name ->
        val normalized = name.lowercase()
        relevantThermalTokens.any(normalized::contains)
    }
    return relevant.values.maxOrNull()?.div(1_000.0)
}
