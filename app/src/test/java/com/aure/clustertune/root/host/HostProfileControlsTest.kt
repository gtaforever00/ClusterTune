package com.aure.clustertune.root.host

import org.junit.Assert.*
import org.junit.Test

class HostProfileControlsTest {
    private class MemoryMinimumStore : MinimumProtectionStore {
        var value: MinimumProtectionRecord? = null
        override fun load() = value
        override fun save(record: MinimumProtectionRecord) { value = record }
    }
    private class MemoryGovernorStore : GovernorSettingsStore {
        var value: GovernorRecord? = null
        override fun load() = value
        override fun save(record: GovernorRecord) { value = record }
    }
    private class Files : HostFilesystem {
        val values = mutableMapOf("/cpu/max" to "1200", "/cpu/min" to "300", "/cpu/governor" to "walt",
            "/gpu/max" to "1200", "/gpu/min" to "300", "/gpu/governor" to "simple_ondemand")
        val modes = values.keys.associateWith { 436 }.toMutableMap()
        val mutations = mutableListOf<String>()
        var failOnce: Pair<String,String>? = null
        var ignoreWrite: Pair<String,String>? = null
        override fun read(path: String) = values[path]
        override fun exists(path: String) = path in values
        override fun mode(path: String) = modes[path]
        override fun chmod(path: String, mode: Int): Boolean {
            if (path !in modes) return false
            mutations += "mode:$path:$mode"; modes[path] = mode; return true
        }
        override fun write(path: String, value: String): Boolean {
            mutations += "write:$path:$value"
            if (failOnce == (path to value)) { failOnce = null; return false }
            if ((modes[path] ?: 0) and 0x80 == 0) return false
            if (ignoreWrite != (path to value)) values[path] = value
            return true
        }
        // Mirror RealHostFilesystem: numeric writes reject names, so governor writes must use WriteName.
        override fun mutate(operations: List<HostMutation>): Boolean {
            operations.forEach { operation ->
                if (operation is HostMutation.Write) require(operation.value.matches(Regex("[0-9]+"))) { "non-numeric Write: $operation" }
                if (operation is HostMutation.WriteName) require(governorNamePattern.matches(operation.value)) { "invalid WriteName: $operation" }
            }
            return super.mutate(operations)
        }
    }
    private class Fixture {
        val fs = Files()
        val minimumStore = MemoryMinimumStore()
        val governorStore = MemoryGovernorStore()
        val engine = HostApplyEngine(fs)
        val minimums = HostMinimumProtection(fs, minimumStore, "boot")
        val governors = HostGovernorSettings(fs, governorStore, "boot")
        val caps = HostCapabilities(listOf(CpuDomain("policy0", "/cpu/min", "/cpu/max", null,
            listOf(300), listOf(300,600,900,1200), 1200,1200,300,
            governorPath = "/cpu/governor", availableGovernors = listOf("walt","performance","powersave"))),
            GpuDomain("gpu", "/gpu/min", "/gpu/max", null, listOf(300,600,900,1200),1200,1200,300,
                governorPath = "/gpu/governor", availableGovernors = listOf("simple_ondemand","performance")))
        fun request(max: Long = 900, min: Long? = null, governor: String? = null, gpuGovernor: String? = null) =
            ApplyRequest(listOf(max), 900, false, cpuIds = listOf("policy0"), cpuMin = listOf(min),
                cpuGovernors = listOf(governor), gpuGovernor = gpuGovernor)
        fun apply(request: ApplyRequest) = governors.applyOrThrow(engine, minimums, caps, request)
    }

    @Test fun `custom minimum and CPU and GPU governors apply together`() {
        val f = Fixture(); f.apply(f.request(min = 600, governor = "performance", gpuGovernor = "performance"))
        assertEquals("600", f.fs.values["/cpu/min"])
        assertEquals("900", f.fs.values["/cpu/max"])
        assertEquals("performance", f.fs.values["/cpu/governor"])
        assertEquals("performance", f.fs.values["/gpu/governor"])
        assertEquals(292, f.fs.mode("/cpu/min"))
        assertEquals(436, f.fs.mode("/cpu/governor"))
    }

    @Test fun `minimum greater than maximum and unsupported governors fail before sysfs mutation`() {
        val f = Fixture()
        for (bad in listOf(f.request(max = 600,min = 900), f.request(min = 123), f.request(governor = "missing"),
            f.request(gpuGovernor = "missing"), f.request(governor = "walt;reboot"))) {
            assertTrue(runCatching { f.apply(bad) }.isFailure)
            assertTrue(f.fs.mutations.isEmpty())
        }
    }

    @Test fun `same minimum and maximum is supported`() {
        val f = Fixture(); f.apply(f.request(max = 600,min = 600))
        assertEquals("600",f.fs.values["/cpu/min"])
        assertEquals("600",f.fs.values["/cpu/max"])
    }

    @Test fun `stock maximum can have an explicitly selected minimum`() {
        val f = Fixture(); f.apply(f.request(max = 1200,min = 600))
        assertEquals("600", f.fs.values["/cpu/min"])
        assertEquals(292, f.fs.mode("/cpu/min"))
    }

    @Test fun `legacy profile restores automatic floor and default governors`() {
        val f = Fixture(); f.apply(f.request(min = 600, governor = "performance", gpuGovernor = "performance"))
        f.apply(f.request())
        assertEquals("300",f.fs.values["/cpu/min"])
        assertEquals("walt",f.fs.values["/cpu/governor"])
        assertEquals("simple_ondemand",f.fs.values["/gpu/governor"])
        assertTrue(f.governorStore.value!!.nodes.isEmpty())
    }

    @Test fun `stock releases a custom floor and restores governor baselines`() {
        val f = Fixture(); f.apply(f.request(min = 600,governor = "performance"))
        f.apply(f.request(max = 1200).copy(gpuMax = 1200,resetToStock = true))
        assertEquals("300",f.fs.values["/cpu/min"])
        assertEquals("walt",f.fs.values["/cpu/governor"])
        assertEquals(436,f.fs.mode("/cpu/min"))
        assertTrue(f.minimumStore.value!!.nodes.isEmpty())
    }

    @Test fun `failed ceiling write restores previous minimum governor and permissions`() {
        val f = Fixture(); f.apply(f.request(max = 600,min = 300,governor = "performance"))
        f.fs.failOnce = "/cpu/max" to "900"
        val failure = runCatching { f.apply(f.request(min = 600,governor = "powersave")) }.exceptionOrNull() as HostApplyFailure
        assertTrue(failure.rollbackComplete)
        assertEquals("600",f.fs.values["/cpu/max"])
        assertEquals("300",f.fs.values["/cpu/min"])
        assertEquals("performance",f.fs.values["/cpu/governor"])
        assertEquals(292,f.fs.mode("/cpu/min"))
    }

    @Test fun `failed first apply returns newly acquired controls to the system`() {
        val f = Fixture(); f.fs.failOnce = "/cpu/max" to "900"
        assertTrue(runCatching { f.apply(f.request(min = 600,governor = "performance")) }.isFailure)
        assertEquals("300",f.fs.values["/cpu/min"])
        assertEquals("walt",f.fs.values["/cpu/governor"])
        assertEquals(436,f.fs.mode("/cpu/min"))
        assertTrue(f.governorStore.value!!.nodes.isEmpty())
        assertTrue(f.minimumStore.value!!.nodes.isEmpty())
    }

    @Test fun `failed governor write leaves clocks untouched`() {
        val f = Fixture(); f.fs.failOnce = "/gpu/governor" to "performance"
        assertTrue(runCatching { f.apply(f.request(min = 600,governor = "performance",gpuGovernor = "performance")) }.isFailure)
        assertEquals("1200",f.fs.values["/cpu/max"])
        assertEquals("300",f.fs.values["/cpu/min"])
        assertEquals("walt",f.fs.values["/cpu/governor"])
    }

    @Test fun `host replacement recovers custom minimum and governors from their journals`() {
        val f = Fixture(); f.apply(f.request(min = 600,governor = "performance",gpuGovernor = "performance"))
        HostMinimumProtection(f.fs,f.minimumStore,"boot").recoverOrThrow(f.caps)
        HostGovernorSettings(f.fs,f.governorStore,"boot").recoverOrThrow(f.caps)
        assertEquals("300",f.fs.values["/cpu/min"])
        assertEquals("walt",f.fs.values["/cpu/governor"])
        assertEquals("simple_ondemand",f.fs.values["/gpu/governor"])
        assertEquals(436,f.fs.mode("/cpu/min"))
    }

    @Test fun `releasing governors preserves another owners subsequent change`() {
        val f = Fixture(); f.apply(f.request(governor = "performance"))
        f.fs.values["/cpu/governor"] = "powersave"
        f.governors.releaseOrThrow(f.caps)
        assertEquals("powersave",f.fs.values["/cpu/governor"])
        assertTrue(f.governorStore.value!!.nodes.isEmpty())
    }

    @Test fun `unverified governor recovery keeps its journal for retry`() {
        val f = Fixture(); f.apply(f.request(governor = "performance"))
        f.fs.ignoreWrite = "/cpu/governor" to "walt"
        assertTrue(runCatching { f.governors.releaseOrThrow(f.caps) }.isFailure)
        assertEquals(1, f.governorStore.value!!.nodes.size)
        f.fs.ignoreWrite = null
        f.governors.releaseOrThrow(f.caps)
        assertEquals("walt", f.fs.values["/cpu/governor"])
        assertTrue(f.governorStore.value!!.nodes.isEmpty())
    }

    /** The three nodes with the values and permissions read from a Retroid Pocket 4 Pro in Standard mode. */
    private fun tunedFixture() = Fixture().also { f ->
        MediatekTuning.NODES.zip(listOf("1" to 436, "2" to 384, "30" to 436)).forEach { (node, stock) ->
            f.fs.values[node.path] = stock.first
            f.fs.modes[node.path] = stock.second
        }
    }
    private fun Fixture.tuning() = MediatekTuning.NODES.map { fs.values[it.path] }
    private fun Fixture.stock() = request(max = 1200).copy(gpuMax = 1200, resetToStock = true)
    private val tuned = listOf("15", "3", "37")
    private val untuned = listOf("1", "2", "30")

    @Test fun `a profile turns the device tuning on and stock turns it off`() {
        val f = tunedFixture(); f.apply(f.request())
        assertEquals(tuned, f.tuning())
        assertEquals("900", f.fs.values["/cpu/max"])
        f.apply(f.request(max = 600)) // Switching profiles keeps the first original.
        assertEquals(tuned, f.tuning())
        f.apply(f.stock())
        assertEquals(untuned, f.tuning())
        assertEquals(listOf(436, 384, 436), MediatekTuning.NODES.map { f.fs.mode(it.path) })
        assertTrue(f.governorStore.value!!.nodes.isEmpty())
    }

    @Test fun `a full speed profile is tuned too`() {
        val f = tunedFixture(); f.apply(f.request(max = 1200))
        assertEquals(tuned, f.tuning())
    }

    @Test fun `tuning changed back by something else is put on again by the next profile`() {
        val f = tunedFixture(); f.apply(f.request())
        f.fs.values[MediatekTuning.NODES[1].path] = "2"
        f.apply(f.request())
        assertEquals(tuned, f.tuning())
    }

    @Test fun `tuning left by something else is not kept as the original`() {
        val f = tunedFixture(); MediatekTuning.NODES.forEach { f.fs.values[it.path] = it.tuned }
        f.apply(f.request()); f.apply(f.stock())
        assertEquals(untuned, f.tuning())
    }

    @Test fun `a refused tuning write rolls everything back`() {
        val f = tunedFixture(); f.fs.failOnce = MediatekTuning.NODES[2].path to "37"
        assertTrue(runCatching { f.apply(f.request()) }.isFailure)
        assertEquals(untuned, f.tuning())
        assertEquals("1200", f.fs.values["/cpu/max"])
    }

    @Test fun `host replacement restores the tuning from its journal`() {
        val f = tunedFixture(); f.apply(f.request())
        HostGovernorSettings(f.fs, f.governorStore, "boot").recoverOrThrow(f.caps)
        assertEquals(untuned, f.tuning())
    }

    @Test fun `a repair puts back headroom that an app switch reset`() {
        val f = tunedFixture(); f.apply(f.request())
        f.fs.values[MediatekTuning.NODES[0].path] = "1" // What PowerHAL writes when a launch boost ends.
        assertEquals(1, f.governors.repairTuningOrThrow(f.caps))
        assertEquals(tuned, f.tuning())
        assertEquals(436, f.fs.mode(MediatekTuning.NODES[0].path))
        assertEquals(0, f.governors.repairTuningOrThrow(f.caps))
        f.apply(f.stock()) // The original survives the repair.
        assertEquals(untuned, f.tuning())
    }

    @Test fun `whether tuning is wanted follows the last profile and survives a host replacement`() {
        val f = tunedFixture()
        assertFalse(f.governors.isTuningWanted)
        f.apply(f.request())
        assertTrue(f.governors.isTuningWanted)
        val replacement = HostGovernorSettings(f.fs, f.governorStore, "boot")
        replacement.recoverOrThrow(f.caps)
        assertTrue(replacement.isTuningWanted)
        replacement.applyOrThrow(f.engine, f.minimums, f.caps, f.stock())
        assertFalse(replacement.isTuningWanted)
    }

    @Test fun `a repair leaves stock alone`() {
        val f = tunedFixture()
        assertEquals(0, f.governors.repairTuningOrThrow(f.caps))
        f.apply(f.request()); f.apply(f.stock())
        assertEquals(0, f.governors.repairTuningOrThrow(f.caps))
        assertEquals(untuned, f.tuning())
    }

    @Test fun `a replaced host repairs the tuning the last profile asked for`() {
        val f = tunedFixture(); f.apply(f.request())
        val replacement = HostGovernorSettings(f.fs, f.governorStore, "boot")
        replacement.recoverOrThrow(f.caps)
        assertEquals(untuned, f.tuning())
        assertEquals(3, replacement.repairTuningOrThrow(f.caps))
        assertEquals(tuned, f.tuning())
        replacement.applyOrThrow(f.engine, f.minimums, f.caps, f.stock())
        assertEquals(untuned, f.tuning())
    }

    @Test fun `a replaced host after a reboot does not repair the tuning`() {
        val f = tunedFixture(); f.apply(f.request())
        MediatekTuning.NODES.zip(untuned).forEach { (node, value) -> f.fs.values[node.path] = value }
        val afterReboot = HostGovernorSettings(f.fs, f.governorStore, "other-boot")
        assertEquals(0, afterReboot.repairTuningOrThrow(f.caps))
        assertEquals(untuned, f.tuning())
    }

    @Test fun `the journal keeps whether tuning is wanted`() {
        val directory = java.nio.file.Files.createTempDirectory("governors").toFile()
        try {
            val node = OwnedGovernor("tuning:headroom", "1", "15", 436)
            FileGovernorSettingsStore(directory).use { it.save(GovernorRecord("boot", listOf(node), tuningWanted = true)) }
            FileGovernorSettingsStore(directory).use { assertEquals(GovernorRecord("boot", listOf(node), true), it.load()) }
            FileGovernorSettingsStore(directory).use { it.save(GovernorRecord("boot", emptyList())) }
            FileGovernorSettingsStore(directory).use { assertFalse(it.load()!!.tuningWanted) }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun `auto tune steps leave the tuning alone`() {
        val f = tunedFixture(); f.apply(f.request())
        f.apply(ApplyRequest(listOf(600), null, false, cpuIds = listOf("policy0"), maximumsOnly = true))
        assertEquals(tuned, f.tuning())
    }

    @Test fun `a device without every tuning node is left alone`() {
        val f = tunedFixture(); f.fs.values.remove(MediatekTuning.NODES[0].path)
        f.apply(f.request())
        assertEquals(listOf(null, "2", "30"), f.tuning())
    }

    @Test fun `auto tune maximum only steps cannot mutate optional controls`() {
        val f = Fixture()
        for (bad in listOf(f.request(min = 300), f.request(governor = "performance"),f.request(gpuGovernor = "performance"))) {
            assertTrue(f.engine.applyMaxOnly(f.caps,bad.copy(maximumsOnly = true)).isFailure)
            assertTrue(f.fs.mutations.isEmpty())
        }
    }
}
