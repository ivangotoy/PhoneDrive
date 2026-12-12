package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The root job files live in the app's own folder ([RootTmp]), never in the adb-shell-writable /data/local/tmp. */
class RootTmpTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootRunner = RootShell.runner
    private val rootLongRunner = RootShell.longRunner
    private val rootDir = RootTmp.dir
    private var child: Process? = null

    @After fun restore() {
        RootShell.runner = rootRunner
        RootShell.longRunner = rootLongRunner
        RootTmp.dir = rootDir
        child?.destroyForcibly()
    }

    private fun realShell(app: File) {
        RootTmp.dir = app.absolutePath
        RootShell.runner = { cmd ->
            val p = ProcessBuilder("sh", "-c", cmd).start()
            ShellResult(p.waitFor(), p.inputStream.bufferedReader().readLines(), p.errorStream.bufferedReader().readLines())
        }
        RootShell.longRunner = RootShell.runner
    }

    @Test(timeout = 60_000) fun cancelStopsTheRunningJobThroughTheJobFileInTheAppFolder() {
        val app = tmp.newFolder("cache")
        realShell(app)
        val jobFile = File(app, "phonedrive.job")
        val job = CompletableFuture.supplyAsync { runBlocking { RootShell.runLong("sleep 60", RootTmp.job) } }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!(jobFile.exists() && jobFile.readText().trim().isNotEmpty())) {
            if (System.nanoTime() > until) fail("the job wrote no pid to the job file in the app folder")
            Thread.sleep(20)
        }
        runBlocking { Images.cancelJob() }
        assertEquals(143, job.get(20, TimeUnit.SECONDS).code)
        assertFalse(jobFile.exists())
    }

    /**
     * A job file left by a job that never ended (the phone restarted) holds a pid that another process may have now:
     * Cancel with no job of PhoneDrive running, or as a new job starts, must not kill it.
     */
    @Test fun aLeftOverJobFileKillsNothing() {
        val app = tmp.newFolder("cache")
        realShell(app)
        val other = ProcessBuilder("sleep", "60").start().also { child = it }
        val jobFile = File(app, "phonedrive.job")
        jobFile.writeText("${other.pid()}\n")
        runBlocking { Images.cancelJob() }
        assertFalse("Cancel with no job running killed the process of a left-over pid", other.waitFor(1, TimeUnit.SECONDS))
        val sh = RootShell.longRunner
        RootShell.longRunner = { script -> runBlocking { Images.cancelJob() }; sh(script) }
        assertTrue(runBlocking { RootShell.runLong("true", RootTmp.job) }.ok)
        assertFalse("Cancel as a new job starts killed the process of a left-over pid", other.waitFor(1, TimeUnit.SECONDS))
        assertFalse(jobFile.exists())
    }

    @Test fun pathsAreInTheAppFolder() {
        RootTmp.dir = "/data/user/0/com.nikakvo.phonedrive/cache"
        assertEquals("/data/user/0/com.nikakvo.phonedrive/cache/phonedrive.job", RootTmp.job)
        assertEquals("/data/user/0/com.nikakvo.phonedrive/cache/phonedrive-fs.tmp", RootTmp.fs)
    }

    @Test fun unsetFolderFailsInsteadOfFallingBack() {
        RootTmp.dir = ""
        try {
            RootTmp.job
            fail("an unset folder gave a path")
        } catch (e: IllegalStateException) {
            assertEquals("RootTmp.dir is not set", e.message)
        }
    }
}
