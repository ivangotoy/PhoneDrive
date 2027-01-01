package com.nikakvo.phonedrive.usb

/**
 * How long the USB port has had power with the phone ready and no PC taking it. Pure, fed by [UsbMonitor] with every
 * state it reads. A running system sets the phone up in a second or two, a PC that is off or in its first seconds
 * after power on does not.
 */
class QuietPort {
    private var since = -1L

    @Synchronized fun update(s: UsbState, now: Long) {
        if (s.power == "1" && s.udc.isNotEmpty() && !s.dataLink) { if (since < 0) since = now } else since = -1
    }

    /** True when nobody took the phone for at least [NO_PC_MS]. */
    @Synchronized fun noPc(now: Long): Boolean = since >= 0 && now - since >= NO_PC_MS

    companion object { const val NO_PC_MS = 3000L }
}
