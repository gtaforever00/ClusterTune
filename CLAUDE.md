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

## Device facts (from the probes)

- Android 13 (SDK 33), kernel 4.19.191, `user` build.
- `ro.soc.model` is `MT8797Z/CNZA`. `BundledProfileProvider` strips the slash, so the
  bundled profile file would be `MT8797ZCNZA.json`. `ro.board.platform` is `mt6893`.
- `PServerBinder` accepts ClusterTune's request format from the adb shell user and runs
  commands as uid 0 in SELinux domain `pservice`. With `"1"` as the last string it
  returns the first output line only. `service call` can't be used: the service has no
  interface descriptor. Not yet tried from an installed app.
- SELinux logs show `permissive=1`, so access denials are logged but not enforced.
- CPU policies, all with 16 listed frequencies (kHz) and driver `mt-cpufreq`:
  policy0 = CPUs 0-3, 500000-2000000; policy4 = CPUs 4-6, 437000-2600000;
  policy7 = CPU 7, 659000-2600000.
- `scaling_min_freq`, `scaling_max_freq` and `scaling_governor` are mode 0660
  system:system, so normal apps and adb can't read them. Read as root: min and max equal
  the hardware limits, governor `schedutil`.
- MediaTek PPM (`/proc/ppm`) is enabled, with thermal and user-limit policies active.
- No KGSL, and `/sys/class/devfreq` is empty: upstream can't detect this GPU.
- GPU is a Mali-G77 MC9. `/proc/gpufreq/*` (v1, not v2) is root-only.
- GPU has 33 levels in kHz, index 0 to 32: 836000 825000 815000 805000 795000 785000
  775000 765000 755000 745000 735000 725000 715000 705000 695000 685000 675000 654000
  634000 614000 593000 573000 553000 532000 512000 492000 471000 451000 431000 410000
  390000 370000 350000. Read the table from the device; don't hard-code it.
- `/sys/kernel/ged/hal/custom_upbound_gpu_freq` read `0` and `custom_boost_gpu_freq` read
  `32`, which fit "no cap" and "no floor" in that index. `current_freqency` returns
  index and kHz (`32 350000`). `gpu_utilization` returns three numbers (`0 0 100`).
- Retroid's own software repeatedly writes through PServer, in bursts seconds to tens of
  seconds apart: `/proc/ppm/policy/ut_fix_freq_idx`, `/proc/gpufreq/gpufreq_opp_freq`,
  `custom_boost_gpu_freq` and `dvfsrc_force_vcore_dvfs_opp`. Seen with
  `performance_mode=0` (system setting). It wasn't seen writing `custom_upbound_gpu_freq`
  or `scaling_max_freq`, but the log may be incomplete.

Raw root output: `docs/rp4pro-pserver-read.md`.

## What the port has to solve

- CPU: `scaling_max_freq` alone is not enough (see the quirks below). The host now routes
  each policy's `scaling_max_freq` and `scaling_min_freq` through the PPM hard user limit
  (`root/host/HostMediatekPpm.kt`; design in `docs/rp4pro-cpu-hard-limit-backend.md`). Always
  read limits back, and expect to reapply them.
- GPU: needs a new backend that converts frequencies to level indexes and writes
  `custom_upbound_gpu_freq`. `gpufreq_opp_freq` fixes the frequency rather than capping
  it. Never write `gpufreq_fixed_freq_volt`: it sets voltage.
- Retroid's background writes may fight with ours, especially in its performance modes.

## Limit test results (2026-12-15, `performance_mode=0`)

Synthetic load over adb, all values restored afterwards. Log: `docs/rp4pro-limit-test.md`.

- GPU: writing `22` to `custom_upbound_gpu_freq` held the GPU at 553 MHz for all 32
  samples (uncapped: 836 MHz). Draw rate fell from about 50/s to 34/s. Writing `0`
  restores it.
- CPU: writing `1335000` to policy4 `scaling_max_freq` held for all 45 samples, with and
  without GPU load.
- Unexplained: in the first run the same CPU write read back as `2600000` and never took
  effect. That run had heavier load (three CPU loops plus GPU) and wrote the GPU cap just
  before. PPM's user limit later showed minimum index 0 on every cluster, so a MediaTek
  performance boost is a suspect, but that isn't proven.
- Heavy load reached 85 C in about 45 s. Keep a temperature cutoff in load tests. Toybox
  `timeout` doesn't kill its child when it is killed: check for leftover load processes.

## Profile and performance-mode tests (2026-12-15)

Details: `docs/rp4pro-profile-tests.md`.

- Profiles and the GPU cap hold under load in Standard mode. The host launches from the
  installed app.
- Raised CPU minimums are Retroid's quick-tile performance modes (`retro_min_cpu_freq`),
  not hardware. A cap below that floor is clamped, fails to apply or is overridden on a
  mode change. The GPU cap survived all modes.
- Lowering the floor is futile: Retroid's kernel code restores it within about a second in
  every mode, and `chmod` does not stop it. Upstream already lowers minimums first. Caps
  through `scaling_max_freq` must be at or above the floor in Standard mode (policy0 1350000,
  policy4 1335000, policy7 1370000).
- The PPM `hard_userlimit_max_cpu_freq` node (`<cluster> <kHz>`) caps below the floor. In
  Performance and High modes it works only with the UT policy disabled (`echo 1 0 >
  /proc/ppm/policy_status`). Full list of quirks: `docs/rp4pro-cpu-mode-quirks.md`.

## Hard limit lock tests (2026-12-15)

Details: `docs/rp4pro-hard-limit-lock-tests.md`. Backend design: `docs/rp4pro-cpu-hard-limit-backend.md`.

- Writing the same `<cluster> <kHz>` to `hard_userlimit_min_cpu_freq` and
  `hard_userlimit_max_cpu_freq` locks a cluster below Retroid's floor in all three modes.
  The two files share one state. `Final limit` in `/proc/ppm/dump_policy_list` reads it back.
- Disabling UT (index 1 in `policy_status`) is what lets the limit work in Performance and
  High. UT stayed off through mode changes and app launches in the tests.
- CPUs 6 and 7 are isolated by the scheduler most of the time (`sched_isolated`), so
  `taskset` fails for them unless there is load.

## Still unverified

- Whether Retroid re-raises CPU floors in real games, and policy0/policy7 caps over long
  sessions.
- The hard limit backend over long sessions, a reboot, a sleep and wake cycle, real games, Auto
  Tune, and a host restart with a limit applied. It was verified through the installed app in all
  three modes for profile apply, mode changes and Stock (`docs/rp4pro-cpu-hard-limit-backend.md`).
- The GPU floor through the app (no slider).
- What the three `gpu_utilization` numbers mean.

## Working rules

- Probe read-only before writing anything. Never guess node paths or frequencies.
- Ask before the first write to any frequency node on the device. Record the original
  value and know how to restore it.
- Change frequency limits only. Never write voltages or disable thermal protection.
- Stock must always restore the original limits.
- The in-app updater (`update/AppUpdateManager.kt`) must not offer the original
  project's releases to fork users.
- Keep changes small and separate so upstream updates merge easily. Keep the MIT
  `LICENSE` and `THIRD_PARTY_NOTICES`.

## Build and test

Needs Android SDK 34; Gradle provisions JDK 21 itself.

    ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

APK output: `app/build/outputs/apk/debug/`. Add unit tests for new detection and
parsing code, using output captured from the device.
