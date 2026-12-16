package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackedFilesTest {
    @Test fun names() {
        assertEquals("kali.img", PackedFiles.outName("kali.img.xz", Packed.XZ, null, emptyList()))
        assertEquals("disk.img", PackedFiles.outName("disk.gz", Packed.GZIP, null, emptyList()))
        assertEquals("os.iso", PackedFiles.outName("os.iso.ZST", Packed.ZSTD, null, emptyList()))
        assertEquals("x-unpacked.img", PackedFiles.outName("x.img", Packed.GZIP, null, emptyList()))
        assertEquals("raspios.img", PackedFiles.outName("raspios.zip", Packed.ZIP, "folder/raspios.img", emptyList()))
        assertEquals("kali (2).img", PackedFiles.outName("kali.img.xz", Packed.XZ, null, listOf("Kali.img")))
        assertEquals("kali (3).img", PackedFiles.outName("kali.img.xz", Packed.XZ, null, listOf("kali.img", "kali (2).img")))
        assertEquals("Ubuntu 24.04.img", PackedFiles.outName("Ubuntu 24.04.bz2", Packed.BZIP2, null, emptyList()))
    }

    @Test fun numberedNamesCountOn() {
        assertEquals("copy (3).img", PackedFiles.outName("copy (2).img.gz", Packed.GZIP, null, listOf("copy (2).img")))
        assertEquals("copy (4).img",
            PackedFiles.outName("copy (2).img.gz", Packed.GZIP, null, listOf("copy (2).img", "copy (3).img")))
        assertEquals("copy (3).img", PackedFiles.outName("copy.img.gz", Packed.GZIP, null, listOf("copy.img", "copy (2).img")))
        // not taken: kept as it is
        assertEquals("copy (2).img", PackedFiles.outName("copy (2).img.gz", Packed.GZIP, null, emptyList()))
        // "(2)" without a space before it is part of the name
        assertEquals("v(2) (2).img", PackedFiles.outName("v(2).img.gz", Packed.GZIP, null, listOf("v(2).img")))
    }

    @Test fun hiddenZipEntryGetsAVisibleName() {
        assertEquals("hidden.img", PackedFiles.outName("a.zip", Packed.ZIP, "dir/.hidden.img", emptyList()))
        assertEquals("img.img", PackedFiles.outName("a.zip", Packed.ZIP, ".img", emptyList()))
        assertEquals("unpacked.img", PackedFiles.outName("a.zip", Packed.ZIP, "..", emptyList()))
    }

    @Test fun choose() {
        val a = ZipItem("readme.txt", 10, 5, 8, false)
        val b = ZipItem("img/os.img", 5000, 900, 8, false)
        val c = ZipItem("img/small.iso", 100, 90, 8, false)
        val d = ZipItem("img/", 0, 0, 0, false)
        assertEquals(b, PackedFiles.chooseEntry(listOf(a, b, c, d)))
        assertEquals(a, PackedFiles.chooseEntry(listOf(a, d)))
        assertNull(PackedFiles.chooseEntry(listOf(d)))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun zstdHeader() {
        // single segment, FCS 1 byte = 12
        assertEquals(12L, PackedFiles.zstdContentSize(hex("28B52FFD200C00000000")))
        // FCS flag 2 (4 bytes), window descriptor present: size 0x10000000
        assertEquals(0x10000000L, PackedFiles.zstdContentSize(hex("28B52FFD8058000000100000")))
        // no content size
        assertNull(PackedFiles.zstdContentSize(hex("28B52FFD005800000000")))
    }

    /** Real archives made by Python's zipfile (normal and forced ZIP64), see tools/ in the test. */
    @Test fun zipDirectory() {
        for (res in listOf("/zip-normal.zip", "/zip-64.zip")) {
            val bytes = javaClass.getResourceAsStream(res)!!.readBytes()
            val tailStart = maxOf(0, bytes.size - 65_557 - 98)
            val tail = bytes.copyOfRange(tailStart, bytes.size)
            var pos = PackedFiles.findDir(tail, tailStart.toLong())!!
            pos.zip64EocdAt?.let { at -> pos = PackedFiles.zip64Dir(bytes.copyOfRange(at.toInt(), at.toInt() + 56))!! }
            val items = PackedFiles.parseDir(bytes.copyOfRange(pos.offset.toInt(), (pos.offset + pos.size).toInt()))
            assertEquals(res, listOf("dir/", "dir/disk.img", "notes.txt"), items.map { it.name })
            val disk = items[1]
            assertEquals(res, 300_000L, disk.size)
            assertTrue(res, disk.packedSize in 1..299_999)
            assertEquals(res, 8, disk.method)
            assertEquals(res, disk, PackedFiles.chooseEntry(items))
            // the CRC-32 of the file's own bytes (fork)
            val z = java.util.zip.ZipInputStream(bytes.inputStream())
            while (z.nextEntry?.name != "dir/disk.img") Unit
            assertEquals(res, java.util.zip.CRC32().also { it.update(z.readBytes()) }.value, disk.crc)
        }
    }
}
