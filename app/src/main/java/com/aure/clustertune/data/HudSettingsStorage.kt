package com.aure.clustertune.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aure.clustertune.fusionhud.FusionEdge
import com.aure.clustertune.fusionhud.FusionHudConfig
import com.aure.clustertune.fusionhud.FusionSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.hudDataStore by preferencesDataStore(name = "performance_hud_settings")

/**
 * What the Performance HUD looks like and where it sits. [config] holds the saved look; its accent
 * colour is not saved, the app's accent colour is used instead. [xPx] and [yPx] are null until the
 * user drags the HUD, which then sits at its default corner.
 */
data class HudSettings(
    val config: FusionHudConfig = FusionHudConfig(),
    val xPx: Int? = null,
    val yPx: Int? = null,
)

internal const val MIN_HUD_SCALE = 0.5f
internal const val MAX_HUD_SCALE = 2f

class HudSettingsStorage(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.hudDataStore)

    private val sizeKey = stringPreferencesKey("size")
    private val scaleKey = floatPreferencesKey("scale")
    private val opacityKey = floatPreferencesKey("opacity")
    private val outlineKey = floatPreferencesKey("outline")
    private val fpsDecimalKey = booleanPreferencesKey("fps_decimal")
    private val lockedKey = booleanPreferencesKey("locked")
    private val stripEdgeKey = stringPreferencesKey("strip_edge")
    private val xKey = intPreferencesKey("x_px")
    private val yKey = intPreferencesKey("y_px")
    private val showKeys = HudSwitch.entries.associateWith { booleanPreferencesKey("show_${it.name.lowercase()}") }

    val settings: Flow<HudSettings> = store.data.map { p ->
        val d = FusionHudConfig()
        val size = p[sizeKey]?.let(FusionSize::from) ?: d.size
        fun show(s: HudSwitch) = p[showKeys.getValue(s)] ?: s.read(d)
        HudSettings(
            config = d.copy(
                size = size,
                scale = (p[scaleKey] ?: d.scale).coerceIn(MIN_HUD_SCALE, MAX_HUD_SCALE),
                opacity = (p[opacityKey] ?: d.opacity).coerceIn(0f, 1f),
                outline = (p[outlineKey] ?: d.outline).coerceIn(0f, 1f),
                fpsDecimal = p[fpsDecimalKey] ?: d.fpsDecimal,
                locked = p[lockedKey] ?: d.locked,
                stripEdge = FusionEdge.entries.firstOrNull { it.name.equals(p[stripEdgeKey], ignoreCase = true) } ?: d.stripEdge,
                showFps = show(HudSwitch.FPS),
                showGraph = show(HudSwitch.GRAPH),
                showGpu = show(HudSwitch.GPU),
                showGpuTemp = show(HudSwitch.GPU_TEMP),
                showCpu = show(HudSwitch.CPU),
                showCpuTemp = show(HudSwitch.CPU_TEMP),
                showClusters = show(HudSwitch.CLUSTERS),
                showRam = show(HudSwitch.RAM),
                showSwap = show(HudSwitch.SWAP),
                showBattery = show(HudSwitch.BATTERY),
                // Until the user flips the switch, it is on only in the sizes with room for it.
                showBatteryTemp = p[showKeys.getValue(HudSwitch.BATTERY_TEMP)] ?: batteryTempOnByDefault(size),
                showPower = show(HudSwitch.POWER),
                showGpuName = show(HudSwitch.GPU_NAME),
                showClock = show(HudSwitch.CLOCK),
                showModes = show(HudSwitch.MODES),
            ),
            xPx = p[xKey],
            yPx = p[yKey],
        )
    }

    suspend fun persistSize(size: FusionSize) = edit { it[sizeKey] = size.token }
    suspend fun persistScale(value: Float) = edit { it[scaleKey] = value.coerceIn(MIN_HUD_SCALE, MAX_HUD_SCALE) }
    suspend fun persistOpacity(value: Float) = edit { it[opacityKey] = value.coerceIn(0f, 1f) }
    suspend fun persistOutline(value: Float) = edit { it[outlineKey] = value.coerceIn(0f, 1f) }
    suspend fun persistFpsDecimal(value: Boolean) = edit { it[fpsDecimalKey] = value }
    suspend fun persistLocked(value: Boolean) = edit { it[lockedKey] = value }
    suspend fun persistStripEdge(edge: FusionEdge) = edit { it[stripEdgeKey] = edge.name.lowercase() }
    suspend fun persistPosition(xPx: Int, yPx: Int) = edit { it[xKey] = xPx; it[yKey] = yPx }
    suspend fun persistSwitch(readout: HudSwitch, value: Boolean) =
        edit { it[showKeys.getValue(readout)] = value }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }
}

/** Sizes that show the battery temperature before the user has chosen; Pill and Bar stay compact. */
internal fun batteryTempOnByDefault(size: FusionSize) = when (size) {
    FusionSize.FULL, FusionSize.TILES, FusionSize.MEGA, FusionSize.STRIP -> true
    else -> false
}

/** One on/off switch per readout, with the config field it controls. */
enum class HudSwitch(val read: (FusionHudConfig) -> Boolean) {
    FPS({ it.showFps }),
    GRAPH({ it.showGraph }),
    GPU({ it.showGpu }),
    GPU_TEMP({ it.showGpuTemp }),
    CPU({ it.showCpu }),
    CPU_TEMP({ it.showCpuTemp }),
    CLUSTERS({ it.showClusters }),
    RAM({ it.showRam }),
    SWAP({ it.showSwap }),
    BATTERY({ it.showBattery }),
    BATTERY_TEMP({ it.showBatteryTemp }),
    POWER({ it.showPower }),
    GPU_NAME({ it.showGpuName }),
    CLOCK({ it.showClock }),
    MODES({ it.showModes });
}
