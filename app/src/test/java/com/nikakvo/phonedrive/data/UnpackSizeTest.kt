package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The size check after unpacking ([UnpackSize]), with a zstd file of two frames (fork). */
class UnpackSizeTest {
    /** `cat p1.zst p2.zst` of 300 x "A" and 200 x "B" (zstd -l: 2 frames, 500 bytes uncompressed). */
    private val twoFrames = ("28b52ffd642c004d00001041410100272ac002540e045d" +
        "28b52ffd24c84d00001042420100430a6001f7434e09").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun zstdOfSeveralFramesUnpacksToMoreThanItsFirstHeader() {
        val header = PackedFiles.zstdContentSize(twoFrames.copyOf(18))
        assertEquals(300L, header)
        assertNull(UnpackSize.problem(Packed.ZSTD, header, 500))
    }

    @Test fun fewerBytesThanKnownFailForEveryFormat() {
        for (p in Packed.entries) {
            assertEquals(p.name, "The unpacked image has 299 bytes, 300 were expected. The file may be damaged.",
                UnpackSize.problem(p, 300, 299))
        }
    }

    @Test fun moreBytesThanKnownFailOutsideZstd() {
        for (p in Packed.entries.filter { it != Packed.ZSTD }) {
            assertEquals(p.name, "The unpacked image has 301 bytes, 300 were expected. The file may be damaged.",
                UnpackSize.problem(p, 300, 301))
        }
    }

    @Test fun anExactOrUnknownSizeIsFine() {
        for (p in Packed.entries) {
            assertNull(UnpackSize.problem(p, 300, 300))
            assertNull(UnpackSize.problem(p, null, 12345))
        }
    }
}
