package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.usb.HostMode

/**
 * The check behind [Shortcuts.parse] on the intent's plain values, pure (unit tested on Linux). MainActivity is
 * exported, so this is what stops another app from making PhoneDrive host a file as root.
 */
object ShortcutRequest {
    /**
     * (root path, mode) for a "Host <image>" request, or null when it is not one: another [action], a [sentToken]
     * that is not the stored [token] (or no stored token yet), a [path] outside /data/media or with "/../", or an
     * unknown [mode].
     */
    fun check(action: String?, token: String, sentToken: String?, path: String?, mode: String?): Pair<String, HostMode>? {
        if (action != Shortcuts.ACTION_HOST) return null
        if (token.isEmpty() || sentToken != token) return null
        val p = path?.takeIf { it.startsWith("/data/media/") && !it.contains("/../") } ?: return null
        val m = HostMode.entries.firstOrNull { it.name == mode } ?: return null
        return p to m
    }
}
