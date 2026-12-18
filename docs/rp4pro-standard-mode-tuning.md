# RP4 Pro Standard mode tuning

On the Retroid Pocket 4 Pro, every ClusterTune profile except Stock also changes three scheduler
settings. They let the clocks rise under load in Retroid's Standard mode, and the profile's maximums
still cap them. Stock puts the original values back. Code: `root/host/HostMediatekTuning.kt` (nodes and
values) and `HostGovernorSettings.kt` (apply, journal, rollback, restore).

| Setting | Node | Stock | With a profile |
|---|---|---|---|
| FPSGO headroom | `/sys/module/fbt_cpu/parameters/bhr_opp` | 1 | 15 |
| CPU 4-6 cores kept awake | `/sys/devices/system/cpu/cpu4/core_ctl/min_cpus` | 2 | 3 |
| GPU load margin | `/sys/kernel/ged/hal/timer_base_dvfs_margin` | 30 | 37 |

- **Headroom:** FPSGO caps the CPU just above what the current frame rate needs, so a slow game stays
  slow. 15 removes that cap. This is the main gain.
- **Awake cores:** alone it did nothing useful. With headroom it added about 7% in Wonder.
- **GPU margin:** matters where the GPU clock is the limit (see `rp4pro-gpu-governor.md`).

MediaTek's PowerHAL resets the headroom to 1 after every launch boost (`/vendor/etc/powerscntbl.xml`,
default in `powercontable.xml`): on app switches, on wake, and on launches inside one app, such as an
emulator starting a game. The host remembers that a profile wants the tuning and puts it back every
2 s, after app switches and wake, and after a host restart (`HostGovernorSettings.repairTuningOrThrow`,
`HostTuningWatch`; results in `rp4pro-app-tests.md`).

The bundled **Tuned** profile is this tuning with every limit at its maximum ("Tuned, no cap" below).
It has the same limits as Stock, so the app tells the two apart by which one was applied.

A device without all three nodes is left alone. Auto Tune steps do not touch them.

## Results

Measured 2026-12-16 in Standard mode, four shuffled blocks of 15 s per setting, still scenes, all
phases valid. The limits were applied by a test script through the same PPM node the app uses.
"Tuned" is all three settings. GPU power is modelled, not measured.

Mario Kart 8 (Eden, time trial, at the start line):

| Setting | FPS | 5th percentile | CPU C | GPU W |
|---|---|---|---|---|
| Stock | 40.4 | 30 | 46.7 | 1.23 |
| Tuned, no cap | 51.4 | 50 | 51.2 | 1.93 |
| Tuned, Medium | 50.1 | 49 | 48.7 | 1.91 |
| Tuned, Large | 48.7 | 47 | 46.9 | 1.92 |

Super Mario Bros. Wonder (Eden, world map):

| Setting | FPS | 5th percentile | CPU C | GPU W |
|---|---|---|---|---|
| Stock | 29.9 | 28 | 49.6 | 1.33 |
| Tuned, no cap | 38.1 | 35 | 53.8 | 1.99 |
| Tuned, Medium | 35.1 | 31 | 51.3 | 1.86 |
| Tuned, Large | 31.8 | 29 | 49.6 | 1.73 |

In Wonder, CPU 0-3 sat at the cap in 87% (Medium) and 100% (Large) of samples, against 26% and 31%
for CPU 4-6. The CPU 0-3 cap is the likely cost. The clusters were not capped separately.

Uncapped, stock against tuned, from separate runs: Super Mario Sunshine (Dolphin) 19.3 and 29.1 FPS,
Cuphead 54.0 and 59.4, Pokemon FireRed 58.2 and 59.5.

## Cost

The tuning raises clocks in light use too. On the home screen, headroom with awake cores and no cap
raised CPU 4-6 from 934 to 1351 MHz and the CPU temperature by 0.4 C. To avoid that, keep Stock as the
normal profile and give games their own profile under **Apps**.

## Not tested

- The tuning applied by the app on the device, including Stock, sleep and wake, and a host restart.
- Performance and High Performance modes.
- Normal play, long sessions, heat over time and battery drain.
- Medium and Large without the tuning, and Small with it.
