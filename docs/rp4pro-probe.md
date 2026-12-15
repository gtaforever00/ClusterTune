# Retroid Pocket 4 Pro device probe

Read-only probe of the Retroid Pocket 4 Pro on 2026-12-15, run as the adb `shell` user. The probe wrote nothing to the device. The summary comes first, followed by the raw output for each probe section.

## Summary

- **SoC and OS:** MediaTek `MT8797Z/CNZA` (`ro.board.platform` is `mt6893`). Android 13 (SDK 33), kernel 4.19.191, `user` build.
- **CPU:** three cpufreq policies, all using the `mt-cpufreq` driver. The `scaling_governor` is `schedutil` on each. Root reads back the hardware limits as the current min and max.
- **GPU:** Mali-G77 MC9 with 33 frequency levels. Upstream cannot detect it: `/sys/class/devfreq` is empty and there is no KGSL node.
- **Access:** the `scaling_min_freq`, `scaling_max_freq` and `scaling_governor` nodes are mode 0660 `system:system`, so the shell user cannot read them. `/proc/gpufreq/*` and the GED `current_freqency` and `gpu_utilization` nodes are root-only. `custom_upbound_gpu_freq` and `custom_boost_gpu_freq` are readable.
- **SELinux:** `getenforce` is denied to the shell user. SELinux logs show `permissive=1`, so denials are logged but not enforced.
- **PServer:** `pservice` runs as root in SELinux domain `pservice:s0`. Its results are in [the PServer read results](rp4pro-pserver-read.md).
- **MediaTek power management:** `/proc/ppm` is enabled, with the thermal and user-limit policies active.

### CPU policies

| Policy | CPUs | Min (kHz) | Max (kHz) | Steps |
|---|---|---|---|---|
| policy0 | 0-3 | 500000 | 2000000 | 16 |
| policy4 | 4-6 | 437000 | 2600000 | 16 |
| policy7 | 7 | 659000 | 2600000 | 16 |

### GPU levels

The GPU has 33 levels, index 0 to 32, in kHz:

```text
836000 825000 815000 805000 795000 785000 775000 765000 755000 745000 735000
725000 715000 705000 695000 685000 675000 654000 634000 614000 593000 573000
553000 532000 512000 492000 471000 451000 431000 410000 390000 370000 350000
```

Read the table from the device rather than hard-coding it.

## Notes

- The GL renderer string in the limit-test log reports `Mali-G57 MC9`, but `gpuinfo` reports `Mali-G77 9 cores r0p1`. This is not resolved.

## Reproducing

Run this from WSL:

```bash
/mnt/d/Android/Sdk/platform-tools/adb.exe shell sh < scripts/probe-device.sh | tr -d '\r' > rp4pro-probe.txt
```

Then replace the raw sections below with the new output.

## See also

- [PServer read results](rp4pro-pserver-read.md)
- [Limit test results](rp4pro-limit-test.md)

## Raw output

### Identity

```text
uid=2000(shell) gid=2000(shell) groups=2000(shell),1004(input),1007(log),1011(adb),1015(sdcard_rw),1028(sdcard_r),1078(ext_data_rw),1079(ext_obb_rw),3001(net_bt_admin),3002(net_bt),3003(inet),3006(net_bw_stats),3009(readproc),3011(uhid),3012(readtracefs) context=u:r:shell:s0
ro.product.manufacturer=Moorechip
ro.product.model=Retroid Pocket 4 Pro
ro.product.device=tb8797p1_64_k419
ro.soc.manufacturer=Mediatek
ro.soc.model=MT8797Z/CNZA
ro.vendor.qti.soc_model=
ro.fota.platform=
ro.hardware=mt8797
ro.board.platform=mt6893
ro.build.version.release=13
ro.build.version.sdk=33
ro.build.type=user
4.19.191
getenforce: Couldn't get enforcing status: Permission denied
```

### PServer

```text
Service PServerBinder: found
u:r:pservice:s0                root          1079     1   74936  19740 0                   0 S pservice
-rwxr-xr-x 1 root shell u:object_r:pservice_exec:s0  16504 2008-12-31 19:00 /system/bin/pservice
```

### CPU policies

```text
--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/affected_cpus
0 1 2 3

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/related_cpus
0 1 2 3

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/cpuinfo_min_freq
500000

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/cpuinfo_max_freq
2000000

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq
(unreadable)

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq
(unreadable)

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/scaling_cur_freq
500000

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/scaling_available_frequencies
2000000 1800000 1725000 1625000 1525000 1450000 1350000 1250000 1075000 1000000 925000 850000 750000 675000 600000 500000 

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/scaling_available_governors
ondemand userspace powersave performance schedutil 

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy0/scaling_governor
(unreadable)

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy0/scaling_driver
mt-cpufreq

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:12 /sys/devices/system/cpu/cpufreq/policy0/stats/time_in_state
2000000 7051
1800000 34
1725000 450
1625000 59
1525000 37
1450000 63
1350000 18716
1250000 141
1075000 70
1000000 77
925000 80
850000 170
750000 164
675000 135
600000 246
500000 41964

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/affected_cpus
4 5 6

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/related_cpus
4 5 6

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/cpuinfo_min_freq
437000

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/cpuinfo_max_freq
2600000

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy4/scaling_min_freq
(unreadable)

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy4/scaling_max_freq
(unreadable)

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/scaling_cur_freq
1335000

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/scaling_available_frequencies
2600000 2507000 2354000 2200000 1985000 1855000 1740000 1624000 1537000 1451000 1335000 1162000 1046000 902000 700000 437000 

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/scaling_available_governors
ondemand userspace powersave performance schedutil 

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy4/scaling_governor
(unreadable)

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy4/scaling_driver
mt-cpufreq

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:12 /sys/devices/system/cpu/cpufreq/policy4/stats/time_in_state
2600000 3898
2507000 29
2354000 44
2200000 82
1985000 50
1855000 81
1740000 132
1624000 87
1537000 154
1451000 191
1335000 19013
1162000 553
1046000 2629
902000 729
700000 2608
437000 39219

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/affected_cpus
7

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/related_cpus
7

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/cpuinfo_min_freq
659000

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/cpuinfo_max_freq
2600000

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy7/scaling_min_freq
(unreadable)

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy7/scaling_max_freq
(unreadable)

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/scaling_cur_freq
659000

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/scaling_available_frequencies
2600000 2529000 2410000 2292000 2127000 2032000 1938000 1820000 1745000 1632000 1482000 1370000 1258000 1108000 921000 659000 

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/scaling_available_governors
ondemand userspace powersave performance schedutil 

--- -rw-rw---- 1 system system u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:04 /sys/devices/system/cpu/cpufreq/policy7/scaling_governor
(unreadable)

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/scaling_driver
mt-cpufreq

--- -r--r--r-- 1 root root u:object_r:sysfs_devices_system_cpu:s0  4096 2026-12-15 00:15 /sys/devices/system/cpu/cpufreq/policy7/stats/time_in_state
2600000 7237
2529000 88
2410000 78
2292000 83
2127000 46
2032000 70
1938000 82
1820000 45
1745000 98
1632000 1629
1482000 104
1370000 19574
1258000 132
1108000 276
921000 210
659000 39793
```

### MediaTek CPU power management

```text
/proc/cpufreq:
total 0
dr-xr-xr-x 6 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 MT_CPU_DVFS_B
dr-xr-xr-x 6 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 MT_CPU_DVFS_CCI
dr-xr-xr-x 6 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 MT_CPU_DVFS_L
dr-xr-xr-x 6 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 MT_CPU_DVFS_LL
-rw-rw-r-- 1 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_cci_map_table
-rw-rw-r-- 1 system system u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_cci_mode
-rw-rw-r-- 1 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_debug
-rw-rw-r-- 1 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_dvfs_time_profile
-rw-rw---- 1 system system u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_power_mode
-rw-rw-r-- 1 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_sched_disable
-rw-rw-r-- 1 root   root   u:object_r:proc_cpufreq:s0  0 2026-12-15 00:15 cpufreq_stress_test

/proc/perfmgr:
total 0
dr-xr-xr-x 6 root root u:object_r:proc_perfmgr:s0  0 2026-12-15 00:13 boost_ctrl
-rw-rw-r-- 1 root root u:object_r:proc_perfmgr:s0  0 2026-12-15 00:15 eara_ioctl
-rw-rw-r-- 1 root root u:object_r:proc_perfmgr:s0  0 2026-12-15 00:15 eara_sys_ioctl
-rw-rw-r-- 1 root root u:object_r:proc_perfmgr:s0  0 2026-12-15 00:04 perf_ioctl
dr-xr-xr-x 9 root root u:object_r:proc_perfmgr:s0  0 2026-12-15 00:15 syslimiter
dr-xr-xr-x 3 root root u:object_r:proc_perfmgr:s0  0 2026-12-15 00:15 tchbst

/proc/ppm:
total 0
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 cobra_budget_to_limit
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 cobra_limit_to_budget
dr-xr-xr-x  2 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 cpi
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 debug
-r--r-----  1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dump_cluster_0_dvfs_table
-r--r-----  1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dump_cluster_1_dvfs_table
-r--r-----  1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dump_cluster_2_dvfs_table
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dump_policy_list
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dump_power_table
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 enabled
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 exclusive_core
-rw-rw-r--  1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 func_debug
dr-xr-xr-x 23 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:12 policy
-rw-rw-r--  1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 policy_status
dr-xr-xr-x  5 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 profile

/proc/ppm/policy:
total 0
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dlpt_budget_trans_percentage
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 dlpt_limit
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 forcelimit_cpu_core
-rw-rw-r-- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 hard_userlimit_cpu_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 hard_userlimit_freq_limit_by_others
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 hard_userlimit_max_cpu_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 hard_userlimit_min_cpu_freq
-rw-rw-r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 lcmoff_min_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 ptpod_test
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 retro_min_cpu_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 sysboost_cluster_freq_limit
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 sysboost_cluster_freqidx_limit
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 sysboost_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 thermal_cur_power
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 thermal_limit
-rw-rw---- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 userlimit_cpu_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 userlimit_freq_limit_by_others
-rw-rw---- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 userlimit_max_cpu_freq
-rw-rw---- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 userlimit_min_cpu_freq
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 ut_fix_core_num
-rw-r--r-- 1 root   root   u:object_r:proc_ppm:s0  0 2026-12-15 00:15 ut_fix_freq_idx
--- -rw-rw-r-- 1 root root u:object_r:proc_ppm:s0  0 2026-12-15 00:15 /proc/ppm/enabled
ppm is enabled

--- -rw-rw-r-- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 /proc/ppm/policy_status
[0] PPM_POLICY_PTPOD: enabled
[1] PPM_POLICY_UT: enabled
[2] PPM_POLICY_FORCE_LIMIT: enabled
[3] PPM_POLICY_PWR_THRO: enabled
[4] PPM_POLICY_THERMAL: enabled
[5] PPM_POLICY_DLPT: enabled
[6] PPM_POLICY_HARD_USER_LIMIT: enabled
[7] PPM_POLICY_USER_LIMIT: enabled
[8] PPM_POLICY_LCM_OFF: disabled
[9] PPM_POLICY_SYS_BOOST: disabled

Usage: echo <idx> <1/0> > /proc/ppm/policy_status


--- -rw-r--r-- 1 root root u:object_r:proc_ppm:s0  0 2026-12-15 00:15 /proc/ppm/policy/hard_userlimit_max_cpu_freq
0: min_freq_idx = -1, max_freq_idx = -1
1: min_freq_idx = -1, max_freq_idx = -1
2: min_freq_idx = -1, max_freq_idx = -1

--- -rw-r--r-- 1 root root u:object_r:proc_ppm:s0  0 2026-12-15 00:15 /proc/ppm/policy/hard_userlimit_min_cpu_freq
0: min_freq_idx = -1, max_freq_idx = -1
1: min_freq_idx = -1, max_freq_idx = -1
2: min_freq_idx = -1, max_freq_idx = -1

--- -rw-rw---- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 /proc/ppm/policy/userlimit_max_cpu_freq
(unreadable)

--- -rw-rw---- 1 system system u:object_r:proc_ppm:s0  0 2026-12-15 00:15 /proc/ppm/policy/userlimit_min_cpu_freq
(unreadable)
```

### GPU: devfreq and KGSL

```text
total 0
```

### GPU: MediaTek gpufreq

```text
/proc/gpufreq:
total 0
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_aging_enable
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_dfd_force_dump
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_dfd_test
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_fixed_freq_volt
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_limit_table
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_opp_dump
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_opp_freq
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_opp_stress_test
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_power_stress_test
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_sb_idx
-rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 gpufreq_var_dump

/sys/kernel/ged/hal:
total 0
-r--r----- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 current_freqency
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 custom_boost_gpu_freq
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 custom_upbound_gpu_freq
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 dvfs_loading_mode
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 dvfs_margin_value
-r--r----- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_kpi
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 gpu_boost_level
-r--r----- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_utilization
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 loading_base_dvfs_step
-r--r----- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 opp_logs
-r--r----- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 previous_freqency
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 timer_base_dvfs_margin
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 total_gpu_freq_level_count

/sys/module/ged/parameters:
total 0
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ap_self_frc_detection_rate
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 boost_amp
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 boost_extra
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 boost_gpu_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 boost_upper_bound
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 cpu_boost_policy
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 deboost_reduce
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 enable_cpu_boost
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 enable_game_self_frc_detect
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 enable_gpu_boost
-rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 g_fb_dvfs_threshold
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 g_gpu_timer_based_emu
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_boost_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_force_mdp_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_log_perf_trace_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_log_trace_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_monitor_3D_fence_debug
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_monitor_3D_fence_disable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_monitor_3D_fence_systrace
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 ged_smart_boost
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_block
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_bottom_freq
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_bw_err_debug
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_cust_boost_freq
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_cust_upbound_freq
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_debug_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_dvfs_enable
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_idle
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gpu_loading
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gx_boost_on
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gx_dfps
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gx_fb_dvfs_margin
-rw-rw---- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 gx_force_cpu_boost
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gx_frc_mode
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 gx_game_mode
-rw-rw---- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 gx_top_app_pid
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 is_GED_KPI_enabled
-rw-r--r-- 1 root   root   u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 target_t_cpu_remained
--- -rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 /proc/gpufreq/gpufreq_opp_dump
(unreadable)

--- -rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 /proc/gpufreq/gpufreq_opp_freq
(unreadable)

--- -rw-rw---- 1 root root u:object_r:proc:s0  0 2026-12-15 00:15 /proc/gpufreq/gpufreq_var_dump
(unreadable)

--- -rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 /sys/kernel/ged/hal/custom_upbound_gpu_freq
0

--- -rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 /sys/kernel/ged/hal/custom_boost_gpu_freq
32

--- -r--r----- 1 root root u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 /sys/kernel/ged/hal/current_freqency
(unreadable)

--- -rw-rw-r-- 1 system system u:object_r:sysfs_ged:s0  4096 2026-12-15 00:04 /sys/kernel/ged/hal/total_gpu_freq_level_count
33

--- -r--r----- 1 root root u:object_r:sysfs_ged:s0  4096 2026-12-15 00:15 /sys/kernel/ged/hal/gpu_utilization
(unreadable)
```

### GPU: Mali device

```text
crw-rw-rw- 1 root root u:object_r:gpu_device:s0  10,  40 2026-12-15 00:04 /dev/mali0
lrwxrwxrwx 1 root root u:object_r:sysfs:s0             0 2026-12-15 00:15 /sys/class/misc/mali0 -> ../../devices/platform/13000000.mali/misc/mali0
drwxr-xr-x 6 root root u:object_r:sysfs:s0             0 2026-12-15 00:15 /sys/devices/platform/13000000.mali
drwxr-xr-x 3 root root u:object_r:sysfs:s0             0 2026-12-15 00:15 /sys/devices/platform/13fbb000.mali_dvfs_hint
--- -r--r--r-- 1 root root u:object_r:sysfs:s0  4096 2026-12-15 00:15 /sys/class/misc/mali0/device/gpuinfo
Mali-G77 9 cores r0p1 0x9080

--- -rw-rw-r-- 1 system system u:object_r:sysfs_mali_power_policy:s0  4096 2026-12-15 00:04 /sys/class/misc/mali0/device/power_policy
[coarse_demand] always_on 

--- -rw-r--r-- 1 root root u:object_r:sysfs:s0  4096 2026-12-15 00:15 /sys/class/misc/mali0/device/dvfs_period
100
```
