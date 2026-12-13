package com.nikakvo.phonedrive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameCheckTest {
    @Test fun goodNamesPass() {
        assertNull(NameCheck.problem(""))
        assertNull(NameCheck.problem("Windows 11 drivers"))
        assertNull(NameCheck.problem("  kali.img  "))
        assertNull(NameCheck.problem("Привет.img"))
    }

    @Test fun badNamesAreRefused() {
        assertEquals("The name cannot contain /", NameCheck.problem("a/b"))
        assertEquals("The name cannot start with a dot", NameCheck.problem(" .hidden"))
        assertEquals("The name cannot contain control characters", NameCheck.problem("a\nb.img"))
        assertEquals("The name cannot contain control characters", NameCheck.problem("a\rb"))
        assertEquals("The name cannot contain control characters", NameCheck.problem("a\tb"))
        assertEquals("The name cannot contain control characters", NameCheck.problem("a\u0000b"))
    }
}
