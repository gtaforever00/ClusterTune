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

### 6a. Who restores it

*Measured, with the conclusion inferred.*

- **Slow writes:** the audit log shows `sh` processes in the `pservice` domain opening and writing `retro_min_cpu_freq` about every 14 s. The Game Assistant (`com.retroidpocket.gameassistant`, system uid, runs `ForegroundAppMonitorV4Service` and `AppConfigService`) was denied a binder call to `pservice` in the log, so it is a candidate for these.
- **Force-stop:** `am force-stop` left the Game Assistant running (pid unchanged), because it is a persistent system app. The restore still happened.
- **Frozen app:** with `kill -STOP` on the Game Assistant (state `T`, resumed afterwards) the restore still happened within the next 0.5 s sample, and held for 20 s.
- **Trace:** after a single write, the node read `15 15 15` at 0.06 s and `6 10 11` at 0.13 s. No new process appeared in a `ps` poll at each step, and the kernel log gained no new lines.
- **Conclusion:** the fast restore is inside the kernel's PPM code. It is not the Game Assistant, and it is not a shell writing the node. The slow 14 s writes are a separate mechanism.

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

### 12. The floors are released while the screen is off

With the screen asleep (`mWakefulness=Asleep`) in Standard mode, `retro_min_cpu_freq` read `15 15 15` and `scaling_min_freq` read 500000. About 4 s after waking they were back at `6 10 11` and 1350000. A cap set through the hard user limit (quirk 14) stayed in place throughout. Uncapped speed was the same before and after sleeping. *Measured, in Standard mode only.*

### 13. How the kernel's PPM is laid out

*Read-only.*

- `/proc/ppm/policy_status` lists 10 policies. Enabled: PTPOD, UT, FORCE_LIMIT, PWR_THRO, THERMAL, DLPT, HARD_USER_LIMIT and USER_LIMIT. Disabled: LCM_OFF and SYS_BOOST.
- `retro_min_cpu_freq` is not a policy of its own. It sits in the policy directory, probably as part of the user-limit code.
- The kernel's frequency tables (`dump_cluster_N_dvfs_table`) confirm the index numbers: index 0 is the highest frequency and 15 the lowest. Cluster 0 index 6 is 1350000, cluster 1 index 10 is 1335000 and index 6 is 1740000, cluster 2 index 11 is 1370000 and index 0 is 2600000.
- The `userlimit_*` nodes change several times a second, so they look like live frequency requests, not stored limits. `scaling_min_freq` and `scaling_max_freq` did not change in an 8 s sample, and the actual frequency never went below the floors.
- Priorities: UT, FORCE_LIMIT and PTPOD are 0, THERMAL, DLPT and PWR_THRO are 1, and USER_LIMIT and HARD_USER_LIMIT are 64.

### 14. The hard user limit can cap below the floor, in Standard mode only

`/proc/ppm/policy/hard_userlimit_max_cpu_freq` takes `<cluster> <kHz>` (clusters 0, 1 and 2 are policy0, 4 and 7). The kernel rounds the value to a frequency index. `<cluster> -1` removes the limit. `scaling_max_freq`, `scaling_cur_freq` and `cpuinfo_cur_freq` do not change, so the effect shows only in real speed. *Measured.*

Standard mode, cluster 0, a pure-compute loop pinned to CPU 0 for 3 s (policy0 floor 1350000):

| Hard cap | Iterations | Share of uncapped |
|---|---|---|
| none | 265k to 341k (4 runs) | 100% |
| 1350000 | 221k | about 70% |
| 1000000 | 162k, 163k | about 53% |
| 500000 | 81.6k, 81.6k | about 27% (500000/2000000) |

The speed scales with the cap, below the floor. The limit held for 15 s and across a screen-off cycle (quirk 12).

In Performance and High modes the cap does nothing while the UT policy is enabled. Later tests showed that disabling UT makes the cap work in both modes (see [hard limit lock tests](rp4pro-hard-limit-lock-tests.md)):

| Mode | Cluster | Iterations with no cap, 1000000 and lowest cap |
|---|---|---|
| Performance | 0 | 297k, 298k, 297k |
| Performance | 1 | 1.51M, 1.51M, 1.50M |
| High | 0 | 342k, 339k, 344k |
| High | 1 | 1.57M, 1.58M, 1.54M |

`ut_fix_freq_idx` pins the clusters in those modes (quirk 10), and the UT policy has priority 0, above the user limit. That reason is inferred. Cluster 2 could not be tested: `taskset` returned `Invalid argument` for CPU 7 in both modes, so there is no result for it. The heat and long-session behaviour of the hard limit were not tested.

### 15. A raw `scaling_max_freq` below a higher mode's floor is raised and stays raised

Tested on 2026-12-15 as root. In Standard mode policy4's `scaling_max_freq` was written to 1500000, above the Standard floor (1335000) and below the High floor (1740000). It read back 1500000. After the quick tile switched to High it read 1740000 within 12 s. After switching back to Standard, where the floor is 1335000 again, it still read 1740000. *Measured.*

- With the raw maxes at stock (2000000, 2600000, 2600000), switching Standard, Performance, High and Standard changed nothing. The raise happens only to a max that sits below the new floor.
- It was first seen as policy4 1740000 and policy7 2600000 after a Stock apply. Those values are the Performance and High floors. Something other than the app had written lower raw maxes earlier. The app routes `scaling_max_freq` to the hard limit and never writes the raw node (checked by logging a Small and a Medium apply).
- policy0 also read 1725000 (Small's value) after Stock. What wrote it is not known.
- Whether a raised raw max limits the CPU is not measured. The `Final limit` readout alternated between no limit and a low cap while it was stale, unexplained.
- The fork now sets the raw `scaling_max_freq` to the hardware maximum whenever it applies a maximum (Stock or a profile), best effort, so a stale value cannot survive. See [hard limit backend](rp4pro-cpu-hard-limit-backend.md).

### 16. Reading a broken thermal sensor, or sleeping, can leave the CPU maximums stuck low

Tested on 2026-12-16 as root in Standard mode, with a kernel trace of the `cpu_frequency_limits` event. *Measured, except where noted.*

**Do not read `temp` on these zones:** `tzimgs0`, `tzimgs1`, `tzimgs3` to `tzimgs12`, `mtktspa` and `mtktscharger`. All 14 return -127000. Reading their `type` is safe. Zone numbers are in [device facts](rp4pro-device-facts.md#thermal-zones).

1. Each read of one of those zones drops Retroid's CPU floor for a moment. Every zone was read alone, twice: the 14 gave 28 dips, the other 9 zones gave none. Why the kernel does this is not known.
2. While the floor is down, `scaling_max_freq` follows the temporary cap in force. That is FPSGO's on CPU 0-6 during a game, and 659000 from `core_ctl` on CPU 7 when it is parked.
3. When the floor returns, a maximum below it is raised to the floor and stays there, as in quirk 15. All three clusters can end at 1350000, 1335000 and 1370000, which leaves the CPU no room to scale up.

| Action | Maximums stuck? |
|---|---|
| ClusterTune Performance HUD opened over a game | Yes, within 2 s, all three clusters. They stayed stuck after it closed |
| Screen off, then on | Yes, policy7 at 1370000, 2 of 2 times. Screen off drops the floor (quirk 12) |
| A script that read every thermal zone | Yes |
| 31 mode switches, 42 profile applies, about 100 mixed switches | No |
| 40 minutes in a still game scene | No |

- **Effect:** in Super Mario Bros. Wonder, with FPSGO's headroom raised and CPU 4-6 kept awake, the scene ran at 33 to 37 FPS with the maximums stuck and 54 to 58 FPS without. Stock settings gave about 30 FPS either way.
- **Cause in the app:** the telemetry behind the HUD and Auto Tune read every thermal zone on each sample. Auto Tune was not tested separately.
- **Hard to see:** PPM reports no limit, the app showed full speed because it reads the hard limit, and `stat` shows no write because the kernel changes the value.
- **Fix:** the host skips these zones (`HostTelemetryParsers.isUnsafeThermalZone`). It also puts stuck maximums back (`MediatekPpmFilesystem.repairRawMaximums`) when app detection connects, and 6 s and 20 s after the screen turns on. Checked on the device with beta `0.1.0-983ea37`, over the Wonder title screen: with the HUD open for over a minute there were no floor dips and the maximums stayed full. A bad zone was then read by hand to stick policy7 at 1370000. It stayed stuck for 10 s, and the app restored it after the next sleep and wake.
- **Not covered:** another app or script that reads these zones while a game runs. Applying Stock or any profile repairs it.

## What each quirk means for the fork

- Never read every thermal zone in a loop, in the app or in a test script (quirk 16). Check the raw `scaling_max_freq` values before trusting a CPU or GPU test.

- The Large bundled profile (policy0 1250000) cannot apply in Standard mode through `scaling_max_freq`. Standard's floors set a lower bound for every such cap: 1350000, 1335000 and 1370000.
- Any profile can lose a CPU cap on a mode switch. Reapplying after a switch restores it, except where the floor is the maximum (quirk 8).
- Writing the floor node is futile (quirks 5 and 6). The hard user limit (quirk 14) is the only lever found. It works in Standard mode only, so a fix built on it would not help in Performance or High.
- A hard-limit path would need its own readback, since sysfs does not show it, and it would have to be cleared on Stock and after a crash. None has been built.

## Not yet known

- Whether the UT pin can be overridden in Performance and High.
- The hard limit on cluster 2, and over long or hot sessions.
- Why floors stay down after an apply in Performance and High but not in Standard.
- Whether the slow 14 s writes come from the Game Assistant.
- Whether the screen-off release (quirk 12) also happens in Performance and High.
- Whether any of this happens in real games, or over long sessions.
- How the GPU behaves when its cap is below its floor.
- Whether other firmware versions behave the same.
