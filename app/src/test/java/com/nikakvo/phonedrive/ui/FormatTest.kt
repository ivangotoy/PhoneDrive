package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.ui.screens.SizeUnit
import com.nikakvo.phonedrive.ui.screens.parseSize
import com.nikakvo.phonedrive.ui.screens.sizeNumber
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FormatTest {
    private val locale = Locale.getDefault()
    @Before fun english() = Locale.setDefault(Locale.ENGLISH)
    @After fun restore() = Locale.setDefault(locale)

    private val mib = 1024L * 1024

    @Test fun sizes() {
        assertEquals("0 B", formatSize(0))
        assertEquals("1023 B", formatSize(1023))
        assertEquals("1 KB", formatSize(1024))
        assertEquals("1.5 KB", formatSize(1536))
        assertEquals("1 MB", formatSize(mib + 178))
        assertEquals("100 MB", formatSize(99 * mib + mib * 97 / 100))
        assertEquals("150 MB", formatSize(150 * mib))
        assertEquals("99.5 MB", formatSize(99 * mib + mib / 2))
        assertEquals("1.5 GB", formatSize(1536 * mib))
        assertEquals("2 TB", formatSize(2L * 1024 * 1024 * mib))
        assertEquals("5120 TB", formatSize(5L * 1024 * 1024 * 1024 * mib))
    }

    /** A value that would show as "1024" goes to the next unit (fork). */
    @Test fun unitBoundaries() {
        assertEquals("1023 KB", formatSize(1_048_063))
        assertEquals("1 MB", formatSize(1_048_064))
        assertEquals("1 MB", formatSize(mib - 1))
        assertEquals("1023 MB", formatSize(1023 * mib + mib / 2 - 1))
        assertEquals("1 GB", formatSize(1023 * mib + mib / 2))
        assertEquals("1 TB", formatSize(1024L * 1024 * mib - 1))
        assertEquals("1024 TB", formatSize(1024L * 1024 * 1024 * mib - 1))
    }

    /** A dot and Western digits whatever the phone language, like the rest of the English UI (fork). */
    @Test fun sizesIgnoreThePhoneLanguage() {
        for (tag in listOf("bg", "de-DE", "fr-FR", "ar-EG")) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            assertEquals(tag, "1.5 GB", formatSize(1536 * mib))
            assertEquals(tag, "150 MB", formatSize(150 * mib))
        }
    }

    @Test fun speeds() {
        assertEquals("USB 2.0 high speed (480 Mbit/s)", speedLabel("high-speed"))
        assertEquals("USB 3 SuperSpeed (5 Gbit/s)", speedLabel("SUPER-SPEED"))
        assertEquals("USB 3 SuperSpeed+ (10 Gbit/s)", speedLabel("super-speed-plus"))
        assertEquals("no connection", speedLabel(""))
        assertEquals("no connection", speedLabel("UNKNOWN"))
        assertEquals("wireless", speedLabel("wireless"))
        assertTrue(isSuperSpeed("super-speed-plus"))
        assertFalse(isSuperSpeed("high-speed"))
    }

    @Test fun sizeFields() {
        assertEquals(1024 * mib, parseSize("1", SizeUnit.GB))
        assertEquals(1536 * mib, parseSize("1,5", SizeUnit.GB))
        assertEquals(2 * mib + mib / 2, parseSize("2.5", SizeUnit.MB))
        assertNull(parseSize("0", SizeUnit.MB))
        assertNull(parseSize("", SizeUnit.MB))
        assertNull(parseSize("1.2.3", SizeUnit.MB))
        assertEquals(1.5, sizeNumber("1,5")!!, 0.0)
        assertNull(sizeNumber("x"))
    }
}
