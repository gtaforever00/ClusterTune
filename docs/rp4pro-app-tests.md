# RP4 Pro app tests, 2026-12-17

The debug build of `feat/rp4pro-support` at `5d7be15` was installed over the fork's APK with
`adb install -r`. Profiles and Auto Tune were driven through the app's ADB API (`profile.apply`,
`app.set`, `app.clear`), so the whole path ran: the app, the PServer host, the engine and the backends.
State was read as root through `PServerBinder` every 25-50 s: `scaling_*_freq`,
`hard_userlimit_max_cpu_freq`, `retro_min_cpu_freq`, the UT line of `policy_status`, `Final limit`,
the GED GPU nodes, the three tuning nodes and the driver clock (`/proc/cpufreq/MT_CPU_DVFS_*/cpufreq_freq`).
CPU temperature is `thermal_zone4`. Nothing else was written.

## Summary

- **The hard limit backend held everywhere it was tested:** sleep and wake, full load, a killed host,
  16 minutes of a real game, Auto Tune and a reboot. The driver clock never went above the caps.
- **Boot restore works** with "apply last profile on boot" on. It is off by default.
- **Auto Tune works through the backend:** it lowered CPU 4-6 to 700000 kHz, far below Retroid's floor,
  and the GPU to 593 MHz, while the game held 30 FPS. Ending it restored the profile within 5 s.
- **Tuned is harmless in Performance and High:** the three settings held, and Retroid's floors, UT pin
  and GPU floor behaved as with Stock.
- **Stock restored every original value** at the end.

## Problems found

1. **Headroom is reset on every app switch and on wake.** `bhr_opp` went from 15 to 1 within 3 s of
   pressing Home, and after a wake. It stayed 1 after returning to the game. The other two settings held.
   The app did not reapply it, so Tuned and every profile lost their main gain after the first app
   switch. Found later: MediaTek's PowerHAL resets it after every launch boost, also inside one app
   (see "Headroom reset inside an app" below). **Fixed**, see below.
2. **The tuning is lost when the host restarts.** A killed host's governor journal puts the stock values
   back when the next host starts, but the app does not reapply them, because the CPU limits (which
   survive) still match the profile. The same happens after an app update. With Tuned, whose limits equal
   Stock's, the app then reports Tuned while the device runs Stock. **Fixed**, see below.
3. **Auto Tune misreads Eden's frame rate.** With `surfaceflinger-latency` it measured 2.2-2.5 FPS while
   Eden's counter showed 30 FPS (Mario Wonder). ArmSX2 measured correctly. This is not specific to the
   RP4 Pro.

## Test 1: hard limit backend

All in Standard mode with **Large** (caps 1250000 / 1537000 / 1632000 kHz, hard limit indexes 7 / 8 / 9)
unless noted.

| Case | Limits | Tuning (headroom / awake cores / GPU margin) |
|---|---|---|
| Sleep 20 s and wake | Held: indexes 7/8/9, UT disabled, `Final limit` 7/8/9 (cluster 2 read 12 once, 3 s after wake) | Headroom 15 to 1 on wake, not reapplied |
| Load on all clusters (spin loops) | Driver clock 1249500 / 1536500 / 1631000, at the caps. 40 C | Held |
| Host killed (SIGTERM) | Held. A new host was up in under 2 s. `state.get` still said Large | Back to 1 / 2 / 30, not reapplied |
| App reinstall (`install -r`) with Tuned | No limits to hold | Back to 1 / 2 / 30 while the app said Tuned |
| Eden, Mario Wonder, 16 min, 20 samples | Identical in every sample; driver clock never above the caps while Retroid's floors (1350000 / 1335000 / 1370000) stayed up. 39 to 50 C | Held (no app switch) |
| Reboot, boot restore off | Came back as Stock (by design) | Stock |
| Reboot, boot restore on | Large restored by the first reading, about 10 s after `boot_completed`, screen still locked; held for 3.5 min | Awake cores and margin restored, headroom 1 |

### Auto Tune

| Game | Normal profile | Target | Result |
|---|---|---|---|
| Eden, Mario Wonder (about 30 FPS) | Large | 60 | `monitoring` / `recovery_at_base`: "Target needs the full configured envelope". Limits stayed at Large, which bounds Auto Tune. Measured 2.2-2.5 FPS (problem 3) |
| ArmSX2, Silent Hill 3 (30 FPS) | Tuned | 30 | Measured 29.8-30.0 FPS. Lowered CPU 4-6 from 2600000 to 700000 (index 14) and CPU 7 from 2529000 to 921000 (index 14), GPU from 836 to 593 MHz (`custom_upbound` 20). CPU 0-3 stayed at 2000000. Hard limit indexes, the GPU index and the app's reported limits agreed in all 24 samples over 17 min. 50 to 45 C |

`app.clear` on ArmSX2 put the hard limits back to -1, UT enabled, GPU cap 0 and the tuning at 15 / 3 / 37
(Tuned) within 5 s.

## Test 2: Tuned in Retroid's modes

**Tuned** applied through the app (after the switch to Eden, so headroom was 15), Eden running Mario
Wonder, mode changed with the quick tile. 51 samples, 21:47-22:09.

| Mode | Samples | Floors (kHz) | UT | `Final limit` max index | GPU floor | Tuning | Driver clock avg (CPU 0-3 / 4-6 / 7) | GPU avg | CPU temp avg (max) |
|---|---|---|---|---|---|---|---|---|---|
| Standard | 16 | 1350000 / 1335000 / 1370000 | enabled | 0 / 0 / 0 | 32 (none) | 15 / 3 / 37 | 1703906 / 2066844 / 2523094 | 698 MHz | 60 C (72) |
| Performance | 20 | 1350000 / 1740000 / 2600000 | enabled | 2 / 1 / 0 | 24 | 15 / 3 / 37 | 1737750 / 2510700 / 2600000 | 803 MHz | 75 C (79) |
| High | 14 | 1350000 / 1740000 / 2600000 | enabled | 0 / 0 / 0 | 0 | 15 / 3 / 37 | 1999000 / 2600000 / 2600000 | 836 MHz | 78 C (82; 86 between samples) |

- Tuned sets no hard limit, so UT stays enabled and Retroid's floors and pins work as with Stock.
- Retroid wrote nothing to the three tuning nodes in any mode. Opening the quick settings panel to
  change the mode did not reset headroom.
- **Stock** at the end: hard limits -1, UT enabled, `Final limit` 0 / 0 / 0, GPU cap 0 and floor 32,
  tuning 1 / 2 / 30, Standard floors.

## Fix for problems 1 and 2

The host's governor journal now also records whether the last profile asked for the tuning (Stock
clears it). The existing repair call (`REPAIR_CPU_MAXIMUMS`) also writes any tuning node that is off
its tuned value while that flag is set. The app makes the call when app detection connects (so after a
host restart or an app update), 6 s and 20 s after wake, and 5 s after the focused app changes.

Checked on the device at 22:18-22:22 with Tuned, reading the three nodes as root:

| Case | 3 s after | 9-10 s after |
|---|---|---|
| Home pressed | headroom 1 | 15 / 3 / 37 |
| Back to the game | headroom 1 | 15 / 3 / 37 |
| Wake after 15 s asleep | headroom 1 | 15 / 3 / 37, still at 25 s |
| Host killed | 15 / 3 / 37 (new host) | 15 / 3 / 37 |
| `adb install -r` (app restarted by itself) | 15 / 3 / 30 | 15 / 3 / 37 |
| Stock, then Home and back to the game | 1 / 2 / 30 | 1 / 2 / 30 |

The app logged one "Restored ..." line for each reset.

## Headroom reset inside an app

**Cause.** MediaTek's PowerHAL owns `bhr_opp`. Its config files are readable as the adb shell user:

- `/vendor/etc/powercontable.xml` declares `PERF_RES_FPS_FBT_BHR_OPP` on
  `/sys/module/fbt_cpu/parameters/bhr_opp`, range 0-15, `DefaultValue` 1.
- `/vendor/etc/powerscntbl.xml` sets it to 15 in the `MTKPOWER_HINT_EXT_LAUNCH` scenario (and in the
  WFD and multi-display ones). When the hint ends, PowerHAL writes its default, 1, whatever was there
  before.
- `/vendor/etc/power_app_cfg.xml` has per-app settings for 65 packages, none for Eden or ArmSX2.

Android's launch boosts are short: the `*launch*` wake lock lasted 0.06-1.2 s, often several in a row.
They also come for activities inside one app (a game list opening the game) and inside a running
game, so no app switch shows them. PowerHAL can't be stopped without editing vendor files, so the host
repairs the value.

**Before the fix** (23:13-23:16, Tuned, `bhr_opp` and the focused window read every 0.5 s as the shell
user): the app switch repair worked (Eden opened, 1, back to 15 after 5 s), but each reset inside Eden
stayed: 10 s from the game list into a game until Home was pressed, then 80 s and over 62 s
(until the end of the capture) during play.

**Fix.** While the last profile wants the tuning, the host also runs the repair every 2 s on its
maintenance timer (`HostTuningWatch`; 30 s after a failed check, no timer with Stock). The app's
repairs after app switches, wake and reconnects stay, because they also fix the CPU maximums.

**After the fix** (23:40-23:44, same capture, Eden in a game the whole time): four resets, back to 15
after 0.5, 1.1, 0.5 and 1.7 s, with no app switch.

## Still not tested

- Battery drain with Tuned, and sessions over 20 minutes.
