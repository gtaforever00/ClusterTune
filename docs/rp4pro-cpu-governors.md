# RP4 Pro CPU governors

What each CPU governor does with the minimum and maximum set in ClusterTune. Tested on 2026-12-19
on one device (Android 13, kernel 4.19.191), in Standard mode. The GPU is covered in
[the GPU governor investigation](rp4pro-gpu-governor.md).

**Keep the default, `schedutil`.** `performance` can stick at a low speed when it is applied at idle,
and `powersave` and `userspace` can stick when they are applied with the screen off.

## How governors and limits fit together

- The governor picks a speed. The limits are applied afterwards, by MediaTek's power manager (PPM),
  not in the governor's own range. See [the hard limit backend](rp4pro-cpu-hard-limit-backend.md).
- The governor sees a maximum of 2000 / 2600 / 2600 MHz and Retroid's floor as its minimum:
  1350 / 1335 / 1370 MHz awake, 500 / 437 / 659 MHz with the screen off
  ([quirk 12](rp4pro-cpu-mode-quirks.md)).
- Governors are set per cluster: CPUs 0-3, 4-6 and 7. The kernel offers `ondemand`, `userspace`,
  `powersave`, `performance` and `schedutil`.
- **Default** restores the governor found before ClusterTune's override, which is `schedutil` here.
- Every profile except Stock also applies the
  [three Tuned settings](rp4pro-standard-mode-tuning.md), so compare a governor with Tuned, not Stock.

## Results under full load

Speeds are MHz for CPUs 0-3 / 4-6 / 7, screen on. The caps were 1250 / 1537 / 1632.

| Governor | How it picks a speed | No cap | Capped |
|---|---|---|---|
| `schedutil` | Follows the scheduler's load estimate | 2000 / 2600 / 2600 | 1250 / 1537 / 1632 |
| `ondemand` | Samples how busy the CPU is | 2000 / 2600 / 2600 | 1250 / 1537 / 1632 |
| `powersave` | Asks for the lowest speed | 1350 / 1335 / 1370 | 1250 / 1335 / 1370 |
| `userspace` | Holds the speed it had when applied | Held speed | Held speed, cut to the cap |
| `performance` | Asks for the highest speed | Varied, see below | 1250 / 1537 / 659 (CPU 7 stuck) |

- `ondemand` often ran faster than `schedutil` at idle.
- `powersave` stays at Retroid's floor, or at the cap where the cap is lower.
- `userspace` is a poor choice: ClusterTune has no control for setting its speed.

## `performance` depends on the load when it is applied

Uncapped, switching from `schedutil` eight times, then loading one CPU per cluster:

| Applied while | CPUs 0-3 at top speed | CPUs 4-6 at top speed | CPU 7 at top speed | All three |
|---|---|---|---|---|
| Busy | 4 of 4 | 4 of 4 | 4 of 4 | 4 of 4 (one dipped briefly first) |
| Idle | 2 of 4 | 2 of 4 | 0 of 4 | 0 of 4 |

Clusters that missed stayed between 659 and 1350 MHz under full load for the second or so that was
sampled. Work counts matched the low speeds, so they were not bad readings.

## Sleep and wake

Each governor was applied, the device was put to sleep and woken, and the speed was watched for about
10 seconds after the wake. One run each, no caps, one busy CPU per cluster.

| Governor | Applied while | After waking, under load |
|---|---|---|
| `schedutil` | Awake | 2000 / 2600 / 2600 |
| `performance` | Awake and busy | 2000 / 2600 / 2600 |
| `powersave` | Awake | 1350 / 1335 / 1370 |
| `powersave` | Asleep | **500 / 437 / 659, stuck** |
| `userspace` | Awake | 1350 / 1335 / 1370 |
| `userspace` | Asleep | **500 / 1335 / 659, stuck** |

- Retroid's floor was back within a second or two of waking, but the stuck clocks did not follow it.
- Sleeping and waking does not cause this. Applying the governor with the screen off does, which an
  automation could do.
- ClusterTune's sleep profile was off throughout, so it is not what lowers the floor.
- A few readings dipped for a moment, including on `schedutil`. The cause is not known.

**Likely cause, not proven:** `performance`, `powersave` and `userspace` ask for a speed once, when
they start or the limits change. If that request is lost, or the floor returns later, nothing asks
again. `schedutil` and `ondemand` keep asking.

## How it was tested

- A root script wrote `scaling_governor` and the PPM hard user limit directly, then restored
  `schedutil` and no caps. ClusterTune did not apply the settings.
- Speed is the driver clock, `/proc/cpufreq/MT_CPU_DVFS_*/cpufreq_freq`. `scaling_cur_freq` is the
  request and often differed from it.
- Loading all eight CPUs uncapped reached the 75 C safety stop within about two seconds, so later runs
  used a lighter load and cooled down between steps.
- CPU 7 is often parked and then refuses pinned work, so it has fewer results
  ([CPU 7 parking](rp4pro-cpu7-parking.md)).

## Not tested

- Governors applied through the ClusterTune app.
- ClusterTune's minimum setting. By design it is a PPM limit like the maximum, so an equal minimum
  and maximum should lock the speed under any governor.
- Retroid's Performance and High modes. They pin the clocks whatever the governor, until a CPU limit
  is set ([quirk 10](rp4pro-cpu-mode-quirks.md)).
- Real games, battery use, and whether a stuck speed clears after longer than 10 seconds.
