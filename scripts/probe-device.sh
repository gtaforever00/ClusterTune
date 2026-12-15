#!/system/bin/sh
# Read-only probe of CPU/GPU frequency controls. Writes nothing on the device.
# Run from the PC:  adb shell sh < scripts/probe-device.sh | tr -d '\r' > rp4pro-probe.txt
# Then paste the output into docs/rp4pro-probe.md (see its "Reproducing" section).
# Runs as the adb shell user, so "unreadable" may only mean that root is needed.

section() { echo; echo "=== $1"; }

show() {
    for node in "$@"; do
        [ -e "$node" ] || continue
        [ -d "$node" ] && continue
        echo "--- $(ls -lZ "$node" 2>&1)"
        timeout 5 head -c 8192 "$node" 2>/dev/null </dev/null || echo "(unreadable)"
        echo
    done
}

section "Identity"
id
for prop in ro.product.manufacturer ro.product.model ro.product.device \
    ro.soc.manufacturer ro.soc.model ro.vendor.qti.soc_model ro.fota.platform \
    ro.hardware ro.board.platform ro.build.version.release ro.build.version.sdk \
    ro.build.type; do
    echo "$prop=$(getprop "$prop")"
done
uname -r
getenforce

section "PServer"
service check PServerBinder
ps -AZ 2>/dev/null | grep -i pserv | grep -v grep
ls -lZ /system/bin/pservice /system/bin/*[Pp][Ss]erver* 2>/dev/null

section "CPU policies"
for policy in /sys/devices/system/cpu/cpufreq/policy*; do
    show "$policy/affected_cpus" "$policy/related_cpus" \
        "$policy/cpuinfo_min_freq" "$policy/cpuinfo_max_freq" \
        "$policy/scaling_min_freq" "$policy/scaling_max_freq" "$policy/scaling_cur_freq" \
        "$policy/scaling_available_frequencies" "$policy/scaling_available_governors" \
        "$policy/scaling_governor" "$policy/scaling_driver" "$policy/stats/time_in_state"
done

section "MediaTek CPU power management"
ls -lZ /proc/ppm /proc/ppm/policy /proc/cpufreq /proc/cpudvfs /proc/perfmgr 2>/dev/null
show /proc/ppm/enabled /proc/ppm/policy_status \
    /proc/ppm/policy/hard_userlimit_max_cpu_freq /proc/ppm/policy/hard_userlimit_min_cpu_freq \
    /proc/ppm/policy/userlimit_max_cpu_freq /proc/ppm/policy/userlimit_min_cpu_freq

section "GPU: devfreq and KGSL"
ls -lZ /sys/class/devfreq /sys/class/kgsl 2>/dev/null
for entry in /sys/class/devfreq/*; do
    show "$entry/min_freq" "$entry/max_freq" "$entry/cur_freq" \
        "$entry/available_frequencies" "$entry/available_governors" "$entry/governor"
done

section "GPU: MediaTek gpufreq"
ls -lZ /proc/gpufreq /proc/gpufreqv2 /sys/kernel/ged/hal /sys/module/ged/parameters 2>/dev/null
show /proc/gpufreq/gpufreq_opp_dump /proc/gpufreq/gpufreq_opp_freq \
    /proc/gpufreq/gpufreq_var_dump /proc/gpufreq/gpufreq_power_limited \
    /proc/gpufreqv2/gpufreq_status /proc/gpufreqv2/gpu_working_opp_table \
    /proc/gpufreqv2/stack_working_opp_table /proc/gpufreqv2/fix_target_opp_index \
    /proc/gpufreqv2/limit_table \
    /sys/kernel/ged/hal/custom_upbound_gpu_freq /sys/kernel/ged/hal/custom_boost_gpu_freq \
    /sys/kernel/ged/hal/current_freqency /sys/kernel/ged/hal/total_gpu_freq_level_count \
    /sys/kernel/ged/hal/gpu_utilization

section "GPU: Mali device"
ls -dlZ /dev/mali* /sys/class/misc/mali* /sys/devices/platform/*mali* 2>/dev/null
for entry in /sys/class/misc/mali*/device; do
    show "$entry/gpuinfo" "$entry/power_policy" "$entry/dvfs_period"
done
echo; echo "=== Done"
