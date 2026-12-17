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
 * Modified for ClusterTune on 2026-12-17: trimmed to the readouts ClusterTune shows.
 * Removed the chip lists, the HDR state and the other readouts the fork does not show.
 * Modified for ClusterTune on 2026-12-17: added the docked Strip size and FusionEdge.
 */

package com.aure.clustertune.fusionhud

/**
 * Size modes. One shared look, seven amounts of detail. [token] is the lower-case value stored in
 * settings; [label] is the user-facing name.
 */
enum class FusionSize(val token: String, val label: String) {
    FULL("full", "Full"),
    TILES("tiles", "Tiles"),
    PILL("pill", "Pill"),
    MINIMAL("minimal", "Minimal"),
    MEGA("mega", "Mega"),
    BAR("bar", "Bar"),
    STRIP("strip", "Strip");

    /** Next size in the tap-cycle: Full, Tiles, Pill, Minimal, Mega, Bar, Strip, then Full again. */
    fun next(): FusionSize {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    /**
     * True for a size that is docked to a screen edge across the full width (Strip). A docked HUD
     * is not dragged and has no saved position; the window code places it by [FusionEdge].
     */
    val isDocked: Boolean get() = this == STRIP

    /** The readouts this size draws. Settings use it to show only the switches that matter. */
    fun supports(readout: FusionReadout): Boolean = readout in readouts

    private val readouts: Set<FusionReadout>
        get() = when (this) {
            MINIMAL -> setOf(FusionReadout.FPS, FusionReadout.GRAPH, FusionReadout.CLOCK)
            PILL -> setOf(
                FusionReadout.FPS, FusionReadout.GPU, FusionReadout.GPU_TEMP, FusionReadout.CPU,
                FusionReadout.CPU_TEMP, FusionReadout.BATTERY, FusionReadout.BATTERY_TEMP,
                FusionReadout.GPU_NAME, FusionReadout.POWER, FusionReadout.CLOCK,
            )
            FULL, TILES -> setOf(
                FusionReadout.FPS, FusionReadout.GRAPH, FusionReadout.GPU, FusionReadout.GPU_TEMP,
                FusionReadout.CPU, FusionReadout.CPU_TEMP, FusionReadout.RAM, FusionReadout.BATTERY,
                FusionReadout.BATTERY_TEMP, FusionReadout.POWER, FusionReadout.GPU_NAME, FusionReadout.CLOCK,
            )
            MEGA -> setOf(
                FusionReadout.FPS, FusionReadout.GRAPH, FusionReadout.GPU, FusionReadout.GPU_TEMP,
                FusionReadout.CPU, FusionReadout.CPU_TEMP, FusionReadout.CLUSTERS, FusionReadout.RAM,
                FusionReadout.SWAP, FusionReadout.BATTERY, FusionReadout.BATTERY_TEMP, FusionReadout.POWER,
                FusionReadout.GPU_NAME, FusionReadout.CLOCK, FusionReadout.MODES,
            )
            BAR, STRIP -> setOf(
                FusionReadout.FPS, FusionReadout.GRAPH, FusionReadout.GPU, FusionReadout.GPU_TEMP,
                FusionReadout.CPU, FusionReadout.CPU_TEMP, FusionReadout.RAM, FusionReadout.BATTERY,
                FusionReadout.BATTERY_TEMP, FusionReadout.POWER, FusionReadout.CLOCK,
            )
        }

    companion object {
        fun from(token: String?): FusionSize =
            values().firstOrNull { it.token.equals(token, ignoreCase = true) } ?: PILL
    }
}

/** The screen edge a docked size (Strip) sits on. */
enum class FusionEdge { TOP, BOTTOM }

/** A readout the user can switch off. The lows and frame time always show with FPS. */
enum class FusionReadout {
    FPS, GRAPH, GPU, GPU_TEMP, CPU, CPU_TEMP, CLUSTERS, RAM, SWAP,
    BATTERY, BATTERY_TEMP, POWER, GPU_NAME, CLOCK, MODES,
}

/** Which sensor a temperature belongs to; each has its own amber and red point. */
enum class FusionSensor { CPU, GPU, BATTERY }
