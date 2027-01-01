package com.nikakvo.phonedrive.ui

import android.content.Intent
import android.os.BadParcelableException
import com.nikakvo.phonedrive.usb.HostMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [Shortcuts.parse] on intents as Android hands them over, also one of another app that carries a class PhoneDrive
 * does not have: on Android 10 to 12L the first read of any extra unpacks all of them, and throws.
 */
class ShortcutsParseTest {
    private val token = "3f9c2a7d41b0e8c6"
    private val path = "/data/media/0/iso/debian.iso"

    /** [broken]: what unpacking throws, once; after that only [extras], the ones unpacked before it, are there. */
    private class Sent(
        private val act: String?, private val extras: Map<String, String>, private var broken: RuntimeException? = null,
    ) : Intent() {
        private fun unpack() { broken?.let { broken = null; throw it } }
        override fun getAction(): String? = act
        override fun getStringExtra(name: String?): String? { unpack(); return extras[name] }
        override fun hasExtra(name: String?): Boolean { unpack(); return name in extras }
    }

    private fun extras(sent: String? = token, p: String? = path, mode: String? = HostMode.READ_ONLY.name) = buildMap {
        sent?.let { put(Shortcuts.EXTRA_TOKEN, it) }
        p?.let { put(Shortcuts.EXTRA_PATH, it) }
        mode?.let { put(Shortcuts.EXTRA_MODE, it) }
    }

    private fun parse(extras: Map<String, String>, action: String? = Shortcuts.ACTION_HOST, broken: RuntimeException? = null) =
        Shortcuts.parse(Sent(action, extras, broken), token)

    /** Without a token, and with a wrong one that was unpacked before the unknown class. */
    private fun ignored(broken: () -> RuntimeException) {
        assertNull(parse(emptyMap(), broken = broken()))
        assertNull(parse(extras(sent = "0000000000000000"), broken = broken()))
    }

    @Test fun unknownParcelableOfAnotherAppIsIgnored() =
        ignored { BadParcelableException("ClassNotFoundException when unmarshalling: made.up.Thing") }

    /** Before Android 13 an unknown Serializable throws a plain RuntimeException, not a BadParcelableException. */
    @Test fun unknownSerializableOfAnotherAppIsIgnored() = ignored {
        RuntimeException(
            "Parcelable encountered ClassNotFoundException reading a Serializable object (name = made.up.Thing)",
            ClassNotFoundException("made.up.Thing"),
        )
    }

    @Test fun ownShortcutHostsInEveryMode() {
        for (m in HostMode.entries) assertEquals(path to m, parse(extras(mode = m.name)))
    }

    @Test fun invalidRequestsGiveNull() {
        assertNull("no intent", Shortcuts.parse(null, token))
        assertNull("another action", parse(extras(), action = Intent.ACTION_MAIN))
        assertNull("no token", parse(extras(sent = null)))
        assertNull("wrong token", parse(extras(sent = "0000000000000000")))
        assertNull("no path", parse(extras(p = null)))
        assertNull("path outside the storage", parse(extras(p = "/data/system/users/0.xml")))
        assertNull("no mode", parse(extras(mode = null)))
        assertNull("unknown mode", parse(extras(mode = "RW")))
    }
}
