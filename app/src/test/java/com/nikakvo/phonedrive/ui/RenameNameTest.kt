package com.nikakvo.phonedrive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RenameNameTest {
    @Test fun trimmedNameIsChecked() {
        // a leading space must not let a hidden name through: hidden files are not listed
        assertNull(RenameName.target(" .kali.iso", "kali.iso"))
        // only a trailing space added: the same name, nothing to rename
        assertNull(RenameName.target("kali.iso ", "kali.iso"))
    }

    @Test fun validNames() {
        assertEquals("new.iso", RenameName.target("  new.iso ", "kali.iso"))
        assertNull(RenameName.target("a/b.iso", "kali.iso"))
        assertNull(RenameName.target("   ", "kali.iso"))
    }
}
