package com.aure.clustertune.root.host

/**
 * MediaTek (GED/gpufreq) GPU limits. The kernel exposes the cap and floor as
 * level indexes into the OPP table (index 0 is the fastest level), while the
 * rest of the host works in Hz. [MediatekGpuFilesystem] translates at the file
 * boundary so the apply engine can treat these nodes like any other GPU node.
 */
object MediatekGpuNodes {
    const val OPP_DUMP = "/proc/gpufreq/gpufreq_opp_dump"
    const val MAX_PATH = "/sys/kernel/ged/hal/custom_upbound_gpu_freq"
    const val MIN_PATH = "/sys/kernel/ged/hal/custom_boost_gpu_freq"
    const val CURRENT_PATH = "/sys/kernel/ged/hal/current_freqency"
}

/** Maps OPP level indexes (fastest first) to Hz and back. [tableKHz] is in index order. */
class MediatekGpuCodec(val tableKHz: List<Long>) {
    fun hzForIndex(index: Long): Long? {
        val position = index.toIntOrNull() ?: return null
        return tableKHz.getOrNull(position)?.let { it * 1000L }
    }

    fun indexForHz(hz: Long): Int? =
        if (hz <= 0L || hz % 1000L != 0L) null else tableKHz.indexOf(hz / 1000L).takeIf { it >= 0 }

    /** Supported frequencies in Hz, ascending, as the rest of the host expects. */
    fun supportedHz(): List<Long> = tableKHz.map { it * 1000L }.sorted()

    private fun Long.toIntOrNull(): Int? = takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt()

    companion object {
        /** Parses `[00] freq = 836000, vgpu = ...` lines; null unless indexes are contiguous from 0. */
        @JvmStatic
        fun parseOppDump(text: String): MediatekGpuCodec? {
            val levels = Regex("""^\s*\[\s*(\d+)]\s*freq\s*=\s*(\d+)""")
            val entries = text.lineSequence().mapNotNull { line ->
                levels.find(line)?.let { it.groupValues[1].toInt() to it.groupValues[2].toLong() }
            }.toList()
            if (entries.isEmpty() || entries.map { it.first } != entries.indices.toList()) return null
            val table = entries.map { it.second }
            if (table.any { it <= 0L } || table.zipWithNext().any { (a, b) -> a <= b }) return null
            return MediatekGpuCodec(table)
        }
    }
}

/**
 * Presents the MediaTek cap, floor and current-frequency nodes in Hz. Every
 * other path, and every path while [codec] is unset, passes straight through.
 */
class MediatekGpuFilesystem(private val delegate: HostFilesystem) : HostFilesystem {
    @Volatile var codec: MediatekGpuCodec? = null
    @Volatile private var translationError: String? = null

    private fun isLevelNode(path: String) = path == MediatekGpuNodes.MAX_PATH || path == MediatekGpuNodes.MIN_PATH

    override fun read(path: String): String? {
        val codec = codec ?: return delegate.read(path)
        val raw = delegate.read(path) ?: return null
        return when {
            isLevelNode(path) -> raw.toLongOrNull()?.let(codec::hzForIndex)?.toString()
            path == MediatekGpuNodes.CURRENT_PATH ->
                raw.split(Regex("\\s+")).getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L }?.times(1000L)?.toString()
            else -> raw
        }
    }

    override fun write(path: String, value: String): Boolean = mutate(listOf(HostMutation.Write(path, value)))

    override fun mode(path: String) = delegate.mode(path)
    override fun chmod(path: String, mode: Int) = delegate.chmod(path, mode)
    override fun exists(path: String) = delegate.exists(path)
    override fun lastMutationError(): String? = translationError ?: delegate.lastMutationError()
    override fun lastMutationFailure(): Throwable? = delegate.lastMutationFailure()

    override fun mutate(operations: List<HostMutation>): Boolean {
        translationError = null
        val codec = codec ?: return delegate.mutate(operations)
        fun level(value: String): String? =
            value.toLongOrNull()?.let(codec::indexForHz)?.toString()
        val translated = operations.map { operation ->
            when {
                operation is HostMutation.Write && isLevelNode(operation.path) ->
                    HostMutation.Write(operation.path, level(operation.value) ?: return fail(operation.value))
                operation is HostMutation.WriteCandidatesNoReadback && isLevelNode(operation.path) -> {
                    val levels = operation.candidates.mapNotNull(::level)
                    if (levels.isEmpty()) return fail(operation.candidates.joinToString())
                    HostMutation.WriteCandidatesNoReadback(operation.path, levels)
                }
                operation is HostMutation.WritePreferred && isLevelNode(operation.path) -> {
                    val fallback = level(operation.fallback) ?: return fail(operation.fallback)
                    HostMutation.WritePreferred(operation.path, level(operation.preferred) ?: fallback, fallback)
                }
                else -> operation
            }
        }
        return delegate.mutate(translated)
    }

    private fun fail(value: String): Boolean {
        translationError = "GPU frequency $value is not in the OPP table"
        return false
    }
}
