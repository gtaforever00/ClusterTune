# Retroid Pocket 4 Pro PServer read results

Reads through `PServerBinder` as root, on 2026-12-15 with the device idle and `performance_mode=0`. Each command was sent from the adb shell user. The output is shown exactly as the Binder reply returned it.

## Summary

- **CPU limits:** policy0 500000-2000000 kHz, policy4 437000-2600000 kHz, policy7 659000-2600000 kHz. Each has governor `schedutil`. The min and max values equal the hardware limits.
- **PPM user limits:** `min_freq_idx = -1, max_freq_idx = -1` on all three clusters, so no user limit was active.
- **GPU frequency table:** 33 levels, from 836000 kHz (index 0) down to 350000 kHz (index 32). `gpufreq_opp_freq` reports that the fixed OPP is disabled.
- **GED nodes:** `custom_upbound_gpu_freq` is `0` (no cap). `custom_boost_gpu_freq` is `32` (no floor). `current_freqency` reads `32 350000`. `gpu_utilization` reads `0 0 100`; what the three numbers mean is unknown.

## How to read the output

- Each reply starts with one character that comes from the Binder reply, not from the value. `.500000` is `500000`, and `?uid=0(root)` begins with `uid=0`.
- The first pass returned only the first output line of each command, so multi-line nodes such as `gpufreq_limit_table` and `gpufreq_var_dump` were cut short.
- The second pass joined the lines with `;` or spaces, which returned the whole output.

## See also

- [Device probe](rp4pro-probe.md)
- [Limit test results](rp4pro-limit-test.md)

## Raw output

### First pass (first output line only)

#### `id`

*Accepted, 68 bytes.*

```text
?uid=0(root) gid=0(root) groups=0(root) context=u:r:pservice:s0
```

#### `cat /sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq`

*Accepted, 12 bytes.*

```text
.500000
```

#### `cat /sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq`

*Accepted, 12 bytes.*

```text
.2000000
```

#### `cat /sys/devices/system/cpu/cpufreq/policy0/scaling_governor`

*Accepted, 16 bytes.*

```text

schedutil
```

#### `cat /sys/devices/system/cpu/cpufreq/policy4/scaling_min_freq`

*Accepted, 12 bytes.*

```text
.437000
```

#### `cat /sys/devices/system/cpu/cpufreq/policy4/scaling_max_freq`

*Accepted, 12 bytes.*

```text
.2600000
```

#### `cat /sys/devices/system/cpu/cpufreq/policy4/scaling_governor`

*Accepted, 16 bytes.*

```text

schedutil
```

#### `cat /sys/devices/system/cpu/cpufreq/policy7/scaling_min_freq`

*Accepted, 12 bytes.*

```text
.659000
```

#### `cat /sys/devices/system/cpu/cpufreq/policy7/scaling_max_freq`

*Accepted, 12 bytes.*

```text
.2600000
```

#### `cat /sys/devices/system/cpu/cpufreq/policy7/scaling_governor`

*Accepted, 16 bytes.*

```text

schedutil
```

#### `cat /proc/ppm/policy/userlimit_max_cpu_freq`

*Accepted, 44 bytes.*

```text
(0: min_freq_idx = -1, max_freq_idx = -1
```

#### `cat /proc/ppm/policy/userlimit_min_cpu_freq`

*Accepted, 44 bytes.*

```text
(0: min_freq_idx = -1, max_freq_idx = -1
```

#### `cat /proc/gpufreq/gpufreq_opp_dump`

*Accepted, 96 bytes.*

```text
\[00] freq = 836000, vgpu = 67500, vsram = 75000, posdiv = 4, gpu_power = 2796, aging = 1875
```

#### `cat /proc/gpufreq/gpufreq_opp_freq`

*Accepted, 40 bytes.*

```text
![GPU-DVFS] fixed OPP is disabled
```

#### `cat /proc/gpufreq/gpufreq_limit_table`

*Accepted, 76 bytes.*

```text
Eecho [id][up_enable][low_enable] > /proc/gpufreq/gpufreq_limit_table
```

#### `cat /proc/gpufreq/gpufreq_var_dump`

*Accepted, 60 bytes.*

```text
5idx: 32, freq: 350000, vgpu: 55000, vsram_gpu: 75000
```

#### `cat /sys/kernel/ged/hal/current_freqency`

*Accepted, 16 bytes.*

```text

32 350000
```

#### `cat /sys/kernel/ged/hal/gpu_utilization`

*Accepted, 12 bytes.*

```text
.0 0 100
```

#### `cat /sys/kernel/ged/hal/custom_upbound_gpu_freq`

*Accepted, 8 bytes.*

```text
.0
```

#### `cat /sys/kernel/ged/hal/custom_boost_gpu_freq`

*Accepted, 8 bytes.*

```text
.32
```

### Second pass (full output)

#### `sed 's/.*freq = \([0-9]*\), .*/\1/' /proc/gpufreq/gpufreq_opp_dump|tr '\n' ' '`

*Accepted, 236 bytes.*

```text
.836000 825000 815000 805000 795000 785000 775000 765000 755000 745000 735000 725000 715000 705000 695000 685000 675000 654000 634000 614000 593000 573000 553000 532000 512000 492000 471000 451000 431000 410000 390000 370000 350000 
```

#### `sed 's/ \+/ /g' /proc/gpufreq/gpufreq_limit_table|tr '\n' ';'`

*Accepted, 956 bytes.*

```text
..echo [id][up_enable][low_enable] > /proc/gpufreq/gpufreq_limit_table;ex: echo 3 0 0 > /proc/gpufreq/gpufreq_limit_table;means disable THERMAL upper_limit_idx & lower_limit_idx;;         [name]  [id]     [prio]   [up_idx] [up_enable]  [low_idx] [low_enable];         STRESS     0          8         -1          1         -1          1;           PROC     1          7         -1          1         -1          1;          PTPOD     2          6         -1          1         -1          1;        THERMAL     3          5         -1          1         -1          1;        BATT_OC     4          5         -1          1         -1          1;       BATT_LOW     5          5         -1          1         -1          1;   BATT_PERCENT     6          5         -1          1         -1          1;            PBM     7          5         -1          1         -1          1;         POLICY     8          4         -1          1         -1          1;
```

#### `cat /proc/gpufreq/gpufreq_var_dump|tr '\n' ';'`

*Accepted, 296 bytes.*

```text
!.idx: 32, freq: 350000, vgpu: 55000, vsram_gpu: 75000;(real) freq: 156000, freq: 350000, vgpu: 0, vsram_gpu: 0;segment_id = 1;g_power_count = 0, g_cg_on = 0, g_mtcmos_on = 0, g_buck_on = 0;g_opp_stress_test_state = 0;g_max_upper_limited_idx = 0;g_min_lower_limited_idx = 32;gpu_loading = 0;
```

#### `cat /proc/ppm/policy/userlimit_max_cpu_freq|tr '\n' ';'`

*Accepted, 124 bytes.*

```text
x0: min_freq_idx = -1, max_freq_idx = -1;1: min_freq_idx = -1, max_freq_idx = -1;2: min_freq_idx = -1, max_freq_idx = -1;
```

#### `cat /proc/ppm/policy/userlimit_min_cpu_freq|tr '\n' ';'`

*Accepted, 124 bytes.*

```text
x0: min_freq_idx = -1, max_freq_idx = -1;1: min_freq_idx = -1, max_freq_idx = -1;2: min_freq_idx = -1, max_freq_idx = -1;
```

#### `cat /sys/devices/system/cpu/cpufreq/policy*/scaling_max_freq|tr '\n' ' '`

*Accepted, 28 bytes.*

```text
.2000000 2600000 2600000 
```
