package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.RootShell.q

/** What kind of file an image is, found from its magic bytes (never from the file name alone). */
enum class Kind {
    HYBRID_ISO,      // ISO 9660 with a partition table: works as USB and as CD-ROM
    ISO,             // plain ISO 9660/UDF: CD-ROM
    GPT_DISK,
    MBR_DISK,
    VENTOY,          // Ventoy multiboot disk
    VOLUME,          // file system without a partition table (e.g. NTFS volume)
    BLANK,           // all zeros so far: new, empty image
    VHD_FIXED,       // raw disk + VHD footer: works like a disk
    DMG,             // Apple disk image: only uncompressed ones work
    COMPRESSED,      // gz, xz, bz2, zip, zst, 7z: must be unpacked first
    UNSUPPORTED,     // wim, esd, qcow2, vhdx, dynamic VHD...
    CHECKSUMS,       // SHA256SUMS, *.sha256 ...
    UNKNOWN,
}

data class Content(
    val kind: Kind,
    val summary: String,          // row subtitle, e.g. "Hybrid ISO - USB or CD"
    val fileSystems: List<String> = emptyList(),
    /** Windows / Linux / data, for the coloured icon and the word in the list. */
    val family: Family = Family.NONE,
    /** GPT/MBR disks: partitions found (only the first two entries are read, so 0, 1 or 2). */
    val partitions: Int = 0,
    /** Byte offset of the partition of fileSystems[0], else of the first one (0 for a volume without a partition table). */
    val partStart: Long = 0,
    /** Compressed file PhoneDrive can unpack (null for 7-Zip and everything else). */
    val packed: Packed? = null,
) {
    /** True when CD-ROM mode shows real data. */
    val cdromUseful get() = kind == Kind.HYBRID_ISO || kind == Kind.ISO
    /** False for files the PC could not use at all. */
    val hostable get() = kind != Kind.COMPRESSED && kind != Kind.UNSUPPORTED && kind != Kind.CHECKSUMS
}

object Detect {

    /** Added to the summary of a volume whose file system is bigger than its space; the list shows it in red. */
    const val TOO_BIG = " (damaged: file system bigger than its space)"

    // SHA256SUMS, kali-2026.3-SHA256SUMS.txt, Fedora-...-CHECKSUM, x.iso.sha256, x.iso.md5sum ...
    // A prefix must end with - _ or . so that names like "mychecksum.img" stay images.
    private val checksumName = Regex(
        "(?i)(.*[-_.])?(sha1sums?|sha256sums?|sha512sums?|md5sums?|checksums?)(\\..*)?" +
            "|.*\\.(sha1|sha1sum|sha256|sha256sum|sha512|sha512sum|md5|md5sum)(\\.txt)?"
    )

    fun isChecksumFile(name: String) = checksumName.matches(name)

    /** Byte ranges reader used by [detect]: root by default, a plain file reader in the JVM tests (fork). */
    internal var read: suspend (String, List<Triple<String, Long, Int>>) -> Map<String, ByteArray> = ::rootRead

    /** Reads byte ranges of [path] as hex, one "key=hex" line per range. Offsets are computed in Kotlin. */
    private suspend fun rootRead(path: String, ranges: List<Triple<String, Long, Int>>): Map<String, ByteArray> {
        if (ranges.isEmpty()) return emptyMap()
        val cmd = buildString {
            append("F=").append(q(path)).append('\n')
            ranges.forEach { (key, off, len) ->
                append("echo \"$key=\$(xxd -p -s $off -l $len \"\$F\" 2>/dev/null | tr -d '\\n')\"\n")
            }
        }
        val r = RootShell.run(cmd)
        return r.out.mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to hex(line.substring(i + 1))
        }.toMap()
    }

    private fun hex(s: String): ByteArray {
        val t = s.trim()
        val out = ByteArray(t.length / 2)
        for (i in out.indices) out[i] = t.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    private fun ByteArray.at(off: Int, vararg b: Int): Boolean =
        size >= off + b.size && b.indices.all { this[off + it] == b[it].toByte() }

    private fun ByteArray.ascii(off: Int, len: Int): String =
        if (size < off + len) "" else String(this, off, len, Charsets.ISO_8859_1)

    private fun ByteArray.le(off: Int, len: Int): Long {
        if (size < off + len) return 0
        var v = 0L
        for (i in len - 1 downTo 0) v = (v shl 8) or (this[off + i].toLong() and 0xFF)
        return v
    }

    private fun ByteArray.be(off: Int, len: Int): Long {
        if (size < off + len) return 0
        var v = 0L
        for (i in 0 until len) v = (v shl 8) or (this[off + i].toLong() and 0xFF)
        return v
    }

    private fun ByteArray.allZero() = isNotEmpty() && all { it == 0.toByte() }

    /** File system in a boot sector (90 bytes from the volume start) + ext magic (2 bytes at +1080). */
    private fun fsOf(boot: ByteArray?, ext: ByteArray?): String? {
        if (boot == null) return null
        val oem = boot.ascii(3, 8)
        return when {
            oem.startsWith("NTFS") -> "NTFS"
            oem.startsWith("EXFAT") -> "exFAT"
            boot.ascii(82, 5) == "FAT32" -> "FAT32"
            boot.ascii(54, 5) == "FAT16" -> "FAT16"
            boot.ascii(54, 5) == "FAT12" -> "FAT12"
            ext != null && ext.at(0, 0x53, 0xEF) -> "ext4"
            else -> null
        }
    }

    private fun fatLabel(boot: ByteArray?): String {
        if (boot == null) return ""
        return (if (boot.ascii(82, 5) == "FAT32") boot.ascii(71, 11) else boot.ascii(43, 11)).trim()
    }

    /**
     * Windows, Linux or data, from the volume labels and top-folder names of [volumes] (start, boot sector).
     * ext4 counts as Linux. No sign of either but a file system = data; no file system = unknown.
     */
    private suspend fun familyOf(img: ImageFile, volumes: List<Pair<Long, ByteArray>>, fss: List<String>): Family {
        val ranges = volumes.mapIndexedNotNull { i, (start, boot) ->
            FamilyScan.volumeRead(boot)?.let { (off, len) -> Triple("v$i", start + off, len) }
                ?.takeIf { it.second + it.third <= img.size }
        }
        val data = read(img.rootPath, ranges)
        val found = volumes.mapIndexedNotNull { i, (_, boot) -> FamilyScan.volumeFamily(boot, data["v$i"]) }
        return when {
            Family.WINDOWS in found -> Family.WINDOWS
            Family.LINUX in found || "ext4" in fss -> Family.LINUX
            fss.isNotEmpty() -> Family.DATA
            else -> Family.NONE
        }
    }

    private fun packedContent(what: String, p: Packed) = Content(Kind.COMPRESSED, "$what - tap to unpack", packed = p)

    suspend fun detect(img: ImageFile): Content {
        if (isChecksumFile(img.name)) return Content(Kind.CHECKSUMS, "Checksum list")
        if (img.size < 512) return Content(Kind.UNKNOWN, "Small file - not an image")

        val tailOff = img.size - 512
        val a = read(img.rootPath, listOf(
            Triple("s0", 0L, 512),
            Triple("s1", 512L, 8),
            Triple("pt", 1024L, 256),
            Triple("iso", 32769L, 5),
            Triple("tail", tailOff, 512),
            Triple("z", 32768L, 512),
            Triple("ext", 1080L, 2),
        ))
        val s0 = a["s0"] ?: return Content(Kind.UNKNOWN, "Unreadable")
        val tail = a["tail"] ?: ByteArray(0)

        // 1. Containers and compressed files (magic at the start)
        when {
            s0.at(0, 0x1F, 0x8B) -> return packedContent("Compressed (gzip)", Packed.GZIP)
            s0.at(0, 0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> return packedContent("Compressed (xz)", Packed.XZ)
            s0.at(0, 0x42, 0x5A, 0x68) -> return packedContent("Compressed (bzip2)", Packed.BZIP2)
            s0.at(0, 0x28, 0xB5, 0x2F, 0xFD) -> return packedContent("Compressed (zstd)", Packed.ZSTD)
            s0.at(0, 0x50, 0x4B, 0x03, 0x04) -> return packedContent("ZIP archive", Packed.ZIP)
            s0.at(0, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> return Content(Kind.COMPRESSED, "7-Zip archive - unpack it on the PC")
            s0.ascii(0, 5) == "MSWIM" -> return Content(Kind.UNSUPPORTED, "WIM/ESD archive - cannot be hosted")
            s0.at(0, 0x51, 0x46, 0x49, 0xFB) -> return Content(Kind.UNSUPPORTED, "QCOW2 virtual disk - cannot be hosted")
            s0.ascii(0, 8) == "vhdxfile" -> return Content(Kind.UNSUPPORTED, "VHDX virtual disk - cannot be hosted")
        }
        // Dynamic VHD has its footer copy at the start; fixed VHD only at the end.
        if (s0.ascii(0, 8) == "conectix") return Content(Kind.UNSUPPORTED, "Dynamic VHD - cannot be hosted")

        val hasMbr = s0.at(510, 0x55, 0xAA)
        val hasGpt = a["s1"]?.ascii(0, 8) == "EFI PART"

        // 2. ISO 9660: volume ID and the names in the top folder tell Windows from Linux
        if (a["iso"]?.ascii(0, 5) == "CD001") {
            val pvd = a["z"] ?: ByteArray(0)
            val dir = FamilyScan.isoRootDir(pvd)?.let { (off, len) -> read(img.rootPath, listOf(Triple("d", off, len)))["d"] }
            val family = FamilyScan.isoFamily(pvd, dir) ?: Family.NONE
            return if (hasMbr || hasGpt) Content(Kind.HYBRID_ISO, "Hybrid ISO - USB or CD", family = family)
            else Content(Kind.ISO, "ISO image - use CD-ROM", family = family)
        }

        // 3. Footers at the end
        if (tail.ascii(0, 8) == "conectix") {
            val type = tail.be(60, 4)
            return if (type == 2L) Content(Kind.VHD_FIXED, "VHD (fixed) - works like a disk")
            else Content(Kind.UNSUPPORTED, "Dynamic VHD - cannot be hosted")
        }
        if (tail.ascii(0, 4) == "koly") return Content(Kind.DMG, "Apple DMG - only uncompressed DMGs work")

        // 4. File system without a partition table (boot sector at 0)
        fsOf(s0, a["ext"])?.let { fs ->
            val tooBig = FsLayout.fsSectors(s0)?.let { it * 512 > img.size } == true
            val family = familyOf(img, listOf(0L to s0), listOf(fs))
            return Content(Kind.VOLUME, "$fs volume (no partition table)" + if (tooBig) TOO_BIG else "", listOf(fs), family, 0, 0)
        }

        // 5. Partitioned disks: read the boot sectors of the first two partitions
        val starts = mutableListOf<Long>()
        val lengths = mutableListOf<Long>()   // partition sizes in sectors, same order as starts
        if (hasGpt) {
            val pt = a["pt"] ?: ByteArray(0)
            for (e in 0 until 2) {
                val base = e * 128
                val typeGuidEmpty = pt.size >= base + 16 && (0 until 16).all { pt[base + it] == 0.toByte() }
                val first = pt.le(base + 32, 8)
                if (!typeGuidEmpty && first > 0) { starts += first * 512; lengths += pt.le(base + 40, 8) - first + 1 }
            }
        } else if (hasMbr) {
            for (e in 0 until 2) {
                val base = 446 + e * 16
                val type = s0[base + 4].toInt() and 0xFF
                val lba = s0.le(base + 8, 4)
                if (type != 0 && lba > 0) { starts += lba * 512; lengths += s0.le(base + 12, 4) }
            }
        }
        if (starts.isNotEmpty()) {
            val ranges = PartitionReads.ranges(starts, img.size)
            val b = read(img.rootPath, ranges)
            val fss = starts.indices.mapNotNull { fsOf(b["b$it"], b["e$it"]) }
            // A file system bigger than its partition: the PC sees it as RAW (unreadable).
            val tooBig = starts.indices.any { i ->
                val boot = b["b$i"] ?: return@any false
                FsLayout.fsSectors(boot)?.let { it > lengths[i] } == true
            }
            val labels = starts.indices.map { fatLabel(b["b$it"]) }
            if (labels.any { it == "VTOYEFI" }) return Content(Kind.VENTOY, "Ventoy disk", fss)
            val kind = if (hasGpt) Kind.GPT_DISK else Kind.MBR_DISK
            val name = if (hasGpt) "GPT disk" else "MBR disk"
            // A partition whose first sector is all zeros: made empty, waiting to be formatted on the PC.
            val empty = fss.isEmpty() && starts.indices.all { b["b$it"]?.allZero() == true }
            val what = when {
                fss.isNotEmpty() -> "$name - ${fss.distinct().joinToString(" + ")}"
                empty -> "$name - empty partition"
                else -> name
            }
            val family = familyOf(img, starts.indices.mapNotNull { i -> b["b$i"]?.let { starts[i] to it } }, fss)
            return Content(kind, what + if (tooBig) TOO_BIG else "", fss, family, starts.size, PartitionReads.fsStart(starts) { fsOf(b["b$it"], b["e$it"]) != null })
        }
        if (hasGpt) return Content(Kind.GPT_DISK, "GPT disk")
        if (hasMbr) return Content(Kind.MBR_DISK, "MBR disk")

        // 6. Empty
        if (s0.allZero() && (a["z"]?.allZero() != false)) return Content(Kind.BLANK, "Blank - no file system yet")
        return Content(Kind.UNKNOWN, "Unknown data")
    }
}
