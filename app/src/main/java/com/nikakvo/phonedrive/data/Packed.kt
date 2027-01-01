package com.nikakvo.phonedrive.data

/** Compressed formats PhoneDrive can unpack to an image (7-Zip cannot be read as a stream: unpack it on the PC). */
enum class Packed(val label: String, val exts: List<String>) {
    GZIP("gzip", listOf(".gz", ".gzip")),
    XZ("xz", listOf(".xz")),
    BZIP2("bzip2", listOf(".bz2", ".bzip2")),
    ZSTD("zstd", listOf(".zst", ".zstd")),
    ZIP("ZIP", listOf(".zip")),
}

/** One file in a ZIP archive, from its central directory. [crc]: its CRC-32, -1 = not read (never matches: fork). */
data class ZipItem(val name: String, val size: Long, val packedSize: Long, val method: Int, val encrypted: Boolean, val crc: Long = -1L) {
    /** The name without its folders, as a text shows it ([UnpackScript.cleanName]: fork). */
    val baseName get() = UnpackScript.cleanName(name.substringAfterLast('/'))
}

/** Pure helpers for unpacking: names, ZIP central directory, zstd frame header. No I/O (unit tested on Linux). */
object PackedFiles {
    internal val imageExts = listOf(".img", ".iso", ".bin", ".raw", ".dd", ".vhd", ".dmg")

    /** True when [name] ends in a file type (".img", ".iso", ...), not just in a version like "24.04". */
    private fun hasExt(name: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1 || name.length - dot > 6) return false
        return name.substring(dot + 1).any { it.isLetter() }
    }

    /**
     * Name of the unpacked image: "kali.img.xz" -> "kali.img", "disk.gz" -> "disk.img", a ZIP -> the name of the
     * file inside. A file whose name has no compression ending ("x.img" that is really gzip) -> "x-unpacked.img".
     * Names already taken ([taken], case ignored) get " (2)", " (3)" ... before the ending; a name that already ends in
     * " (N)" counts on from N+1. Leading dots are dropped.
     */
    private val numbered = Regex("^(.+) \\((\\d{1,6})\\)$")

    fun outName(input: String, packed: Packed, zipEntry: String?, taken: Collection<String>): String {
        var base = if (packed == Packed.ZIP && zipEntry != null) zipEntry.substringAfterLast('/') else {
            val ext = packed.exts.firstOrNull { input.endsWith(it, ignoreCase = true) }
            if (ext != null) input.dropLast(ext.length)
            else input.substringBeforeLast('.').ifEmpty { input } + "-unpacked" +
                (input.substringAfterLast('.', "").let { e -> if (e.isNotEmpty() && imageExts.contains(".$e".lowercase())) ".$e" else "" })
        }
        // A ZIP entry may start with a dot: the list hides such files, so the unpacked image would not show.
        base = UnpackScript.cleanName(base).trimStart('.')
        if (base.isBlank()) base = "unpacked"
        if (!hasExt(base)) base += ".img"
        val lower = taken.map { it.lowercase() }.toSet()
        if (base.lowercase() !in lower) return base
        val full = base.substringBeforeLast('.')
        val ext = base.substring(full.length)
        // "x (2).img" taken: go on with "x (3).img", not "x (2) (2).img".
        val counted = numbered.find(full)
        val stem = counted?.groupValues?.get(1) ?: full
        var n = counted?.groupValues?.get(2)?.toIntOrNull()?.plus(1) ?: 2
        while ("$stem ($n)$ext".lowercase() in lower) n++
        return "$stem ($n)$ext"
    }

    /** The file to unpack from a ZIP: the only file, else the only/largest image-like file, else the largest. */
    fun chooseEntry(items: List<ZipItem>): ZipItem? {
        val files = items.filter { !it.name.endsWith("/") }
        if (files.size <= 1) return files.firstOrNull()
        val images = files.filter { f -> imageExts.any { f.name.endsWith(it, ignoreCase = true) } }
        return (images.ifEmpty { files }).maxByOrNull { it.size }
    }

    private fun ByteArray.le(off: Int, n: Int): Long {
        var v = 0L
        for (i in n - 1 downTo 0) v = (v shl 8) or (this[off + i].toLong() and 0xFF)
        return v
    }

    /** Where the central directory is: (offset, size), from the last bytes of the file ([tail], read at [tailStart]). */
    data class ZipDirPos(val offset: Long, val size: Long, val zip64EocdAt: Long?)

    /**
     * Finds the end of central directory record in [tail] (the last up to 64 KiB + 98 bytes of a ZIP file that
     * starts at file offset [tailStart]). For ZIP64 archives [zip64EocdAt] tells where to read the ZIP64 record.
     */
    fun findDir(tail: ByteArray, tailStart: Long): ZipDirPos? {
        var i = tail.size - 22
        while (i >= 0) {
            if (tail.le(i, 4) == 0x06054b50L) break
            i--
        }
        if (i < 0) return null
        val size = tail.le(i + 12, 4)
        val offset = tail.le(i + 16, 4)
        val entries = tail.le(i + 10, 2)
        val zip64 = size == 0xFFFFFFFFL || offset == 0xFFFFFFFFL || entries == 0xFFFFL
        if (zip64 && i >= 20 && tail.le(i - 20, 4) == 0x07064b50L) {
            return ZipDirPos(-1, -1, tail.le(i - 20 + 8, 8))
        }
        return ZipDirPos(offset, size, null)
    }

    /** Central directory position from a ZIP64 end of central directory record (56 bytes). */
    fun zip64Dir(rec: ByteArray): ZipDirPos? {
        if (rec.size < 56 || rec.le(0, 4) != 0x06064b50L) return null
        return ZipDirPos(rec.le(48, 8), rec.le(40, 8), null)
    }

    /** All entries of a central directory. */
    fun parseDir(dir: ByteArray): List<ZipItem> {
        val out = ArrayList<ZipItem>()
        var p = 0
        while (p + 46 <= dir.size && dir.le(p, 4) == 0x02014b50L) {
            val flags = dir.le(p + 8, 2)
            val method = dir.le(p + 10, 2).toInt()
            var packed = dir.le(p + 20, 4)
            var size = dir.le(p + 24, 4)
            val nameLen = dir.le(p + 28, 2).toInt()
            val extraLen = dir.le(p + 30, 2).toInt()
            val commentLen = dir.le(p + 32, 2).toInt()
            if (p + 46 + nameLen + extraLen > dir.size) break
            val name = ZipName.of(dir.copyOfRange(p + 46, p + 46 + nameLen), flags, dir.le(p + 6, 2),
                dir.copyOfRange(p + 46 + nameLen, p + 46 + nameLen + extraLen))
            // ZIP64 extra field: the 8-byte sizes, only for the fields set to 0xFFFFFFFF (uncompressed first).
            var e = p + 46 + nameLen
            val end = e + extraLen
            while (e + 4 <= end) {
                val id = dir.le(e, 2)
                val len = dir.le(e + 2, 2).toInt()
                if (id == 0x0001L) {
                    var q = e + 4
                    if (size == 0xFFFFFFFFL && q + 8 <= e + 4 + len) { size = dir.le(q, 8); q += 8 }
                    if (packed == 0xFFFFFFFFL && q + 8 <= e + 4 + len) { packed = dir.le(q, 8) }
                }
                e += 4 + len
            }
            out += ZipItem(name, size, packed, method, flags and 1L != 0L, dir.le(p + 16, 4))
            p += 46 + nameLen + extraLen + commentLen
        }
        return out
    }

    /** Uncompressed size from a zstd frame header (first bytes of the file), null when the frame does not say. */
    fun zstdContentSize(head: ByteArray): Long? {
        if (head.size < 6 || head.le(0, 4) != 0xFD2FB528L) return null
        val fhd = head[4].toInt() and 0xFF
        val fcsFlag = fhd shr 6
        val single = (fhd shr 5) and 1
        val dictFlag = fhd and 3
        var p = 5 + (if (single == 0) 1 else 0) + intArrayOf(0, 1, 2, 4)[dictFlag]
        val n = when (fcsFlag) { 0 -> if (single == 1) 1 else 0; 1 -> 2; 2 -> 4; else -> 8 }
        if (n == 0 || p + n > head.size) return null
        val v = head.le(p, n)
        return if (n == 2) v + 256 else v
    }
}
