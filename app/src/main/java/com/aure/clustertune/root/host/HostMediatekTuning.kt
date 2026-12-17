package com.aure.clustertune.root.host

/**
 * Retroid Pocket 4 Pro tuning that goes with every profile except Stock, so clocks can rise under
 * load in Standard mode while the profile's maximums still cap them. It changes no frequency limit
 * and no voltage. [HostGovernorSettings] writes these nodes next to the governors, so they share its
 * journal, rollback and restore. Measurements: docs/rp4pro-standard-mode-tuning.md.
 */
object MediatekTuning {
    class Node(val id: String, val path: String, val stock: String, val tuned: String)

    val NODES = listOf(
        // FPSGO headroom. Stock caps the CPU just above what the current frame rate needs.
        Node("tuning:headroom", "/sys/module/fbt_cpu/parameters/bhr_opp", "1", "15"),
        // How many of CPU 4-6 stay awake.
        Node("tuning:awake-cores", "/sys/devices/system/cpu/cpu4/core_ctl/min_cpus", "2", "3"),
        // GPU load margin. Higher raises the GPU clock at a lower load.
        Node("tuning:gpu-margin", "/sys/kernel/ged/hal/timer_base_dvfs_margin", "30", "37"),
    )

    /** All of [NODES] when this device has every one of them, otherwise none. */
    fun supported(fs: HostFilesystem): List<Node> =
        NODES.takeIf { nodes -> nodes.all { fs.read(it.path)?.trim()?.toIntOrNull() != null } }.orEmpty()

    /**
     * The value to put back later. A tuned value that is already there was left by something else
     * (a test script, say), so the known stock value is used instead.
     */
    fun original(id: String, current: String): String =
        NODES.firstOrNull { it.id == id && it.tuned == current }?.stock ?: current
}
