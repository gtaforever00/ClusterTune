package com.aure.clustertune.root.host

import android.os.Process
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

internal val governorNamePattern = Regex("[A-Za-z0-9_-]{1,64}")

internal fun parseHostGovernors(raw: String?): List<String> = raw.orEmpty().split(Regex("\\s+"))
    .filter { governorNamePattern.matches(it) }.distinct().take(64)

internal fun validateHostProfileControls(capabilities: HostCapabilities, request: ApplyRequest, ceilings: List<Long>) {
    require(request.cpuMin.isEmpty() || request.cpuMin.size == capabilities.cpus.size) { "CPU minimum count mismatch" }
    require(request.cpuGovernors.isEmpty() || request.cpuGovernors.size == capabilities.cpus.size) { "CPU governor count mismatch" }
    require(!request.maximumsOnly || (request.cpuMin.all { it == null } && request.cpuGovernors.all { it == null } && request.gpuGovernor == null)) {
        "Auto Tune maximum-only requests cannot change minimums or governors"
    }
    capabilities.cpus.forEachIndexed { index, cpu ->
        request.cpuMin.getOrNull(index)?.let { minimum ->
            require(minimum > 0 && minimum <= ceilings[index] && minimum in (cpu.minimumCandidates + cpu.supportedFrequencies)) {
                "unsupported minimum or minimum exceeds maximum for ${cpu.id}"
            }
        }
        request.cpuGovernors.getOrNull(index)?.let { governor ->
            require(cpu.governorPath != null && governorNamePattern.matches(governor) && governor in cpu.availableGovernors) {
                "unsupported CPU governor for ${cpu.id}: $governor"
            }
        }
    }
    request.gpuGovernor?.let { governor ->
        require(capabilities.gpu?.let { it.governorPath != null && governorNamePattern.matches(governor) && governor in it.availableGovernors } == true) {
            "unsupported GPU governor: $governor"
        }
    }
}

internal data class OwnedGovernor(val id: String, val original: String, val applied: String, val mode: Int)
/** [tuningWanted]: the last profile asked for [MediatekTuning], which [HostGovernorSettings.repairTuningOrThrow] puts back. */
internal data class GovernorRecord(val bootId: String, val nodes: List<OwnedGovernor>, val tuningWanted: Boolean = false)
internal interface GovernorSettingsStore {
    fun load(): GovernorRecord?
    fun save(record: GovernorRecord)
}

/** A separate root-private journal also covers an interrupted governor write or a killed host. */
internal class FileGovernorSettingsStore(private val directory: File) : GovernorSettingsStore, AutoCloseable {
    private val file = RandomAccessFile(File(directory, "lock"), "rw")
    private val lock = try { checkNotNull(file.channel.tryLock()) { "another host owns governor settings" } }
        catch (failure: Throwable) { file.close(); throw failure }

    override fun load(): GovernorRecord? {
        val journal = File(directory, "governors.properties")
        if (!journal.exists()) return null
        require(journal.length() <= 32_768) { "invalid governor journal size" }
        val p = Properties().apply { journal.inputStream().use(::load) }
        require(p.getProperty("version") == "1") { "unknown governor journal format" }
        val count = p.getProperty("count").toInt()
        require(count in 0..65) { "invalid governor count" }
        return GovernorRecord(requireNotNull(p.getProperty("boot")), (0 until count).map { i ->
            OwnedGovernor(requireNotNull(p.getProperty("id.$i")), requireNotNull(p.getProperty("original.$i")),
                requireNotNull(p.getProperty("applied.$i")), p.getProperty("mode.$i").toInt())
        }, p.getProperty("tuning") == "1")
    }

    override fun save(record: GovernorRecord) {
        val p = Properties().apply {
            setProperty("version", "1"); setProperty("boot", record.bootId); setProperty("count", record.nodes.size.toString())
            setProperty("tuning", if (record.tuningWanted) "1" else "0")
            record.nodes.forEachIndexed { i, node ->
                setProperty("id.$i", node.id); setProperty("original.$i", node.original)
                setProperty("applied.$i", node.applied); setProperty("mode.$i", node.mode.toString())
            }
        }
        val temporary = File(directory, "governors.tmp")
        FileOutputStream(temporary).use { output -> p.store(output, "ClusterTune governor ownership"); output.fd.sync() }
        Files.move(temporary.toPath(), File(directory, "governors.properties").toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
    override fun close() { lock.release(); file.close() }
}

/**
 * Applies governors on existing profile events only; unspecified governors release our override.
 * [MediatekTuning] nodes are handled the same way: every profile but Stock asks for them.
 */
class HostGovernorSettings internal constructor(
    private val fs: HostFilesystem,
    private val store: GovernorSettingsStore,
    private val bootId: String,
) : AutoCloseable {
    private val owned = linkedMapOf<String, OwnedGovernor>()
    private var recovered = false
    private var tuningWanted = false
    private fun paths(capabilities: HostCapabilities): Map<String, String> = buildMap {
        capabilities.cpus.forEach { cpu -> cpu.governorPath?.let { put(cpu.id, it) } }
        capabilities.gpu?.let { gpu -> gpu.governorPath?.let { put("gpu:${gpu.id}", it) } }
        MediatekTuning.supported(fs).forEach { put(it.id, it.path) }
    }
    private fun persist() = store.save(GovernorRecord(bootId, owned.values.toList(), tuningWanted))

    /** Whether the last profile asked for [MediatekTuning]; known after [recoverOrThrow]. */
    val isTuningWanted: Boolean @Synchronized get() = tuningWanted

    @Synchronized
    fun recoverOrThrow(capabilities: HostCapabilities) {
        if (recovered) return
        store.load()?.takeIf { it.bootId == bootId }?.let { record ->
            tuningWanted = record.tuningWanted
            val allowed = paths(capabilities)
            require(record.nodes.map { it.id }.distinct().size == record.nodes.size)
            record.nodes.forEach { node ->
                require(node.id in allowed && governorNamePattern.matches(node.original) && governorNamePattern.matches(node.applied) && node.mode in 0..511) {
                    "invalid governor recovery record"
                }
                owned[node.id] = node
            }
        }
        releaseOrThrow(capabilities)
        persist()
        recovered = true
    }

    @Synchronized
    fun applyOrThrow(engine: HostApplyEngine, minimums: HostMinimumProtection?, capabilities: HostCapabilities, request: ApplyRequest) {
        recoverOrThrow(capabilities)
        engine.validateProfileTargets(capabilities, request) // All domains validated before mutation.
        if (request.maximumsOnly) {
            HostProfileApplyDispatcher.applyOrThrow(engine, capabilities, request)
            return
        }
        val allowed = paths(capabilities)
        val desired = buildMap<String, String> {
            capabilities.cpus.forEachIndexed { index, cpu -> request.cpuGovernors.getOrNull(index)?.let { put(cpu.id, it) } }
            capabilities.gpu?.let { gpu -> request.gpuGovernor?.let { put("gpu:${gpu.id}", it) } }
            if (!request.resetToStock) MediatekTuning.NODES.forEach { if (it.id in allowed) put(it.id, it.tuned) }
        }
        val wantsTuning = MediatekTuning.NODES.any { it.id in desired }
        if (desired.isEmpty() && owned.isEmpty()) {
            if (tuningWanted) { tuningWanted = false; persist() }
            if (minimums != null) minimums.applyOrThrow(engine, capabilities, request)
            else HostProfileApplyDispatcher.applyOrThrow(engine, capabilities, request)
            return
        }
        val previous = owned.toMap()
        data class Change(val id: String, val path: String, val before: String, val target: String, val mode: Int)
        val changes = (desired.keys + owned.keys).mapNotNull { id ->
            val path = allowed[id] ?: error("governor disappeared for $id")
            val current = fs.read(path)?.trim() ?: error("cannot read governor for $id")
            val mode = fs.mode(path) ?: error("cannot read governor permissions for $id")
            val node = owned[id]
            if (id !in desired && node != null && (current != node.applied || mode !in setOf(node.mode, node.mode or 0x80))) {
                // Another owner changed the governor: preserve it instead of replaying our baseline.
                owned.remove(id)
                null
            } else {
                require(governorNamePattern.matches(current) && mode and 0x92 != 0) { "governor is not writable for $id" }
                Change(id, path, current, desired[id] ?: node!!.original, mode)
            }
        }
        val attempted = mutableListOf<Change>()
        try {
            changes.forEach { change ->
                val original = owned[change.id]
                owned[change.id] = OwnedGovernor(change.id, original?.original ?: MediatekTuning.original(change.id, change.before), change.target, original?.mode ?: change.mode)
                persist() // Write-ahead ownership before a command may run.
                attempted += change
                check(fs.mutate(listOf(HostMutation.Chmod(change.path, change.mode or 0x80),
                    HostMutation.WriteName(change.path, change.target), HostMutation.Chmod(change.path, change.mode)))) {
                    "cannot set governor for ${change.id}: ${fs.lastMutationError()}"
                }
                check(fs.read(change.path)?.trim() == change.target && fs.mode(change.path) == change.mode) { "governor verification failed for ${change.id}" }
            }
            val frequencyRequest = request.copy(cpuGovernors = emptyList(), gpuGovernor = null)
            if (minimums != null) minimums.applyOrThrow(engine, capabilities, frequencyRequest)
            else HostProfileApplyDispatcher.applyOrThrow(engine, capabilities, frequencyRequest)
        } catch (failure: Throwable) {
            val rollback = runCatching {
                attempted.asReversed().forEach { change ->
                    check(fs.read(change.path)?.trim() in setOf(change.target, change.before) && fs.mode(change.path) in setOf(change.mode, change.mode or 0x80)) {
                        "external governor change during rollback for ${change.id}"
                    }
                    check(fs.mutate(listOf(HostMutation.Chmod(change.path, change.mode or 0x80),
                        HostMutation.WriteName(change.path, change.before), HostMutation.Chmod(change.path, change.mode)))) { "governor rollback failed for ${change.id}" }
                    check(fs.read(change.path)?.trim() == change.before && fs.mode(change.path) == change.mode) { "governor rollback verification failed for ${change.id}" }
                }
                owned.clear(); owned.putAll(previous); persist()
            }
            val original = failure as? HostApplyFailure
            throw HostApplyFailure(if (rollback.isFailure) HostApplyPhase.ROLLBACK else original?.phase ?: HostApplyPhase.MUTATION,
                attempted.isNotEmpty() || original?.mutationStarted == true,
                rollback.isSuccess && (original?.rollbackComplete != false), original?.indeterminate ?: false,
                "Governor/profile update failed: ${failure.message}" + (rollback.exceptionOrNull()?.let { "; ${it.message}" } ?: ""), failure)
        }
        owned.keys.retainAll(desired.keys)
        tuningWanted = wantsTuning
        persist()
    }

    /**
     * Puts [MediatekTuning] back where something else changed it while a profile wants it, and returns
     * how many nodes it wrote. On the Retroid Pocket 4 Pro the headroom is reset after every launch
     * boost, and a replaced host has released the tuning (see docs/rp4pro-app-tests.md). The host runs
     * it on app switches, on wake and every few seconds ([HostTuningWatch]).
     */
    @Synchronized
    fun repairTuningOrThrow(capabilities: HostCapabilities): Int {
        recoverOrThrow(capabilities)
        if (!tuningWanted) return 0
        var repaired = 0
        MediatekTuning.supported(fs).forEach { node ->
            val current = fs.read(node.path)?.trim() ?: return@forEach
            if (current == node.tuned) return@forEach
            val mode = fs.mode(node.path) ?: error("cannot read tuning permissions for ${node.id}")
            require(governorNamePattern.matches(current) && mode and 0x92 != 0) { "tuning is not writable for ${node.id}" }
            val original = owned[node.id]
            owned[node.id] = OwnedGovernor(node.id, original?.original ?: MediatekTuning.original(node.id, current), node.tuned, original?.mode ?: mode)
            persist() // Write-ahead ownership before a command may run.
            check(fs.mutate(listOf(HostMutation.Chmod(node.path, mode or 0x80),
                HostMutation.WriteName(node.path, node.tuned), HostMutation.Chmod(node.path, mode)))) {
                "cannot repair tuning for ${node.id}: ${fs.lastMutationError()}"
            }
            check(fs.read(node.path)?.trim() == node.tuned) { "tuning repair verification failed for ${node.id}" }
            repaired++
        }
        return repaired
    }

    @Synchronized
    fun releaseOrThrow(capabilities: HostCapabilities) {
        val allowed = paths(capabilities)
        owned.toMap().forEach { (id, node) ->
            val path = allowed[id] ?: error("governor disappeared for $id")
            if (fs.read(path)?.trim() == node.applied && fs.mode(path) in setOf(node.mode, node.mode or 0x80)) {
                check(fs.mutate(listOf(HostMutation.Chmod(path, node.mode or 0x80),
                    HostMutation.WriteName(path, node.original), HostMutation.Chmod(path, node.mode)))) { "governor recovery pending for $id" }
                check(fs.read(path)?.trim() == node.original && fs.mode(path) == node.mode) { "governor recovery verification failed for $id" }
            }
            owned.remove(id)
            persist()
        }
    }

    override fun close() { (store as? AutoCloseable)?.close() }

    companion object {
        @JvmStatic fun createIfSupported(fs: HostFilesystem, ownerUid: Int): HostGovernorSettings? {
            if (Process.myUid() != 0) return null
            val directory = File("/data/local/tmp/clustertune-governors-$ownerUid")
            if (!directory.exists()) Os.mkdir(directory.path, 448)
            val stat = Os.lstat(directory.path)
            check(stat.st_uid == 0 && stat.st_mode and 0xf000 == 0x4000 && stat.st_mode and 511 == 448) { "untrusted governor recovery directory" }
            return HostGovernorSettings(fs, FileGovernorSettingsStore(directory),
                requireNotNull(fs.read("/proc/sys/kernel/random/boot_id")))
        }
    }
}
