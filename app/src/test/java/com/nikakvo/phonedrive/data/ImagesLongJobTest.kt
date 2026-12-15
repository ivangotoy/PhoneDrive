package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Create, Erase and use the full size, Resize, Checksum and Cancel on a real sh (fork): [RootShell.run] and
 * [RootShell.runLong] (through its real pid-file wrapper) run `sh -c` on files in a temporary folder. `xxd` is not in
 * the release build's container, so its reads are answered from the file; [Detect.read] reads the file directly.
 */
class ImagesLongJobTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootRunner = RootShell.runner
    private val rootLongRunner = RootShell.longRunner
    private val rootDir = RootTmp.dir
    private val rootRead = Detect.read
    private val mib = 1024L * 1024

    private lateinit var app: File
    private lateinit var dir: File
    private var fifo: File? = null
    /** Checks run on each [RootShell.runLong] script before it runs. */
    private var beforeLong: (String) -> Unit = {}

    private val xxd = Regex("""xxd -p -s (\d+) -l (\d+) '([^']*)' \| tr -d '\\n'""")

    private fun sh(cmd: String): ShellResult {
        val p = ProcessBuilder("sh", "-c", cmd).start()
        val out = p.inputStream.bufferedReader().readLines()
        val err = p.errorStream.bufferedReader().readLines()
        return ShellResult(p.waitFor(), out, err)
    }

    @Before fun realShell() {
        app = tmp.newFolder("cache")
        dir = tmp.newFolder("iso")
        RootTmp.dir = app.absolutePath
        RootShell.runner = { cmd ->
            val m = xxd.matchEntire(cmd)
            when {
                m != null -> {
                    val (off, len, path) = m.destructured
                    ShellResult(0, listOf(read(File(path), off.toLong(), len.toInt()).joinToString("") { "%02x".format(it) }), emptyList())
                }
                cmd.contains("xxd") -> error("xxd is not in the release build's container: $cmd")
                else -> sh(cmd)
            }
        }
        RootShell.longRunner = { script -> beforeLong(script); sh(script) }
        Detect.read = { path, ranges -> ranges.associate { (key, off, len) -> key to read(File(path), off, len) } }
    }

    @After fun restore() {
        // A checksum still blocked on the FIFO gets a writer and its end of file, so no process is left behind.
        fifo?.let { f -> if (f.exists()) runCatching { RandomAccessFile(f, "rw").close() } }
        RootShell.runner = rootRunner
        RootShell.longRunner = rootLongRunner
        RootTmp.dir = rootDir
        Detect.read = rootRead
    }

    /** Like `xxd -p -s off -l len`: fewer bytes at the end of the file, none past it. */
    private fun read(f: File, off: Long, len: Int): ByteArray = RandomAccessFile(f, "r").use { r ->
        val n = if (off >= r.length()) 0 else minOf(len.toLong(), r.length() - off).toInt()
        ByteArray(n).also { r.seek(off); r.readFully(it) }
    }

    private fun allocated(f: File): Long =
        sh("stat -c '%b %B' '${f.absolutePath}'").out.first().trim().split(' ').let { it[0].toLong() * it[1].toLong() }

    private val jobFile get() = File(app, "phonedrive.job")
    private val fsTmp get() = File(app, "phonedrive-fs.tmp")

    @Test fun createMakesAFullyAllocatedZeroImageAndRefusesAnExistingName() {
        val path = runBlocking { Images.create(dir.absolutePath, "blank.img", 8 * mib) }.getOrThrow()
        val f = File(dir, "blank.img")
        assertEquals(f.absolutePath, path)
        assertEquals(8 * mib, f.length())
        assertTrue("the image is not fully allocated", allocated(f) >= 8 * mib)
        assertTrue(f.readBytes().all { it == 0.toByte() })
        assertFalse("the job file was left behind", jobFile.exists())

        f.writeBytes(ByteArray(4096) { 7 })
        val again = runBlocking { Images.create(dir.absolutePath, "blank.img", 8 * mib) }
        assertEquals("A file with this name already exists.", again.exceptionOrNull()?.message)
        assertEquals(4096L, f.length())
    }

    /** Like Rename: an image or a new folder whose name holds a control character is refused, nothing is made. */
    @Test fun createAndNewFolderRefuseControlCharacters() {
        val refused = "The name cannot contain control characters"
        // DEL and the C1 range (here NEL) too, like the dialogs (Char.isISOControl).
        for (n in listOf("a\nb.img", "cr\r.img", "tab\there.img", "nul\u0001.img", "del\u007f.img", "nel\u0085.img")) {
            val r = runBlocking { Images.create(dir.absolutePath, n, mib) }
            assertEquals(n, refused, r.exceptionOrNull()?.message)
            assertFalse("image \"$n\" was made", File(dir, n).exists())
        }
        for (n in listOf("new\nfolder", "tab\tfolder", "del\u007ffolder")) {
            val r = runBlocking { Images.ensureDir("${dir.absolutePath}/$n") }
            assertEquals(n, refused, r.exceptionOrNull()?.message)
            assertFalse("folder \"$n\" was made", File(dir, n).exists())
        }
        // A folder that already has such a name keeps working (it was chosen before this check).
        val old = File(dir, "old\tfolder").also { it.mkdir() }
        assertTrue(runBlocking { Images.ensureDir(old.absolutePath) }.isSuccess)
        runBlocking { Images.create(old.absolutePath, "ok.img", mib) }.getOrThrow()
        assertEquals(mib, File(old, "ok.img").length())
    }

    private fun createFat32(table: FsLayout.Table): Pair<File, List<Int>> {
        val steps = ArrayList<Int>()
        var copied = false
        beforeLong = { script ->
            if (script.contains("dd if=")) {
                assertTrue("the scratch file system is not in the app's cache folder", fsTmp.exists())
                copied = true
            }
        }
        val path = runBlocking {
            Images.createFormatted(dir.absolutePath, "fat-$table.img", 64 * mib, FsLayout.Fs.FAT32, table, "PhoneDrive", app, { steps += it })
        }.getOrThrow()
        assertTrue("the file system was not copied by a long job", copied)
        assertFalse("the scratch file system was left behind", fsTmp.exists())
        assertFalse("the job file was left behind", jobFile.exists())
        return File(path) to steps
    }

    private fun assertFat32(f: File, kind: Kind, start: Long) {
        val c = runBlocking { Detect.detect(ImageFile(f.absolutePath, f.name, f.length(), 0)) }
        assertEquals(kind, c.kind)
        assertEquals(listOf("FAT32"), c.fileSystems)
        assertEquals(start, c.partStart)
        assertEquals("PHONEDRIVE", runBlocking { Images.currentLabel(f.absolutePath, c.partStart, "FAT32") })
    }

    @Test fun createFat32WithoutATable() {
        val (f, steps) = createFat32(FsLayout.Table.NONE)
        assertEquals(64 * mib, f.length())
        assertEquals(Images.formatSteps(FsLayout.Fs.FAT32, FsLayout.Table.NONE).indices.toList(), steps)
        assertFat32(f, Kind.VOLUME, 0)
    }

    @Test fun createFat32WithMbr() {
        val (f, steps) = createFat32(FsLayout.Table.MBR)
        assertEquals(Images.formatSteps(FsLayout.Fs.FAT32, FsLayout.Table.MBR).indices.toList(), steps)
        assertFat32(f, Kind.MBR_DISK, FsLayout.PART_START * FsLayout.SECTOR)
    }

    @Test fun createFat32WithGpt() {
        val (f, steps) = createFat32(FsLayout.Table.GPT)
        assertEquals(Images.formatSteps(FsLayout.Fs.FAT32, FsLayout.Table.GPT).indices.toList(), steps)
        assertFat32(f, Kind.GPT_DISK, FsLayout.PART_START * FsLayout.SECTOR)
    }

    @Test fun eraseGrowsTheImageAndClearsTheOldFileSystem() {
        val f = File(dir, "old.img")
        RandomAccessFile(f, "rw").use { r ->
            r.setLength(20 * mib)
            for (at in listOf(0L, 3 * mib, 16 * mib, 20 * mib - 512)) { r.seek(at); r.write(ByteArray(512) { 0x5A }) }
        }
        runBlocking {
            Images.reformat(f.absolutePath, 64 * mib, FsLayout.Fs.FAT32, FsLayout.Table.MBR, "PhoneDrive", app)
        }.getOrThrow()
        assertEquals(64 * mib, f.length())
        for (at in listOf(16 * mib, 20 * mib - 512)) assertTrue("old data left at $at", read(f, at, 512).all { it == 0.toByte() })
        assertFat32(f, Kind.MBR_DISK, FsLayout.PART_START * FsLayout.SECTOR)
        assertFalse(fsTmp.exists())
    }

    @Test fun growKeepsTheBytes() {
        val f = File(dir, "keep.img")
        val bytes = Random(3).nextBytes((3 * mib).toInt())
        f.writeBytes(bytes)
        runBlocking { Images.grow(f.absolutePath, 8 * mib) }.getOrThrow()
        assertEquals(8 * mib, f.length())
        assertArrayEquals(bytes, read(f, 0, bytes.size))
        assertTrue(read(f, 3 * mib, (5 * mib).toInt()).all { it == 0.toByte() })
    }

    @Test fun checksumOfEveryType() {
        val f = File(dir, "data.img")
        val bytes = Random(5).nextBytes(300_000)
        f.writeBytes(bytes)
        val java = mapOf(
            ChecksumType.SHA256 to "SHA-256", ChecksumType.SHA1 to "SHA-1", ChecksumType.MD5 to "MD5", ChecksumType.SHA512 to "SHA-512",
        )
        for (t in ChecksumType.entries) {
            val want = MessageDigest.getInstance(java.getValue(t)).digest(bytes).joinToString("") { "%02x".format(it) }
            assertEquals(t.name, want, runBlocking { Images.checksum(f.absolutePath, t) }.getOrThrow())
        }
        assertFalse(jobFile.exists())
    }

    @Test(timeout = 60_000) fun cancelStopsARunningChecksum() {
        val pipe = File(dir, "never-ends.img").also { fifo = it }
        assertTrue(sh("mkfifo '${pipe.absolutePath}'").ok)
        val job = CompletableFuture.supplyAsync { runBlocking { Images.checksum(pipe.absolutePath, ChecksumType.SHA256) } }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!(jobFile.exists() && jobFile.readText().trim().isNotEmpty())) {
            if (System.nanoTime() > until) fail("the long job wrote no pid to the job file in the app folder")
            Thread.sleep(50)
        }
        runBlocking { Images.cancelJob() }
        assertEquals("Cancelled.", job.get(20, TimeUnit.SECONDS).exceptionOrNull()?.message)
        assertFalse(jobFile.exists())
    }
}
