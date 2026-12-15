package com.nikakvo.phonedrive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The reason the Rename dialog shows under the field ([RenameProblem]). */
class RenameProblemTest {
    private val names = listOf("kali.iso", "Ubuntu 24.04.img", "win.img")
    private fun of(input: String) = RenameProblem.of(input, "kali.iso", names)

    @Test fun nothingToSayForAGoodEmptyOrUnchangedName() {
        assertNull(of("debian.iso"))
        assertNull(of("  debian.iso "))
        assertNull(of(""))
        assertNull(of("   "))
        assertNull(of("kali.iso"))
        assertNull(of(" kali.iso "))
    }

    @Test fun theSameReasonsAsCreateImage() {
        assertEquals("The name cannot contain /", of("a/b.iso"))
        assertEquals("The name cannot start with a dot", of(" .kali.iso"))
        assertEquals("The name cannot contain control characters", of("a\nb.iso"))
        assertEquals("The name cannot contain control characters", of("a\tb.iso"))
    }

    @Test fun anotherImagesNameIsRefusedCaseIgnored() {
        assertEquals("An image with this name already exists", of("win.img"))
        assertEquals("An image with this name already exists", of("WIN.IMG"))
        assertEquals("An image with this name already exists", of("ubuntu 24.04.img "))
    }

    /** Only the image itself is skipped: another image named like it except for case still counts. */
    @Test fun anotherImageThatDiffersOnlyByCaseStillCounts() {
        val both = listOf("kali.iso", "KALI.ISO")
        assertEquals("An image with this name already exists", RenameProblem.of("Kali.iso", "kali.iso", both))
    }

    @Test fun onlyTheCaseOfItsOwnNameMayChange() {
        assertNull(of("Kali.iso"))
        assertNull(of("KALI.ISO"))
    }
}
