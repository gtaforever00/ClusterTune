/*
 * Part of the ClusterTune fork, written for the trimmed FusionHUD port (2026-12-17).
 * Licensed under the GNU General Public License v3.0 (see LICENSE) as part of this module,
 * which is based on FusionHUD by The412Banner <https://github.com/The412Banner/FusionHUD>
 * (see ATTRIBUTION.md).
 */

package com.aure.clustertune.fusionhud

/** How the HUD looks and what it shows. Defaults are the proposed first look: Pill, accent outline. */
data class FusionHudConfig(
    val size: FusionSize = FusionSize.PILL,
    /** 0.5 to 2.0. */
    val scale: Float = 1f,
    /** Background opacity, 0 to 1. */
    val opacity: Float = 0.8f,
    /** Outline strength, 0 (no frame) to 1. */
    val outline: Float = 0.4f,
    /** Frame colour (ARGB). A second shade of it fades in along the bottom. */
    val accentColor: Int = 0xFF4DD0E1.toInt(),
    /** 0.72 soft, 0.88 mid, 1.0 vivid: how much colour the readouts keep. */
    val colorIntensity: Float = 1f,
    val fpsDecimal: Boolean = true,
    val locked: Boolean = false,
    /** The edge a docked size (Strip) sits on. Other sizes ignore it. */
    val stripEdge: FusionEdge = FusionEdge.TOP,
    val showFps: Boolean = true,
    val showGraph: Boolean = false,
    val showGpu: Boolean = true,
    val showGpuTemp: Boolean = true,
    val showCpu: Boolean = true,
    val showCpuTemp: Boolean = true,
    val showClusters: Boolean = true,
    val showRam: Boolean = true,
    val showSwap: Boolean = true,
    val showBattery: Boolean = true,
    val showBatteryTemp: Boolean = false,
    val showPower: Boolean = true,
    val showGpuName: Boolean = true,
    val showClock: Boolean = true,
    val showModes: Boolean = true,
)
