package com.nikakvo.phonedrive.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = bytes.toDouble() / 1024
    var i = 0
    // From 1023.5 the value shows as "1024" (no decimal from 100 on): carry it to the next unit, "1 MB" (fork).
    while (v >= 1023.5 && i < units.lastIndex) { v /= 1024; i++ }
    // Decide on the value as shown (one decimal): 1.0002 MB is "1 MB" like 1 MB itself, not "1.0 MB".
    val r = Math.round(v * 10) / 10.0
    // English like the rest of the UI: the phone language would show "1,5 GB" or other digits (fork).
    return if (r >= 100 || r == Math.floor(r)) String.format(Locale.ENGLISH, "%.0f %s", v, units[i])
    else String.format(Locale.ENGLISH, "%.1f %s", r, units[i])
}

/** Fixed English format, like the rest of the UI (the system language would mix in e.g. Bulgarian words). */
fun formatDate(epochSeconds: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH).format(Date(epochSeconds * 1000))

/** Human label for /sys/class/udc/<udc>/current_speed values. */
fun speedLabel(speed: String): String = when (speed.lowercase()) {
    "low-speed" -> "USB 1.0 low speed (1.5 Mbit/s)"
    "full-speed" -> "USB 1.1 full speed (12 Mbit/s)"
    "high-speed" -> "USB 2.0 high speed (480 Mbit/s)"
    "super-speed" -> "USB 3 SuperSpeed (5 Gbit/s)"
    "super-speed-plus" -> "USB 3 SuperSpeed+ (10 Gbit/s)"
    "", "unknown" -> "no connection"
    else -> speed
}

fun isSuperSpeed(speed: String) = speed.lowercase().startsWith("super-speed")

/** Short reason for the banner and the notification when the PC does not have the drive (yet). */
fun linkReason(l: com.nikakvo.phonedrive.usb.Link): String = when (l) {
    com.nikakvo.phonedrive.usb.Link.CONNECTED -> "connected"
    com.nikakvo.phonedrive.usb.Link.WAITING -> "waiting for the PC"
    com.nikakvo.phonedrive.usb.Link.RECONNECTING -> "reconnecting the USB port"
    com.nikakvo.phonedrive.usb.Link.POWER_ONLY -> "power only, no USB data link"
    com.nikakvo.phonedrive.usb.Link.DROPPING -> "USB link keeps dropping"
    com.nikakvo.phonedrive.usb.Link.NO_CABLE -> "cable not connected"
}
