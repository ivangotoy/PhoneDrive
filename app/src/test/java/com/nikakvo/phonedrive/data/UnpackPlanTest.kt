package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.zip.Zip64Mode
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/**
 * [Unpack.plan] on packed files built here. The root shell is replaced: `xxd` reads come from the files below,
 * `stat -f` reports 1000 free blocks of 4096 bytes.
 */
class UnpackPlanTest {
    private val rootRunner = RootShell.runner
    @After fun restore() { RootShell.runner = rootRunner }

    private val dir = "/data/media/0/iso"
    private val free = 1000L * 4096
    private val xxd = Regex("""xxd -p -s (\d+) -l (\d+) '([^']*)' 2>/dev/null \| tr -d '\\n'""")

    /** Serves [bytes] as the file "$dir/[name]" and returns it as a list entry. */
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

    private fun plan(name: String, bytes: ByteArray, packed: Packed, taken: List<String> = emptyList()) =
        runBlocking { Unpack.plan(serve(name, bytes), packed, taken, "/sdcard/iso") }

    private fun refusal(name: String, bytes: ByteArray, packed: Packed = Packed.ZIP) =
        plan(name, bytes, packed).exceptionOrNull()?.message

    private fun random(n: Int) = Random(n).nextBytes(n)

    /** A ZIP of (name, data) entries; data null = a folder. Stored entries keep [random] data its full size. */
    private fun zip(vararg entries: Pair<String, ByteArray?>, comment: String = ""): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name))
                if (data != null) z.write(data)
                z.closeEntry()
            }
            if (comment.isNotEmpty()) z.setComment(comment)
        }
        return out.toByteArray()
    }

    /** Sets the general purpose flags and the method of every central directory entry of [zip] (or only [only]). */
    private fun patchDir(zip: ByteArray, flags: Int? = null, method: Int? = null, only: String? = null): ByteArray {
        val b = zip.copyOf()
        for (i in 0..b.size - 46) {
            if (b[i] != 0x50.toByte() || b[i + 1] != 0x4b.toByte() || b[i + 2] != 1.toByte() || b[i + 3] != 2.toByte()) continue
            val nameLen = (b[i + 28].toInt() and 0xff) or ((b[i + 29].toInt() and 0xff) shl 8)
            if (only != null && String(b, i + 46, nameLen, Charsets.UTF_8) != only) continue
            flags?.let { b[i + 8] = it.toByte(); b[i + 9] = (it shr 8).toByte() }
            method?.let { b[i + 10] = it.toByte(); b[i + 11] = (it shr 8).toByte() }
        }
        return b
    }

    private val image = random(100_000)

    @Test fun zipWithALongCommentTakesTheLargestImage() {
        val bytes = zip(
            "readme.txt" to "read me".toByteArray(), "sub/" to null, "sub/disk.img" to image, "small.iso" to random(10),
            comment = "c".repeat(60_000),
        )
        val p = plan("archive.zip", bytes, Packed.ZIP).getOrThrow()
        assertEquals(Packed.ZIP, p.packed)
        assertEquals("disk.img", p.outName)
        assertEquals("sub/disk.img", p.zipEntry?.name)
        assertEquals(100_000L, p.size)
        assertEquals(free, p.free)
        assertEquals("disk (2).img", plan("archive.zip", bytes, Packed.ZIP, listOf("Disk.img")).getOrThrow().outName)
    }

    /** The image list skips names that start with '.': an image unpacked to such a name could not be seen or deleted. */
    @Test fun zipEntryWithALeadingDotUnpacksToAShownName() {
        assertEquals("disk.img", plan("archive.zip", zip("dir/.disk.img" to image), Packed.ZIP).getOrThrow().outName)
        assertEquals("hidden.img", PackedFiles.outName("x.zip", Packed.ZIP, ".hidden", emptyList()))
        assertEquals("unpacked.img", PackedFiles.outName("x.zip", Packed.ZIP, "..", emptyList()))
        assertEquals("unpacked.img", PackedFiles.outName("x.zip", Packed.ZIP, "a/.", emptyList()))
        assertEquals("x.img", PackedFiles.outName(".x.img.gz", Packed.GZIP, null, emptyList()))
    }

    private fun planEntry(bytes: ByteArray, entry: String?) =
        runBlocking { Unpack.plan(serve("archive.zip", bytes), Packed.ZIP, emptyList(), "/sdcard/iso", entry) }

    /** A ZIP of several files: the file chosen in the Unpack dialog is the plan's entry, name and size (fork). */
    @Test fun theChosenZipFileIsWhatThePlanUnpacks() {
        val drivers = random(30_000)
        val bytes = zip(
            "readme.txt" to "read me".toByteArray(), "win/" to null, "win/disk.img" to image,
            "drivers/.drivers.img" to drivers, "odd/a\n1.img" to random(20),
        )
        val def = planEntry(bytes, null).getOrThrow()
        assertEquals("win/disk.img", def.zipEntry?.name)
        assertEquals("disk.img", def.outName)
        assertEquals(100_000L, def.size)

        val p = planEntry(bytes, "drivers/.drivers.img").getOrThrow()
        assertEquals("drivers/.drivers.img", p.zipEntry?.name)
        assertEquals("drivers.img", p.outName)
        assertEquals(30_000L, p.size)
        assertEquals(def.zipFiles, p.zipFiles)
        assertEquals("a_1.img", planEntry(bytes, "odd/a\n1.img").getOrThrow().outName)
        // a folder or a name not in the ZIP: the default
        assertEquals("win/disk.img", planEntry(bytes, "win/").getOrThrow().zipEntry?.name)
        assertEquals("win/disk.img", planEntry(bytes, "gone.img").getOrThrow().zipEntry?.name)
        // the dialog's list: image-like files first, largest first, the default heading it
        assertEquals(
            listOf("win/disk.img", "drivers/.drivers.img", "odd/a\n1.img", "readme.txt"),
            def.zipFiles.map { it.name },
        )
    }

    @Test fun aRefusalNamesTheChosenFile() {
        val bytes = zip("disk.img" to image, "small.img" to random(10))
        assertEquals(
            "small.img uses a compression method PhoneDrive cannot unpack (14). Unpack it on the PC.",
            planEntry(patchDir(bytes, method = 14), "small.img").exceptionOrNull()?.message,
        )
        assertEquals(
            "small.img in this ZIP is password protected. Unpack it on the PC.",
            planEntry(patchDir(bytes, flags = 1), "small.img").exceptionOrNull()?.message,
        )
    }

    /** The file Unpack would take is refused: the refusal still brings the ZIP's files, and another one plans (fork). */
    @Test fun aRefusedDefaultStillListsTheOtherFiles() {
        val bytes = patchDir(zip("disk.img" to image, "small.img" to random(10)), flags = 1, only = "disk.img")
        val e = planEntry(bytes, null).exceptionOrNull()
        assertEquals("disk.img in this ZIP is password protected. Unpack it on the PC.", e?.message)
        assertEquals(listOf("disk.img", "small.img"), (e as? ZipEntryRefused)?.files?.map { it.name })
        assertEquals("small.img", planEntry(bytes, "small.img").getOrThrow().outName)
        val m = planEntry(patchDir(zip("disk.img" to image, "small.img" to random(10)), method = 14, only = "disk.img"), null)
        assertEquals(listOf("disk.img", "small.img"), (m.exceptionOrNull() as? ZipEntryRefused)?.files?.map { it.name })
    }

    @Test fun zip64() {
        val ch = SeekableInMemoryByteChannel()
        ZipArchiveOutputStream(ch).use { z ->
            z.setUseZip64(Zip64Mode.Always)
            z.putArchiveEntry(ZipArchiveEntry("disk.img"))
            z.write(image)
            z.closeArchiveEntry()
        }
        val bytes = ch.array().copyOf(ch.size().toInt())
        // as in a ZIP over 4 GiB: the classic end record says "see the ZIP64 record" for the directory size and offset
        for (i in bytes.size - 10 until bytes.size - 2) bytes[i] = 0xff.toByte()
        val p = plan("big.zip", bytes, Packed.ZIP).getOrThrow()
        assertEquals("disk.img", p.outName)
        assertEquals(100_000L, p.size)
    }

    @Test fun zipRefusals() {
        assertEquals(
            "This ZIP file is damaged or incomplete (no file list at its end).",
            refusal("x.zip", random(70_000)),
        )
        assertEquals("This ZIP file has no files in it.", refusal("x.zip", zip("sub/" to null)))
        val one = zip("disk.img" to image)
        assertEquals(
            "disk.img in this ZIP is password protected. Unpack it on the PC.",
            refusal("x.zip", patchDir(one, flags = 1)),
        )
        assertEquals(
            "disk.img uses a compression method PhoneDrive cannot unpack (14). Unpack it on the PC.",
            refusal("x.zip", patchDir(one, method = 14)),
        )
        for (m in listOf(0, 8, 9, 12)) assertNull("method $m", refusal("x.zip", patchDir(one, method = m)))
        // the end record claims a central directory of 17 MB
        val big = one.copyOf()
        val eocd = big.size - 22
        big[eocd + 12] = 0; big[eocd + 13] = 0; big[eocd + 14] = 0x10; big[eocd + 15] = 0x01
        assertEquals("This ZIP file lists too many files.", refusal("x.zip", big))
    }

    @Test fun xzSizeFromTheIndexOfABigFile() {
        val data = random(400_000)
        val out = ByteArrayOutputStream()
        XZOutputStream(out, LZMA2Options()).use { it.write(data) }
        val bytes = out.toByteArray()
        val p = plan("disk.img.xz", bytes, Packed.XZ).getOrThrow()
        assertEquals("disk.img", p.outName)
        assertEquals(400_000L, p.size)
        assertNull(plan("disk.img.xz", bytes.copyOf(bytes.size - 1), Packed.XZ).getOrThrow().size)
    }

    @Test fun zstdSizeFromTheFrameHeader() {
        // magic, single segment with a 4-byte content size of 123456789, then compressed data
        val head = byteArrayOf(0x28, 0xb5.toByte(), 0x2f, 0xfd.toByte(), 0xa0.toByte(), 0x15, 0xcd.toByte(), 0x5b, 0x07)
        val p = plan("disk.zst", head + random(100), Packed.ZSTD).getOrThrow()
        assertEquals("disk.img", p.outName)
        assertEquals(123456789L, p.size)
    }

    @Test fun gzipSizeIsUnknown() {
        val p = plan("disk.iso.gz", random(100), Packed.GZIP).getOrThrow()
        assertEquals(UnpackPlan(Packed.GZIP, "disk.iso", null, null, free), p)
    }
}
