# ClusterTune fork for the Retroid Pocket 4 Pro

## Goal

Create a fork of [ClusterTune](https://github.com/AurelioB/ClusterTune) for the
Retroid Pocket 4 Pro (MediaTek Dimensity 1100). Control the device's CPU and GPU
frequencies using the built-in PServer. Ask any questions that arise.

## Decisions

- Add MediaTek support alongside the existing devices; don't remove Snapdragon support.
- Keep the application ID `com.aure.clustertune`. An APK signed with a different key
  can't install over the official one: uninstall that first, which erases its
  profiles and settings.
- For adb, always use the Windows build from WSL: `/mnt/d/Android/Sdk/platform-tools/adb.exe`.

## Status

Remotes: `origin` is the fork (`gtaforever00/ClusterTune`, SSH); `upstream` is the original
project, fetch only. RP4 Pro work goes on branch `feat/rp4pro-support`, based on upstream
commit `eaa4f55` (v1.5.0). App code now has MediaTek GPU support and bundled profiles; see `git log`. The device was probed read-only as the adb shell user on 2026-12-15; full
output is in `docs/rp4pro-probe.md`. To repeat it, write the capture to a scratch file and paste it into that document's raw sections:

    /mnt/d/Android/Sdk/platform-tools/adb.exe shell sh < scripts/probe-device.sh | tr -d '\r' > rp4pro-probe.txt

## How upstream works

Kotlin/Compose app plus a privileged host process. Main code is under
`app/src/main/java/com/aure/clustertune/`.

- `root/PServerHostLauncher.kt`: calls the `PServerBinder` service, only to launch the
  host. Commands are limited to 255 bytes and return no output.
- `root/host/ClusterTuneHostEntry.java`: the host. `discover()` finds CPU and GPU nodes.
- `root/host/HostFilesystem.kt`: `HostApplyEngine` writes values, reads them back, and
  rolls back on failure.
- `data/CpuPolicyDetector.kt`, `data/GpuPolicyDetector.kt`: app-side detection. Keep
  these consistent with the host's `discover()`.
- `root/host/HostTelemetry.kt`: GPU load, used by Auto Tune.
- `app/src/main/assets/bundled_profiles/<SoC model>.json`: bundled profiles.
- ClusterTune HUD (this fork): the view is the `:fusionhud` module. `overlay/OverlayHostService.kt`
  shows and feeds it, `overlay/FusionHudDataMapper.kt` maps host telemetry to it,
  `data/HudSettingsStorage.kt` keeps its settings. User guide: `docs/wiki/ClusterTune-HUD.md`.
  Port source, test results, open items and device-testing tips: `docs/clustertune-hud-port.md`.

## Device facts

Facts from the read-only probes (Android build, CPU and GPU nodes, PServer behavior,
Retroid's background writes) are in `docs/rp4pro-device-facts.md`. Read it before
touching any frequency node. Raw root output: `docs/rp4pro-pserver-read.md`.

## What the port has to solve

- CPU: `scaling_max_freq` alone is not enough (see the quirks below). The host now routes
  each policy's `scaling_max_freq` and `scaling_min_freq` through the PPM hard user limit
  (`root/host/HostMediatekPpm.kt`; design in `docs/rp4pro-cpu-hard-limit-backend.md`). Always
  read limits back, and expect to reapply them.
- GPU: needs a new backend that converts frequencies to level indexes and writes
  `custom_upbound_gpu_freq`. `gpufreq_opp_freq` fixes the frequency rather than capping
  it. Never write `gpufreq_fixed_freq_volt`: it sets voltage.
- Standard mode: every profile except Stock also sets three scheduler nodes (headroom, awake cores,
  GPU margin). Values and measurements: `docs/rp4pro-standard-mode-tuning.md`.
- Retroid's background writes may fight with ours, especially in its performance modes.

## Test results and open questions

Results of the 2026-12-15 limit, profile and performance-mode tests, and what is still
unverified: `docs/rp4pro-test-results.md`.

## Working rules

- Probe read-only before writing anything. Never guess node paths or frequencies.
- Never read `temp` on the thermal zones `tzimgs*`, `mtktspa` or `mtktscharger`, and never loop
  over every thermal zone: it can leave the CPU maximums stuck low (quirk 16 in
  `docs/rp4pro-cpu-mode-quirks.md`). `thermal_zone4` is the CPU temperature.
- Ask before the first write to any frequency node on the device. Record the original
  value and know how to restore it.
- Change frequency limits only. Never write voltages or disable thermal protection.
- Stock must always restore the original limits.
- The in-app updater (`update/AppUpdateManager.kt`) must not offer the original
  project's releases to fork users.
- Keep changes small and separate so upstream updates merge easily. Keep the MIT
  `LICENSE` and `THIRD_PARTY_NOTICES`.
- Licences: ClusterTune's own source stays MIT. Code taken from FusionHUD (GPL-3.0 plus a
  §7(b) attribution term) lives only in the `:fusionhud` module, keeps its original file
  headers, and is marked where modified. The fork's APK as a whole is GPL-3.0. Never put
  FusionHUD code in `:app`, never put an MIT header on it, and never remove the credit from
  the README or the in-app Credits screen (`licenses/FusionHUD-ATTRIBUTION.md`). Commit no
  FusionHUD code before the licence files and Credits screen are in.

## Releases

Two GitHub releases, both built and signed by Actions (secrets: `ANDROID_KEYSTORE_BASE64`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`).

- **Retroid Pocket 4 Pro beta** (`.github/workflows/beta.yml`): every push to
  `feat/rp4pro-support` rebuilds it. There is one static `beta` prerelease: the workflow
  moves the `beta` tag to the pushed commit and replaces the APK. The app version is
  `<versionName>-<short sha>`, e.g. `0.1.0-6ddfbf0`. The updater ignores it (the tag is not a version).
- **Retroid Pocket 4 Pro release** (`.github/workflows/release.yml`): started by hand with a
  version tag that matches `versionName` in `app/build.gradle.kts`, on a commit that is on
  `feat/rp4pro-support`. Each release gets a new tag; the updater reads these.

      git tag -a v0.1.0 -m "Release v0.1.0" && git push origin v0.1.0

- `versionCode` is 316 plus the commits since upstream `eaa4f55`, set by CI via
  `APP_VERSION_CODE`, so it always rises and a release installs over a beta.
- The key stays outside the repo. Losing it means users must uninstall to update.

## Build and test

Needs Android SDK 34; Gradle provisions JDK 21 itself.

    ./gradlew :app:testDebugUnitTest :fusionhud:testDebugUnitTest :app:lintDebug :fusionhud:lintDebug :app:assembleDebug

APK output: `app/build/outputs/apk/debug/`. Add unit tests for new detection and
parsing code, using output captured from the device.
