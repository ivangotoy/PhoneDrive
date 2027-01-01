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

    @Test fun joinKeepsTheModes() {
        val n = listOf("Kali - 2026.3 - Installer.iso" to " (CD-ROM)", "drivers.img" to " (Writable)")
        assertEquals("Kali - 2026.3 - Installer.iso (CD-ROM) + drivers.img (Writable)", NameCut.join(n, listOf(99, 99)))
        assertEquals("Kali - 2…aller.iso (CD-ROM) + drivers.img (Writable)", NameCut.join(n, listOf(18, 99)))
    }

    @Test fun twoLongNamesShareTheRoom() {
        val l = NameCut.limits(listOf(131, 133)) { it.sum() <= 74 }
        assertEquals(74, l.sum())
        assertTrue("$l", l.all { it >= 36 })
        assertEquals(listOf(20, 30), NameCut.limits(listOf(20, 30)) { it.sum() <= 50 })
    }

    /** Does the text fit into [max] lines of [width] characters that break only at spaces, like the status card? */
    private fun fits(text: String, width: Int, max: Int = 2): Boolean {
        var lines = 1
        var used = 0
        text.split(' ').forEach { w ->
            if (used > 0 && used + 1 + w.length > width) { lines++; used = 0 }
            used += (if (used > 0) 1 else 0) + w.length
            while (used > width) { lines++; used -= width }
        }
        return lines <= max
    }

    @Test fun shortNameNextToALongOneStaysWhole() {
        val long = "AA-PDT first long name " + "part 01 first long name ".repeat(4) + "end-ONE.img"
        val short = "AC-PDT short.img"
        listOf(long to short, short to long).forEach { (a, b) ->
            listOf(36, 40, 50, 90).forEach { width ->
                val n = listOf(a to " (Read-only)", b to " (Writable)")
                val l = NameCut.limits(n.map { it.first.length }) { fits("Hosting " + NameCut.join(n, it), width) }
                val text = "Hosting " + NameCut.join(n, l)
                assertTrue("$width: $text", short in text && fits(text, width) && l.max() > 8)
            }
        }
    }

    @Test fun moreLinesOnlyWhenTheShortestNamesDoNotFit() {
        val n = listOf("AA-PDT " + "first long name ".repeat(8) + "end-ONE.img" to " (Read-only)", "AC-PDT short.img" to " (Read-only)")
        (10..60).forEach { width ->
            val fit = { l: List<Int>, lines: Int -> fits("Hosting " + NameCut.join(n, l), width, lines) }
            val (l, lines) = NameCut.cut(n.map { it.first.length }, 2, fit)
            assertTrue("$width: $l $lines", fit(l, lines))
            if (lines > 2) assertTrue("$width", !fit(listOf(8, 8), lines - 1))
            if (width >= 36) assertEquals(2, lines)
        }
    }

    @Test fun limitsEndAtTheShortestCut() {
        assertEquals(listOf(8, 5), NameCut.limits(listOf(90, 5)) { false })
        assertEquals(listOf(5, 6), NameCut.limits(listOf(5, 6)) { false })
        assertEquals(emptyList<Int>(), NameCut.limits(emptyList()) { false })
    }
}
