package com.nikakvo.phonedrive.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.service.quicksettings.TileService
import android.content.ComponentName
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.nikakvo.phonedrive.PhoneDriveApp
import com.nikakvo.phonedrive.R
import com.nikakvo.phonedrive.data.Paths
import com.nikakvo.phonedrive.ui.MainActivity
import com.nikakvo.phonedrive.ui.speedLabel
import com.nikakvo.phonedrive.usb.BootKey
import com.nikakvo.phonedrive.usb.HostController
import com.nikakvo.phonedrive.usb.KeyPhase
import com.nikakvo.phonedrive.usb.Link
import com.nikakvo.phonedrive.usb.UsbMonitor
import com.nikakvo.phonedrive.ui.linkReason
import com.nikakvo.phonedrive.usb.UsbState
import androidx.compose.ui.graphics.toArgb
import com.nikakvo.phonedrive.ui.theme.modeColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keep the CPU running? "Keep awake" does it only while the cable is in. A boot key that waits for the PC does it with
 * the cable out too: a PC that is off often gives no USB power, and it waits 30 minutes at most.
 */
internal fun wantsAwake(s: UsbState?, bootKey: Boolean, keepAwake: Boolean) =
    s?.loaded == true && (bootKey || keepAwake && s.cabled)

/**
 * Runs while an image is loaded: ongoing notification with Eject, optional wake lock while the cable is in,
 * and it keeps the Quick Settings tile in sync. Stops itself when nothing is hosted.
 */
class HostService : LifecycleService() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var watcher: Job? = null
    private var prefWatcher: Job? = null
    private var keyWatcher: Job? = null
    private var started = false
    /** The cable was plugged in or the link changed: read the state now, with the cable out the next reading is far off. */
    private val cable = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = UsbMonitor.refresh()
    }

    override fun onCreate() {
        super.onCreate()
        // USB_STATE follows the data link, POWER_CONNECTED also tells of a charger. Both come from the system only.
        val plugged = IntentFilter(ACTION_USB_STATE).apply { addAction(Intent.ACTION_POWER_CONNECTED) }
        ContextCompat.registerReceiver(this, cable, plugged, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!started) {
            started = true
            // ServiceCompat masks the type to the API 29-33 types (0xFF), so specialUse becomes 0 there.
            @SuppressLint("InlinedApi")
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(null), type)
        }
        when (intent?.action) {
            ACTION_EJECT -> lifecycleScope.launch {
                HostController.eject().onFailure { e ->
                    notify(buildNotification(UsbMonitor.state.value, error = e.message))
                }
            }
        }
        if (watcher == null) watcher = lifecycleScope.launch { watch() }
        // Keep awake switched in Settings while an image is hosted: apply it right away.
        if (prefWatcher == null) prefWatcher = lifecycleScope.launch {
            PhoneDriveApp.prefs.settings.map { it.keepAwake }.distinctUntilChanged().drop(1).collect {
                updateWakeLock(UsbMonitor.state.value)
            }
        }
        // The boot key waits for the PC, perhaps with the screen off: keep the CPU running and say so.
        if (keyWatcher == null) keyWatcher = lifecycleScope.launch {
            BootKey.session.drop(1).collect {
                val s = UsbMonitor.state.value
                updateWakeLock(s)
                if (s?.loaded == true) notify(buildNotification(s))
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        var seenLoaded = false
        var emptyCount = 0
        UsbMonitor.state.filterNotNull().collect { s ->
            TileService.requestListeningState(this, ComponentName(this, EjectTileService::class.java))
            if (s.loaded) {
                seenLoaded = true
                emptyCount = 0
                updateWakeLock(s)
                notify(buildNotification(s))
                // Another app or the user switched the USB mode while the keyboard was there: the phone's USB
                // service cannot sort that out until the keyboard is gone.
                if (s.keyboard && s.usbConfig.isNotEmpty() && !s.usbConfig.contains("mass_storage")) BootKey.remove()
            } else if (s.luns.isNotEmpty()) {     // no drives at all = could not be read, not an eject (fork)
                // Give a fresh host a moment to show up before deciding there is nothing to watch.
                emptyCount++
                if (seenLoaded || emptyCount >= 5) {
                    // First and without waiting (fork): an image hosted right now needs this service again.
                    BootKey.ejected()
                    updateWakeLock(null)
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private suspend fun updateWakeLock(s: UsbState?) {
        val want = wantsAwake(s, BootKey.session.value.active, PhoneDriveApp.prefs.current().keepAwake)
        if (want && wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PhoneDrive:hosting")
                .apply { setReferenceCounted(false); acquire() }
        } else if (!want && wakeLock != null) {
            wakeLock?.release()
            wakeLock = null
        }
    }

    private fun notify(n: Notification) {
        runCatching {
            getSystemService(android.app.NotificationManager::class.java).notify(NOTIFICATION_ID, n)
        }
    }

    /** "Read-only", or "Read-only + Writable" with two drives. */
    private fun modes(s: UsbState) = s.drives.joinToString(" + ") { it.mode?.short.orEmpty() }

    private fun buildNotification(s: UsbState?, error: String? = null): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val eject = PendingIntent.getService(
            this, 1, Intent(this, HostService::class.java).setAction(ACTION_EJECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = if (s?.loaded == true) "Hosting ${s.names}" else "PhoneDrive"
        val key = when (BootKey.session.value.phase) {
            KeyPhase.WAIT_RESTART -> "Boot key: restart the PC now"
            KeyPhase.WAIT_START -> "Boot key: waiting for the PC to start"
            KeyPhase.SENDING -> "Boot key: " + BootKey.session.value.let { it.plan?.doing(it.step).orEmpty().replaceFirstChar { c -> c.lowercase() } }
            else -> null
        }
        val text = when {
            error != null -> error
            s?.loaded == true && key != null -> key
            s == null || !s.loaded -> "Preparing..."
            !s.linked -> "${modes(s)} - not visible to the PC (USB mode not switched)"
            else -> "${modes(s)} - " + when (s.link) {
                Link.CONNECTED -> "connected, ${speedLabel(s.speed)}"
                else -> linkReason(s.link)
            }
        }
        return NotificationCompat.Builder(this, PhoneDriveApp.CHANNEL_HOSTING)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply { s?.mode?.let { setColor(modeColor(it).toArgb()) } }
            .apply { if (s?.loaded == true) addAction(0, "Eject", eject) }
            .build()
    }

    override fun onDestroy() {
        unregisterReceiver(cable)
        wakeLock?.release()
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        /** UsbManager.ACTION_USB_STATE, which the SDK hides. */
        private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_EJECT = "com.nikakvo.phonedrive.EJECT"
        fun intent(context: Context) = Intent(context, HostService::class.java)
    }
}
