# Retroid Pocket 4 Pro: hard user limit lock and UT policy tests

Tests on 2026-12-15 on one device (Android 13, kernel 4.19.191, MediaTek MT8797Z), as root through PServer from the adb shell. They follow up on [the CPU mode quirks](rp4pro-cpu-mode-quirks.md), which found that the hard user limit works only in Standard mode. Every test restored the original values afterwards. Cluster 0 (CPU 0, policy0) was benchmarked in tests 1 to 4. Clusters 1 and 2 are in test 6.

## Summary

- Disabling the PPM policy `UT` lets the hard user limit work in Performance and High modes. With UT enabled, the same limit has no effect. *Measured.*
- Writing the same value to `hard_userlimit_min_cpu_freq` and `hard_userlimit_max_cpu_freq` locks a cluster at that frequency, below Retroid's floor. *Measured in Standard, Performance and High.*
- `Final limit` in `/proc/ppm/dump_policy_list` reads the limit back after all policies are combined. `scaling_min_freq` and `scaling_max_freq` do not show it. *Measured.*
- Disabling `USER_LIMIT` or `HARD_USER_LIMIT` does not lift Retroid's CPU floor. The floor is applied outside the PPM policy limits. *Measured.*

## How the nodes behave

- `hard_userlimit_min_cpu_freq` and `hard_userlimit_max_cpu_freq` share one state. A write to either file shows in both, as `<cluster>: min_freq_idx = N, max_freq_idx = M`.
- A write is `<cluster> <kHz>`. The kernel rounds it to a frequency index (cluster 0: 1000000 is index 9, 500000 is 15, 2000000 is 0). `<cluster> -1` clears the limit.
- Writing only the max sets the max index. Writing only a minimum of 2000000 gave `Final limit (0)(0)` and full speed.
- `/proc/ppm/policy_status` takes `<idx> <1/0>`. Indexes: 0 PTPOD, 1 UT, 2 FORCE_LIMIT, 3 PWR_THRO, 4 THERMAL, 5 DLPT, 6 HARD_USER_LIMIT, 7 USER_LIMIT, 8 LCM_OFF, 9 SYS_BOOST. The index order in `dump_policy_list` is different, so use the names in `policy_status`.

## Readback

`/proc/ppm/dump_policy_list` starts with `Final limit:`, then one line per cluster, `cluster N: (a)(b)(c)(d)`. `a` and `b` are the minimum and maximum frequency indexes (15 is the lowest frequency, 0 the highest). `c` and `d` are core counts.

| State (cluster 0) | `Final limit` |
|---|---|
| No limit | `(15)(0)(4)(4)` |
| Max 1000000 only | `(15)(9)(4)(4)` |
| Min and max 1000000 | `(9)(9)(4)(4)` |
| Min and max 500000 | `(15)(15)(4)(4)` |
| Min 2000000 only | `(0)(0)(4)(4)` |
| UT pin active in Performance (`ut_fix_freq_idx` 2) | `(2)(2)(4)(4)` |
| UT pin active in High (`ut_fix_freq_idx` 0) | `(0)(0)(4)(4)` |

Two oddities. The no-limit line sometimes read `(15)(11)(4)(4)` while the device was awake, probably another policy limiting briefly. And `Final limit` never shows Retroid's floor: its minimum stays 15 while the floor is up.

## Test 1: which policy owns the floor

With the screen on in Standard mode and the floor at 1350000, 1335000 and 1370000, each policy was disabled for about 4 s while `scaling_min_freq` and `retro_min_cpu_freq` were sampled every 0.25 s.

| Policy disabled | Floor |
|---|---|
| USER_LIMIT | unchanged for 16 samples |
| HARD_USER_LIMIT | unchanged for 16 samples |

`dump_policy_list` shows a minimum of 15 for every policy while the floor is up, so the floor is not one of the PPM policy limits. *Measured.* The mechanism is not known.

## Test 2: min and max lock, Standard mode

A spin loop pinned to CPU 0 for 3 s, floor 1350000 on cluster 0.

| Limit | Iterations |
|---|---|
| none | 319k, 276k, 297k |
| max 1000000 | 152k, 171k |
| min and max 1000000 | 171k, 167k |
| min and max 500000 | 85k |

The min and max lock runs at about 55 to 60% of uncapped speed, in line with the max-only limit. The first run was invalid for the floor question because the screen slept part way, which releases the floor (quirk 12). The second run woke the screen and waited 6 s before each loop. `scaling_min_freq` still flipped between 1350000 and 500000 from run to run with the screen on, so Retroid's floor is less steady than quirk 5 suggests.

## Test 3: UT policy in Performance and High modes

Hard limit on cluster 0, with the UT policy enabled and then disabled. Performance mode pins clusters with `ut_fix_freq_idx` 2, 1, 0. High mode pins 0, 0, 0.

| Mode | UT | No limit | Limit 1000000 |
|---|---|---|---|
| Performance | enabled | 291k | 292k |
| Performance | disabled | 320k | 169k, 168k |
| High | enabled | 343k | 337k |
| High | disabled | 298k | 169k, 170k |

With UT disabled, `Final limit` read `(9)(9)` in both modes and `scaling_min_freq` stayed at 1350000, so the lock works under the floor. Temperatures stayed under 40 C throughout. `ut_fix_freq_idx` kept its pin values while UT was disabled, so only the policy was off.

## Test 4: does UT stay off

In High mode, UT disabled and the limit set to 1000000 for 30 s, sampled every 2 s: UT stayed disabled and `Final limit` stayed `(9)(9)` in every sample. Retroid did not re-enable it in that time. *Measured, one run, screen on, no game running.*

## Test 5: UT stays off through mode changes and game launches

A root script disabled UT, set a hard limit of 1000000 (min and max) on all three clusters, and logged every change twice a second. The limit readback was `(9)(9)`, `(13)(13)` and `(14)(14)` for clusters 0, 1 and 2. Modes were changed with the quick tile. The first attempt was invalid: the device had relocked, the tile taps missed and the mode never changed. The runs below unlock first.

| Event | UT | Hard limit and `Final limit` | `ut_fix_freq_idx` | `retro_min_cpu_freq` |
|---|---|---|---|---|
| Standard to Performance | stayed disabled | unchanged | stayed -1,-1,-1 | 6 10 11 to 6 6 0 |
| Performance to High | stayed disabled | unchanged | stayed -1,-1,-1 | 6 6 0 |
| High to Standard | stayed disabled | unchanged | stayed -1,-1,-1 | 6 6 0 to 6 10 11 |
| DuckStation and Dolphin opened (menus only) | stayed disabled | unchanged | -1 | 6 10 11 |
| `com.cotl.port` (a native game, at its menu) opened, then the same three mode changes with the game in front | stayed disabled | unchanged | -1 | as above |

- With UT disabled, Retroid's mode change did not write the pin: `ut_fix_freq_idx` stayed -1 in Performance and High. Earlier, with UT enabled, it read 2,1,0 and 0,0,0. Why is not known: the write may be skipped or ignored while the policy is disabled.
- Retroid still changed the floors (`retro_min_cpu_freq`) on each mode change, and the limit held anyway.
- The valid monitor runs were about 3 minutes (mode changes and emulator menus) and 2.5 minutes (the game and mode changes). Temperature stayed under 38 C. The game was at a menu, so this was a light load. PPSSPP did not open (the tile dialog was still in front), so it is not covered.

## Test 6: cluster 2 (CPU 7) and why it could not be pinned

- **Cause:** `/sys/devices/system/cpu/sched_isolated` shows CPUs 6 and 7 isolated by the scheduler most of the time (for example `[6-7]`, sometimes `[6]`). An isolated CPU rejects `taskset` with `Invalid argument`. They are de-isolated when there is load. `isolated` stayed empty and `online` stayed 0-7. This is why earlier tests could not pin CPU 7 and why `taskset 40` (CPU 6) failed.
- **Method used:** six background loops pinned to CPUs 0-5 (mask `3f`), then retry pinning the measured loop to CPU 7 (mask `80`) until it succeeds.
- **Performance and High modes, UT disabled, limit 1000000 on cluster 2, floor 2600000:**

| Mode | No limit | Max only | Min and max |
|---|---|---|---|
| Performance | 1.56M, 1.59M | 582k | 586k, 585k |
| High | 1.56M, 1.60M | 586k | 584k, 584k |

`Final limit` read `(14)(14)` for min and max. The cap works below the 2600000 floor in both modes, so cluster 2 behaves like cluster 0.
- **Standard mode, cluster 2:** 1.57M uncapped, 589k with max only and 584k to 586k with min and max. `scaling_min_freq` read 659000 during that run (the floor was released), so it does not show cluster 2 under an active floor in Standard mode.
- **Cluster 1 (CPU 4), Standard mode:** 1.2M to 1.4M uncapped, 565k with max only and 556k to 558k with min and max (`Final limit` `(13)(13)`).
- **Odd readback:** `Final limit` read straight after a loop sometimes shows a lower maximum than what was set or applied (for example `(15)(5)` or `(15)(14)` with no limit set). Another policy, likely the power budget one (DLPT), limits briefly under load. A readback check should compare against the limit we set and not require an exact match when no limit is set.

## Restore

- Clear the limit with `0 -1` written to both hard limit files, and write `1 1` to `policy_status` to re-enable UT. All runs ended through an exit trap.
- At the end of the session: Standard mode, all eight originally enabled policies enabled, hard limit -1, `ut_fix_freq_idx` -1, floor 6 10 11.

## Not tested

- Heavy, long or hot sessions, and real gameplay beyond a menu. Test 5 ran about 3 minutes with light load.
- Whether Retroid or the firmware re-enables UT at other times, for example after a reboot, a sleep and wake cycle, or while a game runs for a long time.
- Cluster 2 below an active Standard-mode floor.
- What UT does apart from the performance-mode pin, and whether disabling it affects anything else.
- The screen-off release (quirk 12) in Performance and High modes.
- One device and one firmware version.
