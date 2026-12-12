package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.data.RootTmp
import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * [ChecksumProgress] on a real sh: a process whose pid is in the job file holds an unrelated file at 2 MiB and the
 * image at 5 MiB of 20 MiB, like a hashing tool part way through it.
 */
class ChecksumProgressTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootRunner = RootShell.runner
    private val rootDir = RootTmp.dir
    private val mib = 1024L * 1024
    private var holder: Process? = null

    private lateinit var app: File
    private lateinit var image: File
    private lateinit var other: File

    private fun sh(cmd: String): ShellResult {
        val p = ProcessBuilder("sh", "-c", cmd).start()
        val out = p.inputStream.bufferedReader().readLines()
        val err = p.errorStream.bufferedReader().readLines()
        return ShellResult(p.waitFor(), out, err)
    }

    @Before fun setUp() {
        app = tmp.newFolder("cache")
        RootTmp.dir = app.absolutePath
        RootShell.runner = ::sh
        val dir = tmp.newFolder("iso")
        image = File(dir, "my 'disk' 1.img").also { f -> RandomAccessFile(f, "rw").use { it.setLength(20 * mib) } }
        other = File(dir, "other.img").also { f -> RandomAccessFile(f, "rw").use { it.setLength(4 * mib) } }
    }

    @After fun restore() {
        holder?.destroyForcibly()?.waitFor(10, TimeUnit.SECONDS)
        RootShell.runner = rootRunner
        RootTmp.dir = rootDir
    }

    private val jobFile get() = File(app, "phonedrive.job")

    /** Starts the holder; it waits on its stdin with the files open. */
    private fun hold() {
        val pb = ProcessBuilder(
            "sh", "-c",
            "exec 3<\"\$OTHER\"; dd bs=1048576 count=2 <&3 >/dev/null 2>&1; " +
                "exec 4<\"\$IMAGE\"; dd bs=1048576 count=5 <&4 >/dev/null 2>&1; echo \$\$ > \"\$JOB\"; read x",
        )
        pb.environment().putAll(mapOf("OTHER" to other.absolutePath, "IMAGE" to image.absolutePath, "JOB" to jobFile.absolutePath))
        holder = pb.start()
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!(jobFile.exists() && jobFile.readText().trim().isNotEmpty())) {
            if (System.nanoTime() > until) fail("the holder wrote no pid")
            Thread.sleep(20)
        }
    }

    private fun read(f: File = image, size: Long = 20 * mib) = runBlocking { ChecksumProgress.read(f.absolutePath, size) }

    @Test fun readsTheOffsetOfTheImageFd() {
        hold()
        assertEquals(listOf("${5 * mib}"), sh(ChecksumProgress.script(image.absolutePath, jobFile.absolutePath)).out)
        assertEquals(0.25f to "${formatSize(5 * mib)} of ${formatSize(20 * mib)} checked", read())
    }

    @Test fun nothingForAFileTheJobDoesNotHold() {
        hold()
        val unrelated = File(image.parentFile, "unrelated.img").also { it.writeBytes(ByteArray(10)) }
        assertNull(read(unrelated))
    }

    @Test fun nothingWhenTheJobIsGoneOrThePidFileIsBad() {
        assertNull("no job file", read())
        val ended = ProcessBuilder("true").start().also { it.waitFor() }.pid()
        jobFile.writeText("$ended\n")
        assertNull("ended job", read())
        for (bad in listOf("", "abc", "1; touch x", "../self")) {
            jobFile.writeText(bad)
            assertNull("pid file \"$bad\"", read())
        }
    }

    @Test fun parseTakesOneWholeNumberOnly() {
        assertEquals(5242880L, ChecksumProgress.parse(listOf("5242880")))
        assertNull(ChecksumProgress.parse(emptyList()))
        assertNull(ChecksumProgress.parse(listOf("1", "2")))
        assertNull(ChecksumProgress.parse(listOf("-1")))
        assertNull(ChecksumProgress.parse(listOf("12 MB")))
    }

    @Test fun spinnerUntilSomethingIsRead() {
        assertNull(ChecksumProgress.progress(null, 20 * mib))
        assertNull(ChecksumProgress.progress(0, 20 * mib))
        assertNull(ChecksumProgress.progress(5 * mib, 0))
        assertEquals(1f, ChecksumProgress.progress(30 * mib, 20 * mib)!!.first)
    }

    @Test fun trackReportsWhileTheHashRunsAndNothingAfter() {
        hold()
        val seen = ArrayList<Float>()
        val r = runBlocking {
            ChecksumProgress.track(image.absolutePath, 20 * mib, { f, _ -> seen += f }, everyMs = 20) { delay(1000); "done" }
        }
        assertEquals("done", r)
        assertTrue("no progress reported", seen.isNotEmpty())
        assertTrue(seen.all { it == 0.25f })
        val after = seen.size
        Thread.sleep(300)
        assertEquals("progress reported after the hash ended", after, seen.size)
    }

    @Test fun trackWithNothingReadableReportsNothing() {
        val seen = ArrayList<Float>()
        runBlocking { ChecksumProgress.track(image.absolutePath, 20 * mib, { f, _ -> seen += f }, everyMs = 20) { delay(300) } }
        assertTrue(seen.isEmpty())
    }
}
