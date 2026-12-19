# Why CPU 7 parks on the RP4 Pro

Research and one small test on 2026-12-18 and 2026-12-19, on one device (kernel 4.19.191), as root
over adb. ClusterTune does not change this setting yet.

## Summary

- CPU 7 is parked (isolated) by MediaTek's `core_ctl` driver. It stays online (`online` reads 0-7),
  but `/sys/devices/system/cpu/sched_isolated` lists it and `taskset` to it fails with `Invalid argument`.
  *Measured.*
- The cause is `min_cpus 0` on cluster 2, which lets the driver isolate the core whenever it judges it
  unneeded. *Measured.*
- Writing `1` to `/sys/devices/system/cpu/cpu7/core_ctl/min_cpus` kept CPU 7 awake in the test.
  Restore with `0`. *Measured, idle only.*

## Readings (root, Tuned profile active)

| Node under `cpuN/core_ctl/` | CPU 0-3 | CPU 4-6 | CPU 7 |
|---|---|---|---|
| `enable` | 1 | 1 | 1 |
| `min_cpus` | 4 | 3 (Tuned; stock is 2) | 0 |
| `max_cpus` | 4 | 3 | 1 |
| `btask_up_thresh` | 19 | 60 | 2147483647 |
| `btask_down_thresh` | 2147483647 | 19 | 60 |
| `cpu_tj_btask_thresh` | 2147483647 | 2147483647 | 70 |
| `cpu_tj_degree` | 2147483647 | 2147483647 | 65000 |
| `offline_throttle_ms` | 100 | 100 | 100 |
| `core_ctl_boost` | 0 | 0 | 0 |

The `core_ctl` nodes are root-only (mode 0600), except those the PowerHAL init file hands to `system`.

What does not park it:

- PPM: `dump_policy_list` gives cluster 2 a core range of `(1)(1)` in every policy.
  `forcelimit_cpu_core` and `ut_fix_core_num` read -1 for all clusters.
- The PowerHAL: `/vendor/etc/powercontable.xml` has no command for `min_cpus` or `max_cpus`. It can set
  CPU 0's and CPU 4's `btask_up_thresh`, the `offline_throttle_ms` of CPUs 4 and 7, and CPU 7's
  `cpu_tj_degree` and `cpu_tj_btask_thresh`.
- Per-app rules: `/vendor/etc/power_app_cfg.xml` isolates CPU 7 (`PERF_RES_SCHED_ISOLATION_CPU` 128,
  or 160 for CPUs 5 and 7) only for MediaTek's stock list of camera and shopping apps. It lists no
  emulator.

## How the driver decides (from source)

From MediaTek's `core_ctl.c` in
[kernel_device_modules-5.15](https://nest-open-source.googlesource.com/manifest_repos/kernel_device_modules-5.15/+/caa2bfab64e7d490f85a238183a273f5e2fe4ec7/drivers/misc/mediatek/sched/core_ctl/core_ctl.c).
That is a newer kernel than this device's 4.19, and some node names differ, so this is *inferred*. Its
default `min_cpus` of `{4, 2, 0}` matches this device's stock values.

- The cluster keeps `min(max(min_cpus, need), max_cpus)` cores active. With `min_cpus 0`, CPU 7 is
  isolated whenever `need` is 0.
- CPU 7 is needed when the heaviest task on CPUs 4-6 goes over that cluster's up threshold (60% of
  capacity here). Once CPU 7 is hotter than `cpu_tj_degree` (65000, read as 65 C), the bar rises to
  `cpu_tj_btask_thresh` (70%).
- Isolating a core waits `offline_throttle_ms`. Waking one is immediate.
- `enable 0` or `core_ctl_boost 1` force `need` to `max_cpus`. Boost on CPU 0 applies to every cluster,
  so it is broader than needed.

## Test: `min_cpus` 1 on CPU 7

Idle device, Standard mode, original value recorded and restored by an exit trap.

| | `min_cpus` 0 (stock) | `min_cpus` 1 |
|---|---|---|
| `sched_isolated`, once a second | empty 2 s, then `7` in 8 of 10 samples | empty in 20 of 20 |
| `taskset 80` (pin to CPU 7) | `Invalid argument` | 5 of 5 succeeded |
| `global_state` | | Isolated 0, Active 1, Need 1 |

- The write read back as 1 and held for the 25 s window. The restore read back 0.
- Not covered: whether it holds through sleep, app switches and mode changes; heat, battery and FPS
  under a game.
- If it is adopted, it fits as a fourth setting in `HostMediatekTuning.kt` next to the CPU 4-6
  "awake cores" one (`docs/rp4pro-standard-mode-tuning.md`), with Stock writing back 0. Leave the
  `cpu_tj_*` nodes alone: they are part of thermal management.
