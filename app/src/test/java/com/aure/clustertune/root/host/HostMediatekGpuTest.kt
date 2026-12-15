package com.aure.clustertune.root.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostMediatekGpuTest {
    // Frequencies are the Retroid Pocket 4 Pro table (docs/rp4pro-pserver-read.md). Index 0 matches
    // the captured first line; the PServer capture kept only that line, so the remaining lines reuse
    // its format with the captured frequencies and placeholder voltages.
    private val frequenciesKHz = listOf(
        836000L, 825000L, 815000L, 805000L, 795000L, 785000L, 775000L, 765000L, 755000L, 745000L,
        735000L, 725000L, 715000L, 705000L, 695000L, 685000L, 675000L, 654000L, 634000L, 614000L,
        593000L, 573000L, 553000L, 532000L, 512000L, 492000L, 471000L, 451000L, 431000L, 410000L,
        390000L, 370000L, 350000L,
    )
    private val oppDump = frequenciesKHz.mapIndexed { index, khz ->
        "[%02d] freq = %d, vgpu = 67500, vsram = 75000, posdiv = 4, gpu_power = 2796, aging = 1875".format(index, khz)
    }.joinToString("\n")
    private val codec = checkNotNull(MediatekGpuCodec.parseOppDump(oppDump))

    @Test fun `parses the opp dump in level order`() {
        assertEquals(frequenciesKHz, codec.tableKHz)
        assertEquals(836_000_000L, codec.hzForIndex(0))
        assertEquals(553_000_000L, codec.hzForIndex(22))
        assertEquals(350_000_000L, codec.hzForIndex(32))
        assertNull(codec.hzForIndex(33))
        assertEquals(350_000_000L, codec.supportedHz().first())
    }

    @Test fun `rejects dumps with gaps or rising frequencies`() {
        assertNull(MediatekGpuCodec.parseOppDump(""))
        assertNull(MediatekGpuCodec.parseOppDump("[00] freq = 836000, vgpu = 1\n[02] freq = 825000, vgpu = 1"))
        assertNull(MediatekGpuCodec.parseOppDump("[00] freq = 350000, vgpu = 1\n[01] freq = 836000, vgpu = 1"))
    }

    @Test fun `maps only exact table frequencies to indexes`() {
        assertEquals(22, codec.indexForHz(553_000_000L))
        assertEquals(0, codec.indexForHz(836_000_000L))
        assertNull(codec.indexForHz(553_000_001L))
        assertNull(codec.indexForHz(560_000_000L))
    }

    @Test fun `reads cap floor and current clock as Hz`() {
        val fs = wrapped(
            MediatekGpuNodes.MAX_PATH to "22",
            MediatekGpuNodes.MIN_PATH to "32",
            MediatekGpuNodes.CURRENT_PATH to "32 350000",
            "/other" to "7",
        )
        assertEquals("553000000", fs.read(MediatekGpuNodes.MAX_PATH))
        assertEquals("350000000", fs.read(MediatekGpuNodes.MIN_PATH))
        assertEquals("350000000", fs.read(MediatekGpuNodes.CURRENT_PATH))
        assertEquals("7", fs.read("/other"))
    }

    @Test fun `writes the level index for a frequency`() {
        val raw = FakeFilesystem(mutableMapOf(MediatekGpuNodes.MAX_PATH to "0"))
        val fs = MediatekGpuFilesystem(raw).also { it.codec = codec }
        assertTrue(fs.write(MediatekGpuNodes.MAX_PATH, "553000000"))
        assertEquals("22", raw.values[MediatekGpuNodes.MAX_PATH])
        assertTrue(fs.mutate(listOf(HostMutation.WriteCandidatesNoReadback(MediatekGpuNodes.MAX_PATH, listOf("836000000")))))
        assertEquals("0", raw.values[MediatekGpuNodes.MAX_PATH])
        assertTrue(fs.mutate(listOf(HostMutation.WritePreferred(MediatekGpuNodes.MIN_PATH, "123", "350000000"))))
        assertEquals("32", raw.values[MediatekGpuNodes.MIN_PATH])
    }

    @Test fun `refuses frequencies outside the table without writing`() {
        val raw = FakeFilesystem(mutableMapOf(MediatekGpuNodes.MAX_PATH to "0"))
        val fs = MediatekGpuFilesystem(raw).also { it.codec = codec }
        assertFalse(fs.write(MediatekGpuNodes.MAX_PATH, "560000000"))
        assertEquals("0", raw.values[MediatekGpuNodes.MAX_PATH])
        assertTrue(fs.lastMutationError().orEmpty().contains("560000000"))
    }

    @Test fun `passes everything through until a table is known`() {
        val raw = FakeFilesystem(mutableMapOf(MediatekGpuNodes.MAX_PATH to "0"))
        val fs = MediatekGpuFilesystem(raw)
        assertEquals("0", fs.read(MediatekGpuNodes.MAX_PATH))
        assertTrue(fs.write(MediatekGpuNodes.MAX_PATH, "5"))
        assertEquals("5", raw.values[MediatekGpuNodes.MAX_PATH])
    }

    private fun wrapped(vararg values: Pair<String, String>) =
        MediatekGpuFilesystem(FakeFilesystem(mutableMapOf(*values))).also { it.codec = codec }

    private class FakeFilesystem(val values: MutableMap<String, String>) : HostFilesystem {
        override fun read(path: String) = values[path]
        override fun write(path: String, value: String): Boolean {
            values[path] = value
            return true
        }
        override fun mode(path: String): Int? = 0x1b6
        override fun chmod(path: String, mode: Int) = true
        override fun exists(path: String) = path in values
    }
}
