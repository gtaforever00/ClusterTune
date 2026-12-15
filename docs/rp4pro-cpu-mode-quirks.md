# Retroid Pocket 4 Pro: CPU policy quirks around the performance modes

A review report on how Retroid's quick-tile performance modes interact with CPU frequency limits. Tests ran on 2026-12-15 on one device (Android 13, kernel 4.19.191, MediaTek MT8797Z) as root over adb. Each quirk says whether it was measured or inferred. Supporting logs and tables are in the [profile tests](rp4pro-profile-tests.md) and the [limit test](rp4pro-limit-test.md).

## Background

- CPU policies: policy0 (CPUs 0-3, 500000-2000000 kHz), policy4 (CPUs 4-6, 437000-2600000) and policy7 (CPU 7, 659000-2600000). Each lists 16 frequencies.
- The PPM nodes call them clusters 0, 1 and 2, in the same order.
- The quick tile sets `performance_mode`: 0 Standard, 1 Performance, 2 High Performance.
- Retroid's service runs as `pservice` (uid 0). It writes PPM nodes through PServer, including `retro_min_cpu_freq` and `ut_fix_freq_idx`.

## Quirks

### 1. The raised minimums are not hardware

`scaling_min_freq` reads 1350000, 1335000 and 1370000 in Standard mode, but the hardware minimums are 500000, 437000 and 659000. The raised values come from the PPM node `/proc/ppm/policy/retro_min_cpu_freq`, a Retroid-specific node. It holds one frequency index per cluster, where index 15 is the lowest frequency. *Measured.*

| State | `retro_min_cpu_freq` | `scaling_min_freq` (kHz) |
|---|---|---|
| Hardware minimums | 15 15 15 | 500000, 437000, 659000 |
| Standard, after switching with the tile | 6 10 11 | 1350000, 1335000, 1370000 |
| Performance or High, after switching with the tile | 6 6 0 | 1350000, 1740000, 2600000 |

The index-to-frequency pairing comes from reading both nodes together. It was not checked against each cluster's table.

### 2. `performance_mode` alone does nothing

Setting `performance_mode` with `settings put system` changes the value but not the floors. At that time `retro_min_cpu_freq` read 15 15 15. Changing the mode through the quick tile applies the floors. *Measured.*

### 3. The kernel clamps a cap up to the floor

When a cap is written below the current minimum, the kernel raises the cap to the minimum. In Standard mode, writing `1250000` to policy0 `scaling_max_freq` reads back `1350000`. ClusterTune then fails with `verification failed ... expected=1250000 actual=1350000 minimum=1350000`. *Measured.*

### 4. Lowering `scaling_min_freq` does not help

Writing `500000` to policy0 `scaling_min_freq` in Standard mode leaves it at `1350000`. The effective minimum is the higher of the cpufreq request and the Retroid floor. Upstream's "lower the minimum first" logic therefore cannot fix this on the device. *Measured.*

### 5. Retroid restores its floor within about a second, in every mode

Writing `15 15 15` to `retro_min_cpu_freq` is accepted, then Retroid's value comes back. *Measured in all three modes.*

| Mode | Value Retroid restores | Time until restored |
|---|---|---|
| Standard | 6 10 11 | about 150 ms to 1 s (three runs) |
| Performance | 6 6 0 | between 0.75 s and 1 s |
| High Performance | 6 6 0 | under 0.25 s in one run, under 1 s in the other |

The restore did not depend on a mode change. In the Performance and High runs, `scaling_min_freq` never left the raised values while `retro_min_cpu_freq` read `15 15 15`. The window was too short for the kernel to react.

### 6. `chmod` does not stop it, in any mode

With `retro_min_cpu_freq` set to mode `444`, a root write was still accepted and Retroid still restored its value within about a second. This held in Standard, Performance and High. The mode stayed `444` throughout, so nothing changed it back. The writer ignores file mode, which fits the `dac_override` use in the SELinux audit log (SELinux is permissive). Upstream's minimum protection (removing write bits from `scaling_min_freq`) cannot stop this either. The original mode `644` and value were put back afterwards. *Measured. The cause of the bypass is inferred.*

### 6a. Who writes it

*Read-only, and partly inferred.*

- The audit log shows `sh` processes in the `pservice` domain opening and writing `retro_min_cpu_freq` about every 14 s.
- `com.retroidpocket.gameassistant` (system uid 1000, version 2.0) was denied a binder `call` to `pservice` in the log. It runs `ForegroundAppMonitorV4Service`, `AppConfigService` and `FloatingViewService`. `com.retroidpocket.rp3settings` also runs as system.
- The Game Assistant is the likely source: it applies per-app performance settings through PServer. This is not proven.
- Stopping it was not tested.

### 7. A mode change overrides existing caps

Switching modes with a profile active can raise the cap, because the new floor is above it and the kernel clamps the cap up (quirk 3). *Measured.*

| Switch | Profile active | Result |
|---|---|---|
| Standard to Performance | policy4 1537000 (GPU 705 MHz) | policy4 max became 1740000. Policy0 and policy7 held. |
| Performance to High | policy7 1938000 (Medium) | policy7 max became 2600000. Policy0 and policy4 held. |

### 8. Policy7's floor equals its maximum in Performance and High

In both modes policy7's floor is index 0, 2600000 kHz, the top frequency. Any cap below 2600000 on policy7 is clamped there. Re-applying Medium in High mode left policy7 at 2600000 (129 samples) while policy0 and policy4 held. *Measured. The floor for policy7 comes from the mode, and the failure message was not captured.*

### 9. Floors dropped after a ClusterTune apply in Performance and High, but not in Standard

In Performance mode, re-applying a profile dropped the mins to the hardware values. They stayed there for 60 s (237 samples). In High mode, applying Stock also lowered them. The device was left in High mode with `retro_min_cpu_freq` at `15 15 15`, which means a mode label of 2 does not guarantee the floors are in force. In Standard mode the floors came straight back (quirk 5). *Measured. The mechanism is not known.*

### 10. Performance and High pin the CPUs

`ut_fix_freq_idx` is 2, 1, 0 in Performance mode and 0, 0, 0 in High mode (clusters 0, 1 and 2). The earlier note that Performance read 0 everywhere was wrong. The CPUs then run at their top allowed frequency, which is exactly the cap when one is set. The device reached 82 C at idle in Performance mode and hit the 85 C cutoff after 4 to 8 samples of load. *Measured.*

### 11. The GPU is not affected the same way

The GPU cap (`custom_upbound_gpu_freq`) survived every mode switch. Retroid only changes the GPU floor (`custom_boost_gpu_freq`): index 32 (none) in Standard, 24 (512 MHz) in Performance and 0 (836 MHz) in High. A cap below the floor would hit the same clamp as the CPU, but this was not tested. *Measured for the cap and floors. The clamp is inferred.*

## What each quirk means for the fork

- The Large bundled profile (policy0 1250000) cannot apply in Standard mode. Standard's floors set a lower bound for every cap: 1350000, 1335000 and 1370000.
- Any profile can lose a CPU cap on a mode switch. Reapplying after a switch restores it, except where the floor is the maximum (quirk 8).
- A host-side workaround would have to write Retroid's own node repeatedly. It would fight Retroid's service and change what the modes mean, so none has been added.

## Not yet known

- Why floors stay down after an apply in Performance and High but not in Standard.
- What triggers the sub-second restore: a watcher, or a poll faster than the 14 s writes seen in the audit log. See quirk 6a.
- Whether any of this happens in real games, or over long sessions.
- How the GPU behaves when its cap is below its floor.
- Whether other firmware versions behave the same.
