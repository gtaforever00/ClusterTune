# RP4 Pro GPU governor investigation

Why the Retroid Pocket 4 Pro's GPU stays at its floor clock under a heavy game, and what did
and did not change it. Tested on 2026-12-16 on one device (Android 13, kernel 4.19.191,
MediaTek MT8797Z, Mali-G77 MC9) as root through PServer, from the adb shell user. Related:
`docs/rp4pro-device-facts.md` (GPU table, nodes), `docs/rp4pro-gpu-mode-tests.md` (caps and
floors across modes).

## Summary

- Measured: in Standard mode the GPU sat at 350 MHz (level 32) while 60-90% busy in Mario Kart 8.
  It rose only in brief spikes, usually when load reached about 90%.
- Measured: of the GPU settings, Retroid's quick tile changes only the floor
  (`gpu_cust_boost_freq`). It also raises CPU floors (`docs/rp4pro-cpu-mode-quirks.md`). In
  Performance mode (floor 512 MHz) clocks were higher under load and the frame rate rose, but the
  clock still rarely went above the floor.
- Measured: none of the first seven GED tunables tried (see below) moved the clock.
- Measured: raising `timer_base_dvfs_margin` from 30 to 50 does. In heavy scenes the mean clock went
  from 472 to 808 MHz with the floor still at 350 MHz. See "Follow-up".
- Measured: the best margin depends on the game. In Mario Kart 8 it is about 37. In demo races it gave 28% more FPS than stock and
  about the same FPS as 50, for 24% less modelled GPU power than 50. See "Margin sweep".
- Measured: Super Mario Sunshine (Dolphin) shows the same stuck clock at only about 50% load. There
  37 gave just 5% more FPS, and it took 60 to gain 40%. See "Second game".
- Measured: Super Mario Bros. Wonder (Eden) held 30 FPS at every margin from 20 to 60 in
  Standard mode, and about 59 FPS at every margin in Performance mode. The GPU clock is not its limit.
  The CPU clock is the likely one. See "Third game".
- Measured: a higher margin costs GPU power and energy per frame. It is a performance setting.
  Margins below 30 save power and lose FPS.
- Measured: a load that saturates the GPU (3DMark Steel Nomad Light) reached 836 MHz in Standard
  mode, so the governor does scale. It just does not scale for a game at 60-90% load.
- Likely, not proven: GED's load-based fallback is in charge for this game, and its default
  thresholds are too high to react. The earlier hypothesis, that the frame-based policy requests
  the floor, does not fit the follow-up: changing that policy's margin did nothing.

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

`/sys/kernel/ged/hal/ged_kpi` returns one comma-separated line. The field names come from
`ged_kpi_show` in the Xiaomi source (see "Driver source"). Each is an average over about a second:

`<fps>,<cpu time ns>,<gpu time ns>,<response time>,<cpu remained time>,<gpu remained time>,<gpu MHz>`

CPU time is the interval between queued frames. The last field is the clock the GPU ran at, not
the clock GED requested.

- In Standard mode GED measured about 6-10 ms of GPU time per frame against frames 24-88 ms
  apart, and ran at 350-450 MHz, at the same time `gpu_utilization` read 70-80% busy.
- In Performance mode GPU time per frame fell to about 4.4 ms (roughly in proportion to the
  higher clock), frames were still 50-75 ms apart, and the clock equalled the 512 MHz floor.
- In one later run GED reported 27-44 ms of GPU time per frame (the scene had changed) and still
  ran at 350 MHz.
- GED's FPS (about 40) did not match Eden's on-screen FPS (12-24) in the same period.

### Tunables written (all restored)

Each was written as root, held under load for 18-24 samples, then restored. Retroid did not
rewrite any value during a run.

| Node | Original | Written | Effect on the clock |
|---|---|---|---|
| `gx_fb_dvfs_margin` | 100 | 150, 300 | None. |
| `g_fb_dvfs_threshold` | 80 | 40, 10 | None. |
| `gx_game_mode` | 0 | 1 | None. |
| `dvfs_margin_value` | 130 | 200, 400 | None. The node reads back 199 for both: neither is a valid mode, so the driver keeps the mode and clamps the margin to 99. 199 is not the maximum; valid modes go up to 599. |
| `boost_gpu_enable` | 0 | 1 | None. |
| `gx_boost_on` | 0 | 1 | None. |
| `gpu_boost_level` | -1 | 20 | None. |

Only these values were tried. Brief spikes above 350 MHz (about 390-815 MHz) appeared in every run,
including the baseline, so they are not an effect of any write.

### Side effect: `gx_fb_dvfs_margin` drifted

After restoring `gx_fb_dvfs_margin` to 100 and verifying it, a later check found it at 158. It
held at 158 over six reads. I did not write 158. Writing 100 again held for 24 s. In the Xiaomi
source the frame-based policy recalculates this value itself whenever it runs, and `gx_game_mode`
is not involved, so that is the likely cause. It stayed at 100 throughout the follow-up. If a tunable is
written in future, re-read every related node afterwards, not just the one written.

### Driver source

Xiaomi's `agate-u-oss` kernel (Xiaomi 11T, Dimensity 1200) is also 4.19.191 and has the same GED
nodes: <https://github.com/MiCode/Xiaomi_Kernel_OpenSource/tree/agate-u-oss/drivers/gpu/mediatek/ged>.
Retroid's build may differ. What it shows:

- GED has two policies. The frame-based one compares GPU time per frame with a target time. The
  load-based fallback (`ged_dvfs_policy`) compares GPU load with thresholds.
- `g_fb_dvfs_threshold` picks between them. The fallback runs when the main render queue holds no
  more than that percentage of recent frames, so 101 forces the fallback. Writing 40 and 10 went the
  other way.
- `timer_base_dvfs_margin` (M) sets the fallback's thresholds: step up one level at an average load
  of `100 - M`, jump `loading_base_dvfs_step` levels at `110 - M`. At 30 that is 70% and 80%; at 50
  it is 50% and 60%.
- `timer_base_dvfs_margin` also takes mode flags in its upper bits, and reading it returns only the
  margin. The vendor's `power_app_cfg.xml` writes 788 and 35 for two apps, so it is a supported knob.
- `dvfs_margin_value` (frame-based policy): 0-100 is a fixed margin, 101-199 and up are dynamic
  modes. Avoid fixed values near 99: the target time can round to zero and is then a divisor.
- `gx_game_mode` drives CPU boost and `boost_gpu_enable` drives input boost, not this governor.

### Follow-up: what does raise the clock

Same device, game and Standard mode, floor 350 MHz, during the game's own title and demo loop.
Four settings were rotated every 6 s or so for eight cycles, so that each saw similar scenes. The
first three of 12 samples after each switch were dropped. "Heavy" means GED saw frames 30 ms or
more apart.

| `g_fb_dvfs_threshold` | `timer_base_dvfs_margin` | `dvfs_margin_value` | Heavy samples | Mean MHz | At 836 MHz | Mean GED FPS |
|---|---|---|---|---|---|---|
| 80 (original) | 30 (original) | 130 (original) | 54 | 472 | 1 | 11.6 |
| 80 | **50** | 130 | 46 | 808 | 30 | 17.7 |
| 101 | **50** | 130 | 63 | 829 | 51 | 17.7 |
| 80 | 30 | 60 | 63 | 475 | 0 | 14.0 |

- `timer_base_dvfs_margin` is the setting that matters. It held the clock up with the stock floor.
- `g_fb_dvfs_threshold` 101 alone did nothing: 350 MHz in 35 of 40 samples at about 80% load. It
  added little to the margin change in heavy scenes.
- `dvfs_margin_value` 60 made no difference in heavy scenes.
- The original setting followed a margin-50 phase in each cycle, so its 472 MHz is probably
  inflated. A separate 40-sample baseline read 350 MHz in 35.
- Treat the FPS gain as rough: scenes were not identical between phases.
- With the margin at 50 the clock often sat at 836 MHz at 50-60% load, so it costs power. It did
  drop to 350 MHz at about 20% load.
- Not explained: at a margin of 30, `gpu_utilization` often read above 80% without the jump the
  source predicts. GED may measure load over a different window.
- All three nodes were restored, and 16 GED nodes read the same as before the test.
  Nothing rewrote the values during a phase.

### Margin sweep: finding the best value

![GPU clock, frame rate, modelled power and energy per frame by margin](rp4pro-gpu-margin-sweep.svg)

Standard mode, floor 350 MHz, only `timer_base_dvfs_margin` changed. Two Mario Kart 8 loads here;
the chart also shows the Super Mario Sunshine and Super Mario Bros. Wonder tests below:

- **Demo races.** The game picks a random course for each title-screen demo, so whole runs cannot be
  compared. A script waited for each race to start and then tried all six margins inside it, 10 s
  each with the first 3 s dropped. The order was balanced so each margin had every time slot twice
  over 12 races. All 72 slices fell inside a race.
- **Parked.** Time Trial on Mario Kart Stadium, standing at the start line, in shuffled blocks of
  15 s with the first 4 s dropped. This scene repeats closely but is lighter and runs faster.

Demo races, 12 slices per margin. Brackets are 95% bootstrap intervals over races:

| Margin | Clock (MHz) | FPS | FPS vs 30 | GPU power (W, modelled) | Power vs 30 | Energy per frame (mJ) |
|---|---|---|---|---|---|---|
| 30 (stock) | 542 | 16.5 | | 0.84 | | 51 |
| 33 | 597 | 18.2 | +10% [0, 23] | 0.96 | +14% [-4, 35] | 53 |
| 35 | 613 | 17.4 | +6% [-6, 18] | 0.96 | +15% [-3, 35] | 55 |
| **37** | 688 | 21.0 | **+28%** [16, 39] | 1.19 | +41% [23, 63] | 56 |
| 40 | 732 | 18.5 | +13% [3, 22] | 1.23 | +46% [31, 67] | 66 |
| 50 | 831 | 21.7 | +32% [21, 44] | 1.56 | +86% [56, 118] | 72 |

Parked:

| Margin | Phases | Clock (MHz) | FPS | GPU power (W, modelled) | Energy per frame (mJ) |
|---|---|---|---|---|---|
| 20 | 5 | 437 | 32.2 | 0.70 | 22 |
| 25 | 2 | 592 | 38.9 | 1.05 | 27 |
| 30 (stock) | 7 | 719 | 43.2 | 1.39 | 32 |
| 32 | 4 | 745 | 43.7 | 1.47 | 34 |
| 33 | 3 | 769 | 48.3 | 1.50 | 31 |
| 34 | 3 | 799 | 45.4 | 1.70 | 37 |
| 35 | 5 | 821 | 46.9 | 1.85 | 39 |
| 36 | 4 | 820 | 45.8 | 1.77 | 39 |
| 38 | 3 | 827 | 46.8 | 1.89 | 40 |
| 40 | 5 | 835 | 46.4 | 1.87 | 40 |
| 45 | 5 | 836 | 47.1 | 1.91 | 40 |
| 50 | 5 | 836 | 47.5 | 1.90 | 40 |
| 60 | 5 | 836 | 47.4 | 1.92 | 40 |

Reading it:

- The clock rises steadily with the margin in both loads. The FPS figures for races are noisier,
  because the picture changes between slices.
- 37 beat 35 by 21% FPS [9, 35]. Against 50 it was -3% [-13, 6], with 24% less power [15, 33].
- 37 is a region, not an exact optimum. It scored above 40 at a lower clock, which is partly luck:
  going by clock alone, the gain over stock would be about 16% at 37 and 21% at 40. Treat 37-40 as
  the useful range.
- Parked, FPS levels off at about 35 and the clock reaches its maximum at about 40.
- Stock behaviour varies by scene. At 30 these races averaged 542 MHz and spent 9% of the time at
  350 MHz, while the runs above stayed at 350 MHz. Parked, stock already reached 719 MHz.

How it was measured:

- Clock is time-weighted from `opp_logs`. FPS is GED's own count from `ged_kpi`.
- Power is modelled, not measured: the `gpu_power` figure for each level in
  `/proc/gpufreq/gpufreq_opp_dump`, weighted by time at that level and multiplied by average load.
  It covers the GPU only. The device was on USB, so battery current was not usable.
- Seven parked phases were dropped because the race reached its 10:00 limit and restarted.
- The margin was restored to 30 and the 16 GED nodes read as they did at the start.

### Second game: Super Mario Sunshine

Dolphin, Standard mode, floor 350 MHz, stopped on one dialogue box so the picture never changed.
ClusterTune's overlay was on with the Stock profile. Six margins in shuffled blocks, four 14 s phases
each with the first 4 s dropped. Same metrics as above.

| Margin | Clock (MHz) | Time at 350 MHz | FPS | FPS vs 30 | GPU power (W, modelled) | Energy per frame (mJ) | Busy |
|---|---|---|---|---|---|---|---|
| 30 (stock) | 350 | 100% | 18.7 | | 0.34 | 18 | 51% |
| 37 | 374 | 69% | 19.6 | +5% | 0.38 | 20 | 52% |
| 45 | 447 | 19% | 21.1 | +13% | 0.43 | 20 | 45% |
| 50 | 509 | 2% | 21.9 | +17% | 0.54 | 25 | 47% |
| **60** | 761 | 0% | 26.2 | **+40%** | 0.84 | 32 | 37% |
| 70 | 835 | 0% | 27.4 | +46% | 1.01 | 37 | 36% |

- Stock never left 350 MHz, although the game ran at 19 FPS against its 30 FPS target.
- The margin has to suit the load. This scene keeps the GPU about half busy, so it sits below the
  step-up point of about 63% that a margin of 37 sets.
- 60 is the best trade-off here: 70 adds 5% FPS for 20% more modelled power.
- Even at 836 MHz it did not reach 30 FPS, at 36% busy, so something other than GPU clock also
  limits it.

### Third game: Super Mario Bros. Wonder

Eden (`relWithDebInfo` build), Standard mode, floor 350 MHz, stopped on one dialogue box. Seven
margins in shuffled blocks, four 14 s phases each with the first 4 s dropped. Same metrics as above.

| Margin | Clock (MHz) | Time at 350 MHz | FPS | GPU power (W, modelled) | Power vs 30 | Energy per frame (mJ) | Busy |
|---|---|---|---|---|---|---|---|
| 20 | 377 | 63% | 30.3 | 0.54 | -3% | 18 | 73% |
| 25 | 405 | 24% | 30.2 | 0.58 | +3% | 19 | 70% |
| **30 (stock)** | 427 | 2% | 29.8 | 0.56 | | 19 | 63% |
| 37 | 485 | 0% | 29.9 | 0.62 | +10% | 21 | 59% |
| 45 | 572 | 0% | 29.9 | 0.73 | +29% | 24 | 54% |
| 50 | 644 | 0% | 30.3 | 0.81 | +44% | 27 | 50% |
| 60 | 820 | 0% | 30.1 | 1.08 | +91% | 36 | 40% |

- Frames were about 33.3 ms apart, two 60 Hz refreshes, at stock. Nearly doubling the clock did not
  change the frame rate, so the GPU clock is not what holds this scene at 30.
- In Standard mode, going below stock did not save a measurable amount of power, and 60 nearly
  doubled GPU power for no gain.

#### Wonder in Performance mode

The same sweep after switching to Performance with the quick tile, with the dialogue box closed and
the player standing in the same place. Standard was measured again in this scene first (margins 30,
37 and 60, three phases each): 30.3, 30.1 and 29.9 FPS, matching the table above.

![Clock, frame rate, modelled power and energy per frame for Wonder in both modes](rp4pro-gpu-wonder-modes.svg)

| Margin | Clock (MHz) | FPS | GPU power (W, modelled) | Power vs 30 | Energy per frame (mJ) | Busy |
|---|---|---|---|---|---|---|
| 20 | 669 | 58.6 | 1.30 | -19% | 22 | 76% |
| 25 | 718 | 58.9 | 1.37 | -15% | 23 | 69% |
| **30 (stock)** | 775 | 59.1 | 1.61 | | 27 | 68% |
| 37 | 834 | 59.1 | 1.76 | +10% | 30 | 63% |
| 45 | 835 | 59.1 | 1.78 | +11% | 30 | 64% |
| 50 | 835 | 58.4 | 1.76 | +9% | 30 | 63% |
| 60 | 836 | 58.9 | 1.81 | +13% | 31 | 65% |

Minimum clocks in each mode (MHz):

| Mode | GPU floor | policy0 | policy4 | policy7 |
|---|---|---|---|---|
| Standard | 350 | 1350 | 1335 | 1370 |
| Performance | 512 | 1350 | 1740 | 2600 (its maximum) |

- The GPU clock and its floor are not the limit. Standard at margin 60 ran the GPU at 813-820 MHz and
  gave 30 FPS. Performance at margin 20 ran it at 669 MHz and gave 59.
- The CPU floors are the other known difference, so the CPU is the likely limit. In Standard, policy7
  read 1370 MHz in nearly every sample. CPU floors were not changed on their own, so this is not
  proven, and it is not known whether policy4 or policy7 matters more.
- Frame times step from about 33.3 ms to 16.7 ms, so a frame that just misses one 60 Hz refresh waits
  for the next. That would explain why FPS does not move gradually.
- About five seconds after switching back to Standard, FPS rose to 48-58 for a few seconds with the GPU
  near 800 MHz, then returned to 30. It did so once more, briefly (42 FPS), in a three-minute trace.
- In Performance mode a margin of 20 kept the frame rate within the noise for 19% less modelled GPU
  power. Margins below 20 were not tried.
- The temperature reading was about 64 C in Performance and 46 C in Standard. Modelled power covers
  the GPU only, so the extra CPU power is not counted.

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
- The quick tile's mode raises the clock by raising the floor, and it also changes CPU floors
  (`docs/rp4pro-cpu-mode-quirks.md`).
- `timer_base_dvfs_margin` raises the clock under load and leaves the floor alone. It writes no
  frequency or voltage. It is the best candidate for a ClusterTune setting, after the checks below. One
  value does not suit every game, so it should be adjustable per app: about 37 suited Mario Kart 8,
  60 suited Super Mario Sunshine, and Super Mario Bros. Wonder gained nothing above 30 (stock).
- Where the CPU is the limit, raise CPU floors instead. The margin can then go below 30 to save GPU
  power: 20 kept about 59 FPS in Wonder in Performance mode. Where the GPU is the limit, a margin
  below 30 costs FPS.
- It drops to 350 MHz in light scenes, which a raised floor cannot do, so it may use less power than
  Performance mode for similar speed. That comparison was not run.

## Not tested

- Real battery drain. It needs an unplugged run at each margin.
- Margin 37 against Retroid's Performance mode, for both FPS and power.
- Whether a raised margin holds over a long session, across app switches, mode changes and sleep, and
  what it does to temperature and battery life.
- Whether a ClusterTune GPU cap still holds with a raised margin.
- Other values for the remaining tunables. Only the ones in the tables were tried.
- High Performance mode (836 MHz floor) in a game.
- Other games, and emulators other than Eden and Dolphin.
- Sunshine and Wonder in normal play. Only still scenes were measured.
- Which CPU cluster Wonder needs, and the lowest CPU floor that keeps it at 60 FPS.
- The meaning of the three `gpu_utilization` numbers. The first
  `gpu_utilization` number tracked the busy percentage and the third looked like idle (together 100).
- Reading `/proc/gpufreq/gpufreq_var_dump` while racing.
- Anything involving writes to the frequency nodes themselves, which were deliberately left alone.
