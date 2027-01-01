package com.nikakvo.phonedrive.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.nikakvo.phonedrive.PhoneDriveApp
import com.nikakvo.phonedrive.data.Paths
import com.nikakvo.phonedrive.ui.MainActivity
import com.nikakvo.phonedrive.usb.Gadget
import com.nikakvo.phonedrive.usb.HostController
import com.nikakvo.phonedrive.usb.UsbState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Quick Settings tile: shows what is hosted; tap ejects it, or opens the app when nothing is hosted. */
class EjectTileService : TileService() {

    private var job: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onStopListening() {
        job?.cancel()
        super.onStopListening()
    }

    private fun refresh() {
        job?.cancel()
        job = PhoneDriveApp.appScope.launch(Dispatchers.Main) {
            val s = runCatching { Gadget.readState() }.getOrNull()
            render(s)
        }
    }

    private fun render(s: UsbState?) {
        val tile = qsTile ?: return
        if (s?.loaded == true) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "Eject"
            tile.subtitle = s.names
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "PhoneDrive"
            tile.subtitle = if (s?.supported == false) "Not supported" else "Not hosting"
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext
        // Read now: a tap right after the panel opened comes before the first state is there.
        PhoneDriveApp.appScope.launch(Dispatchers.Main) {
            val s = runCatching { Gadget.readState() }.getOrNull()
            if (s?.loaded == true) {
                // A refused eject (the PC still holds a drive) says why, like Eject in the notification (fork).
                HostController.eject().onFailure { e ->
                    Toast.makeText(app, e.message ?: "Could not eject.", Toast.LENGTH_LONG).show()
                }
                refresh()
            } else openApp()
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            // API 29-33 only have the Intent variant; the PendingIntent one is used above on 34+.
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
