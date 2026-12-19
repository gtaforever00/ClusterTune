# ClusterTune fork for the Retroid Pocket 4 Pro

## Goal

Fork [ClusterTune](https://github.com/AurelioB/ClusterTune) for the Retroid Pocket 4 Pro
(MediaTek Dimensity 1100) and control its CPU and GPU frequencies through the built-in
PServer. Ask any questions that arise.

## Do

- Add MediaTek support alongside the existing devices.
- Keep the application ID `com.aure.clustertune`.
- Put RP4 Pro work on `feat/rp4pro-support` (no builds). Integrate on `develop`: every push
  there publishes the public beta, and release tags must be on it. Push to `origin` (the
  fork); only fetch from `upstream`.
- Use `/mnt/d/Android/Sdk/platform-tools/adb.exe` for adb from WSL.
- Read `docs/rp4pro-device-facts.md` before touching any frequency node.
- Probe read-only before writing anything.
- Ask before the first write to any frequency node on the device. Record the original
  value and know how to restore it.
- Read limits back after writing them, and expect to reapply them.
- Make Stock always restore the original limits.
- Route CPU limits through the PPM hard user limit (`root/host/HostMediatekPpm.kt`).
- Cap the GPU through `custom_upbound_gpu_freq`.
- Keep `data/CpuPolicyDetector.kt` and `data/GpuPolicyDetector.kt` consistent with the
  host's `discover()`.
- Add unit tests for new detection and parsing code, using output captured from the device.
- Keep changes small and separate so upstream updates merge easily.
- Keep the MIT `LICENSE` and `THIRD_PARTY_NOTICES`.
- Keep FusionHUD code (GPL-3.0 plus a §7(b) attribution term) only in the `:fusionhud`
  module, with its original file headers, and mark it where modified. The fork's APK as a
  whole is GPL-3.0; ClusterTune's own source stays MIT.

## Don't

- Don't remove Snapdragon support.
- Don't guess node paths or frequencies.
- Don't write voltages or disable thermal protection. Change frequency limits only.
- Don't write `gpufreq_fixed_freq_volt` (it sets voltage).
- Don't use `gpufreq_opp_freq` as a cap (it fixes the frequency).
- Don't rely on `scaling_max_freq` alone to cap the CPU.
- Don't read `temp` on the thermal zones `tzimgs*`, `mtktspa` or `mtktscharger`, and don't
  loop over every thermal zone. Use `thermal_zone4` for the CPU temperature.
- Don't let the in-app updater (`update/AppUpdateManager.kt`) offer the original project's
  releases.
- Don't put FusionHUD code in `:app`, and don't put an MIT header on it.
- Don't remove the FusionHUD credit from the README or the in-app Credits screen
  (`licenses/FusionHUD-ATTRIBUTION.md`).
- Don't commit the signing key.

## Skills

- `build-test`: build, unit tests, lint, debug APK.
- `device-adb`: adb from WSL, installing, the read-only probe.
- `release`: beta builds and tagged releases.

## Docs

- Port approach, status and remotes: `docs/rp4pro-port-overview.md`
- Code map (upstream and fork additions): `docs/fork-architecture.md`
- Device facts: `docs/rp4pro-device-facts.md`; raw output: `docs/rp4pro-probe.md`,
  `docs/rp4pro-pserver-read.md`
- CPU quirks around Retroid's modes: `docs/rp4pro-cpu-mode-quirks.md`
- CPU hard-limit design: `docs/rp4pro-cpu-hard-limit-backend.md`
- Standard-mode scheduler tuning: `docs/rp4pro-standard-mode-tuning.md`
- Test results and open questions: `docs/rp4pro-test-results.md`
- HUD user guide: `docs/wiki/ClusterTune-HUD.md`; port notes: `docs/clustertune-hud-port.md`
- Licence and credit: `licenses/FusionHUD-ATTRIBUTION.md`
- Releases, versioning and signing: `docs/fork-releases.md`
