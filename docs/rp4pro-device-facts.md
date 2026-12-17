# RP4 Pro device facts

Facts about the Retroid Pocket 4 Pro (MediaTek Dimensity 1100) from the read-only
probes on 2026-12-15. Raw output: `docs/rp4pro-probe.md` and `docs/rp4pro-pserver-read.md`.
Test results (limits, profiles, performance modes) are in the other `docs/rp4pro-*` files.

## System

- Android 13 (SDK 33), kernel 4.19.191, `user` build.
- `ro.soc.model` is `MT8797Z/CNZA`. `BundledProfileProvider` strips the slash, so the
  bundled profile file would be `MT8797ZCNZA.json`. `ro.board.platform` is `mt6893`.
- `PServerBinder` accepts ClusterTune's request format from the adb shell user and runs
  commands as uid 0 in SELinux domain `pservice`. With `"1"` as the last string it
  returns the first output line only. `service call` can't be used: the service has no
  interface descriptor. Not yet tried from an installed app.
- SELinux logs show `permissive=1`, so access denials are logged but not enforced.

## CPU

- Policies, all with 16 listed frequencies (kHz) and driver `mt-cpufreq`:
  policy0 = CPUs 0-3, 500000-2000000; policy4 = CPUs 4-6, 437000-2600000;
  policy7 = CPU 7, 659000-2600000.
- `scaling_min_freq`, `scaling_max_freq` and `scaling_governor` are mode 0660
  system:system, so normal apps and adb can't read them. Read as root: min and max equal
  the hardware limits, governor `schedutil`.
- MediaTek PPM (`/proc/ppm`) is enabled, with thermal and user-limit policies active.

## Thermal zones

**Never read `temp` on the zones marked "no".** Each read can leave the CPU maximums stuck low
([quirk 16](rp4pro-cpu-mode-quirks.md)). Don't loop over `/sys/class/thermal/thermal_zone*/temp`.
Read on 2026-12-16; `type` is safe on all of them.

| Zone | Type | Safe to read |
|---|---|---|
| 0 | `mtktsbattery` | yes |
| 1 | `mtktsAP` (board) | yes |
| 2, 3 | `mtktsbtsmdpa`, `mtktsbtsnrpa` | yes |
| 4 | `mtktscpu` (CPU, use this one) | yes |
| 5 | `mtktspa` | **no**, returns -127000 |
| 6 | `mtktspmic` | yes |
| 7 | `mtktswmt` | yes |
| 8, 9 | `tzimgs0`, `tzimgs1` | **no**, returns -127000 |
| 10 | `tzimgs2` (same value as `mtktspmic`) | yes, but the app skips it |
| 11 to 20 | `tzimgs3` to `tzimgs12` | **no**, returns -127000 |
| 21 | `battery` | yes |
| 22 | `mtktscharger` | **no**, returns -127000 |

## GPU

- No KGSL, and `/sys/class/devfreq` is empty: upstream can't detect this GPU.
- GPU is a Mali-G77 MC9. `/proc/gpufreq/*` (v1, not v2) is root-only.
- GPU has 33 levels in kHz, index 0 to 32: 836000 825000 815000 805000 795000 785000
  775000 765000 755000 745000 735000 725000 715000 705000 695000 685000 675000 654000
  634000 614000 593000 573000 553000 532000 512000 492000 471000 451000 431000 410000
  390000 370000 350000. Read the table from the device; don't hard-code it.
- `/sys/kernel/ged/hal/custom_upbound_gpu_freq` read `0` and `custom_boost_gpu_freq` read
  `32`, which fit "no cap" and "no floor" in that index. `current_freqency` returns
  index and kHz (`32 350000`). `gpu_utilization` returns three numbers (`0 0 100`).

## Memory and swap

Read as the adb shell user on 2026-12-17.

- RAM: `MemTotal` 8076364 kB (7.7 GiB).
- Two swap areas, 8629640 kB (8.2 GiB) in all. That total is what the HUD's SWP row shows:

  | Swap | Size (kB) | Priority |
  |---|---|---|
  | `/data/swap.img` (file on internal storage) | 4194300 | 0 |
  | `/dev/block/zram0` (compressed RAM, lz4) | 4435340 | -2 |

- The kernel fills the higher priority first, so pages go to the storage file before
  zram.
- zram: `/vendor/etc/fstab.enableswap` sets `zramsize=55%`. `swapon_all` in
  `init.mt6893.rc` and `init.ago.rc` turns it on at boot. `init.ago.rc` also sets
  `swappiness` 100 and `page-cluster` 0.
- The swap file comes from no vendor init file. The global setting
  `virtual_memory_mode` is `1`, so it is probably the system's virtual memory (RAM
  extension) feature. Not confirmed.
- lmkd uses PSI, with `ro.lmk.swap_free_low_percentage` 40 and `ro.lmk.swap_util_max` 90.

## Retroid's background writes

- Retroid's own software repeatedly writes through PServer, in bursts seconds to tens of
  seconds apart: `/proc/ppm/policy/ut_fix_freq_idx`, `/proc/gpufreq/gpufreq_opp_freq`,
  `custom_boost_gpu_freq` and `dvfsrc_force_vcore_dvfs_opp`. Seen with
  `performance_mode=0` (system setting). It wasn't seen writing `custom_upbound_gpu_freq`
  or `scaling_max_freq`, but the log may be incomplete.
