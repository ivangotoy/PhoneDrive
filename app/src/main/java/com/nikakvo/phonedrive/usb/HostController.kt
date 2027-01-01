package com.nikakvo.phonedrive.usb

import android.content.Context
import androidx.core.content.ContextCompat
import com.nikakvo.phonedrive.PhoneDriveApp
import com.nikakvo.phonedrive.service.HostService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Host/eject entry point for the screen, the notification and the tile. Keeps one action at a time. */
object HostController {
    private val lock = Mutex()

    /** Runs [block] while no host, eject or keyboard change is going on. */
    suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { block() }

    /** Hosts [rootFile] in [mode] on drive [lun] (0 = Drive 1, 1 = Drive 2). */
    suspend fun host(context: Context, rootFile: String, mode: HostMode, lun: Int = 0): Result<String?> = lock.withLock {
        val prefs = PhoneDriveApp.prefs
        val set = prefs.current()
        // A waiting boot key would take the re-connect below for a restart of the PC.
        BootKey.halt()
        UsbMonitor.expectReconnect()
        val res = Gadget.host(rootFile, mode, set.fastWrites, lun, set.twoDrives, set.usbSpeed)
        if (res.isFailure) {
            // A refused host can leave mass storage mode with no image at all (the old one was already ejected).
            // Put the USB mode back like an eject, so the PC never keeps a stale drive.
            val s = runCatching { Gadget.readState() }.getOrNull()
            if (s != null && !s.loaded && s.usbConfig.contains("mass_storage")) {
                // Forget the old USB mode only once it is back, as eject does: a failed eject must try it again (fork).
                if (Gadget.eject(prefs.prevUsbConfig(), null, prefs.speed0()).getOrNull() == true) {
                    prefs.setPrevUsbConfig(null)
                    prefs.setSpeed0(null)
                }
            }
        }
        UsbMonitor.expectReconnect()
        UsbMonitor.refresh()
        res.map { outcome ->
            outcome.cdCapped?.let { prefs.setCdCapped(it, Gadget.kernel()) }
            // Remember the USB mode (and speed) from before hosting only once; a swap keeps the first one.
            if (outcome.prevUsbConfig != null && prefs.prevUsbConfig() == null) {
                prefs.setPrevUsbConfig(outcome.prevUsbConfig)
            }
            if (outcome.speed0 != null && prefs.speed0() == null) prefs.setSpeed0(outcome.speed0)
            ensureService(context)
            outcome.warning
        }
    }

    /** Ejects drive [lun], or every drive when null. The USB mode goes back when no drive is left. */
    suspend fun eject(lun: Int? = null): Result<Unit> = lock.withLock {
        val prefs = PhoneDriveApp.prefs
        // Also for one drive of two (fork): freeing a drive the PC holds can re-connect the port, and a waiting boot key
        // would take that for a restart of the PC.
        BootKey.halt()
        UsbMonitor.expectReconnect()
        val res = Gadget.eject(prefs.prevUsbConfig(), lun, prefs.speed0())
        res.onSuccess { left -> if (left) { prefs.setPrevUsbConfig(null); prefs.setSpeed0(null) } }
        UsbMonitor.expectReconnect()
        UsbMonitor.refresh()
        res.map { }
    }

    /** Starts the notification service (it stops itself as soon as nothing is hosted). */
    fun ensureService(context: Context) {
        ContextCompat.startForegroundService(context, HostService.intent(context))
    }
}
