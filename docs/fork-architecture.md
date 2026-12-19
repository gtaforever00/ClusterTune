# Fork architecture: where the code lives

How upstream ClusterTune is built, and where this fork adds to it. Main code is under
`app/src/main/java/com/aure/clustertune/`.

## Upstream structure

A Kotlin/Compose app plus a privileged host process.

- `root/PServerHostLauncher.kt`: calls the `PServerBinder` service, only to launch the
  host. Commands are limited to 255 bytes and return no output.
- `root/host/ClusterTuneHostEntry.java`: the host. `discover()` finds CPU and GPU nodes.
- `root/host/HostFilesystem.kt`: `HostApplyEngine` writes values, reads them back, and
  rolls back on failure.
- `data/CpuPolicyDetector.kt`, `data/GpuPolicyDetector.kt`: app-side detection. Keep
  these consistent with the host's `discover()`.
- `root/host/HostTelemetry.kt`: GPU load, used by Auto Tune.
- `update/AppUpdateManager.kt`: the in-app updater. In this fork it reads only the fork's
  releases (see `docs/fork-releases.md`).
- `app/src/main/assets/bundled_profiles/<SoC model>.json`: bundled profiles. The RP4 Pro
  file is `MT8797ZCNZA.json` (`docs/rp4pro-device-facts.md` explains the name).

## Added by this fork

- `root/host/HostMediatekPpm.kt`: routes each CPU policy's `scaling_max_freq` and
  `scaling_min_freq` through the MediaTek PPM hard user limit. Design:
  `docs/rp4pro-cpu-hard-limit-backend.md`.
- MediaTek GPU backend: converts frequencies to level indexes and writes
  `custom_upbound_gpu_freq`. Background: `docs/rp4pro-gpu-governor.md`.
- ClusterTune HUD:
  - The view is the `:fusionhud` module (GPL-3.0 code from FusionHUD; licence rules in
    `CLAUDE.md`).
  - `overlay/OverlayHostService.kt` shows and feeds it.
  - `overlay/FusionHudDataMapper.kt` maps host telemetry to it.
  - `data/HudSettingsStorage.kt` keeps its settings.
  - User guide: `docs/wiki/ClusterTune-HUD.md`. Port source, test results, open items and
    device-testing tips: `docs/clustertune-hud-port.md`.
