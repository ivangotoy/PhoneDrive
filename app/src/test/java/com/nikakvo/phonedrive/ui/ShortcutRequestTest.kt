package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.usb.HostMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The token and path gate of a "Host <image>" shortcut request ([ShortcutRequest], behind [Shortcuts.parse]). */
class ShortcutRequestTest {
    private val token = "3f9c2a7d41b0e8c6"
    private val path = "/data/media/0/iso/debian.iso"

    private fun check(
        action: String? = Shortcuts.ACTION_HOST, stored: String = token, sent: String? = token,
        p: String? = path, mode: String? = HostMode.READ_ONLY.name,
    ) = ShortcutRequest.check(action, stored, sent, p, mode)

    @Test fun validRequestForEveryMode() {
        for (m in HostMode.entries) assertEquals(path to m, check(mode = m.name))
    }

    @Test fun tokenMustMatchTheStoredOne() {
        assertNull(check(sent = "0000000000000000"))
        assertNull(check(sent = ""))
        assertNull(check(sent = null))
        assertNull(check(sent = token.uppercase()))
    }

    @Test fun noStoredTokenRefusesEveryRequest() {
        assertNull(check(stored = "", sent = ""))
        assertNull(check(stored = "", sent = null))
    }

    @Test fun otherActionsAreRefused() {
        assertNull(check(action = null))
        assertNull(check(action = "android.intent.action.MAIN"))
    }

    @Test fun pathMustBeUnderDataMedia() {
        assertNull(check(p = null))
        assertNull(check(p = ""))
        assertNull(check(p = "/data/system/users/0.xml"))
        assertNull(check(p = "/data/media"))
        assertNull(check(p = "data/media/0/iso/debian.iso"))
        assertNull(check(p = "/sdcard/iso/debian.iso"))
        assertNull(check(p = "/data/media/0/../../system/x.img"))
        assertNull(check(p = "/data/media/../data/x.img"))
        assertEquals("/data/media/10/a b.img", check(p = "/data/media/10/a b.img")?.first)
    }

    @Test fun unknownModeIsRefused() {
        assertNull(check(mode = null))
        assertNull(check(mode = ""))
        assertNull(check(mode = "read_only"))
        assertNull(check(mode = "RW"))
    }
}
