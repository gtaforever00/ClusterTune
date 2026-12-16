package com.aure.clustertune.root.host

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures are the Retroid Pocket 4 Pro captures in docs/rp4pro-hard-limit-lock-tests.md and
 * docs/rp4pro-cpu-mode-quirks.md (frequency tables, hard limit lines, `Final limit` block,
 * `policy_status`). The captures were joined with `;`, so line breaks are restored here.
 */
class HostMediatekPpmTest {
    private val table0 = listOf(2000000L, 1800000L, 1725000L, 1625000L, 1525000L, 1450000L, 1350000L, 1250000L, 1075000L, 1000000L, 925000L, 850000L, 750000L, 675000L, 600000L, 500000L)
    private val table1 = listOf(2600000L, 2507000L, 2354000L, 2200000L, 1985000L, 1855000L, 1740000L, 1624000L, 1537000L, 1451000L, 1335000L, 1162000L, 1046000L, 902000L, 700000L, 437000L)
    private val table2 = listOf(2600000L, 2529000L, 2410000L, 2292000L, 2127000L, 2032000L, 1938000L, 1820000L, 1745000L, 1632000L, 1482000L, 1370000L, 1258000L, 1108000L, 921000L, 659000L)

    private val policyStatusText = """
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
    """.trimIndent()

    private val noLimitText = """
        0: min_freq_idx = -1, max_freq_idx = -1
        1: min_freq_idx = -1, max_freq_idx = -1
        2: min_freq_idx = -1, max_freq_idx = -1
    """.trimIndent()

    private val finalLimitDump = """

        Final limit:
        cluster 0: (15)(9)(4)(4)
        cluster 1: (15)(0)(3)(3)
        cluster 2: (14)(14)(1)(1)

        Policy limit:
        [0] PPM_POLICY_SYS_BOOST (priority: 128)
        is_enabled = 0, is_activated = 0
        req_perf_idx = 0, req_power_budget = 0
        cluster 0: (15)(0)(4)(4)
    """.trimIndent()

    private val policies = listOf(
        MediatekPpmPolicy("/cpu/policy0", table0.reversed()),
        MediatekPpmPolicy("/cpu/policy4", table1.reversed()),
        MediatekPpmPolicy("/cpu/policy7", table2.reversed()),
    )
    /** `cpufreq_oppidx` as captured on the device for MT_CPU_DVFS_LL; other clusters use placeholder voltages. */
    private val oppIdxLl = """
        [MT_CPU_DVFS_LL/0]
        cpufreq_oppidx = 7
        	0  (2000000, 85625)
        	1  (1800000, 80000)
        	2  (1725000, 77500)
        	3  (1625000, 74375)
        	4  (1525000, 73125)
        	5  (1450000, 71875)
        	6  (1350000, 70625)
        	7  (1250000, 68750)
        	8  (1075000, 66250)
        	9  (1000000, 65000)
        	10 (925000, 63750)
        	11 (850000, 62500)
        	12 (750000, 60625)
        	13 (675000, 59375)
        	14 (600000, 58125)
        	15 (500000, 56250)
    """.trimIndent()

    private fun oppIdx(name: String, table: List<Long>, index: Int) =
        "[$name]\ncpufreq_oppidx = $index\n" + table.withIndex().joinToString("\n") { (i, kHz) -> "\t$i  ($kHz, 50000)" }

    private fun freqNode(i: Int) = MediatekPpmNodes.CPUFREQ_OPPIDX[i].replace("cpufreq_oppidx", "cpufreq_freq")

    private val max0 = "/cpu/policy0/scaling_max_freq"
    private val min0 = "/cpu/policy0/scaling_min_freq"
    private val max2 = "/cpu/policy7/scaling_max_freq"

    @Test fun `parses the frequency table fastest first`() {
        assertEquals(table0, MediatekPpmParsers.parseDvfsTable("2000000 1800000 1725000 1625000 1525000 1450000 1350000 1250000 1075000 1000000 925000 850000 750000 675000 600000 500000 \n"))
        assertNull(MediatekPpmParsers.parseDvfsTable(""))
        assertNull(MediatekPpmParsers.parseDvfsTable("500000 2000000"))
        assertNull(MediatekPpmParsers.parseDvfsTable("2000000 abc"))
        assertNull(MediatekPpmParsers.parseDvfsTable("2000000"))
    }

    @Test fun `parses hard limit lines`() {
        assertEquals(PpmLimit(-1, -1), MediatekPpmParsers.parseHardLimits(noLimitText)[1])
        val locked = MediatekPpmParsers.parseHardLimits("0: min_freq_idx = 9, max_freq_idx = 9\n1: min_freq_idx = -1, max_freq_idx = 13")
        assertEquals(PpmLimit(9, 9), locked[0])
        assertEquals(PpmLimit(-1, 13), locked[1])
        assertTrue(MediatekPpmParsers.parseHardLimits("permission denied").isEmpty())
    }

    @Test fun `parses only the final limit block`() {
        val final = MediatekPpmParsers.parseFinalLimits(finalLimitDump)
        assertEquals(mapOf(0 to PpmLimit(15, 9), 1 to PpmLimit(15, 0), 2 to PpmLimit(14, 14)), final)
        assertTrue(MediatekPpmParsers.parseFinalLimits("Policy limit:\ncluster 0: (1)(2)(3)(4)").isEmpty())
    }

    @Test fun `finds the UT policy index and state`() {
        assertEquals(1 to true, MediatekPpmParsers.parsePolicy(policyStatusText, MediatekPpmNodes.UT_POLICY))
        assertEquals(
            1 to false,
            MediatekPpmParsers.parsePolicy(policyStatusText.replace("UT: enabled", "UT: disabled"), MediatekPpmNodes.UT_POLICY),
        )
        assertNull(MediatekPpmParsers.parsePolicy("[0] PPM_POLICY_PTPOD: enabled", MediatekPpmNodes.UT_POLICY))
    }

    @Test fun `matches policies to clusters by frequency table`() {
        val kernel = FakePpm()
        val fs = MediatekPpmFilesystem(kernel)
        assertTrue(fs.discover(policies))
        assertTrue(fs.active)
        // policy order does not decide the mapping: swap the clusters' tables
        val swapped = listOf(policies[1], policies[0], policies[2])
        assertTrue(MediatekPpmFilesystem(kernel).discover(swapped))
    }

    @Test fun `stays off when a policy has no matching table or a node is missing`() {
        val kernel = FakePpm()
        assertFalse(MediatekPpmFilesystem(kernel).discover(listOf(MediatekPpmPolicy("/cpu/policy0", listOf(300000L, 400000L)))))
        assertFalse(MediatekPpmFilesystem(kernel).discover(emptyList()))
        assertFalse(MediatekPpmFilesystem(kernel).discover(policies + MediatekPpmPolicy("/cpu/policy9", table0.reversed())))
        for (missing in listOf(MediatekPpmNodes.HARD_MAX, MediatekPpmNodes.HARD_MIN, MediatekPpmNodes.POLICY_STATUS, MediatekPpmNodes.POLICY_LIST, MediatekPpmNodes.dvfsTable(2))) {
            val partial = FakePpm().also { it.values.remove(missing) }
            assertFalse(missing, MediatekPpmFilesystem(partial).discover(policies))
        }
        val inactive = MediatekPpmFilesystem(kernel)
        assertEquals("1350000", inactive.read(min0)) // pass-through while unconfigured
    }

    @Test fun `parses the driver table and current index`() {
        val (index, table) = MediatekPpmParsers.parseOppIdx(oppIdxLl)!!
        assertEquals(7, index)
        assertEquals(table0, table)
        assertNull(MediatekPpmParsers.parseOppIdx("[MT_CPU_DVFS_LL/0]\ncpufreq_oppidx = 16\n\t0  (2000000, 1)\n\t1  (1800000, 1)"))
        assertNull(MediatekPpmParsers.parseOppIdx("[x]\ncpufreq_oppidx = 0\n\t0  (1000, 1)\n\t2  (900, 1)"))
        assertNull(MediatekPpmParsers.parseOppIdx("garbage"))
    }

    @Test fun `parses the driver clock and snaps it to the table`() {
        assertEquals(1524500L, MediatekPpmParsers.parseDriverFreq("1524500 KHz"))
        assertNull(MediatekPpmParsers.parseDriverFreq("garbage"))
        assertEquals(1525000L, MediatekPpmParsers.nearest(table0, 1524500L))
        assertEquals(659000L, MediatekPpmParsers.nearest(table2, 658750L))
        assertEquals(1938000L, MediatekPpmParsers.nearest(table2, 1937000L))
    }

    @Test fun `current clock is the driver clock, not the cpufreq request that includes the OEM floor`() {
        val fs = active(FakePpm())
        // scaling_cur_freq reads 2600000 for policy7 and its request index is 0, but the driver runs 659 MHz.
        assertEquals("1250000", fs.read("/cpu/policy0/scaling_cur_freq"))
        assertEquals("700000", fs.read("/cpu/policy4/scaling_cur_freq"))
        assertEquals("659000", fs.read("/cpu/policy7/scaling_cur_freq"))
    }

    @Test fun `current clock falls back to scaling_cur_freq when no driver node matches`() {
        val kernel = FakePpm().also { it.values.remove(MediatekPpmNodes.CPUFREQ_OPPIDX[2]) }
        val fs = active(kernel)
        assertEquals("2600000", fs.read("/cpu/policy7/scaling_cur_freq"))
        assertEquals("1250000", fs.read("/cpu/policy0/scaling_cur_freq"))
        kernel.values[freqNode(0)] = "garbage"
        assertEquals("1350000", fs.read("/cpu/policy0/scaling_cur_freq"))
    }

    @Test fun `no limit reads as the hardware range and hides the OEM floor`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertEquals("2000000", fs.read(max0))
        assertEquals("500000", fs.read(min0))
        assertEquals("2600000", fs.read(max2))
        assertEquals("1350000", kernel.values["/cpu/policy0/scaling_min_freq"])
    }

    @Test fun `a cap below the floor writes the hard limit and turns UT off`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.write(max0, "1000000"))
        assertEquals(PpmLimit(-1, 9), kernel.limit(0))
        assertFalse(kernel.utEnabled)
        assertEquals("1000000", fs.read(max0))
        assertEquals("500000", fs.read(min0))
        assertEquals("1350000", kernel.values["/cpu/policy0/scaling_min_freq"]) // the real node is never touched
        assertEquals(listOf("0 1000000", "1 0"), kernel.lines)
    }

    @Test fun `stock clears the limit and turns UT back on`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.write(max2, "1745000"))
        assertFalse(kernel.utEnabled)
        assertTrue(fs.write(max2, "2600000"))
        assertEquals(PpmLimit(-1, -1), kernel.limit(2))
        assertTrue(kernel.utEnabled)
        assertEquals("2600000", fs.read(max2))
    }

    @Test fun `stock puts a stale raw maximum back to the hardware maximum`() {
        val kernel = FakePpm()
        // Retroid raised policy4's raw maximum to its High mode floor and never lowered it again.
        kernel.values["/cpu/policy4/scaling_max_freq"] = "1740000"
        val fs = active(kernel)
        val max1 = "/cpu/policy4/scaling_max_freq"
        assertTrue(fs.write(max1, "2600000"))
        assertEquals(PpmLimit(-1, -1), kernel.limit(1))
        assertEquals("2600000", kernel.values[max1])
        assertEquals(listOf(max1 to "2600000"), kernel.order.filter { it.first == max1 })
    }

    @Test fun `a profile cap also clears a stale raw maximum`() {
        val kernel = FakePpm()
        kernel.values["/cpu/policy4/scaling_max_freq"] = "1740000"
        val fs = active(kernel)
        assertTrue(fs.write("/cpu/policy4/scaling_max_freq", "2200000"))
        assertEquals(PpmLimit(-1, 3), kernel.limit(1))
        assertEquals("2600000", kernel.values["/cpu/policy4/scaling_max_freq"])
    }

    @Test fun `a raw maximum already at the hardware maximum is not rewritten`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.write(max0, "1000000"))
        assertTrue(fs.write(max0, "2000000"))
        assertTrue(kernel.order.none { it.first == max0 })
    }

    @Test fun `a refused raw maximum write does not fail the limit`() {
        val kernel = FakePpm()
        kernel.values["/cpu/policy4/scaling_max_freq"] = "1740000"
        kernel.refuseRawWrites = true
        val fs = active(kernel)
        assertTrue(fs.write("/cpu/policy4/scaling_max_freq", "2600000"))
        assertEquals(PpmLimit(-1, -1), kernel.limit(1))
    }

    @Test fun `repair restores only stuck raw maximums and keeps the hard limits`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.write("/cpu/policy4/scaling_max_freq", "2200000"))
        // Captured on the device after the Performance HUD read the broken thermal zones.
        kernel.values["/cpu/policy4/scaling_max_freq"] = "1335000"
        kernel.values["/cpu/policy7/scaling_max_freq"] = "1370000"
        kernel.order.clear()

        assertEquals(2, fs.repairRawMaximums())

        assertEquals(
            listOf("/cpu/policy4/scaling_max_freq" to "2600000", "/cpu/policy7/scaling_max_freq" to "2600000"),
            kernel.order,
        )
        assertEquals(PpmLimit(-1, 3), kernel.limit(1))
        assertEquals(0, fs.repairRawMaximums())
    }

    @Test fun `repair does nothing when inactive or refused`() {
        val kernel = FakePpm()
        kernel.values["/cpu/policy7/scaling_max_freq"] = "1370000"
        assertEquals(0, MediatekPpmFilesystem(kernel).repairRawMaximums())
        assertTrue(kernel.order.isEmpty())
        val fs = active(kernel)
        kernel.refuseRawWrites = true
        assertEquals(0, fs.repairRawMaximums())
    }

    @Test fun `UT stays off while any cluster still has a limit`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.write(max0, "1000000"))
        assertTrue(fs.write(max2, "1745000"))
        assertTrue(fs.write(max0, "2000000"))
        assertFalse(kernel.utEnabled)
        assertTrue(fs.write(max2, "2600000"))
        assertTrue(kernel.utEnabled)
    }

    @Test fun `a minimum and maximum together lock the cluster`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.mutate(listOf(HostMutation.Write(min0, "1000000"), HostMutation.Write(max0, "1000000"))))
        assertEquals(PpmLimit(9, 9), kernel.limit(0))
        assertEquals("1000000", fs.read(min0))
        assertEquals("1000000", fs.read(max0))
        // the hardware minimum clears the minimum, leaving the cap
        assertTrue(fs.write(min0, "500000"))
        assertEquals(PpmLimit(-1, 9), kernel.limit(0))
        assertEquals("500000", fs.read(min0))
        assertFalse(kernel.utEnabled)
    }

    @Test fun `minimum candidates try each value until one is accepted`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.mutate(listOf(HostMutation.WriteCandidatesNoReadback(min0, listOf("1100000", "1075000")))))
        assertEquals(PpmLimit(8, -1), kernel.limit(0))
        assertTrue(fs.mutate(listOf(HostMutation.WritePreferred(max0, "999", "1250000"))))
        assertEquals(PpmLimit(8, 7), kernel.limit(0))
    }

    @Test fun `refuses a frequency outside the table without writing`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertFalse(fs.write(max0, "1100000"))
        assertEquals(PpmLimit(-1, -1), kernel.limit(0))
        assertTrue(kernel.utEnabled)
        assertTrue(kernel.lines.isEmpty())
        assertTrue(fs.lastMutationError().orEmpty().contains("1100000"))
        assertFalse(fs.write(max0, "fast"))
    }

    @Test fun `reports a limit that another policy overrides`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        assertTrue(fs.write(max0, "1000000"))
        kernel.finalOverrideMax[0] = 2 // e.g. the UT pin in Performance mode
        assertEquals("1725000", fs.read(max0))
        kernel.finalOverrideMax[0] = 14 // a lower ceiling from the power budget does not hide ours
        assertEquals("1000000", fs.read(max0))
    }

    @Test fun `fails when the kernel does not keep the written limit`() {
        val kernel = FakePpm().also { it.ignoreWrites = true }
        val fs = active(kernel)
        assertFalse(fs.write(max0, "1000000"))
        assertTrue(fs.lastMutationError().orEmpty().contains("not accepted"))
        assertTrue(kernel.utEnabled)
    }

    @Test fun `fails when UT cannot be turned off`() {
        val kernel = FakePpm().also { it.stickyUt = true }
        val fs = active(kernel)
        assertFalse(fs.write(max0, "1000000"))
        assertTrue(fs.lastMutationError().orEmpty().contains("UT"))
    }

    @Test fun `other paths pass through in order with the limit writes`() {
        val kernel = FakePpm()
        val fs = active(kernel)
        val gov = "/cpu/policy0/scaling_governor"
        kernel.values[gov] = "schedutil"
        assertTrue(fs.mutate(listOf(HostMutation.WriteName(gov, "performance"), HostMutation.Write(max0, "1000000"), HostMutation.Chmod(max0, 0x124))))
        assertEquals("performance", kernel.values[gov])
        assertEquals(PpmLimit(-1, 9), kernel.limit(0))
        assertEquals(listOf(gov to "performance", MediatekPpmNodes.HARD_MAX to "0 1000000", max0 to "chmod 292"), kernel.order.filter { it.first != MediatekPpmNodes.POLICY_STATUS })
    }

    @Test fun `the real filesystem writes a numeric line and rejects anything else`() {
        val file = File.createTempFile("ppm", ".node")
        try {
            val fs = RealHostFilesystem(shellPath = "/bin/sh")
            assertTrue(fs.mutate(listOf(HostMutation.WriteLine(file.absolutePath, "0 1000000"))))
            assertEquals("0 1000000", file.readText().trim())
            assertTrue(fs.mutate(listOf(HostMutation.WriteLine(file.absolutePath, "2 -1"))))
            assertEquals("2 -1", file.readText().trim())
            for (value in listOf("", "0;rm x", "a b", "0  1", "0 1 2 3 4", "- 1", "0 \$(id)", "0\n1")) {
                assertFalse(value, fs.mutate(listOf(HostMutation.WriteLine(file.absolutePath, value))))
            }
            assertEquals("2 -1", file.readText().trim())
        } finally {
            file.delete()
        }
    }

    private fun active(kernel: FakePpm) = MediatekPpmFilesystem(kernel).also { assertTrue(it.discover(policies)) }

    /** A PPM stand-in: nodes behave like the captures, with the shared hard min/max state. */
    private inner class FakePpm : HostFilesystem {
        val values = mutableMapOf(
            MediatekPpmNodes.HARD_MIN to "",
            MediatekPpmNodes.HARD_MAX to "",
            MediatekPpmNodes.POLICY_STATUS to "",
            MediatekPpmNodes.POLICY_LIST to "",
            MediatekPpmNodes.dvfsTable(0) to table0.joinToString(" ", postfix = " "),
            MediatekPpmNodes.dvfsTable(1) to table1.joinToString(" ", postfix = " "),
            MediatekPpmNodes.dvfsTable(2) to table2.joinToString(" ", postfix = " "),
            "/cpu/policy0/scaling_min_freq" to "1350000",
            "/cpu/policy0/scaling_max_freq" to "2000000",
            "/cpu/policy4/scaling_max_freq" to "2600000",
            "/cpu/policy7/scaling_max_freq" to "2600000",
            "/cpu/policy0/cpuinfo_max_freq" to "2000000",
            "/cpu/policy0/scaling_cur_freq" to "1350000",
            "/cpu/policy4/scaling_cur_freq" to "1740000",
            "/cpu/policy7/scaling_cur_freq" to "2600000",
            MediatekPpmNodes.CPUFREQ_OPPIDX[0] to oppIdxLl,
            MediatekPpmNodes.CPUFREQ_OPPIDX[1] to oppIdx("MT_CPU_DVFS_L/4", table1, 14),
            // The request index sticks at 0 on an idle cluster while the driver runs 659 MHz.
            MediatekPpmNodes.CPUFREQ_OPPIDX[2] to oppIdx("MT_CPU_DVFS_B/7", table2, 0),
            freqNode(0) to "1249500 KHz",
            freqNode(1) to "699750 KHz",
            freqNode(2) to "658750 KHz",
        )
        private val limits = mutableMapOf(0 to PpmLimit(-1, -1), 1 to PpmLimit(-1, -1), 2 to PpmLimit(-1, -1))
        private val tables = mapOf(0 to table0, 1 to table1, 2 to table2)
        var utEnabled = true
        var ignoreWrites = false
        var stickyUt = false
        var refuseRawWrites = false
        val finalOverrideMax = mutableMapOf<Int, Int>()
        val lines = mutableListOf<String>()
        val order = mutableListOf<Pair<String, String>>()

        fun limit(cluster: Int) = limits.getValue(cluster)

        override fun read(path: String): String? = when (path) {
            MediatekPpmNodes.HARD_MAX, MediatekPpmNodes.HARD_MIN ->
                if (path in values) limits.entries.joinToString("\n") { (c, l) -> "$c: min_freq_idx = ${l.minIndex}, max_freq_idx = ${l.maxIndex}" } else null
            MediatekPpmNodes.POLICY_STATUS ->
                if (path in values) policyStatusText.replace("UT: enabled", if (utEnabled) "UT: enabled" else "UT: disabled") else null
            MediatekPpmNodes.POLICY_LIST ->
                if (path in values) "\nFinal limit:\n" + limits.entries.joinToString("\n") { (c, l) ->
                    "cluster $c: (${if (l.minIndex < 0) 15 else l.minIndex})(${finalOverrideMax[c] ?: if (l.maxIndex < 0) 0 else l.maxIndex})(4)(4)"
                } + "\n\nPolicy limit:\n" else null
            else -> values[path]
        }

        override fun write(path: String, value: String): Boolean {
            order += path to value
            when (path) {
                MediatekPpmNodes.HARD_MAX, MediatekPpmNodes.HARD_MIN -> {
                    lines += value
                    if (ignoreWrites) return true
                    val (cluster, kHz) = value.split(" ").map { it.toLong() }
                    val level = if (kHz < 0) -1 else tables.getValue(cluster.toInt()).indexOf(kHz)
                    if (level == -1 && kHz >= 0) return false
                    val old = limits.getValue(cluster.toInt())
                    limits[cluster.toInt()] = if (path == MediatekPpmNodes.HARD_MAX) old.copy(maxIndex = level) else old.copy(minIndex = level)
                }
                MediatekPpmNodes.POLICY_STATUS -> {
                    lines += value
                    val (index, state) = value.split(" ").map { it.toInt() }
                    require(index == 1)
                    if (!stickyUt) utEnabled = state == 1
                }
                else -> {
                    if (refuseRawWrites && path.endsWith("scaling_max_freq")) return false
                    values[path] = value
                }
            }
            return true
        }

        override fun mode(path: String): Int? = 0x1b0
        override fun chmod(path: String, mode: Int): Boolean {
            order += path to "chmod $mode"
            return true
        }
        override fun exists(path: String) = path in values
    }
}
