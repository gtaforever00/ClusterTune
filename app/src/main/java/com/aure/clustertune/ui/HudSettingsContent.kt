package com.aure.clustertune.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aure.clustertune.R
import com.aure.clustertune.data.HudSettings
import com.aure.clustertune.data.HudSettingsStorage
import com.aure.clustertune.data.HudSwitch
import com.aure.clustertune.data.MAX_HUD_SCALE
import com.aure.clustertune.data.MIN_HUD_SCALE
import com.aure.clustertune.fusionhud.FusionReadout
import com.aure.clustertune.fusionhud.FusionEdge
import com.aure.clustertune.fusionhud.FusionSize
import com.aure.clustertune.ui.designsystem.component.CtSlider
import com.aure.clustertune.ui.designsystem.component.CtSwitchPreference
import kotlinx.coroutines.launch

/** The Performance HUD options: size, scale, opacity, outline, lock and one switch per readout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HudSettingsContent(storage: HudSettingsStorage) {
    val hud by storage.settings.collectAsStateWithLifecycle(initialValue = HudSettings())
    val scope = rememberCoroutineScope()
    val config = hud.config

    Text(
        text = stringResource(R.string.hud_settings_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HudControlLabel(stringResource(R.string.hud_settings_size))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FusionSize.entries.forEach { size ->
            FilterChip(
                selected = size == config.size,
                onClick = { scope.launch { storage.persistSize(size) } },
                label = { Text(size.label) },
            )
        }
    }
    if (config.size.isDocked) {
        HudControlLabel(stringResource(R.string.hud_settings_strip_edge))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FusionEdge.entries.forEach { edge ->
                FilterChip(
                    selected = edge == config.stripEdge,
                    onClick = { scope.launch { storage.persistStripEdge(edge) } },
                    label = {
                        Text(
                            stringResource(
                                if (edge == FusionEdge.TOP) R.string.hud_settings_edge_top else R.string.hud_settings_edge_bottom,
                            ),
                        )
                    },
                )
            }
        }
    }
    HudSlider(
        label = stringResource(R.string.hud_settings_scale),
        value = config.scale,
        range = MIN_HUD_SCALE..MAX_HUD_SCALE,
        format = { "%.1fx".format(it) },
        onCommit = { scope.launch { storage.persistScale(it) } },
    )
    HudSlider(
        label = stringResource(R.string.hud_settings_opacity),
        value = config.opacity,
        range = 0.2f..1f,
        format = { "${(it * 100).toInt()}%" },
        onCommit = { scope.launch { storage.persistOpacity(it) } },
    )
    HudSlider(
        label = stringResource(R.string.hud_settings_outline),
        value = config.outline,
        range = 0f..1f,
        format = { "${(it * 100).toInt()}%" },
        onCommit = { scope.launch { storage.persistOutline(it) } },
    )
    HudSwitchRow(stringResource(R.string.hud_settings_lock), config.locked) {
        scope.launch { storage.persistLocked(it) }
    }
    HudSwitchRow(stringResource(R.string.hud_settings_fps_decimal), config.fpsDecimal) {
        scope.launch { storage.persistFpsDecimal(it) }
    }
    HudControlLabel(stringResource(R.string.hud_settings_readouts, config.size.label))
    HudSwitch.entries
        .filter { config.size.supports(it.readout()) }
        .forEach { readout ->
            HudSwitchRow(stringResource(readout.labelRes()), readout.read(config)) {
                scope.launch { storage.persistSwitch(readout, it) }
            }
        }
}

@Composable
private fun HudControlLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun HudSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    CtSwitchPreference(
        title = { Text(title, style = MaterialTheme.typography.bodyMedium) },
        checked = checked,
        onCheckedChange = onChange,
    )
}

@Composable
private fun HudSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var pending by remember(value) { mutableFloatStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HudControlLabel(label)
            Text(format(pending), style = MaterialTheme.typography.labelMedium)
        }
        CtSlider(
            value = pending,
            onValueChange = { pending = it },
            onValueChangeFinished = { onCommit(pending) },
            valueRange = range,
        )
    }
}

/** The readout a switch belongs to, for asking a size whether it draws it. */
internal fun HudSwitch.readout(): FusionReadout = when (this) {
    HudSwitch.FPS -> FusionReadout.FPS
    HudSwitch.GRAPH -> FusionReadout.GRAPH
    HudSwitch.GPU -> FusionReadout.GPU
    HudSwitch.GPU_TEMP -> FusionReadout.GPU_TEMP
    HudSwitch.CPU -> FusionReadout.CPU
    HudSwitch.CPU_TEMP -> FusionReadout.CPU_TEMP
    HudSwitch.CLUSTERS -> FusionReadout.CLUSTERS
    HudSwitch.RAM -> FusionReadout.RAM
    HudSwitch.SWAP -> FusionReadout.SWAP
    HudSwitch.BATTERY -> FusionReadout.BATTERY
    HudSwitch.BATTERY_TEMP -> FusionReadout.BATTERY_TEMP
    HudSwitch.POWER -> FusionReadout.POWER
    HudSwitch.GPU_NAME -> FusionReadout.GPU_NAME
    HudSwitch.CLOCK -> FusionReadout.CLOCK
    HudSwitch.MODES -> FusionReadout.MODES
}

private fun HudSwitch.labelRes(): Int = when (this) {
    HudSwitch.FPS -> R.string.hud_readout_fps
    HudSwitch.GRAPH -> R.string.hud_readout_graph
    HudSwitch.GPU -> R.string.hud_readout_gpu
    HudSwitch.GPU_TEMP -> R.string.hud_readout_gpu_temp
    HudSwitch.CPU -> R.string.hud_readout_cpu
    HudSwitch.CPU_TEMP -> R.string.hud_readout_cpu_temp
    HudSwitch.CLUSTERS -> R.string.hud_readout_clusters
    HudSwitch.RAM -> R.string.hud_readout_ram
    HudSwitch.SWAP -> R.string.hud_readout_swap
    HudSwitch.BATTERY -> R.string.hud_readout_battery
    HudSwitch.BATTERY_TEMP -> R.string.hud_readout_battery_temp
    HudSwitch.POWER -> R.string.hud_readout_power
    HudSwitch.GPU_NAME -> R.string.hud_readout_gpu_name
    HudSwitch.CLOCK -> R.string.hud_readout_clock
    HudSwitch.MODES -> R.string.hud_readout_modes
}
