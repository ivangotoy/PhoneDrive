package com.nikakvo.phonedrive.usb

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [Gadget.eject] of every drive on canned root shell output (fork). A drive the PC still holds makes its clear script
 * exit 3, and a shell script ends there: nothing after that point in the same script runs.
 */
class GadgetEjectTest {
    private val rootRunner = RootShell.runner
    @After fun restore() { RootShell.runner = rootRunner }

    private val g = "/config/usb_gadget/g1"
    private val f = "$g/functions/mass_storage.0"

    /** Gadget keeps the first paths() result for the life of the process: same output as in GadgetStateTest. */
    private val pathsOut = listOf("$g|$f", "cdrom=1", "forced=0", "nofua=1", "maxspeed=0")

    private val held = "The PC is still using the drive. Eject it on the PC and try again."
    private val cleared = ArrayList<Int>()
    private var restored = 0
    private val scripts = ArrayList<String>()

    /** [heldLun]: the drive whose clear script exits 3. */
    private fun shell(heldLun: Int?) {
        RootShell.runner = { cmd ->
            when {
                "functions/mass_storage.*" in cmd -> ShellResult(0, pathsOut, emptyList())
                "echo \"udc=" in cmd -> ShellResult(
                    0,
                    listOf(
                        "lun0=1", "file0=/data/media/0/iso/a.img", "ro0=1", "cdrom0=0", "nofua0=0",
                        "lun1=1", "file1=/data/media/0/iso/b.img", "ro1=0", "cdrom1=0", "nofua1=0",
                        "udc=dummy_udc.0", "udcstate=configured", "linked=1", "usbconfig=mtp,mass_storage", "power=1",
                    ),
                    emptyList(),
                )
                else -> {
                    val stop = heldLun?.let { cmd.indexOf("L='$f/lun.$it'") }?.takeIf { it >= 0 }
                    val ran = if (stop == null) cmd else cmd.substring(0, stop)
                    for (i in 0..1) if ("L='$f/lun.$i'" in ran) cleared += i
                    if ("setprop sys.usb.config" in ran) restored++
                    scripts += ran
                    if (stop == null) ShellResult(0, emptyList(), emptyList()) else ShellResult(3, listOf(held), emptyList())
                }
            }
        }
    }

    @Test fun aHeldDriveDoesNotStopTheOtherOneAndKeepsTheUsbMode() {
        shell(heldLun = 0)
        val r = runBlocking { Gadget.eject("mtp,adb") }
        assertEquals(held, r.exceptionOrNull()?.message)
        assertTrue("Drive 2 was not emptied", 1 in cleared)
        assertEquals("the USB mode was put back while Drive 1 still holds an image", 0, restored)
    }

    @Test fun everyDriveEmptiedThenTheUsbModeOnce() {
        shell(heldLun = null)
        val r = runBlocking { Gadget.eject("mtp,adb") }
        assertTrue(r.getOrThrow())
        assertEquals(listOf(0, 1), cleared.distinct())
        assertEquals(1, restored)
    }

    /** The USB keyboard of Boot key: gone before the USB mode changes, left alone when a drive stays. */
    @Test fun theKeyboardGoesOnlyWithTheLastDriveAndBeforeTheUsbMode() {
        val rm = KeyScripts.remove(g)
        shell(heldLun = null)
        runBlocking { Gadget.eject("mtp,adb") }.getOrThrow()
        val last = scripts.single { rm in it }
        assertTrue(last.indexOf(rm) < last.indexOf("setprop sys.usb.config"))

        scripts.clear()
        runBlocking { Gadget.eject("mtp,adb", lun = 1) }.getOrThrow()
        assertTrue("one drive of two", scripts.none { rm in it })

        scripts.clear()
        shell(heldLun = 0)
        assertTrue(runBlocking { Gadget.eject("mtp,adb") }.isFailure)
        assertTrue("a refused eject", scripts.none { rm in it })
    }

    /**
     * A drive the PC holds is freed by taking the phone off the port for a moment. A waiting Boot key takes that for a
     * restart and types into the running PC, so every eject stops it first, not only that of the last drive.
     * HostController needs Android (Prefs), so this reads its source.
     */
    @Test fun everyEjectStopsAWaitingBootKeyFirst() {
        val src = File("src/main/java/com/nikakvo/phonedrive/usb/HostController.kt").readText()
        val before = src.substringAfter("suspend fun eject(").substringBefore("Gadget.eject(")
        assertTrue(before.lines().any { it.trim() == "BootKey.halt()" })
    }

    @Test fun oneDriveOfTwoKeepsTheUsbMode() {
        shell(heldLun = null)
        val r = runBlocking { Gadget.eject("mtp,adb", lun = 1) }
        assertFalse(r.getOrThrow())
        assertEquals(listOf(1), cleared.distinct())
        assertEquals(0, restored)
    }
}
