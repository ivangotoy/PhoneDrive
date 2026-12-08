package com.nikakvo.phonedrive.root

import org.junit.Assert.assertEquals
import org.junit.Test

class RootShellTest {
    /** What sh makes of `printf %s <q(s)>`: the quoted word must come back unchanged. */
    private fun throughSh(s: String): String {
        val p = ProcessBuilder("sh", "-c", "printf %s " + RootShell.q(s)).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals("sh exit code for <$s>", 0, p.waitFor())
        return out
    }

    @Test fun quotedWordsReachTheShellUnchanged() {
        for (s in listOf(
            "plain", "", "with space", "it's", "'", "''", "a'b'c", "\$(id)", "`id`", "\$HOME", "a\nb", "\\", "\"dq\"",
            "*", "?", "-n", ";rm -rf x", "a|b&c", "/data/media/0/iso/Kali Linux (2026.3) [x].iso",
        )) assertEquals(s, throughSh(s))
    }

    @Test fun quotingForm() {
        assertEquals("'abc'", RootShell.q("abc"))
        assertEquals("'it'\\''s'", RootShell.q("it's"))
    }
}
