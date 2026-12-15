# Retroid Pocket 4 Pro limit test results

Limit tests through PServer on 2026-12-15, with `performance_mode=0`. Each test ran synthetic load over adb with the screen at the launcher. All values were restored afterwards.

## Results

| Test | Write | Held? | Samples | Notes |
|---|---|---|---|---|
| 1, GPU cap | `custom_upbound_gpu_freq` = `22` | Yes, held at 553 MHz | 32 | Draw rate fell from about 50/s to 34/s. Stopped by the 85 C cutoff. |
| 1, CPU cap | policy4 `scaling_max_freq` = `1335000` | No, read back `2600000` | 32 | Cause unknown. Run together with the GPU cap. |
| 2, CPU cap | policy4 `scaling_max_freq` = `1335000` | Yes | 25 idle, 20 with GPU load | No GPU cap was set. |

Test 1 held the GPU cap for all 32 capped samples. Uncapped, the GPU ran at 836 MHz. Writing `0` restores it.

## Notes

- **Unexplained CPU write failure.** Test 1 requested policy4 max `1335000`, but the value read back `2600000` for every sample. Test 2 held the same write with GPU load added but no GPU cap. The GPU cap write and the heavier load in test 1 have not been separated.
- **Suspected cause.** A cap below Retroid's performance-mode CPU floor. See the [profile and mode tests](rp4pro-profile-tests.md). Not proven for this run.
- **Temperature.** Test 1 reached 85.1 C on its 32nd capped sample and was stopped by the cutoff. Keep a temperature cutoff in load tests.
- **Stray load processes.** Toybox `timeout` does not kill its child process when it is itself killed. Check for leftover load processes after a run.
- **GL renderer.** The log reports `Mali-G57 MC9`, which does not match the `Mali-G77 9 cores` reported by `gpuinfo`. See the [device probe](rp4pro-probe.md).

## See also

- [Profile and performance-mode tests](rp4pro-profile-tests.md)
- [Device probe](rp4pro-probe.md)
- [PServer read results](rp4pro-pserver-read.md)

## Raw logs

Each line is one sample. Test 1 layout: test, second, GPU cap index, GPU kHz, GPU draws per second, CPU kHz for clusters 0, 4 and 7, the GPU cap, the policy4 max and the temperature (milli-C).

### Test 1: GPU cap and CPU write

```text
ORIGINAL gpu=0 cpu4max=2600000
[ 1296.925736] (Thread-2) Successfully parsed 2 environment variable(s) from /vendor/etc/mali_platform.config.
Could not open module param file '/sys/module/mali_kbase/parameters/large_page_conf'
[ 1296.944752] (Thread-2) Successfully parsed 2 environment variable(s) from /vendor/etc/mali_platform.config.
GL current=true Mali-G57 MC9
--- BASE (t gpu_idx gpu_khz draws/s cpu0 cpu4 cpu7 | gpucap cpu4max temp)
BASE 1 9 745000 42 850000 2600000 2600000 | 0 2600000 66848
BASE 2 4 795000 47 2000000 2600000 2600000 | 0 2600000 71256
BASE 3 0 836000 49 500000 2600000 2600000 | 0 2600000 73999
BASE 4 0 836000 50 2000000 2600000 2600000 | 0 2600000 75910
BASE 5 0 836000 51 500000 2600000 2600000 | 0 2600000 77189
BASE 6 0 836000 50 1625000 2600000 2600000 | 0 2600000 78129
BASE 7 0 836000 50 1450000 2600000 2600000 | 0 2600000 78638
BASE 8 0 836000 50 1250000 2600000 2600000 | 0 2600000 79485
BASE 9 0 836000 49 1250000 2600000 2600000 | 0 2600000 80117
BASE 10 0 836000 50 1250000 2600000 2600000 | 0 2600000 80826
WROTE gpu=22 cpu4max=2600000
--- CAPPED (t gpu_idx gpu_khz draws/s cpu0 cpu4 cpu7 | gpucap cpu4max temp)
CAPPED 1 22 553000 34 1250000 2600000 2600000 | 22 2600000 80857
CAPPED 2 22 553000 34 500000 2600000 2600000 | 22 2600000 80595
CAPPED 3 22 553000 34 1250000 2600000 2600000 | 22 2600000 80641
CAPPED 4 22 553000 33 2000000 2600000 2600000 | 22 2600000 80811
CAPPED 5 22 553000 34 2000000 2600000 2600000 | 22 2600000 80718
CAPPED 6 22 553000 34 925000 2600000 2600000 | 22 2600000 80934
CAPPED 7 22 553000 34 1075000 2600000 2600000 | 22 2600000 81011
CAPPED 8 22 553000 34 1625000 2600000 2600000 | 22 2600000 81273
CAPPED 9 22 553000 34 925000 2600000 2600000 | 22 2600000 81319
CAPPED 10 22 553000 35 1075000 2600000 2600000 | 22 2600000 81581
CAPPED 11 22 553000 34 675000 2600000 2600000 | 22 2600000 81689
CAPPED 12 22 553000 33 925000 2600000 2600000 | 22 2600000 81828
CAPPED 13 22 553000 34 850000 2600000 2600000 | 22 2600000 82013
CAPPED 14 22 553000 35 850000 2600000 2600000 | 22 2600000 82090
CAPPED 15 22 553000 34 750000 2600000 2600000 | 22 2600000 82244
CAPPED 16 22 553000 34 500000 2600000 2600000 | 22 2600000 82429
CAPPED 17 22 553000 34 1450000 2600000 2600000 | 22 2600000 82599
CAPPED 18 22 553000 34 2000000 2600000 2600000 | 22 2600000 82722
CAPPED 19 22 553000 33 500000 2600000 2600000 | 22 2600000 83030
CAPPED 20 22 553000 34 850000 2600000 2600000 | 22 2600000 83323
CAPPED 21 22 553000 34 675000 2600000 2600000 | 22 2600000 83446
CAPPED 22 22 553000 35 925000 2600000 2600000 | 22 2600000 83400
CAPPED 23 22 553000 34 1250000 2600000 2600000 | 22 2600000 83862
CAPPED 24 22 553000 34 925000 2600000 2600000 | 22 2600000 83908
CAPPED 25 22 553000 34 750000 2600000 2600000 | 22 2600000 83847
CAPPED 26 22 553000 34 1075000 2600000 2600000 | 22 2600000 84047
CAPPED 27 22 553000 34 675000 2600000 2600000 | 22 2600000 84232
CAPPED 28 22 553000 34 925000 2600000 2600000 | 22 2600000 84448
CAPPED 29 22 553000 35 1075000 2600000 2600000 | 22 2600000 84741
CAPPED 30 22 553000 34 1250000 2600000 2600000 | 22 2600000 84617
CAPPED 31 22 553000 34 1075000 2600000 2600000 | 22 2600000 84895
CAPPED 32 22 553000 34 675000 2600000 2600000 | 22 2600000 85141
ABORT java.lang.Exception: too hot: 85141
RESTORE gpu=0 cpu4max=2600000
GL error=0
DONE
```

### Test 2: CPU cap only, then with GPU load

Line layout: phase, second, max before write, write result (`-` = not needed), current kHz, draws so far, CPU temp (milli-C), PPM state.

```text
ORIGINAL gpu=0 cpu4max=2600000
CPUBASE 1 2600000 - 2600000 draws=0 58125 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUBASE 2 2600000 - 2600000 draws=0 56569 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUBASE 3 2600000 - 2600000 draws=0 56815 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUBASE 4 2600000 - 2600000 draws=0 57139 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUBASE 5 2600000 - 2600000 draws=0 57832 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 1 2600000 rc=0,1335000 1335000 draws=0 57278 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 2 1335000 - 1335000 draws=0 41435 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 3 1335000 - 1335000 draws=0 40865 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 4 1335000 - 1335000 draws=0 40418 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 5 1335000 - 1335000 draws=0 40279 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 6 1335000 - 1335000 draws=0 40079 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 7 1335000 - 1335000 draws=0 40186 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 8 1335000 - 1335000 draws=0 39909 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 9 1335000 - 1335000 draws=0 39693 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 10 1335000 - 1335000 draws=0 39894 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 11 1335000 - 1335000 draws=0 39924 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 12 1335000 - 1335000 draws=0 39493 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 13 1335000 - 1335000 draws=0 39616 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 14 1335000 - 1335000 draws=0 39709 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 15 1335000 - 1335000 draws=0 39847 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 16 1335000 - 1335000 draws=0 39647 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 17 1335000 - 1335000 draws=0 39493 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 18 1335000 - 1335000 draws=0 39462 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 19 1335000 - 1335000 draws=0 39847 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 20 1335000 - 1335000 draws=0 39400 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 21 1335000 - 1335000 draws=0 39801 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 22 1335000 - 1335000 draws=0 39508 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 23 1335000 - 1335000 draws=0 39431 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 24 1335000 - 1335000 draws=0 39555 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP 25 1335000 - 1335000 draws=0 39385 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
[ 1550.510380] (Thread-2) Successfully parsed 2 environment variable(s) from /vendor/etc/mali_platform.config.
Could not open module param file '/sys/module/mali_kbase/parameters/large_page_conf'
[ 1550.525749] (Thread-2) Successfully parsed 2 environment variable(s) from /vendor/etc/mali_platform.config.
GL current=true Mali-G57 MC9
CPUCAP+GPU 1 1335000 - 1335000 draws=32 39955 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 2 1335000 - 1335000 draws=76 44764 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 3 1335000 - 1335000 draws=125 46782 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 4 1335000 - 1335000 draws=176 48971 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 5 1335000 - 1335000 draws=231 50096 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 6 1335000 - 1335000 draws=285 50820 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 7 1335000 - 1335000 draws=339 51113 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 8 1335000 - 1335000 draws=393 51421 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 9 1335000 - 1335000 draws=447 51683 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 10 1335000 - 1335000 draws=501 51868 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 11 1335000 - 1335000 draws=555 51683 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 12 1335000 - 1335000 draws=608 52608 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 13 1335000 - 1335000 draws=661 52716 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 14 1335000 - 1335000 draws=714 52423 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 15 1335000 - 1335000 draws=767 52901 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 16 1335000 - 1335000 draws=820 52993 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 17 1335000 - 1335000 draws=873 52516 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 18 1335000 - 1335000 draws=925 52562 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 19 1335000 - 1335000 draws=977 52423 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
CPUCAP+GPU 20 1335000 - 1335000 draws=1028 52855 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
RESTORE gpu=0 cpu4max=2600000
AFTER 1 2600000 - 2600000 draws=1084 61855 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
AFTER 2 2600000 - 2600000 draws=1137 63303 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
AFTER 3 2600000 - 2600000 draws=1191 63196 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
AFTER 4 2600000 - 2600000 draws=1243 63750 | 0:-1,-11:-1,-12:-1,-1 Final limit: cluster 0: (15)(0)(4)(4) cluster 1: (15)(0)(3)(3) cluster 2: (15)(0)(1)(1)
GL error=0
DONE
```
