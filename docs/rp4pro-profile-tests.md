# Retroid Pocket 4 Pro profile and performance-mode tests

Tests of the fork on the device on 2026-12-15, through the installed debug app and its root PServer host. Load was 8 CPU loops plus an EGL draw loop, with an 85 C cutoff. Every run restored Stock afterwards.

## Summary

- **Profiles hold in Standard mode.** The three bundled CPU profiles and a custom GPU cap (705 MHz) held under load. No CPU ran above its max and no GPU sample was above its cap.
- **Performance modes can override a cap.** Retroid's quick tile (Standard, Performance, High Performance) sets per-cluster CPU floors. When a floor is above a profile's cap, the cap is lost or cannot be applied.
- **The GPU cap survived every mode.** Retroid's modes only change the GPU floor.

## Why the CPU minimums were raised

The raised `scaling_min_freq` values are not hardware limits. The hardware ranges are policy0 500000-2000000, policy4 437000-2600000 and policy7 659000-2600000 kHz. Retroid's performance mode sets the floors through the MediaTek PPM node `/proc/ppm/policy/retro_min_cpu_freq`. Its `pservice` domain writes that node, about every 10 to 15 s in the audit log.

| Mode | `retro_min_cpu_freq` | CPU mins (kHz) | GPU floor index | `ut_fix_freq_idx` |
|---|---|---|---|---|
| Standard (0) | 6,10,11 | 1350000, 1335000, 1370000 | 32 (none) | not pinned |
| Performance (1) | 6,6,0 | 1350000, 1740000, 2600000 | 24 (512 MHz) | 2,1,0, pinned |
| High Performance (2) | 6,6,0 | 1350000, 1740000, 2600000 | 0 (836 MHz) | 0,0,0, pinned |

- Setting `performance_mode` with `settings` alone does not apply floors. Changing it through the quick tile does.
- With `performance_mode=0` set only through `settings`, the mins read the hardware values and `retro_min_cpu_freq` read 15,15,15.
- Pinned CPUs sit at their top allowed frequency even when idle. The device reached 82 C at idle in Performance mode.
- The first CPU write that failed in the [limit test](rp4pro-limit-test.md) is probably this: a cap below the floor.

## Results

All with the host launched from the installed app. A cap that the kernel clamps is reported by the host as `verification failed`.

| Mode | Profile or action | Result |
|---|---|---|
| Standard | Stock under load, 38 samples | At stock. GPU 836 MHz, 136 draws/s. |
| Standard | GPU 705 MHz with policy4 1537000, 43 samples | Held. GPU peaked at 705 MHz, about 118 draws/s. |
| Standard | Small, 46 samples | Held. |
| Standard | Medium, 27 to 43 samples, three runs | Held. |
| Standard | Large (policy0 1250000) | Not applied: `expected=1250000 actual=1350000 minimum=1350000`. The kernel raises a max written below the min. |
| Standard | Stock | Restored maxes 2000000, 2600000, 2600000 and GPU cap 0. |
| Standard to Performance | GPU 705 MHz applied, then switch | **policy4 max rose from 1537000 to 1740000.** GPU cap stayed. GPU floor became index 24. |
| Performance | Re-apply, 60 s idle, 237 samples | Held. CPUs ran exactly at their caps. Floors did not return. |
| Performance | Medium and GPU 705 MHz under load | Held, but the runs stopped at 85 C after 4 to 8 samples. |
| Performance to High | Medium applied, then switch | **policy7 max rose from 1938000 to 2600000.** policy0 and policy4 held. |
| High | Re-apply Medium, 129 samples | **policy7 stayed at 2600000.** Maxes read 1525000, 1855000, 2600000. |

## Observations

- Applying a profile in Performance or High mode lowered the floors to the hardware values. In Standard mode they stayed. The cause is not known.
- Retroid's periodic writes did not raise the floors again within 60 s of an apply in Performance mode. Floors seem to be set when the mode changes.
- The host log message for the policy7 failure was not found. The cause is read from the values: its floor equals its max, 2600000.

## Not yet verified

- Whether Retroid re-raises floors during real games or over longer sessions.
- Caps on policy0 and policy7 over long sessions.
- The GPU floor (`custom_boost_gpu_freq`) through the app. The app shows no GPU minimum slider.
- The meaning of the three `gpu_utilization` numbers.
- Why the first Stock apply once left the mins raised, which did not reproduce.

## Lowering the floor does not work in Standard mode

Upstream already lowers a minimum before it writes a cap, so that fix is not missing. On the device, in Standard mode:

- Writing `500000` to policy0 `scaling_min_freq` leaves it at `1350000`. A cap of `1250000` then reads back `1350000`.
- The floor comes from `/proc/ppm/policy/retro_min_cpu_freq`, which takes three space-separated indexes (`6 10 11` in Standard). Writing `15 15 15` is accepted and the mins drop to the hardware values.
- Within about 150 ms Retroid puts `6 10 11` back and the mins return to 1350000, 1335000 and 1370000. A write stays only until Retroid's watcher reacts, so the floor cannot be held down.
- All values were restored to what they were. The same test was not run in Performance or High mode, where floors did drop after an apply and stayed down for 60 s.

A host fix that writes this node would fight Retroid's own service, so it was not implemented. In Standard mode a cap must be at or above the floor (policy0 1350000, policy4 1335000, policy7 1370000). The bundled Large profile (policy0 1250000) is below it and cannot apply.

## Device state afterwards

Stock applied, `performance_mode=2` (as found), mins 500000, 437000, 659000, maxes 2000000, 2600000, 2600000, GPU cap and floor 0, and `stay_on_while_plugged_in` back to 0. A custom GPU705 profile remains in the app.

## See also

- [CPU mode quirks report](rp4pro-cpu-mode-quirks.md)
- [Limit test](rp4pro-limit-test.md)
- [Device probe](rp4pro-probe.md)
- [PServer read results](rp4pro-pserver-read.md)
