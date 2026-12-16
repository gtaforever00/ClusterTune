# RP4 Pro GPU governor investigation

Why the Retroid Pocket 4 Pro's GPU stays at its floor clock under a heavy game, and what did
and did not change it. Tested on 2026-12-16 on one device (Android 13, kernel 4.19.191,
MediaTek MT8797Z, Mali-G77 MC9) as root through PServer, from the adb shell user. Related:
`docs/rp4pro-device-facts.md` (GPU table, nodes), `docs/rp4pro-gpu-mode-tests.md` (caps and
floors across modes).

## Summary

- Measured: in Standard mode the GPU sat at 350 MHz (level 32) while 60-90% busy in Mario Kart 8.
  It rose only in brief spikes, usually when load reached about 90%.
- Measured: Retroid's quick tile changes only the GPU floor (`gpu_cust_boost_freq`). In
  Performance mode (floor 512 MHz) clocks were higher under load and the frame rate rose, but the
  clock still rarely went above the floor.
- Measured: none of the seven GED tunables tried (see below) moved the clock.
- Measured: a load that saturates the GPU (3DMark Steel Nomad Light) reached 836 MHz in Standard
  mode, so the governor does scale. It just does not scale for a game at 60-90% load.
- Hypothesis, not proven: GED's frame-based policy sizes the clock from the GPU time it measures
  per frame, and for Eden that measurement is small, so it requests the floor.

## Test setup

- Eden `v0.2.1` (`dev.eden.eden_emulator`) running Mario Kart 8 Deluxe in a race, about 10-24 FPS
  on screen. The `relWithDebInfo` build crashed on this game, see "Crashes".
- Standard mode unless noted. The mode was changed only with the quick tile, because
  `settings put system performance_mode` does not apply the floors.
- Root reads and writes went through `PServerBinder` (`transact` code 0, last string `"1"` for
  first-line output). Multi-line output was joined into one line with a small `sh` script.
- Samples every 0.5-1.5 s: `current_freqency`, `gpu_utilization`, `ged_kpi`.
- Before every write the original value was read, and each node was restored and read back after.

## Findings

### Clock behavior

| Case | Result |
|---|---|
| Standard, Mario Kart 8, 77 samples at 30% busy or more | 350 MHz in 68; 370-685 MHz in 9. |
| Standard, 14 samples at 60% busy or more (second run) | 350 MHz in all 14. |
| Performance, 59 samples at 60% busy or more | 512 MHz in 45; 532-815 MHz in 14. |
| Standard, 3DMark Steel Nomad Light | 836 MHz in 31 of 64 samples, 350 MHz in 29 (load phases). Score 509, 3.77 FPS. |

- Spikes above the floor lasted a few seconds and fell back. They did not hold.
- On-screen FPS rose from about 11-13 (Standard) to about 19-24 (Performance). The two readings
  were on different parts of the course and shaders were still building, so treat the gain as rough.
- Performance mode also left the GPU 65-90% busy, so it is not enough on its own.

### What the quick tile changes

Every tunable read below was identical in Standard and Performance mode, except one:

| Node | Standard | Performance |
|---|---|---|
| `gpu_cust_boost_freq` (floor) | 350000 | 512000 |

The mode does not change the governor. It moves the floor.

### GED state (read-only)

GED (MediaTek's GPU frequency driver) exposes these under `/sys/kernel/ged/hal/` and
`/sys/module/ged/parameters/`. Values were read in Standard mode with the game running.

| Node | Value |
|---|---|
| `dvfs_margin_value` | 130 |
| `loading_base_dvfs_step` | 4 |
| `timer_base_dvfs_margin` | 30 |
| `dvfs_loading_mode` | 0 |
| `gpu_boost_level` | -1 |
| `g_fb_dvfs_threshold` | 80 |
| `gx_fb_dvfs_margin` | 100 |
| `gx_game_mode` | 0 |
| `gx_boost_on` | 0 |
| `boost_gpu_enable` | 0 |
| `enable_gpu_boost` | 1 |
| `ged_smart_boost` | 0 |
| `gpu_dvfs_enable` | 1 |
| `gpu_bottom_freq` | 350000 |
| `gpu_cust_upbound_freq` | 836000 |
| `gx_top_app_pid` | PID of Eden, so GED tracks the game as the top app. |

Battery temperature stayed about 34 C during the tests. I did not check
`/proc/gpufreq/gpufreq_limit_table` in this investigation (the earlier mode tests in
`docs/rp4pro-gpu-mode-tests.md` found no thermal, battery or PBM limit set).

### `ged_kpi` readings

`/sys/kernel/ged/hal/ged_kpi` returns one comma-separated line. The field meanings below are
inferred from the values, not documented:

`<fps>,<frame time ns>,<gpu time ns>,0,<?>,0,<requested MHz>`

- In Standard mode GED measured about 6-10 ms of GPU time per frame against frames 24-88 ms
  apart, and requested 350-450 MHz, at the same time `gpu_utilization` read 70-80% busy.
- In Performance mode GPU time per frame fell to about 4.4 ms (roughly in proportion to the
  higher clock), frames were still 50-75 ms apart, and the request equalled the 512 MHz floor.
- In one later run GED reported 27-44 ms of GPU time per frame (the scene had changed) and still
  requested 350 MHz.
- GED's FPS (about 40) did not match Eden's on-screen FPS (12-24) in the same period.

### Tunables written (all restored)

Each was written as root, held under load for 18-24 samples, then restored. Retroid did not
rewrite any value during a run.

| Node | Original | Written | Effect on the clock |
|---|---|---|---|
| `gx_fb_dvfs_margin` | 100 | 150, 300 | None. |
| `g_fb_dvfs_threshold` | 80 | 40, 10 | None. |
| `gx_game_mode` | 0 | 1 | None. |
| `dvfs_margin_value` | 130 | 200, 400 | None. The node reads back 199 for both: 199 is its maximum. |
| `boost_gpu_enable` | 0 | 1 | None. |
| `gx_boost_on` | 0 | 1 | None. |
| `gpu_boost_level` | -1 | 20 | None. |

Only these values were tried. Brief spikes above 350 MHz (about 390-815 MHz) appeared in every run,
including the baseline, so they are not an effect of any write.

### Side effect: `gx_fb_dvfs_margin` drifted

After restoring `gx_fb_dvfs_margin` to 100 and verifying it, a later check found it at 158. It
held at 158 over six reads. I did not write 158. Writing 100 again held for 24 s. A likely cause is
GED recalculating it when `gx_game_mode` was toggled, but this was not tested. If a tunable is
written in future, re-read every related node afterwards, not just the one written.

### Crashes

- The `relWithDebInfo` Eden build crashed four times on Mario Kart 8 while loading, at 01:54,
  01:56, 01:58 and 02:04, in Standard and in Performance mode. All were a null-pointer SIGSEGV
  on the "GPU" thread during shader building: three inside `libGLES_mali.so`, called from
  Eden's `Vulkan::Scheduler`, one inside `libyuzu-android.so`.
- Resetting the game's per-game settings did not change that.
- The Performance-mode crash happened with the GPU at 512 MHz and under 1% busy, so a slow
  clock does not explain these crashes. Regular Eden `v0.2.1` did not crash on the same game.
- No GPU limit was involved in any crash. Treat the cause as an Eden or Mali driver bug.

## What this means for ClusterTune

- The cap (`custom_upbound_gpu_freq`) only limits the top end, so it cannot make this GPU clock
  faster.
- The floor (`custom_boost_gpu_freq`) is reset by Retroid within about a second, so a single write
  does not hold (`docs/rp4pro-gpu-mode-tests.md`).
- The quick tile's mode is the only lever found that raises the clock. It works by raising the
  floor, and it also changes CPU floors (`docs/rp4pro-cpu-mode-quirks.md`).

## Not tested

- Whether the `gx_fb_dvfs_margin` drift came from the `gx_game_mode` write.
- Other values for each tunable. Only the ones in the table were tried.
- High Performance mode (836 MHz floor) in a game.
- Games other than Mario Kart 8, and emulators other than Eden. The frame-time measurement may
  be specific to how Eden submits and presents frames.
- The meaning of the `ged_kpi` fields and of the three `gpu_utilization` numbers. The first
  `gpu_utilization` number tracked the busy percentage and the third looked like idle (together 100).
- Reading `/proc/gpufreq/gpufreq_var_dump` while racing.
- Anything involving writes to the frequency nodes themselves, which were deliberately left alone.
