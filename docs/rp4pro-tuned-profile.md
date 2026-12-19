# The Tuned profile on the Retroid Pocket 4 Pro

In Retroid's Standard mode, the clocks often stay low even when a game is short of frames. ClusterTune
changes three scheduler settings so they can rise when there is load. No voltage or thermal protection
is touched.

**Tuned** is these three settings with the CPU and GPU limits at maximum. Small, Medium, Large and your
own profiles use the same three settings, with their own limits on top. **Stock** turns them off.

## The three settings

| Setting | Stock | Tuned | What it does |
|---|---|---|---|
| CPU headroom | 1 | 15 | Removes the frame-rate based cap on CPU clocks |
| Awake cores | 2 | 3 | Keeps all of CPU 4-6 awake |
| GPU margin | 30 | 37 | Raises the GPU clock at a lower load |

### CPU headroom

`/sys/module/fbt_cpu/parameters/bhr_opp`

MediaTek's frame-rate governor (FPSGO) caps the CPU just above the speed it thinks the current frame
rate needs. A game stuck at 40 FPS gets about enough clock for 40 FPS, so it stays stuck. At 15 that cap
is gone and the normal governor decides. This is the biggest gain of the three.

### Awake cores

`/sys/devices/system/cpu/cpu4/core_ctl/min_cpus`

Stock only guarantees that two of CPU 4-6 stay awake, so CPU 6 is often parked while game threads wait.
This helps little on its own, because the clocks are still capped. With headroom it added about 7% in
Super Mario Bros. Wonder. CPU 7 can still park: see [CPU 7 parking](rp4pro-cpu7-parking.md).

### GPU margin

`/sys/kernel/ged/hal/timer_base_dvfs_margin`

The GPU steps up when its load passes about 100 minus this number: 70% at stock, 63% at 37. It matters in
games that keep the GPU moderately busy without reaching the stock threshold. Values of 20 and 25 lost
up to 23% FPS. Higher values use more GPU power, and the best one varies by game.

## Does it help?

Average FPS in Standard mode with no added limits, measured on 2026-12-16 in mostly still scenes:

| Game | Stock | Tuned | Gain | CPU temperature |
|---|---|---|---|---|
| Super Mario Sunshine (Dolphin) | 19.3 | 29.1 | +51% | 41 to 44 C |
| Super Mario Bros. Wonder (Eden) | 29.6 | 38.8 | +31% | 56 to 60 C |
| Mario Kart 8 (Eden) | 39.8 | 50.9 | +28% | 63 to 68 C |
| Cuphead (Eden) | 54.0 | 59.4 | +10% | 49 to 49 C |
| Pokemon FireRed (RetroArch) | 58.2 | 59.5 | +2% | 36 to 37 C |

What each CPU setting adds, from a separate run (FPS):

| Game | Stock | Awake cores only | Headroom only | Both |
|---|---|---|---|---|
| Mario Kart 8 | 41.1 | 37.6 | 51.1 | 50.9 |
| Super Mario Bros. Wonder | 29.8 | 29.9 | 35.7 | 38.2 |
| Cuphead | 51.2 | 55.6 | 59.5 | 59.4 |

The GPU margin made the difference in Sunshine: 21.6 FPS with the two CPU settings, 29.1 with all three.

With underclock limits on top (FPS):

| Game | Stock | Tuned | Medium | Large |
|---|---|---|---|---|
| Mario Kart 8 | 40.4 | 51.4 | 50.1 | 48.7 |
| Super Mario Bros. Wonder | 29.9 | 38.1 | 35.1 | 31.8 |

## Which profile to use

- **Tuned:** highest frame rate, about 4 to 5 C warmer than Stock in the heavier games.
- **Medium Underclock:** keeps most of the gain and runs cooler.
- **Stock:** best for the home screen and light games. The tuning raises CPU clocks there for no benefit.

## Limits of the testing

One device, short runs, mostly still scenes, with the settings applied by a test script. On 2026-12-17
the app applied Tuned on the device in Standard, Performance and High during play, and the settings held
([app tests](rp4pro-app-tests.md)). Something resets the CPU headroom to 1 on every app switch and on
wake; ClusterTune puts it back within about 8 s. Not yet tested: long sessions and battery drain.

More detail: [Standard mode tuning](rp4pro-standard-mode-tuning.md) and
[GPU governor investigation](rp4pro-gpu-governor.md).
