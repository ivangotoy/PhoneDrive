package com.nikakvo.phonedrive.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile

/**
 * The whole [Detect.detect] pipeline on image files made here (sparse files), read through a plain file reader that
 * answers like the root `xxd -p -s <off> -l <len>`: fewer bytes at the end of the file, none past it.
 */
class DetectTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootReader = Detect.read

    @Before fun fileReader() {
        Detect.read = { path, ranges ->
            RandomAccessFile(path, "r").use { f ->
                ranges.associate { (key, off, len) ->
                    val n = if (off >= f.length()) 0 else minOf(len.toLong(), f.length() - off).toInt()
                    val b = ByteArray(n)
                    f.seek(off); f.readFully(b)
                    key to b
                }
            }
        }
    }

    @After fun restore() { Detect.read = rootReader }

    private val mib = 1024L * 1024

    private fun image(name: String, size: Long, build: RandomAccessFile.() -> Unit = {}): ImageFile {
        val f = tmp.newFile(name)
        RandomAccessFile(f, "rw").use { it.setLength(size); it.build() }
        return ImageFile(f.absolutePath, name, size, 0)
    }

    private fun detect(img: ImageFile) = runBlocking { Detect.detect(img) }

    private fun RandomAccessFile.put(off: Long, b: ByteArray) { seek(off); write(b) }
    private fun RandomAccessFile.put(off: Long, s: String) = put(off, s.toByteArray(Charsets.ISO_8859_1))
    private fun RandomAccessFile.putLe(off: Long, v: Long, n: Int) = put(off, ByteArray(n) { (v shr (8 * it)).toByte() })
    private fun RandomAccessFile.bootSignature() = put(510, byteArrayOf(0x55, 0xAA.toByte()))

    /** GPT header signature and entry [i] (type GUID not empty) from [first] to [last] (sectors). */
    private fun RandomAccessFile.gptEntry(i: Int, first: Long, last: Long) {
        put(512, "EFI PART")
        val e = 1024L + i * 128
        put(e, ByteArray(16) { 0x11 })
        putLe(e + 32, first, 8)
        putLe(e + 40, last, 8)
    }

    /** A minimal FAT32 boot sector at byte [at] for a volume of [sectors] sectors (root directory at sector 64). */
    private fun RandomAccessFile.fat32Boot(at: Long, sectors: Long) {
        putLe(at + 11, 512, 2); put(at + 13, byteArrayOf(1)); putLe(at + 14, 32, 2); put(at + 16, byteArrayOf(2))
        putLe(at + 32, sectors, 4); putLe(at + 36, 16, 4); putLe(at + 44, 2, 4); put(at + 82, "FAT32   ")
    }

    /** ISO 9660 primary volume descriptor with [volumeId]; with [rootNames] a root directory at sector 20. */
    private fun RandomAccessFile.iso(volumeId: String, rootNames: List<String> = emptyList()) {
        put(32768, byteArrayOf(1)); put(32769, "CD001"); put(32768 + 40, volumeId.padEnd(32))
        if (rootNames.isEmpty()) return
        putLe(32768 + 156 + 2, 20, 4); putLe(32768 + 156 + 10, 2048, 4)
        var o = 20L * 2048
        for (n in listOf("\u0000", "\u0001") + rootNames) {
            val name = n.toByteArray(Charsets.ISO_8859_1)
            val len = (33 + name.size + 1) and 0xFE
            put(o, byteArrayOf(len.toByte())); put(o + 32, byteArrayOf(name.size.toByte())); put(o + 33, name)
            o += len
        }
    }

    @Test fun hybridIsoOfWindows() {
        val c = detect(image("win.iso", 128 * 2048L) { bootSignature(); iso("CCCOMA_X64FRE_EN-US_DV9", listOf("BOOTMGR.;1", "SOURCES")) })
        assertEquals(Kind.HYBRID_ISO, c.kind)
        assertEquals("Hybrid ISO - USB or CD", c.summary)
        assertEquals(Family.WINDOWS, c.family)
    }

    @Test fun plainIsoOfLinux() {
        val c = detect(image("kali.iso", 128 * 2048L) { iso("Kali Live") })
        assertEquals(Kind.ISO, c.kind)
        assertEquals("ISO image - use CD-ROM", c.summary)
        assertEquals(Family.LINUX, c.family)
    }

    @Test fun gptDiskWithFat32MadeByPhoneDrive() {
        val size = 80 * mib
        val total = size / FsLayout.SECTOR
        val part = FsLayout.partitionSectors(size, FsLayout.Table.GPT)
        val fat = FsLayout.fat32(part, FsLayout.PART_START, "", 1)
        val c = detect(image("win.img", size) {
            val gpt = FsLayout.gpt(total, part, FsLayout.BASIC_DATA_GUID, FsLayout.randomGuid(), FsLayout.randomGuid(), "Basic data partition")
            put(0, gpt.head.bytes); put(gpt.tail.sector * 512, gpt.tail.bytes)
            fat.chunks.forEach { put((FsLayout.PART_START + it.sector) * 512, it.bytes) }
            // two entries in the root directory: a Windows boot file and the setup folder
            val root = (FsLayout.PART_START + fat.headSectors - fat.sectorsPerCluster) * 512
            put(root, "BOOTMGR    "); put(root + 11, byteArrayOf(0x20))
            put(root + 32, "SOURCES    "); put(root + 43, byteArrayOf(0x10))
        })
        assertEquals(Kind.GPT_DISK, c.kind)
        assertEquals("GPT disk - FAT32", c.summary)
        assertEquals(listOf("FAT32"), c.fileSystems)
        assertEquals(Family.WINDOWS, c.family)
        assertEquals(1, c.partitions)
        assertEquals(FsLayout.PART_START * 512, c.partStart)
    }

    @Test fun mbrDiskWithExfatAndLinuxLabel() {
        val size = 16 * mib
        val part = FsLayout.partitionSectors(size)
        val c = detect(image("data.img", size) {
            put(0, FsLayout.mbr(part, 0x07, 1))
            val at = FsLayout.PART_START * 512
            put(at + 3, "EXFAT   "); putLe(at + 72, part, 8); putLe(at + 88, 64, 4); putLe(at + 92, 1000, 4)
            putLe(at + 96, 4, 4); put(at + 108, byteArrayOf(9, 0))
            val label = FsLayout.exfatWithLabel(ByteArray(512).also { it[0] = 0x03 }, "Ubuntu 24")!!
            put(at + 66 * 512, label)   // root directory: heap 64 + (cluster 4 - 2) sectors
        })
        assertEquals(Kind.MBR_DISK, c.kind)
        assertEquals("MBR disk - exFAT", c.summary)
        assertEquals(Family.LINUX, c.family)
        assertEquals(FsLayout.PART_START * 512, c.partStart)
    }

    @Test fun truncatedGptKeepsEachBootSectorWithItsPartition() {
        // The first entry lies past the end of the image (100 sectors), the second holds a FAT32 of its own size.
        val c = detect(image("cut.img", 4 * mib) {
            bootSignature()
            gptEntry(0, 20480, 20480 + 99)
            gptEntry(1, 2048, 2048 + 4095)
            fat32Boot(2048L * 512, 4096)
        })
        assertEquals(Kind.GPT_DISK, c.kind)
        assertEquals("GPT disk - FAT32", c.summary)
        assertEquals(2, c.partitions)
        assertEquals(2048L * 512, c.partStart)
    }

    @Test fun partStartIsThePartitionOfTheFirstFileSystem() {
        // BIOS boot partition (no file system) first, then the EFI system partition with FAT32
        val c = detect(image("boot.img", 8 * mib) {
            bootSignature()
            gptEntry(0, 2048, 4095)
            gptEntry(1, 4096, 4096 + 4095)
            fat32Boot(4096L * 512, 4096)
        })
        assertEquals(listOf("FAT32"), c.fileSystems)
        assertEquals(2, c.partitions)
        assertEquals(4096L * 512, c.partStart)
    }

    @Test fun ventoyDisk() {
        val c = detect(image("ventoy.img", 4 * mib) {
            bootSignature()
            put(446 + 4, byteArrayOf(0x07)); putLe(446 + 8, 2048, 4); putLe(446 + 12, 2048, 4)
            put(462 + 4, byteArrayOf(0xEF.toByte())); putLe(462 + 8, 4096, 4); putLe(462 + 12, 64, 4)
            put(4096L * 512 + 43, "VTOYEFI    "); put(4096L * 512 + 54, "FAT16   ")
        })
        assertEquals(Kind.VENTOY, c.kind)
        assertEquals("Ventoy disk", c.summary)
    }

    @Test fun archivesAndContainersByTheirMagic() {
        fun magic(name: String, vararg b: Int) = detect(image(name, 4096) { put(0, ByteArray(b.size) { b[it].toByte() }) })
        fun magic(name: String, s: String) = detect(image(name, 4096) { put(0, s) })
        assertEquals(Packed.GZIP, magic("a.gz", 0x1F, 0x8B).packed)
        assertEquals(Packed.XZ, magic("a.xz", 0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00).packed)
        assertEquals(Packed.BZIP2, magic("a.bz2", 0x42, 0x5A, 0x68).packed)
        assertEquals(Packed.ZSTD, magic("a.zst", 0x28, 0xB5, 0x2F, 0xFD).packed)
        assertEquals(Packed.ZIP, magic("a.zip", 0x50, 0x4B, 0x03, 0x04).packed)
        val sevenZip = magic("a.7z", 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)
        assertEquals(Kind.COMPRESSED, sevenZip.kind)
        assertNull(sevenZip.packed)
        assertEquals(Kind.UNSUPPORTED, magic("a.wim", "MSWIM").kind)
        assertEquals(Kind.UNSUPPORTED, magic("a.qcow2", 0x51, 0x46, 0x49, 0xFB).kind)
        assertEquals(Kind.UNSUPPORTED, magic("a.vhdx", "vhdxfile").kind)
        assertEquals("Dynamic VHD - cannot be hosted", magic("a.vhd", "conectix").summary)
    }

    @Test fun footersAtTheEnd() {
        fun footer(name: String, type: Int) = detect(image(name, 64 * 1024L) {
            put(64 * 1024L - 512, "conectix"); putLe(64 * 1024L - 512 + 60 + 3, type.toLong(), 1)
        })
        assertEquals(Kind.VHD_FIXED, footer("fixed.vhd", 2).kind)
        assertEquals(Kind.UNSUPPORTED, footer("dyn.vhd", 3).kind)
        assertEquals(Kind.DMG, detect(image("a.dmg", 64 * 1024L) { put(64 * 1024L - 512, "koly") }).kind)
    }

    @Test fun volumeWithoutTableBiggerThanTheFile() {
        val c = detect(image("ntfs.img", 64 * 1024L) { put(3, "NTFS    "); putLe(40, 1000, 8) })
        assertEquals(Kind.VOLUME, c.kind)
        assertEquals("NTFS volume (no partition table)" + Detect.TOO_BIG, c.summary)
        assertEquals(listOf("NTFS"), c.fileSystems)
        assertEquals(Family.DATA, c.family)
    }

    @Test fun blankUnknownSmallAndChecksumLists() {
        assertEquals(Kind.BLANK, detect(image("new.img", 64 * 1024L)).kind)
        assertEquals("Unknown data", detect(image("x.img", 64 * 1024L) { put(0, byteArrayOf(0x42)) }).summary)
        assertEquals("Small file - not an image", detect(image("tiny.img", 100)).summary)
        assertEquals(Kind.CHECKSUMS, detect(image("SHA256SUMS", 100)).kind)
    }
}
