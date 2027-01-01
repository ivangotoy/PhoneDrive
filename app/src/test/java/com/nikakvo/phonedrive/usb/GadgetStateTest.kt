package com.nikakvo.phonedrive.usb

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [Gadget.paths] and [Gadget.readState] on canned root shell output. */
class GadgetStateTest {
    private val rootRunner = RootShell.runner
    @After fun restore() { RootShell.runner = rootRunner }

    private val g = "/config/usb_gadget/g1"
    private val f = "$g/functions/mass_storage.0"

    /** Gadget keeps the first paths() result for the life of the process: every test serves this same output. */
    private val pathsOut = listOf("$g|$f", "cdrom=1", "forced=0", "nofua=1", "maxspeed=0")

    private val scripts = ArrayList<String>()

    private fun shell(vararg state: String) {
        RootShell.runner = { cmd ->
            scripts += cmd
            when {
                "functions/mass_storage.*" in cmd -> ShellResult(0, pathsOut, emptyList())
                "echo \"udc=" in cmd -> ShellResult(0, state.toList(), emptyList())
                else -> error("unexpected command: $cmd")
            }
        }
    }

    @Test fun pathsFromTheFirstLineAndTheFeatureLines() {
        shell()
        assertEquals(
            GadgetPaths(g, f, "$f/lun.0", hasCdrom = true, hasForcedEject = false, hasNofua = true, hasMaxSpeed = false),
            runBlocking { Gadget.paths() },
        )
    }

    @Test fun twoDrivesBoundAndLinked() {
        shell(
            "lun0=1", "file0=/data/media/0/iso/a=b.img", "ro0=1", "cdrom0=0", "nofua0=1",
            "lun1=1", "file1=", "ro1=0", "cdrom1=1", "nofua1=0",
            "udc=dummy_udc.0", "udcstate=configured", "speed=high-speed ", "maxspeed=super-speed",
            "linked=1", "keyboard=1", "usbconfig=mtp,mass_storage", "power=1",
        )
        val s = runBlocking { Gadget.readState() }
        assertEquals(
            UsbState(
                supported = true,
                luns = listOf(
                    Lun(0, "/data/media/0/iso/a=b.img", readOnly = true, cdrom = false, nofua = true),
                    Lun(1, "", readOnly = false, cdrom = true, nofua = false),
                ),
                udc = "dummy_udc.0", udcState = "configured", speed = "high-speed", maxSpeed = "super-speed",
                linked = true, keyboard = true, usbConfig = "mtp,mass_storage", power = "1",
            ),
            s,
        )
        assertEquals(Link.CONNECTED, s.link)
        assertTrue(scripts.last().contains("G='$g'; F='$f'"))
    }

    @Test fun oneDriveUnboundAndLinesWithoutAKey() {
        shell(
            "lun0=1", "file0=", "ro0=", "cdrom0=", "nofua0=",
            "udc=", "linked=0", "usbconfig=mtp", "power=", "no key here", "=1",
        )
        assertEquals(
            UsbState(supported = true, luns = listOf(Lun(0)), usbConfig = "mtp"),
            runBlocking { Gadget.readState() },
        )
    }
}
