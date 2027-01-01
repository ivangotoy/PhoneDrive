package com.nikakvo.phonedrive.usb

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Runs the keyboard scripts with sh on plain folders and files that stand in for configfs, sysfs and /dev. */
class KeyScriptsTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var dir: File      // the app's cache folder
    private lateinit var g: File        // the gadget
    private lateinit var node: File     // stands in for /dev/hidg0; every report is appended
    private lateinit var state: File
    private lateinit var power: File
    private var running: Process? = null

    @Before fun setUp() {
        dir = tmp.newFolder("cache dir")
        File(dir, KeyScripts.DESC_FILE).writeBytes(KeyScripts.DESCRIPTOR)
        File(dir, KeyScripts.UP_FILE).writeBytes(ByteArray(8))
        Key.entries.forEach { File(dir, it.file).writeBytes(it.report()) }
        g = tmp.newFolder("g1")
        File(g, "UDC").writeText("dummy.0\n")
        File(g, "configs/b.1").mkdirs()
        File(g, "functions/ffs.adb").mkdirs()
        File(g, "functions/mass_storage.0").mkdirs()
        node = tmp.newFile("hidg0")
        state = tmp.newFile("state")
        power = tmp.newFile("online")
    }

    @After fun tearDown() { running?.destroyForcibly() }

    private fun link(name: String, function: String) {
        Files.createSymbolicLink(File(g, "configs/b.1/$name").toPath(), File(g, "functions/$function").toPath())
    }

    private fun sh(script: String): Pair<Int, List<String>> {
        val p = ProcessBuilder("sh", "-c", script).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readLines()
        return p.waitFor() to out
    }

    /** A plain file instead of the character device, and appending instead of a device write. */
    private fun fake(script: String) = script.replace("[ -c ", "[ -e ")
        .replace("bs=8 count=1", "bs=8 count=1 oflag=append conv=notrunc")

    private fun start(script: String) {
        running = ProcessBuilder("sh", "-c", fake(script)).redirectErrorStream(true)
            .redirectOutput(File(dir, "out")).start()
    }

    private fun out() = File(dir, "out").takeIf { it.exists() }?.readLines().orEmpty().filter { !it.startsWith("pid=") }
    private fun waitFor(what: String, seconds: Int = 10, ok: () -> Boolean) {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (!ok()) {
            if (System.nanoTime() > end) error("no $what, output: ${out()}")
            Thread.sleep(10)
        }
    }
    private fun ended(seconds: Long = 10) = assertTrue("still running: ${out()}", running!!.waitFor(seconds, TimeUnit.SECONDS))
    private fun reports(): List<List<Byte>> = node.readBytes().toList().chunked(8)
    private fun id(v: String) = File(dir, KeyScripts.RUN_FILE).writeText("$v\n")
    private fun runner(plan: KeyPlan, now: Boolean = false, wasUp: Boolean = false, noPc: Boolean = false) =
        KeyScripts.runner(plan, "id1", dir.path, node.path, state.path, now, wasUp, noPc, power.path)

    private val oneSecond = KeyPlan(listOf(KeyStep(Key.F12, 1)))
    private val down = Key.F12.report().toList()
    private val up = ByteArray(8).toList()

    /** Presses and releases take turns and the last one is a release. */
    private fun assertPairs(key: List<Byte>) {
        val r = reports().dropWhile { it == up }
        assertTrue("nothing sent", r.isNotEmpty())
        r.forEachIndexed { i, x -> assertEquals("report $i", if (i % 2 == 0) key else up, x) }
        assertEquals(up, r.last())
    }

    @Test fun addNeedsAHostedImage() {
        link("function0", "ffs.adb")
        val (code, out) = sh(KeyScripts.add(g.path, "${g.path}/functions/mass_storage.0", dir.path))
        assertEquals(2, code)
        assertEquals("Host an image first.", out.last())
        assertFalse(File(g, "functions/${KeyScripts.NAME}").exists())
    }

    /** [KeyScripts.add] where new function folders get the "dev" attribute, like in configfs. */
    private fun add(): Pair<Int, List<String>> {
        val dev = File(tmp.root, "hidg").path
        File(dev + "0").writeText("")
        // Stands in for the vendor USB service: attaches the gadget again a moment after it was detached.
        val hal = "( n=0; while [ \$n -lt 100 ]; do [ -z \"\$(cat ${g.path}/UDC)\" ] && { sleep 0.3; echo dummy.0 > ${g.path}/UDC; break; }; " +
            "sleep 0.02; n=\$((n + 1)); done ) &\n"
        return sh(
            hal + "mkdir() { command mkdir \"\$@\" && echo 451:0 > \"\$1/dev\"; }\nrmdir() { rm -r \"\$1\"; }\n" +
                KeyScripts.add(g.path, "${g.path}/functions/mass_storage.0", dir.path)
                    .replace("/dev/hidg", dev).replace("[ -c ", "[ -e ").replace("[ ! -c ", "[ ! -e ").replace("[ -f ", "[ -p ")
        )
    }

    @Test fun addLinksTheKeyboardLastAndOnlyOnce() {
        link("function0", "ffs.adb"); link("function2", "mass_storage.0")
        val printed = listOf("udc=dummy.0", "was=", "node=" + File(tmp.root, "hidg0").path)
        assertEquals(0 to printed, add())
        val h = File(g, "functions/${KeyScripts.NAME}")
        assertEquals(listOf("1", "1", "8"), listOf("protocol", "subclass", "report_length").map { File(h, it).readText().trim() })
        assertArrayEquals(KeyScripts.DESCRIPTOR, File(h, "report_desc").readBytes())
        assertEquals(h.path, Files.readSymbolicLink(File(g, "configs/b.1/${KeyScripts.NAME}").toPath()).toString())
        assertEquals("dummy.0", File(g, "UDC").readText().trim())
        // The second time everything is there: nothing is detached.
        val before = File(h, "report_desc").lastModified()
        assertEquals(0 to printed, add())
        assertEquals(before, File(h, "report_desc").lastModified())
        assertEquals("dummy.0", File(g, "UDC").readText().trim())
    }

    @Test fun wrongDescriptorIsRefused() {
        link("function2", "mass_storage.0")
        File(dir, KeyScripts.DESC_FILE).delete()
        assertEquals(4, add().first)
        assertFalse(File(g, "configs/b.1/${KeyScripts.NAME}").exists())
        assertEquals("dummy.0\n", File(g, "UDC").readText())
    }

    @Test fun removeWithoutAKeyboardDoesNothing() {
        link("function0", "ffs.adb")
        assertEquals(0 to emptyList<String>(), sh(KeyScripts.remove(g.path)))
        assertEquals("dummy.0\n", File(g, "UDC").readText())
        assertTrue(File(g, "configs/b.1/function0").exists())
    }

    @Test fun removeTakesOnlyTheKeyboardLink() {
        File(g, "functions/${KeyScripts.NAME}").mkdirs()
        link("function0", "ffs.adb"); link("function2", "mass_storage.0"); link(KeyScripts.NAME, KeyScripts.NAME)
        assertEquals(0 to emptyList<String>(), sh(KeyScripts.remove(g.path)))
        assertEquals(setOf("function0", "function2"), File(g, "configs/b.1").list()!!.toSet())
        assertFalse(File(g, "functions/${KeyScripts.NAME}").exists())
    }

    @Test fun padKeyIsPressedAndReleased() {
        state.writeText("configured\n"); id("pad")
        assertEquals(0 to listOf("ok"), sh(fake(KeyScripts.press(Key.DOWN, dir.path, node.path, state.path))))
        assertEquals(listOf(Key.DOWN.report().toList(), up), reports())
    }

    @Test fun padKeyWithoutAPc() {
        state.writeText("not attached\n"); id("pad")
        assertEquals(0 to listOf("nopc"), sh(fake(KeyScripts.press(Key.DOWN, dir.path, node.path, state.path))))
        assertArrayEquals(ByteArray(0), node.readBytes())
    }

    @Test fun missingDeviceIsNeverMadeAsAFile() {
        state.writeText("configured\n"); id(KeyScripts.OFF); node.delete()
        // Unchanged script: a plain file or nothing is not a character device.
        assertEquals(0 to listOf("refused"), sh(KeyScripts.press(Key.F2, dir.path, node.path, state.path)))
        assertFalse(node.exists())
    }

    @Test fun runningPcMustRestartFirst() {
        state.writeText("configured\n"); power.writeText("1\n"); id("id1")
        start(runner(oneSecond))
        waitFor("restart phase") { "phase=restart" in out() }
        Thread.sleep(400)
        // The short blip of a Windows shutdown is not a restart yet.
        state.writeText("default\n"); Thread.sleep(150); state.writeText("configured\n"); Thread.sleep(300)
        assertArrayEquals("keys went to the running PC", ByteArray(0), node.readBytes())
        state.writeText("not attached\n")
        waitFor("start phase") { "phase=start" in out() }
        Thread.sleep(200)
        assertArrayEquals(ByteArray(0), node.readBytes())
        state.writeText("configured\n")
        ended()
        assertEquals(listOf("phase=restart", "phase=start", "phase=send:0", "end=done"), out())
        assertPairs(down)
    }

    @Test fun pcThatIsOff() {
        state.writeText("not attached\n"); power.writeText("0\n"); id("id1")
        start(runner(oneSecond))
        waitFor("start phase") { "phase=start" in out() }
        power.writeText("1\n")
        Thread.sleep(1900)      // the firmware needs seconds after power on
        state.writeText("configured\n")
        ended()
        assertEquals(listOf("phase=start", "phase=send:0", "end=done"), out())
        assertPairs(down)
    }

    @Test fun cablePluggedIntoARunningPcIsNotAStart() {
        state.writeText("not attached\n"); power.writeText("0\n"); id("id1")
        start(runner(oneSecond))
        waitFor("start phase") { "phase=start" in out() }
        Thread.sleep(200)
        power.writeText("1\n"); Thread.sleep(300); state.writeText("configured\n")
        waitFor("restart phase") { "phase=restart" in out() }
        Thread.sleep(300)
        assertArrayEquals("keys went to the running PC", ByteArray(0), node.readBytes())
        state.writeText("not attached\n"); Thread.sleep(300); state.writeText("configured\n")
        ended()
        assertEquals(listOf("phase=start", "phase=restart", "phase=start", "phase=send:0", "end=done"), out())
        assertPairs(down)
    }

    @Test fun addingTheKeyboardIsNotAStartOfThePc() {
        // The re-connect after adding: not attached, then Windows sets the phone up again.
        state.writeText("not attached\n"); power.writeText("1\n"); id("id1")
        start(runner(oneSecond, wasUp = true))
        Thread.sleep(3500); state.writeText("configured\n")
        waitFor("restart phase") { "phase=restart" in out() }
        Thread.sleep(300)
        assertArrayEquals("keys went to the running PC", ByteArray(0), node.readBytes())
        assertEquals(listOf("phase=restart"), out())
    }

    @Test fun pcThatIsOffWithPowerOnThePort() {
        state.writeText("not attached\n"); power.writeText("1\n"); id("id1")
        start(runner(oneSecond))
        waitFor("start phase") { "phase=start" in out() }
        state.writeText("configured\n")
        ended()
        assertEquals(listOf("phase=start", "phase=send:0", "end=done"), out())
        assertPairs(down)
    }

    @Test fun turnedOnWhileThePcStarts() {
        // Power for seconds, nobody took the phone, and the firmware does so right after: that is the start.
        state.writeText("not attached\n"); power.writeText("1\n"); id("id1")
        start(runner(oneSecond, noPc = true))
        waitFor("start phase", 2) { "phase=start" in out() }
        state.writeText("configured\n")
        ended()
        assertEquals(listOf("phase=start", "phase=send:0", "end=done"), out())
        assertPairs(down)
    }

    @Test fun reportsAreKeptForARestartedApp() {
        state.writeText("configured\n"); id("id1")
        start(runner(oneSecond, now = true))
        ended()
        val log = File(dir, KeyScripts.LOG_FILE).readLines()
        assertEquals("pid=${running!!.pid()}", log.first())
        assertEquals(listOf("phase=send:0", "end=done"), log.drop(1))
    }

    @Test fun nowDoesNotWait() {
        state.writeText("configured\n"); id("id1")
        start(runner(oneSecond, now = true))
        ended()
        assertEquals(listOf("phase=send:0", "end=done"), out())
        assertPairs(down)
    }

    @Test fun stepsFollowEachOther() {
        state.writeText("configured\n"); id("id1")
        start(runner(KeyPlan(listOf(KeyStep(Key.ESC, 1), KeyStep(Key.F9, 1))), now = true))
        ended()
        assertEquals(listOf("phase=send:0", "phase=send:1", "end=done"), out())
        val keys = reports().filter { it != up }
        val esc = Key.ESC.report().toList(); val f9 = Key.F9.report().toList()
        assertEquals(setOf(esc, f9), keys.toSet())
        assertTrue(keys.lastIndexOf(esc) < keys.indexOf(f9))
        assertEquals(up, reports().last())
    }

    @Test fun holdReleasesOnlyAtTheEnd() {
        state.writeText("configured\n"); id("id1")
        start(runner(KeyPlan(listOf(KeyStep(Key.ESC, 1, hold = true))), now = true))
        ended()
        val r = reports().dropWhile { it == up }
        assertTrue(r.size > 2)
        assertTrue(r.dropLast(1).all { it == Key.ESC.report().toList() })
        assertEquals(up, r.last())
    }

    @Test fun stopEndsWithARelease() {
        state.writeText("configured\n"); id("id1")
        start(runner(KeyPlan(listOf(KeyStep(Key.ESC, 30, hold = true))), now = true))
        waitFor("keys") { reports().size > 3 }
        id("stopped")
        ended(5)
        assertEquals("end=stopped", out().last())
        assertEquals(up, reports().last())
    }

    @Test fun stopWhileWaiting() {
        state.writeText("not attached\n"); power.writeText("1\n"); id("id1")
        start(runner(oneSecond))
        waitFor("start phase") { "phase=start" in out() }
        id(KeyScripts.OFF)
        ended(5)
        assertEquals("end=stopped", out().last())
        assertArrayEquals(ByteArray(0), node.readBytes())
    }
}
