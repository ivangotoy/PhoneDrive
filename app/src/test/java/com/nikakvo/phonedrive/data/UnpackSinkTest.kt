package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/**
 * The CRC-32 check of a file unpacked from a ZIP ([UnpackSink], fork): ZIPs built here, planned by [Unpack.plan] (the
 * root shell serves their bytes) and streamed through commons-compress the way Unpack.run reads them.
 */
class UnpackSinkTest {
    private val rootRunner = RootShell.runner
    @After fun restore() { RootShell.runner = rootRunner }

    private val dir = "/data/media/0/iso"
    private val xxd = Regex("""xxd -p -s (\d+) -l (\d+) '([^']*)' 2>/dev/null \| tr -d '\\n'""")

    private fun serve(name: String, bytes: ByteArray): ImageFile {
        val path = "$dir/$name"
        RootShell.runner = { cmd ->
            val m = xxd.matchEntire(cmd)
            when {
                m != null -> {
                    val (off, len, p) = m.destructured
                    val from = minOf(off.toLong(), bytes.size.toLong()).toInt()
                    val to = minOf(off.toLong() + len.toLong(), bytes.size.toLong()).toInt()
                    val hex = if (p == path) bytes.copyOfRange(from, to).joinToString("") { "%02x".format(it) } else ""
                    ShellResult(0, listOf(hex), emptyList())
                }
                cmd.startsWith("stat -f -c '%a %S' ") -> ShellResult(0, listOf("1000 4096"), emptyList())
                else -> error("unexpected command: $cmd")
            }
        }
        return ImageFile(path, name, bytes.size.toLong(), 0)
    }

    private fun crc(b: ByteArray) = CRC32().also { it.update(b) }.value

    /** 4096 random bytes whose CRC-32 has the high bit set (or not): an unsigned value an Int would make negative. */
    private fun data(highBit: Boolean, from: Int = 1): ByteArray =
        generateSequence(from) { it + 1 }.map { Random(it).nextBytes(4096) }.first { (crc(it) >= 0x80000000L) == highBit }

    /** A ZIP of (name, data): STORED, or DEFLATED at level 0 (deflate's stored blocks: a changed byte still inflates). */
    private fun zip(vararg entries: Pair<String, ByteArray>, stored: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.setLevel(Deflater.NO_COMPRESSION)
            for ((name, data) in entries) {
                val e = ZipEntry(name)
                if (stored) {
                    e.method = ZipEntry.STORED; e.size = data.size.toLong(); e.compressedSize = data.size.toLong(); e.crc = crc(data)
                }
                z.putNextEntry(e)
                z.write(data)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** [zip] with one byte in the middle of [data]'s copy inside it changed: same length, same headers. */
    private fun damage(zip: ByteArray, data: ByteArray): ByteArray {
        val probe = data.copyOf(64)
        val at = (0..zip.size - probe.size).first { i -> probe.indices.all { zip[i + it] == probe[it] } }
        return zip.copyOf().also { it[at + data.size / 2] = (it[at + data.size / 2].toInt() xor 0x5a).toByte() }
    }

    private fun plan(bytes: ByteArray, entry: String? = null) =
        runBlocking { Unpack.plan(serve("x.zip", bytes), Packed.ZIP, emptyList(), "/sdcard/iso", entry) }.getOrThrow()

    /** Unpacks [plan]'s entry of [zip] as Unpack.run does; returns the CRC refusal (or null) and the bytes written. */
    private fun unpack(zip: ByteArray, plan: UnpackPlan): Pair<String?, ByteArray> {
        val zin = ZipArchiveInputStream(ByteArrayInputStream(zip), "UTF-8", true, true)
        val want = plan.zipEntry!!.name
        while (true) {
            val e = zin.nextEntry ?: error("$want not in the ZIP")
            if (e.name == want) break
        }
        val out = ByteArrayOutputStream()
        val sink = UnpackSink(out, plan)
        val buf = ByteArray(1000)
        zin.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                sink.write(buf, n)
            }
        }
        return sink.problem() to out.toByteArray()
    }

    @Test fun anIntactFilePassesWhateverItsCrc() {
        for (stored in listOf(true, false)) for (high in listOf(true, false)) {
            val d = data(high)
            val z = zip("disk.img" to d, stored = stored)
            val p = plan(z)
            assertEquals("stored=$stored high=$high", crc(d), p.zipEntry?.crc)
            val (problem, written) = unpack(z, p)
            assertNull("stored=$stored high=$high", problem)
            assertTrue(d.contentEquals(written))
        }
    }

    /** The damage keeps the length, so the size check alone lets it through; the CRC-32 check refuses it. */
    @Test fun aDamagedFileIsRefused() {
        for (stored in listOf(true, false)) {
            val d = data(highBit = true)
            val z = damage(zip("disk.img" to d, stored = stored), d)
            val p = plan(z)
            val (problem, written) = unpack(z, p)
            assertEquals(d.size, written.size)
            assertNull(UnpackSize.problem(p.packed, p.size, written.size.toLong()))
            assertEquals("stored=$stored", UnpackSink.DAMAGED, problem)
        }
    }

    /** A chosen file that is not the default: its own CRC-32 counts, not the default's. */
    @Test fun theChosenFileIsCheckedAgainstItsOwnCrc() {
        val big = Random(7).nextBytes(8192)
        val small = data(highBit = true)
        val z = zip("os.img" to big, "drivers.img" to small)
        val p = plan(z, "drivers.img")
        assertEquals("drivers.img", p.zipEntry?.name)
        assertEquals(crc(small), p.zipEntry?.crc)
        assertNull(unpack(z, p).first)
        assertEquals(UnpackSink.DAMAGED, unpack(damage(z, small), plan(damage(z, small), "drivers.img")).first)
        // damage in the file not taken does not matter
        assertNull(unpack(damage(z, big), plan(damage(z, big), "drivers.img")).first)
    }

    /** A name listed twice: the plan and the run both take the first entry (audit 6), so its CRC-32 is the one used. */
    @Test fun aNameListedTwiceUsesTheFirstEntrysCrc() {
        val first = data(highBit = true)
        val later = data(highBit = false)
        val z = zip("dup-1.img" to first, "dup-2.img" to later + later)
        val name = "dup-2".toByteArray()
        val twice = z.copyOf()
        for (i in 0..twice.size - name.size) if (name.indices.all { twice[i + it] == name[it] }) "dup-1".toByteArray().copyInto(twice, i)
        val p = plan(twice)
        assertEquals("dup-1.img", p.zipEntry?.name)
        assertEquals(first.size.toLong(), p.size)
        assertEquals(crc(first), p.zipEntry?.crc)
        val (problem, written) = unpack(twice, p)
        assertNull(problem)
        assertTrue(first.contentEquals(written))
    }

    @Test fun otherFormatsCountNothing() {
        for (packed in Packed.entries.filter { it != Packed.ZIP }) {
            val sink = UnpackSink(ByteArrayOutputStream(), UnpackPlan(packed, "x.img", null, 3, null))
            sink.write(byteArrayOf(1, 2, 3), 3)
            assertNull(packed.name, sink.problem())
        }
    }
}
