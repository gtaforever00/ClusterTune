package com.aure.clustertune.root.host

/**
 * MediaTek PPM (`/proc/ppm`) CPU limits.
 *
 * On the Retroid Pocket 4 Pro, `scaling_max_freq` is clamped up to a floor that Retroid's own
 * code raises and restores within about a second, and the Performance and High modes pin the
 * clusters. The PPM hard user limit is the one lever that holds below that floor, once the UT
 * policy that applies the pin is off. See docs/rp4pro-hard-limit-lock-tests.md.
 *
 * [MediatekPpmFilesystem] presents each policy's `scaling_max_freq` and `scaling_min_freq` as
 * those limits, in kHz, so the apply engine treats them like any other CPU node. It also presents
 * `scaling_cur_freq` as the clock the MediaTek driver is running, because the cpufreq value
 * includes Retroid's floor request and can read above the limit in force.
 */
object MediatekPpmNodes {
    const val HARD_MAX = "/proc/ppm/policy/hard_userlimit_max_cpu_freq"
    const val HARD_MIN = "/proc/ppm/policy/hard_userlimit_min_cpu_freq"
    const val POLICY_STATUS = "/proc/ppm/policy_status"
    const val POLICY_LIST = "/proc/ppm/dump_policy_list"
    const val UT_POLICY = "PPM_POLICY_UT"

    /**
     * Per-cluster driver nodes. `cpufreq_oppidx` holds the frequency table (first line
     * `cpufreq_oppidx = N`, then `<index>  (<kHz>, <voltage>)`) and identifies the cluster. Its
     * index is the cpufreq request, which sticks at the floor on an idle cluster, so the clock
     * comes from `cpufreq_freq` beside it (for example `1524500 KHz`).
     */
    val CPUFREQ_OPPIDX = listOf("LL", "L", "B").map { "/proc/cpufreq/MT_CPU_DVFS_$it/cpufreq_oppidx" }
    const val OPPIDX_FILE = "cpufreq_oppidx"
    const val FREQ_FILE = "cpufreq_freq"

    fun dvfsTable(cluster: Int) = "/proc/ppm/dump_cluster_${cluster}_dvfs_table"
}

/** A pair of frequency indexes; -1 means no limit. Index 0 is the fastest level. */
data class PpmLimit(val minIndex: Int, val maxIndex: Int)

object MediatekPpmParsers {
    private val hardLimit = Regex("""^\s*(\d+):\s*min_freq_idx\s*=\s*(-?\d+),\s*max_freq_idx\s*=\s*(-?\d+)""")
    private val finalLimit = Regex("""^\s*cluster\s+(\d+):\s*\((-?\d+)\)\((-?\d+)\)""")
    private val oppCurrent = Regex("""cpufreq_oppidx\s*=\s*(\d+)""")
    private val driverFreq = Regex("""^\s*(\d+)""")
    private val oppRow = Regex("""^\s*(\d+)\s+\((\d+),\s*\d+\)""")
    private val policy = Regex("""^\s*\[(\d+)]\s+(\w+):\s*(enabled|disabled)""")

    /** A cluster's frequencies in kHz, fastest first; null unless strictly descending. */
    @JvmStatic
    fun parseDvfsTable(text: String): List<Long>? {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val table = tokens.map { it.toLongOrNull() ?: return null }
        if (table.size < 2 || table.any { it <= 0L } || table.zipWithNext().any { (a, b) -> a <= b }) return null
        return table
    }

    /** `<cluster>: min_freq_idx = N, max_freq_idx = M` lines, keyed by cluster. */
    @JvmStatic
    fun parseHardLimits(text: String): Map<Int, PpmLimit> =
        text.lineSequence().mapNotNull { line ->
            hardLimit.find(line)?.destructured?.let { (cluster, min, max) ->
                cluster.toInt() to PpmLimit(min.toInt(), max.toInt())
            }
        }.toMap()

    /** The `Final limit:` block of `dump_policy_list`: limits after every policy is combined. */
    @JvmStatic
    fun parseFinalLimits(text: String): Map<Int, PpmLimit> {
        val lines = text.lineSequence().dropWhile { !it.trim().startsWith("Final limit") }.drop(1)
        val result = LinkedHashMap<Int, PpmLimit>()
        for (line in lines) {
            val match = finalLimit.find(line) ?: break
            val (cluster, min, max) = match.destructured
            result[cluster.toInt()] = PpmLimit(min.toInt(), max.toInt())
        }
        return result
    }

    /**
     * The driver's frequency table (kHz, fastest first) and its current index from a
     * `cpufreq_oppidx` node. Null unless the index is in a table of consecutive indexes from 0.
     * Voltages in the table are ignored.
     */
    @JvmStatic
    fun parseOppIdx(text: String): Pair<Int, List<Long>>? {
        val current = oppCurrent.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val rows = text.lineSequence().mapNotNull { line ->
            oppRow.find(line)?.destructured?.let { (index, kHz) -> index.toInt() to kHz.toLong() }
        }.toList()
        if (rows.size < 2 || rows.withIndex().any { (i, row) -> row.first != i } || current !in rows.indices) return null
        val table = rows.map { it.second }
        if (table.any { it <= 0L } || table.zipWithNext().any { (a, b) -> a <= b }) return null
        return current to table
    }

    /** The kHz in a `cpufreq_freq` node (`1524500 KHz`), or null. */
    @JvmStatic
    fun parseDriverFreq(text: String): Long? =
        driverFreq.find(text)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }

    /** The table entry nearest [kHz]; the driver reports a few hundred Hz below its table. */
    @JvmStatic
    fun nearest(table: List<Long>, kHz: Long): Long? = table.minByOrNull { Math.abs(it - kHz) }

    /** Index and state of the named policy in `policy_status`, or null when it is not listed. */
    @JvmStatic
    fun parsePolicy(text: String, name: String): Pair<Int, Boolean>? =
        text.lineSequence().mapNotNull { line ->
            policy.find(line)?.takeIf { it.groupValues[2] == name }
                ?.let { it.groupValues[1].toInt() to (it.groupValues[3] == "enabled") }
        }.firstOrNull()
}

/** One PPM cluster and its frequency table in kHz, fastest first (index 0). */
class MediatekPpmCluster(val index: Int, val tableKHz: List<Long>) {
    val hardwareMax: Long get() = tableKHz.first()
    val hardwareMin: Long get() = tableKHz.last()
    fun kHzForIndex(level: Int): Long? = tableKHz.getOrNull(level)
    fun indexForKHz(kHz: Long): Int? = tableKHz.indexOf(kHz).takeIf { it >= 0 }
}

/** A cpufreq policy directory and the frequencies (kHz) it advertises, in any order. */
class MediatekPpmPolicy(val directory: String, val frequenciesKHz: List<Long>)

/**
 * Presents `<policy>/scaling_max_freq` and `scaling_min_freq` as the PPM hard user limit.
 *
 * - Reading the maximum gives the limit in force. If another policy overrides it (a higher
 *   frequency than requested in `Final limit`), the higher frequency is reported, so the engine's
 *   verification fails instead of trusting a limit that is not applied. No limit reads as the
 *   hardware maximum.
 * - Reading the minimum gives the hard minimum, or the hardware minimum when none is set. This
 *   hides Retroid's own floor, which the hard limit overrides.
 * - Writing the hardware maximum or minimum clears that limit. Any other value must be in the
 *   cluster's table.
 * - While any limit is set, the UT policy is turned off. Its pin in Performance and High modes
 *   otherwise overrides the hard limit. Once no limit remains it is turned back on.
 *
 * - Reading `scaling_cur_freq` gives the driver's current clock when the matching
 *   `cpufreq_freq` node under `/proc/cpufreq/MT_CPU_DVFS_<cluster>` is found by frequency table, snapped to the nearest
 *   table entry; otherwise it passes through.
 *
 * Every other path, and every path while unconfigured, passes straight through.
 */
class MediatekPpmFilesystem(private val delegate: HostFilesystem) : HostFilesystem {
    private class Config(
        val maxNodes: Map<String, MediatekPpmCluster>,
        val minNodes: Map<String, MediatekPpmCluster>,
        /** `scaling_cur_freq` path to the driver clock node and the frequency table it is snapped to. */
        val clockNodes: Map<String, Pair<String, List<Long>>>,
    )

    @Volatile private var config: Config? = null
    @Volatile private var translationError: String? = null

    val active: Boolean get() = config != null

    /**
     * Enables the translation when every policy matches one PPM cluster table and the nodes needed
     * to apply and verify a limit exist. All or nothing; returns whether it is now active.
     */
    fun discover(policies: List<MediatekPpmPolicy>): Boolean {
        config = null
        if (policies.isEmpty()) return false
        val hard = delegate.read(MediatekPpmNodes.HARD_MAX)?.let(MediatekPpmParsers::parseHardLimits) ?: return false
        if (!delegate.exists(MediatekPpmNodes.HARD_MIN) || hard.isEmpty()) return false
        val status = delegate.read(MediatekPpmNodes.POLICY_STATUS) ?: return false
        MediatekPpmParsers.parsePolicy(status, MediatekPpmNodes.UT_POLICY) ?: return false
        val final = delegate.read(MediatekPpmNodes.POLICY_LIST)?.let(MediatekPpmParsers::parseFinalLimits) ?: return false
        val tables = hard.keys.sorted().associateWith { cluster ->
            delegate.read(MediatekPpmNodes.dvfsTable(cluster))?.let(MediatekPpmParsers::parseDvfsTable)
                ?.let { MediatekPpmCluster(cluster, it) } ?: return false
        }
        val matched = LinkedHashMap<MediatekPpmPolicy, MediatekPpmCluster>()
        for (policy in policies) {
            val frequencies = policy.frequenciesKHz.sortedDescending()
            val cluster = tables.values.singleOrNull { it.tableKHz == frequencies } ?: return false
            if (cluster.index !in final || matched.values.any { it.index == cluster.index }) return false
            matched[policy] = cluster
        }
        val clockNodes = LinkedHashMap<String, Pair<String, List<Long>>>()
        for (policy in policies) {
            val frequencies = policy.frequenciesKHz.sortedDescending()
            val node = MediatekPpmNodes.CPUFREQ_OPPIDX.singleOrNull { path ->
                delegate.read(path)?.let(MediatekPpmParsers::parseOppIdx)?.second == frequencies
            }
            val clock = node?.replace(MediatekPpmNodes.OPPIDX_FILE, MediatekPpmNodes.FREQ_FILE)
            if (clock != null && delegate.exists(clock)) {
                clockNodes["${policy.directory}/scaling_cur_freq"] = clock to frequencies
            }
        }
        config = Config(
            maxNodes = matched.entries.associate { "${it.key.directory}/scaling_max_freq" to it.value },
            minNodes = matched.entries.associate { "${it.key.directory}/scaling_min_freq" to it.value },
            clockNodes = clockNodes,
        )
        return true
    }

    override fun read(path: String): String? {
        val config = config ?: return delegate.read(path)
        config.maxNodes[path]?.let { return readMaximum(it) }
        config.minNodes[path]?.let { return readMinimum(it) }
        config.clockNodes[path]?.let { (node, table) -> readDriverClock(node, table)?.let { return it } }
        return delegate.read(path)
    }

    /**
     * The frequency the driver is running, from its own table. `scaling_cur_freq` is the cpufreq
     * request, which includes the OEM floor and can exceed the limit in force. Null falls back to it.
     */
    private fun readDriverClock(node: String, table: List<Long>): String? =
        delegate.read(node)?.let(MediatekPpmParsers::parseDriverFreq)
            ?.let { MediatekPpmParsers.nearest(table, it) }?.toString()

    private fun readMaximum(cluster: MediatekPpmCluster): String? {
        val limit = hardLimit(cluster) ?: return null
        if (limit.maxIndex < 0) return cluster.hardwareMax.toString()
        val requested = cluster.kHzForIndex(limit.maxIndex) ?: return null
        val effective = delegate.read(MediatekPpmNodes.POLICY_LIST)
            ?.let(MediatekPpmParsers::parseFinalLimits)?.get(cluster.index)?.maxIndex
        // A lower index is a higher frequency: something above us is overriding the limit.
        val overridden = effective != null && effective in 0 until limit.maxIndex
        return (if (overridden) cluster.kHzForIndex(effective!!) else requested)?.toString()
    }

    private fun readMinimum(cluster: MediatekPpmCluster): String? {
        val limit = hardLimit(cluster) ?: return null
        if (limit.minIndex < 0) return cluster.hardwareMin.toString()
        return cluster.kHzForIndex(limit.minIndex)?.toString()
    }

    private fun hardLimit(cluster: MediatekPpmCluster): PpmLimit? =
        delegate.read(MediatekPpmNodes.HARD_MAX)?.let(MediatekPpmParsers::parseHardLimits)?.get(cluster.index)

    override fun write(path: String, value: String): Boolean = mutate(listOf(HostMutation.Write(path, value)))
    override fun mode(path: String) = delegate.mode(path)
    override fun chmod(path: String, mode: Int) = delegate.chmod(path, mode)
    override fun exists(path: String) = delegate.exists(path)
    override fun lastMutationError(): String? = translationError ?: delegate.lastMutationError()
    override fun lastMutationFailure(): Throwable? = delegate.lastMutationFailure()

    override fun mutate(operations: List<HostMutation>): Boolean {
        translationError = null
        val config = config ?: return delegate.mutate(operations)
        val pending = ArrayList<HostMutation>()
        fun flush(): Boolean {
            if (pending.isEmpty()) return true
            val ok = delegate.mutate(pending.toList())
            pending.clear()
            return ok
        }
        var touched = false
        for (operation in operations) {
            val target = limitTarget(config, operation)
            if (target == null) {
                pending += operation
                continue
            }
            if (!flush()) return false
            touched = true
            if (!applyLimit(target.cluster, target.isMaximum, target.candidates)) return false
            if (target.isMaximum) resetRawMaximum(target.path, target.cluster)
        }
        if (!flush()) return false
        return !touched || reconcileUt()
    }

    private class LimitTarget(val path: String, val cluster: MediatekPpmCluster, val isMaximum: Boolean, val candidates: List<String>)

    private fun limitTarget(config: Config, operation: HostMutation): LimitTarget? {
        val (path, candidates) = when (operation) {
            is HostMutation.Write -> operation.path to listOf(operation.value)
            is HostMutation.WriteCandidatesNoReadback -> operation.path to operation.candidates
            is HostMutation.WritePreferred -> operation.path to listOf(operation.preferred, operation.fallback)
            else -> return null
        }
        config.maxNodes[path]?.let { return LimitTarget(path, it, true, candidates) }
        config.minNodes[path]?.let { return LimitTarget(path, it, false, candidates) }
        return null
    }

    /** Applies the first candidate the kernel accepts and that reads back as the requested index. */
    private fun applyLimit(cluster: MediatekPpmCluster, isMaximum: Boolean, candidates: List<String>): Boolean {
        val node = if (isMaximum) MediatekPpmNodes.HARD_MAX else MediatekPpmNodes.HARD_MIN
        for (candidate in candidates) {
            val kHz = candidate.toLongOrNull() ?: continue
            val clears = if (isMaximum) kHz >= cluster.hardwareMax else kHz <= cluster.hardwareMin
            val level = if (clears) -1 else cluster.indexForKHz(kHz) ?: continue
            val accepted = delegate.mutate(
                listOf(HostMutation.WriteLine(node, "${cluster.index} ${if (clears) "-1" else kHz.toString()}")),
            )
            val stored = hardLimit(cluster)?.let { if (isMaximum) it.maxIndex else it.minIndex }
            if (accepted && stored == level) return true
        }
        translationError = "CPU limit ${candidates.joinToString()} was not accepted for PPM cluster ${cluster.index}"
        return false
    }

    /**
     * Puts the real `scaling_max_freq` back to the hardware maximum so the hard limit is the only
     * cap. Retroid raises a raw maximum that sits below its floor when the mode changes (for
     * example policy4 1500000 becomes 1740000 in High mode) and never lowers it again, so a stale
     * raw value would otherwise survive Stock. Best effort: the limit is already applied and
     * verified through the hard limit, so a refused write is not an error.
     *
     * Returns whether a stale value was replaced.
     */
    private fun resetRawMaximum(path: String, cluster: MediatekPpmCluster): Boolean {
        val hardware = cluster.hardwareMax.toString()
        val current = delegate.read(path)?.trim() ?: return false
        return current != hardware && delegate.write(path, hardware)
    }

    /**
     * Puts back raw maximums that got stuck without a profile being applied, and returns how many.
     * When Retroid's floor drops (screen off, or a read of a broken thermal zone), the raw maximum
     * follows whatever temporary cap is in force, and the returning floor leaves it there. Reads of
     * the maximum report the hard limit, so this state is otherwise invisible to the app. The hard
     * limits themselves are not touched. See docs/rp4pro-cpu-mode-quirks.md, quirk 16.
     */
    fun repairRawMaximums(): Int =
        config?.maxNodes.orEmpty().count { (path, cluster) -> resetRawMaximum(path, cluster) }

    /** Keeps UT off while any hard limit is set, and turns it back on once none is. */
    private fun reconcileUt(): Boolean {
        val limits = delegate.read(MediatekPpmNodes.HARD_MAX)?.let(MediatekPpmParsers::parseHardLimits)
        val ut = delegate.read(MediatekPpmNodes.POLICY_STATUS)
            ?.let { MediatekPpmParsers.parsePolicy(it, MediatekPpmNodes.UT_POLICY) }
        if (limits == null || ut == null) {
            translationError = "cannot read PPM policy state"
            return false
        }
        val wantEnabled = limits.values.none { it.minIndex >= 0 || it.maxIndex >= 0 }
        val (index, enabled) = ut
        if (enabled == wantEnabled) return true
        val ok = delegate.mutate(listOf(HostMutation.WriteLine(MediatekPpmNodes.POLICY_STATUS, "$index ${if (wantEnabled) 1 else 0}")))
        val now = delegate.read(MediatekPpmNodes.POLICY_STATUS)
            ?.let { MediatekPpmParsers.parsePolicy(it, MediatekPpmNodes.UT_POLICY) }?.second
        if (ok && now == wantEnabled) return true
        translationError = "cannot ${if (wantEnabled) "re-enable" else "disable"} the PPM UT policy"
        return false
    }
}
