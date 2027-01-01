package com.nikakvo.phonedrive.data

import android.content.Context
import android.os.PowerManager
import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.RootShell.q
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.tukaani.xz.SeekableInputStream
import org.tukaani.xz.SeekableXZInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** What unpacking [ImageFile] will do: the output name, the file taken from a ZIP and the unpacked size if known. */
data class UnpackPlan(
    val packed: Packed,
    val outName: String,
    val zipEntry: ZipItem?,
    /** Exact unpacked size (ZIP, xz, zstd with a size in its header), null = unknown until it is unpacked. */
    val size: Long?,
    val free: Long?,
    /** A ZIP's files the dialog offers ([ZipChoice.files]), the one in [zipEntry] among them; empty otherwise (fork). */
    val zipFiles: List<ZipItem> = emptyList(),
)

/**
 * Unpacks gzip, xz, bzip2, zstd and ZIP files into an image, inside the app (no tools on the phone needed).
 * The app process cannot read shared storage, so root does only the file access: `cat` streams the packed file
 * in and another `cat` writes the image. The image is written under a hidden temporary name in the same folder
 * and renamed when complete, so a cancelled or failed unpack never leaves a half image in the list.
 */
/** A problem PhoneDrive found itself; its text is shown as it is. */
class UnpackError(msg: String) : Exception(msg)

object Unpack {
    @Volatile private var cancelled = false
    fun cancel() { cancelled = true }

    private fun fail(msg: String): Nothing = throw UnpackError(msg)
    private fun stopIfCancelled() { if (cancelled) fail("Cancelled. Nothing was kept.") }

    private const val MB = 1024L * 1024
    private const val NO_SPACE = "Not enough space on the phone. Nothing was kept."
    /** Kept free on the phone after unpacking, so the phone itself never runs completely out of space. */
    const val RESERVE = 256 * MB

    private suspend fun readBytes(path: String, offset: Long, len: Int): ByteArray {
        // xxd seeks to the offset (same way Detect reads), so this is fast anywhere in a big file.
        val r = RootShell.run("xxd -p -s $offset -l $len ${q(path)} 2>/dev/null | tr -d '\\n'")
        val t = r.out.joinToString("").trim()
        return ByteArray(t.length / 2) { t.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** Reads the ZIP central directory through root and lists the files in it. */
    suspend fun zipItems(img: ImageFile): Result<List<ZipItem>> = runCatching {
        val tailLen = minOf(img.size, 65_557L + 98).toInt()
        val tailStart = img.size - tailLen
        var pos = PackedFiles.findDir(readBytes(img.rootPath, tailStart, tailLen), tailStart)
            ?: fail("This ZIP file is damaged or incomplete (no file list at its end).")
        pos.zip64EocdAt?.let { at ->
            pos = PackedFiles.zip64Dir(readBytes(img.rootPath, at, 56)) ?: fail("This ZIP64 file is damaged.")
        }
        if (pos.size > 16 * MB) fail("This ZIP file lists too many files.")
        PackedFiles.parseDir(readBytes(img.rootPath, pos.offset, pos.size.toInt()))
    }

    /**
     * Lets XZ for Java read the xz index at the end of the file through root, for the exact unpacked size.
     * The index is read a few bytes at a time, so reads come from a 256 KiB window fetched in one root call.
     */
    private class RootSeekable(private val path: String, private val len: Long) : SeekableInputStream() {
        private var pos = 0L
        private var winStart = -1L
        private var win = ByteArray(0)
        override fun length() = len
        override fun position() = pos
        override fun seek(p: Long) { pos = p }
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) == 1) b[0].toInt() and 0xFF else -1 }
        override fun read(b: ByteArray, off: Int, n: Int): Int {
            if (pos >= len) return -1
            if (winStart < 0 || pos < winStart || pos >= winStart + win.size) {
                val want = minOf(256 * 1024L, len - pos).toInt()
                win = kotlinx.coroutines.runBlocking { readBytes(path, pos, want) }
                winStart = pos
                if (win.isEmpty()) return -1
            }
            val at = (pos - winStart).toInt()
            val k = minOf(n, win.size - at)
            System.arraycopy(win, at, b, off, k)
            pos += k
            return k
        }
    }

    private suspend fun xzSize(img: ImageFile): Long? = withContext(Dispatchers.IO) {
        runCatching { SeekableXZInputStream(RootSeekable(img.rootPath, img.size)).use { it.length() } }.getOrNull()
    }

    /** Works out the output name and the unpacked size. [zipEntry]: the file chosen in a ZIP, null = the default. */
    suspend fun plan(
        img: ImageFile, packed: Packed, taken: Collection<String>, userDir: String, zipEntry: String? = null,
    ): Result<UnpackPlan> = runCatching {
        var entry: ZipItem? = null
        var zipFiles = emptyList<ZipItem>()
        val size: Long? = when (packed) {
            Packed.ZIP -> {
                val items = zipItems(img).getOrThrow()
                zipFiles = ZipChoice.files(items)
                entry = ZipChoice.pick(items, zipEntry) ?: fail("This ZIP file has no files in it.")
                if (entry.encrypted)
                    throw ZipEntryRefused("${entry.baseName} in this ZIP is password protected. Unpack it on the PC.", zipFiles)
                if (entry.method != 0 && entry.method != 8 && entry.method != 9 && entry.method != 12)
                    throw ZipEntryRefused(
                        "${entry.baseName} uses a compression method PhoneDrive cannot unpack (${entry.method}). Unpack it on the PC.",
                        zipFiles,
                    )
                entry.size
            }
            Packed.XZ -> xzSize(img)
            Packed.ZSTD -> PackedFiles.zstdContentSize(readBytes(img.rootPath, 0, 18))
            Packed.GZIP, Packed.BZIP2 -> null
        }
        UnpackPlan(packed, PackedFiles.outName(img.name, packed, entry?.name, taken), entry, size, Images.freeSpace(userDir), zipFiles)
    }

    /**
     * Counts the packed bytes read, for the progress bar. Cancel stops here too (fork): the ZIP reader skips the files
     * before the chosen one inside nextEntry, and all it reads for that comes through here.
     */
    private class Counting(input: InputStream) : FilterInputStream(input) {
        @Volatile var count = 0L
        override fun read(): Int { stopIfCancelled(); return super.read().also { if (it >= 0) count++ } }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            stopIfCancelled()
            return super.read(b, off, len).also { if (it > 0) count += it }
        }
        override fun skip(n: Long): Long = super.skip(n).also { count += it }
    }

    private fun su(cmd: String): Process = ProcessBuilder("su", "-c", cmd).redirectErrorStream(false).start()

    /**
     * Unpacks [img] by [plan] into its folder. [onProgress] gets (packed bytes read, packed size, bytes written).
     * Returns the root path of the new image.
     */
    suspend fun run(
        context: Context, img: ImageFile, plan: UnpackPlan, onProgress: (Long, Long, Long) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        cancelled = false
        val dir = img.rootPath.substringBeforeLast('/')
        val target = "$dir/${plan.outName}"
        val tmp = "$dir/.phonedrive-unpack-${plan.outName}.part"
        if (RootShell.run("[ -e ${q(target)} ]").ok) return@withContext Result.failure(Exception("${plan.outName} already exists."))
        val wake = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PhoneDrive:unpack")
        wake.acquire(12 * 60 * 60 * 1000L)
        var reader: Process? = null
        var writer: Process? = null
        var written = 0L
        val result = runCatching {
            RootShell.run(UnpackScript.clearParts(dir))
            // Written at most, so that RESERVE stays free: the plan's size may be unknown or untrue. Read here, as
            // clearParts may have freed space; null = the free space cannot be read, nothing is refused (fork).
            val room = plan.free?.let { Images.freeSpace(Paths.toUser(dir)) }?.minus(RESERVE)
            reader = su("exec cat ${q(img.rootPath)}")
            writer = su("exec cat > ${q(tmp)}")
            val counting = Counting(BufferedInputStream(reader.inputStream, MB.toInt()))
            val data: InputStream = when (plan.packed) {
                Packed.GZIP -> GZIPInputStream(counting, 1 shl 16)
                Packed.XZ -> XZInputStream(counting)
                Packed.BZIP2 -> BZip2CompressorInputStream(counting, true)
                Packed.ZSTD -> com.github.luben.zstd.ZstdInputStream(counting)
                Packed.ZIP -> {
                    val zin = ZipArchiveInputStream(counting, "UTF-8", true, true)
                    val want = plan.zipEntry?.name ?: fail("No file chosen in the ZIP.")
                    while (true) {
                        val e = zin.nextEntry ?: fail("${UnpackScript.cleanName(want)} was not found in the ZIP.")
                        if (e.name == want) break
                    }
                    zin
                }
            }
            val out = writer.outputStream
            val sink = UnpackSink(out, plan)
            val buf = ByteArray(MB.toInt())
            var last = 0L
            data.use { input ->
                while (true) {
                    stopIfCancelled()
                    val n = input.read(buf)
                    if (n < 0) break
                    if (room != null && written + n > room) fail(NO_SPACE)
                    try { sink.write(buf, n) } catch (e: IOException) {
                        fail(noSpaceOr(dir, "Writing the image failed."))
                    }
                    written += n
                    if (written - last >= 8 * MB) { last = written; onProgress(counting.count, img.size, written) }
                }
            }
            out.close()
            if (writer.waitFor() != 0) fail(noSpaceOr(dir, "Writing the image failed."))
            // zstd of several frames unpacks to more than its first header says (fork).
            UnpackSize.problem(plan.packed, plan.size, written)?.let { fail(it) }
            sink.problem()?.let { fail(it) }   // ZIP: CRC-32 of the bytes written vs the entry's (fork)
            onProgress(img.size, img.size, written)
            val fix = RootShell.run(UnpackScript.finish(tmp, target, dir, plan.outName))
            if (!fix.ok) fail(fix.errorText.ifEmpty { "Could not rename the unpacked image." })
            target
        }
        runCatching { reader?.destroy() }
        runCatching { writer?.destroy() }
        if (result.isFailure) RootShell.run("rm -f ${q(tmp)}")
        if (wake.isHeld) wake.release()
        result.recoverCatching { e ->
            throw when {
                cancelled -> UnpackError("Cancelled. Nothing was kept.")
                e is UnpackError -> e
                // The ZIP reader's own texts can name a file of the ZIP (fork).
                else -> UnpackError("The file could not be unpacked (${UnpackScript.cleanName(e.message ?: e.javaClass.simpleName)}). " +
                    "It may be damaged or incomplete. Nothing was kept.")
            }
        }
    }

    private suspend fun noSpaceOr(dir: String, other: String): String {
        val free = Images.freeSpace(Paths.toUser(dir)) ?: return other
        return if (free < 16 * MB) NO_SPACE else other
    }
}
