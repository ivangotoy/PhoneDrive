package com.nikakvo.phonedrive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NameCutTest {
    @Test fun shortNamesStay() {
        assertEquals("kali.iso", NameCut.middle("kali.iso", 40))
        assertEquals("abcdefghij", NameCut.middle("abcdefghij", 10))
    }

    @Test fun longNamesKeepTheirEnd() {
        val a = "x".repeat(60) + ".img"
        val b = "x".repeat(60) + " (2).img"
        val ca = NameCut.middle(a, 30)
        val cb = NameCut.middle(b, 30)
        assertEquals(30, ca.length)
        assertEquals(30, cb.length)
        assertTrue(cb.endsWith(" (2).img"))
        assertTrue(ca.contains('…'))
        assertNotEquals(ca, cb)
    }

    @Test fun pairsAreNotSplit() {
        val e = "😀"
        val cut = NameCut.middle(e.repeat(20), 9, 4)
        for (i in cut.indices) {
            if (Character.isHighSurrogate(cut[i])) assertTrue(i + 1 < cut.length && Character.isLowSurrogate(cut[i + 1]))
            if (Character.isLowSurrogate(cut[i])) assertTrue(i > 0 && Character.isHighSurrogate(cut[i - 1]))
        }
    }

    @Test fun tinyLimits() {
        assertEquals("a…z", NameCut.middle("abcdefz", 3))
        assertEquals("a…z", NameCut.middle("abcdefz", 1))
    }
}
