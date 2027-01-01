package com.nikakvo.phonedrive.usb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit

/**
 * No key stays down on the PC (fork): the release goes out whatever Android did to the cache folder, and for as long as
 * the PC does not take it. Runs the keyboard scripts with sh. A named pipe stands in for /dev/hidgN: like the device it
 * takes the reports one after the other and, when nobody reads and it is full, lets the writer wait.
 */
class KeyReleaseTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var dir: File      // the app's cache folder
    private lateinit var node: File
    private lateinit var state: File
    private lateinit var out: File
    private lateinit var pc: RandomAccessFile
    private var ballast = 0
    private var full = -1
    private val taken = ArrayList<Byte>()
    private var running: Process? = null

    private val up = ByteArray(8).toList()
    private val esc = Key.ESC.report().toList()
    private val del = Key.DEL.report().toList()
    private val holdEsc = KeyPlan(listOf(KeyStep(Key.ESC, 30, hold = true)))

    @Before fun setUp() {
        dir = tmp.newFolder("cache dir")
        File(dir, KeyScripts.DESC_FILE).writeBytes(KeyScripts.DESCRIPTOR)
        File(dir, KeyScripts.UP_FILE).writeBytes(ByteArray(8))
        Key.entries.forEach { File(dir, it.file).writeBytes(it.report()) }
        state = tmp.newFile("state").apply { writeText("configured\n") }
        out = tmp.newFile("out")
        node = File(tmp.root, "hidg0")
        assertEquals(0, ProcessBuilder("mkfifo", node.path).start().waitFor())
        pc = RandomAccessFile(node, "rw")
    }

    @After fun tearDown() { running?.destroyForcibly(); pc.close() }

    private fun id(v: String) = File(dir, KeyScripts.RUN_FILE).writeText("$v\n")
    private fun start(script: String) {
        running = ProcessBuilder("sh", "-c", script.replace("[ -c ", "[ -p ").replace("[ ! -c ", "[ ! -p "))
            .redirectErrorStream(true).redirectOutput(out).start()
    }
    private fun runner(plan: KeyPlan) =
        KeyScripts.runner(plan, "id1", dir.path, node.path, state.path, now = true, wasUp = false, powerFile = File(tmp.root, "online").path)
    private fun press(key: Key) = KeyScripts.press(key, dir.path, node.path, state.path)
    private fun within(seconds: Double, ok: () -> Boolean): Boolean {
        val end = System.nanoTime() + (seconds * 1e9).toLong()
        while (!ok()) { if (System.nanoTime() > end) return false; Thread.sleep(10) }
        return true
    }
    private fun ended(seconds: Long) = running!!.waitFor(seconds, TimeUnit.SECONDS)

    /** Bytes the keyboard holds and the PC has not taken. */
    private fun queued() = java.io.FileInputStream(pc.fd).available()
    /** The PC takes what is there. Every report so far, in order. */
    private fun reports(): List<List<Byte>> {
        val b = ByteArray(queued())
        if (b.isNotEmpty()) pc.readFully(b)
        taken += b.toList()
        return taken.drop(ballast).chunked(8)
    }
    /** The PC reads nothing; only [n] reports fit. What a pipe holds depends on the computer, so fill it once to see. */
    private fun pcDoesNotRead(n: Int) {
        ProcessBuilder("sh", "-c", "dd if=/dev/zero of='${node.path}' bs=8 oflag=nonblock 2>/dev/null").start().waitFor()
        full = queued()
        pc.readFully(ByteArray(full))
        ballast = full - 8 * n
        repeat(ballast / 8) { pc.write(ByteArray(8)) }
        assertEquals(ballast, queued())
    }

    /** What Android or a full storage can leave of the release's file. */
    private val damage = mapOf<String, (File) -> Unit>(
        "gone" to { f -> f.delete() },
        "empty" to { f -> f.writeBytes(ByteArray(0)) },
        "cut off" to { f -> f.writeBytes(ByteArray(3)) },
    )

    private fun padKeyIsReleased(how: String) {
        id("pad"); damage.getValue(how)(File(dir, KeyScripts.UP_FILE))
        start(press(Key.DEL))
        val ok = within(4.0) { reports().let { it.size > 1 && it.last() == up } }
        assertTrue("release file $how: the PC got ${reports()}", ok)
        assertEquals(del, reports().first())
        assertTrue(ended(3))
        assertEquals("ok", out.readText().trim())
    }

    @Test fun padKeyIsReleasedWithoutTheFile() = padKeyIsReleased("gone")
    @Test fun padKeyIsReleasedWithAnEmptyFile() = padKeyIsReleased("empty")
    @Test fun padKeyIsReleasedWithACutOffFile() = padKeyIsReleased("cut off")

    /** A key may still be down from before: the first report of a run lets it go, and every key pressed is let go. */
    private fun runReleasesFirstAndLast(how: String) {
        id("id1"); damage.getValue(how)(File(dir, KeyScripts.UP_FILE))
        start(runner(KeyPlan(listOf(KeyStep(Key.DEL, 1)))))
        val ok = within(5.0) { reports(); out.readLines().lastOrNull() == "end=done" }
        val r = reports()
        assertEquals("release file $how: first report", up, r.firstOrNull())
        assertTrue("release file $how: no end, the PC got $r", ok)
        assertTrue("$r", del in r && r.all { it == up || it == del })
        assertEquals("release file $how: last report", up, r.last())
    }

    @Test fun aRunReleasesFirstAndLastWithoutTheFile() = runReleasesFirstAndLast("gone")
    @Test fun aRunReleasesFirstAndLastWithAnEmptyFile() = runReleasesFirstAndLast("empty")

    @Test fun stoppedRepeatsTheReleaseUntilThePcTakesIt() {
        pcDoesNotRead(3); id("id1")
        start(runner(holdEsc))
        assertTrue("no keys: ${out.readText()}", within(5.0) { queued() == full })
        id("stopped")
        assertFalse("gave up the release while the PC does not read", ended(2))
        assertTrue("Esc stays down: ${reports()}", within(3.0) { reports().last() == up })
        assertTrue(ended(3))
        assertEquals(listOf(up, esc, esc), reports().take(3))
        assertEquals("end=stopped", out.readLines().last())
    }

    /** "off" comes before a change of the gadget, which waits for the script: BootKey.halt gives it 3 s. */
    @Test fun offDoesNotWaitForThePc() {
        pcDoesNotRead(3); id("id1")
        start(runner(holdEsc))
        assertTrue("no keys: ${out.readText()}", within(5.0) { queued() == full })
        id(KeyScripts.OFF)
        assertTrue("still running after off", ended(3))
        assertEquals("end=stopped", out.readLines().last())
    }

    /** One try of 0.25 s for the key and one for the release. */
    @Test fun aPressEndsWhenThePcDoesNotRead() {
        pcDoesNotRead(0); id(KeyScripts.OFF)
        start(press(Key.DEL))
        assertTrue("the press hangs", ended(2))
        assertEquals("refused", out.readText().trim())
        assertEquals("a report got through", emptyList<List<Byte>>(), reports())
    }

    /** The keyboard goes with the last drive: root must not make a plain file in its place, with or without the release's file. */
    @Test fun aRunMakesNoFileWhereTheKeyboardIsGone() {
        node.delete(); id("id1")
        start(runner(holdEsc))
        Thread.sleep(700)
        File(dir, KeyScripts.UP_FILE).delete()
        Thread.sleep(700)
        id(KeyScripts.OFF)
        assertTrue(ended(3))
        assertEquals("end=stopped", out.readLines().last())
        assertFalse("a file in place of the keyboard", node.exists())
    }

    /** The app made the log and reads it: root only adds lines, the file stays the app's own with its first line and its mode. */
    @Test fun theLogStaysTheAppsFile() {
        val log = File(dir, KeyScripts.LOG_FILE)
        val head = KeyLog.head("id1", BootTarget.BIOS, Brand.MSI)
        log.writeText("$head\n")
        Files.setPosixFilePermissions(log.toPath(), PosixFilePermissions.fromString("rw-------"))
        val file = Files.getAttribute(log.toPath(), "unix:ino")
        id("id1")
        start(runner(KeyPlan(listOf(KeyStep(Key.DEL, 1)))))
        assertTrue(within(5.0) { reports(); !running!!.isAlive })
        assertEquals(listOf(head, "pid=${running!!.pid()}", "phase=send:0", "end=done"), log.readLines())
        assertEquals("another file took its place", file, Files.getAttribute(log.toPath(), "unix:ino"))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(log.toPath())))
    }

    /** Root takes orders and reports only from the app's own folder, never from one another app can write to. */
    @Test fun theScriptsUseNoOtherFolder() {
        val own = "/data/user/0/app/cache"
        val scripts = listOf(
            KeyScripts.runner(Brand.HP.bios, "id1", own, "/dev/hidg0", "/sys/class/udc/x/state", now = false, wasUp = false),
            KeyScripts.press(Key.DEL, own, "/dev/hidg0", "/sys/class/udc/x/state"),
        )
        val allowed = listOf("$own", "/dev/", "/sys/", "/proc/", "/system/bin/")
        val others = scripts.flatMap { s -> s.lines().filter { !it.trim().startsWith("#") } }
            .flatMap { Regex("""(?<![\w.})"'/*%])/[a-z][\w./-]*|(?<=["'])/[a-z][\w./-]*""").findAll(it).map { m -> m.value } }
            .filter { p -> allowed.none { p.startsWith(it) } }
        assertEquals(emptyList<String>(), others)
    }
}
