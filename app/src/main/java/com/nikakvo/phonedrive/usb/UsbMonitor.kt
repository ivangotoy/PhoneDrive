package com.nikakvo.phonedrive.usb

import com.nikakvo.phonedrive.PhoneDriveApp
import android.os.SystemClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/** Time to the next reading. With the cable out HostService calls [UsbMonitor.refresh] when it is plugged in. */
internal fun pollMs(onScreen: Boolean, s: UsbState?) = when {
    onScreen -> 1000L
    s?.link == Link.NO_CABLE -> 30000L
    else -> 3000L
}

/**
 * Live USB state: polled while anybody (screen, notification service, tile) is watching, and right away after
 * every host/eject via [refresh]. Once a second while the app is on screen, every 3 s otherwise (only the
 * notification is watching), every 30 s with the cable out, to save battery.
 */
object UsbMonitor {
    private val kick = Channel<Unit>(Channel.CONFLATED)
    private val screens = AtomicInteger(0)
    private val tracker = LinkTracker()
    private val quiet = QuietPort()

    val state: StateFlow<UsbState?> = flow {
        while (true) {
            val s = runCatching { Gadget.readState() }.getOrNull()?.let {
                val now = SystemClock.elapsedRealtime()
                quiet.update(it, now)
                tracker.settle(it, now)
            }
            emit(s)
            withTimeoutOrNull(pollMs(screens.get() > 0, s)) { kick.receive() }
        }
    }.distinctUntilChanged()
        .stateIn(PhoneDriveApp.appScope, SharingStarted.WhileSubscribed(3000), null)

    /** The PC on the cable is off or just starting: the port has power, but no system took the phone for seconds. */
    fun noPc(): Boolean = quiet.noPc(SystemClock.elapsedRealtime())

    fun refresh() { kick.trySend(Unit) }

    /** PhoneDrive itself is about to re-connect the USB port: those drops are not "keeps dropping". */
    fun expectReconnect() = tracker.expect(SystemClock.elapsedRealtime())

    /** Called by the activity in onStart/onStop. */
    fun screenVisible(visible: Boolean) {
        if (visible) { screens.incrementAndGet(); refresh() } else screens.updateAndGet { maxOf(0, it - 1) }
    }
}
