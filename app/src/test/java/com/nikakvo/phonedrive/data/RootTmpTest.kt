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
import java.util.concurrent.TimeUnit

/** The root job files live in the app's own folder ([RootTmp]), never in the adb-shell-writable /data/local/tmp. */
class RootTmpTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootRunner = RootShell.runner
    private val rootDir = RootTmp.dir
    private var child: Process? = null

    @After fun restore() {
        RootShell.runner = rootRunner
        RootTmp.dir = rootDir
        child?.destroyForcibly()
    }

    @Test fun cancelKillsThePidFromTheJobFileInTheAppFolder() {
        val app = tmp.newFolder("cache")
        RootTmp.dir = app.absolutePath
        RootShell.runner = { cmd ->
            val p = ProcessBuilder("sh", "-c", cmd).start()
            ShellResult(p.waitFor(), p.inputStream.bufferedReader().readLines(), p.errorStream.bufferedReader().readLines())
        }
        val job = ProcessBuilder("sleep", "60").start().also { child = it }
        val jobFile = File(app, "phonedrive.job")
        jobFile.writeText("${job.pid()}\n")

        runBlocking { Images.cancelJob() }

        assertTrue("the job whose pid is in the app folder's job file was not killed", job.waitFor(10, TimeUnit.SECONDS))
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
