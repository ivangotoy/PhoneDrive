package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.RootShell.q

data class ImageFile(
    val rootPath: String,   // /data/media/0/iso/name.img
    val name: String,
    val size: Long,
    val modified: Long,     // epoch seconds
) {
    val isIso get() = name.endsWith(".iso", ignoreCase = true)
}

enum class ChecksumType(val label: String, val tool: String) {
    SHA256("SHA-256", "sha256sum"),
    SHA1("SHA-1", "sha1sum"),
    MD5("MD5", "md5sum"),
    SHA512("SHA-512", "sha512sum");

    companion object {
        /** Algorithm from the length of a hex checksum. */
        fun byLength(len: Int) = when (len) {
            64 -> SHA256; 40 -> SHA1; 32 -> MD5; 128 -> SHA512; else -> null
        }
    }
}

/** An expected checksum found in a checksum list next to the image. */
data class Expected(
    val type: ChecksumType,
    val hash: String,             // "" = the image's checksum is in no list (search by checksum)
    val source: String,           // list file name(s)
    val listedName: String? = null, // name in the list when it was found by checksum, not by name (renamed image)
)

object Images {

    private val JOB: String get() = RootTmp.job

    /** Lists the regular, non-hidden files in [userDir], sorted by name. */
    suspend fun list(userDir: String): Result<List<ImageFile>> {
        val d = Paths.toRoot(userDir)
        val r = RootShell.run(ListScript.files(d))
        if (r.code == 2) return Result.failure(Exception("The images folder does not exist: $userDir"))
        if (!r.ok) return Result.failure(Exception(r.errorText.ifEmpty { "Could not read the images folder." }))
        val list = r.out.mapNotNull { line ->
            val a = line.split('|', limit = 3)
            if (a.size < 3) return@mapNotNull null
            val size = a[0].toLongOrNull() ?: return@mapNotNull null
            ImageFile(a[2], Paths.name(a[2]), size, a[1].toLongOrNull() ?: 0)
        }.sortedBy { it.name.lowercase() }
        return Result.success(list)
    }

    /** Free bytes on the file system that holds [userDir]. */
    suspend fun freeSpace(userDir: String): Long? {
        val d = Paths.toRoot(userDir)
        val r = RootShell.run("stat -f -c '%a %S' ${q(d)}")
        val a = r.out.firstOrNull()?.trim()?.split(Regex("\\s+")) ?: return null
        val blocks = a.getOrNull(0)?.toLongOrNull() ?: return null
        val bs = a.getOrNull(1)?.toLongOrNull() ?: return null
        return blocks * bs
    }

    /** Creates the folder with the same owner and SELinux label as its parent, like a normal user folder. */
    suspend fun ensureDir(userDir: String): Result<Unit> {
        val d = Paths.toRoot(userDir)
        val badName = NewName.hasControl(Paths.name(d))
        val r = RootShell.run(
            """
            D=${q(d)}
            [ -d "${'$'}D" ] && exit 0
            ${if (badName) "exit 9" else ""}
            mkdir -p "${'$'}D" || exit 1
            P=${'$'}(dirname "${'$'}D")
            chown ${'$'}(stat -c '%u:%g' "${'$'}P") "${'$'}D" 2>/dev/null
            chmod ${'$'}(stat -c '%a' "${'$'}P") "${'$'}D" 2>/dev/null
            chcon "${'$'}(stat -c %C "${'$'}P")" "${'$'}D" 2>/dev/null || restorecon "${'$'}D" 2>/dev/null
            exit 0
            """.trimIndent()
        )
        return if (r.ok) Result.success(Unit)
        else Result.failure(Exception(if (badName) NewName.CONTROL else "Could not create the folder $userDir"))
    }

    /**
     * Owner/mode/label fix so other apps (file managers, MTP) can see a file root created.
     * The SELinux label is copied from the folder: restorecon alone drops the per-user MLS
     * categories (s0:cNNN,...) that every other file in shared storage carries.
     */
    private fun fixOwner(fileVar: String) = """
        chown ${'$'}(stat -c '%u:%g' "${'$'}(dirname "$fileVar")") "$fileVar" 2>/dev/null
        chmod 0660 "$fileVar" 2>/dev/null
        chcon "${'$'}(stat -c %C "${'$'}(dirname "$fileVar")")" "$fileVar" 2>/dev/null || restorecon "$fileVar" 2>/dev/null
    """.trimIndent()

    /**
     * Creates an empty, fully allocated image (no file system, reads as zeros).
     * Fully allocated, so a later write from the PC can never run out of space halfway.
     */
    suspend fun create(userDir: String, fileName: String, bytes: Long): Result<String> {
        if (NewName.hasControl(fileName)) return Result.failure(Exception(NewName.CONTROL))
        ensureDir(userDir).onFailure { return Result.failure(it) }
        val path = Paths.toRoot(userDir) + "/" + fileName
        val script = "F=" + q(path) + "; " +
            "[ -e \"\$F\" ] && { echo 'A file with this name already exists.'; exit 17; }; " +
            "fallocate -l $bytes \"\$F\" 2>/dev/null || { rm -f \"\$F\"; echo 'Not enough space, or the file system cannot reserve space.'; exit 5; }; " +
            fixOwner("\$F").replace("\n", "; ") + "; exit 0"
        val r = RootShell.runLong("sh -c " + q(script), JOB)
        return if (r.ok) Result.success(path)
        else Result.failure(Exception(r.errorText.ifEmpty { "Creating the image failed (code ${r.code})." }))
    }

    private val FS_TMP: String get() = RootTmp.fs

    private const val STEP_RESERVE = "Reserving the space"
    private const val STEP_MAKE = "Making the file system"
    private const val STEP_CHECK = "Checking the file system"
    private const val STEP_COPY = "Copying it into the image"
    private const val STEP_COMPARE = "Comparing the copy"
    private const val STEP_TABLE = "Writing the partition table"

    /** Steps of [createFormatted] for this choice, in order, for the progress bar. */
    fun formatSteps(fs: FsLayout.Fs?, table: FsLayout.Table): List<String> = buildList {
        add(STEP_RESERVE)
        if (fs != null) { add(STEP_MAKE); add(STEP_CHECK); add(STEP_COPY); add(STEP_COMPARE) }
        if (table != FsLayout.Table.NONE) add(STEP_TABLE)
    }

    /**
     * Creates a fully allocated image with a partition table ([table]: GPT or MBR, one partition from 1 MiB to the
     * end, or NONE) and a FAT32 or exFAT file system in the partition ([fs] null = no file system).
     * - fs null + NONE: all zeros, same as [create] (for Rufus, Ventoy).
     * - fs null + GPT/MBR: the table with one empty partition, so the PC offers to format it (e.g. NTFS).
     * - fs + NONE: the file system from sector 0, no table ("superfloppy").
     *
     * The file system is built in a sparse temp file of exactly the partition size (FAT32 by [FsLayout],
     * exFAT by mkfs.exfat), checked with the phone's fsck, then only its metadata head is copied into the image
     * (the rest of a new file system is zeros, and the fallocate'd image already reads as zeros). Loop devices are
     * not used: kernels with baseband_guard deny writes to them. Any failure deletes the half-made image.
     * [workDir] = the app's cache folder for the small FAT32/partition table pieces.
     * [onStep] is called with the index into [formatSteps] when that step starts.
     */
    suspend fun createFormatted(
        userDir: String, fileName: String, bytes: Long, fs: FsLayout.Fs?, table: FsLayout.Table, label: String,
        workDir: java.io.File, onStep: (Int) -> Unit = {},
    ): Result<String> {
        val lab = checkLayout(bytes, fs, table, label).getOrElse { return Result.failure(it) }
        onStep(0)
        val path = create(userDir, fileName, bytes).getOrElse { return Result.failure(it) }
        val r = fill(path, bytes, fs, table, lab, workDir, onStep)
        if (r.isFailure) RootShell.run("rm -f -- ${q(path)}")
        return r.map { path }
    }

    /**
     * Resize with "Erase and use the full size": grows the image at [rootPath] to [bytes] and makes a new
     * partition table and file system over the whole size (same steps as [createFormatted]). The old files are
     * gone afterwards (like a quick format). The first 32 MiB are zeroed first, so no old partition table, boot
     * sector or backup boot sector is left for the PC to find. The image is not deleted when a step fails.
     */
    suspend fun reformat(
        rootPath: String, bytes: Long, fs: FsLayout.Fs?, table: FsLayout.Table, label: String,
        workDir: java.io.File, onStep: (Int) -> Unit = {},
    ): Result<Unit> {
        val lab = checkLayout(bytes, fs, table, label).getOrElse { return Result.failure(it) }
        onStep(0)
        val img = q(rootPath)
        val mb = 1024L * 1024
        val clear = minOf(32L, bytes / mb)
        // A script, so it goes through sh -c: runLong execs its command, and a bare "a || b; c" would run only a.
        val script = "fallocate -l $bytes $img 2>/dev/null || { echo 'Not enough space to grow the image.'; exit 5; }; " +
            "dd if=/dev/zero of=$img bs=$mb count=$clear conv=notrunc 2>/dev/null || { echo 'Could not clear the old file system.'; exit 6; }; exit 0"
        val r = RootShell.runLong("sh -c " + q(script), JOB)
        if (!r.ok) return Result.failure(Exception(r.errorText.ifEmpty { "Growing the image failed (code ${r.code})." }))
        return fill(rootPath, bytes, fs, table, lab, workDir, onStep).recoverCatching {
            throw Exception("${it.message} The old files are already gone: try again or delete the image.")
        }
    }

    /** Checks a size / file system / table / label choice. Returns the cleaned label. */
    private suspend fun checkLayout(bytes: Long, fs: FsLayout.Fs?, table: FsLayout.Table, label: String): Result<String> {
        fun fail(msg: String) = Result.failure<String>(Exception(msg))
        val part = FsLayout.partitionSectors(bytes, table)
        if (part > FsLayout.tableMaxSectors(table)) return fail("An MBR partition can be at most 2 TB. Choose GPT.")
        if (table != FsLayout.Table.NONE && part < FsLayout.PART_START)
            return fail(if (table == FsLayout.Table.GPT) "With GPT the image needs at least 3 MB." else "With MBR the image needs at least 2 MB.")
        if (fs == null) return Result.success("")
        if (fs == FsLayout.Fs.FAT32 && part > FsLayout.MBR_MAX_SECTORS) return fail("FAT32 can be at most 2 TB. Choose exFAT.")
        val min = if (fs == FsLayout.Fs.FAT32) FsLayout.FAT32_MIN_BYTES else FsLayout.EXFAT_MIN_BYTES
        if (bytes < min) return fail("${fs.label} needs an image of at least ${min / (1024 * 1024)} MB.")
        val lab = FsLayout.cleanLabel(label, fs)
        if (!FsLayout.labelValid(lab, fs)) return fail("This drive label cannot be used for ${fs.label}.")
        if (fs == FsLayout.Fs.EXFAT && !RootShell.run("command -v mkfs.exfat >/dev/null").ok)
            return fail("This phone has no mkfs.exfat, so PhoneDrive cannot make exFAT. Choose FAT32.")
        return Result.success(lab)
    }

    /**
     * Writes the file system and partition table into the image at [path] (already [bytes] long, reading as zeros
     * where it matters). The file system is built in a sparse temp file of exactly the partition size (FAT32 by
     * [FsLayout], exFAT by mkfs.exfat), checked with the phone's fsck, then only its metadata head is copied into
     * the image. Loop devices are not used: kernels with baseband_guard deny writes to them.
     */
    private suspend fun fill(
        path: String, bytes: Long, fs: FsLayout.Fs?, table: FsLayout.Table, lab: String,
        workDir: java.io.File, onStep: (Int) -> Unit,
    ): Result<Unit> {
        val steps = formatSteps(fs, table)
        fun step(name: String) = onStep(steps.indexOf(name))
        fun fail(msg: String): Result<Unit> = Result.failure(Exception(msg))
        val part = FsLayout.partitionSectors(bytes, table)
        val start = FsLayout.partStart(table)
        if (fs == null) {
            if (table == FsLayout.Table.NONE) return Result.success(Unit)
            step(STEP_TABLE)
            return if (writeChunks(tableChunks(table, bytes, part, 0x07, ""), path, workDir)) Result.success(Unit)
            else fail("Writing the partition table failed.")
        }
        val tools = RootShell.run("for t in fsck.exfat fsck_msdos; do command -v \$t >/dev/null && echo \$t; done").out
        val fsck = if (fs == FsLayout.Fs.EXFAT) "fsck.exfat" else "fsck_msdos"
        val t = q(FS_TMP)
        val img = q(path)
        val result: Result<Unit> = run {
            step(STEP_MAKE)
            if (!RootShell.run("rm -f $t; truncate -s ${part * FsLayout.SECTOR} $t").ok)
                return@run fail("Could not make the temporary file in the app's cache folder.")
            val headSectors: Long
            if (fs == FsLayout.Fs.FAT32) {
                val layout = runCatching {
                    FsLayout.fat32(part, start, lab, kotlin.random.Random.nextInt())
                }.getOrElse { return@run fail("This size does not fit FAT32: ${it.message}") }
                if (!writeChunks(layout.chunks, FS_TMP, workDir)) return@run fail("Writing the FAT32 file system failed.")
                headSectors = layout.headSectors
            } else {
                // A plain ASCII label goes through mkfs.exfat -L. Any other label (e.g. Cyrillic) is written by
                // PhoneDrive into the label entry, so it does not depend on the phone's locale.
                val ascii = FsLayout.labelAscii(lab)
                val mk = RootShell.runLong("mkfs.exfat ${if (lab.isEmpty() || !ascii) "" else "-L " + q(lab) + " "}$t", JOB)
                if (!mk.ok) return@run fail("mkfs.exfat failed: ${mk.errorText.lines().lastOrNull().orEmpty()}")
                val boot = hex(RootShell.run("xxd -p -l 512 $t | tr -d '\\n'").out.joinToString("").trim())
                val head = runCatching { FsLayout.exfatHeadSectors(boot) }.getOrNull()
                    ?: return@run fail("mkfs.exfat made no exFAT boot sector PhoneDrive can read.")
                // mkfs.exfat must not have written past the head (the temp file is sparse: allocated = written).
                val alloc = RootShell.run("stat -c '%b %B' $t").out.firstOrNull()?.trim()?.split(' ')
                    ?.let { (it.getOrNull(0)?.toLongOrNull() ?: 0) * (it.getOrNull(1)?.toLongOrNull() ?: 0) }
                if (alloc == null || alloc > head * FsLayout.SECTOR + 1024L * 1024)
                    return@run fail("mkfs.exfat wrote more than PhoneDrive expected (${alloc ?: "?"} bytes). Nothing was copied.")
                if (lab.isNotEmpty() && !ascii) {
                    val rootSec = FsLayout.exfatRootSector(boot) ?: return@run fail("Could not find the exFAT root directory.")
                    val sec = hex(RootShell.run("xxd -p -s ${rootSec * FsLayout.SECTOR} -l 512 $t | tr -d '\\n'").out.joinToString("").trim())
                    val patched = FsLayout.exfatWithLabel(sec, lab) ?: return@run fail("mkfs.exfat made no label entry to write the label into.")
                    if (!writeChunks(listOf(FsLayout.Chunk(rootSec, patched)), FS_TMP, workDir)) return@run fail("Writing the drive label failed.")
                }
                if (lab.isNotEmpty()) {
                    // Read the label back: what the PC will show.
                    val rootSec = FsLayout.exfatRootSector(boot) ?: return@run fail("Could not find the exFAT root directory.")
                    val sec = hex(RootShell.run("xxd -p -s ${rootSec * FsLayout.SECTOR} -l 512 $t | tr -d '\\n'").out.joinToString("").trim())
                    if (FsLayout.exfatLabel(sec) != lab) return@run fail("The drive label in the new file system is not \"$lab\".")
                }
                headSectors = head
            }
            step(STEP_CHECK)
            if (fsck in tools) {
                val ck = RootShell.runLong("$fsck -n $t", JOB)
                if (!ck.ok) return@run fail("The new file system did not pass $fsck: ${ck.errorText.lines().lastOrNull().orEmpty()}")
            }
            step(STEP_COPY)
            val mb = 1024L * 1024
            val count = (headSectors * FsLayout.SECTOR + mb - 1) / mb
            val at = start * FsLayout.SECTOR / mb            // the partition starts at 1 MiB, or 0 with no table
            val cp = RootShell.runLong("dd if=$t of=$img bs=$mb seek=$at count=$count conv=notrunc", JOB)
            if (!cp.ok) return@run fail("Copying the file system into the image failed.")
            step(STEP_COMPARE)
            val same = RootShell.run(
                "a=\$(dd if=$t bs=$mb count=$count 2>/dev/null | sha256sum); " +
                    "b=\$(dd if=$img bs=$mb skip=$at count=$count 2>/dev/null | sha256sum); [ \"\${a%% *}\" = \"\${b%% *}\" ]"
            )
            if (!same.ok) return@run fail("The file system in the image does not match what was made.")
            if (table != FsLayout.Table.NONE) {
                step(STEP_TABLE)
                if (!writeChunks(tableChunks(table, bytes, part, fs.mbrType, lab), path, workDir)) return@run fail("Writing the partition table failed.")
            }
            Result.success(Unit)
        }
        RootShell.run("rm -f $t")
        return result
    }

    /**
     * The partition table pieces for one partition from 1 MiB over [part] sectors ([mbrType] for MBR). A GPT
     * partition is named like the drive ([label]); without a label it gets the name Windows gives.
     */
    internal fun tableChunks(
        table: FsLayout.Table, bytes: Long, part: Long, mbrType: Int, label: String,
    ): List<FsLayout.Chunk> = when (table) {
        FsLayout.Table.NONE -> emptyList()
        FsLayout.Table.MBR -> listOf(FsLayout.Chunk(0, FsLayout.mbr(part, mbrType, kotlin.random.Random.nextInt())))
        FsLayout.Table.GPT -> FsLayout.gpt(
            bytes / FsLayout.SECTOR, part, FsLayout.BASIC_DATA_GUID,
            FsLayout.randomGuid(), FsLayout.randomGuid(), label.ifEmpty { "Basic data partition" },
        ).let { listOf(it.head, it.tail) }
    }

    /** Writes [chunks] at their sectors into [target] (root), through small files in [workDir]. */
    private suspend fun writeChunks(chunks: List<FsLayout.Chunk>, target: String, workDir: java.io.File): Boolean {
        val files = chunks.mapIndexed { i, c ->
            java.io.File(workDir, "phonedrive-chunk-$i.bin").also { it.writeBytes(c.bytes) } to c
        }
        return try {
            val script = files.joinToString("\n") { (f, c) ->
                "dd if=${q(f.absolutePath)} of=${q(target)} bs=${FsLayout.SECTOR} seek=${c.sector} conv=notrunc 2>/dev/null || exit 1"
            } + "\nexit 0"
            RootShell.run(script).ok
        } finally {
            files.forEach { it.first.delete() }
        }
    }

    private fun hex(s: String): ByteArray {
        val t = s.trim()
        return ByteArray(t.length / 2) { t.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /**
     * Drive label of the FAT32 or exFAT file system at byte [start] of the image ("" when there is none),
     * to keep it when the image is erased to its full size.
     */
    suspend fun currentLabel(rootPath: String, start: Long, fs: String): String {
        val boot = hex(RootShell.run("xxd -p -s $start -l 512 ${q(rootPath)} | tr -d '\\n'").out.joinToString("").trim())
        if (boot.size < 512) return ""
        return when (fs) {
            "FAT32" -> String(boot, 71, 11, Charsets.US_ASCII).trim().takeUnless { it == "NO NAME" }.orEmpty()
            "exFAT" -> {
                val root = FsLayout.exfatRootSector(boot) ?: return ""
                val sec = hex(RootShell.run("xxd -p -s ${start + root * FsLayout.SECTOR} -l 512 ${q(rootPath)} | tr -d '\\n'").out.joinToString("").trim())
                FsLayout.exfatLabel(sec).orEmpty()
            }
            else -> ""
        }
    }

    /** Grows an image to [bytes]. The file systems inside are not touched. */
    suspend fun grow(rootPath: String, bytes: Long): Result<Unit> {
        val r = RootShell.runLong("fallocate -l $bytes ${q(rootPath)}", JOB)
        return if (r.ok) Result.success(Unit)
        else Result.failure(Exception(r.errorText.ifEmpty { "Resizing failed." }))
    }

    suspend fun rename(rootPath: String, newName: String): Result<String> {
        val target = rootPath.substringBeforeLast('/') + "/" + newName
        // A case-only change also works where storage ignores case (fork).
        val r = RootShell.run(RenameScript.of(rootPath, target))
        return if (r.ok) Result.success(target)
        else Result.failure(Exception(r.errorText.ifEmpty { "Renaming failed." }))
    }

    suspend fun delete(rootPath: String): Result<Unit> {
        val r = RootShell.run("rm -f -- ${q(rootPath)}")
        return if (r.ok) Result.success(Unit) else Result.failure(Exception(r.errorText.ifEmpty { "Deleting failed." }))
    }

    suspend fun checksum(rootPath: String, type: ChecksumType): Result<String> {
        val r = RootShell.runLong("${type.tool} ${q(rootPath)}", JOB)
        val hash = r.out.firstOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull()
        return if (r.ok && !hash.isNullOrEmpty()) Result.success(hash)
        else Result.failure(Exception(if (r.code == 143 || r.code == 137) "Cancelled." else r.errorText.ifEmpty { "Checksum failed." }))
    }

    suspend fun cancelJob() = RootShell.cancel(JOB)

    /** Reads a small text file (max 1 MB). Root by default, a plain map in the JVM tests. */
    internal var readText: suspend (String) -> String = { rootPath ->
        RootShell.run("head -c 1048576 ${q(rootPath)}").out.joinToString("\n")
    }

    private val gnuLine = Regex("^([0-9a-fA-F]{32,128})\\s+\\*?(.+)$")
    private val bsdLine = Regex("^(?:SHA256|SHA1|MD5|SHA512)\\s*\\((.+)\\)\\s*=\\s*([0-9a-fA-F]{32,128})$")
    private val bareLine = Regex("^([0-9a-fA-F]{32,128})$")

    /**
     * Looks for the expected checksum of [img] in the checksum lists among [files]
     * (SHA256SUMS, *.sha256, BSD style "SHA256 (name) = hash", or a file with only the hash).
     */
    /** Every checksum in every list of [files], by algorithm: hash -> (name in the list, list file). */
    suspend fun allListed(files: List<ImageFile>): Map<ChecksumType, Map<String, Pair<String, String>>> {
        val out = HashMap<ChecksumType, HashMap<String, Pair<String, String>>>()
        for (f in files.filter { Detect.isChecksumFile(it.name) && it.size <= 1024 * 1024 }) {
            for (raw in readText(f.rootPath).lineSequence()) {
                val line = raw.trim()
                var hash: String? = null
                var name: String? = null
                gnuLine.matchEntire(line)?.let { hash = it.groupValues[1]; name = it.groupValues[2] }
                bsdLine.matchEntire(line)?.let { name = it.groupValues[1]; hash = it.groupValues[2] }
                val h = hash ?: continue
                val type = ChecksumType.byLength(h.length) ?: continue
                val n = name?.trim()?.substringAfterLast('/')?.removePrefix("*") ?: continue
                out.getOrPut(type) { HashMap() }[h.lowercase()] = n to f.name
            }
        }
        return out
    }

    /** The first line that names [img] and that [accept] takes; its Boolean: the line is a bare checksum (fork, [ListCheck]). */
    suspend fun findExpected(
        img: ImageFile, files: List<ImageFile>, accept: (Expected, Boolean) -> Boolean = { _, _ -> true },
    ): Expected? {
        val lists = files.filter { Detect.isChecksumFile(it.name) && it.size <= 1024 * 1024 }
            // the list named after the image first (kali.iso.sha256), then general ones (SHA256SUMS)
            .sortedByDescending { it.name.startsWith(img.name, ignoreCase = true) }
        for (f in lists) {
            val own = f.name.startsWith(img.name, ignoreCase = true)
            for (raw in readText(f.rootPath).lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                var hash: String? = null
                var name: String? = null
                gnuLine.matchEntire(line)?.let { hash = it.groupValues[1]; name = it.groupValues[2] }
                bsdLine.matchEntire(line)?.let { name = it.groupValues[1]; hash = it.groupValues[2] }
                if (hash == null && own) bareLine.matchEntire(line)?.let { hash = it.groupValues[1]; name = img.name }
                val h = hash ?: continue
                val n = name?.trim()?.substringAfterLast('/')?.removePrefix("./") ?: continue
                if (!n.equals(img.name, ignoreCase = true)) continue
                val type = ChecksumType.byLength(h.length) ?: continue
                val e = Expected(type, h.lowercase(), f.name)
                if (accept(e, bareLine.matches(line))) return e
            }
        }
        return null
    }

    /** Lists sub-folders of [userDir] for the folder picker. */
    suspend fun subDirs(userDir: String): List<String> {
        val d = Paths.toRoot(userDir)
        val r = RootShell.run(ListScript.dirs(d))
        return r.out.filter { it.isNotBlank() && !it.startsWith(".") }.sortedBy { it.lowercase() }
    }
}
