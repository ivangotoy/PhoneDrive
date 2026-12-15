package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.data.Packed
import org.junit.Assert.assertEquals
import org.junit.Test

/** [UnpackProgress]: a zstd file of several frames unpacks to more than the size known before (its first frame). */
class UnpackProgressTest {
    @Test fun zstdWithinItsKnownSizeSaysOfIt() {
        assertEquals("200 B of 300 B unpacked", UnpackProgress.of(Packed.ZSTD, 300, 10, 100, 200).second)
        assertEquals("300 B of 300 B unpacked", UnpackProgress.of(Packed.ZSTD, 300, 50, 100, 300).second)
    }

    @Test fun zstdPastItsKnownSizeSaysOnlyWhatIsWritten() {
        assertEquals("500 B unpacked", UnpackProgress.of(Packed.ZSTD, 300, 80, 100, 500).second)
    }

    @Test fun zstdBarFollowsThePackedBytesRead() {
        assertEquals(0.1f, UnpackProgress.of(Packed.ZSTD, 300, 10, 100, 200).first, 0f)
        assertEquals(0.8f, UnpackProgress.of(Packed.ZSTD, 300, 80, 100, 500).first, 0f)
    }

    @Test fun otherFormatsAreUnchanged() {
        assertEquals(0.5f to "150 B of 300 B unpacked", UnpackProgress.of(Packed.XZ, 300, 90, 100, 150))
        assertEquals(1f to "400 B of 300 B unpacked", UnpackProgress.of(Packed.ZIP, 300, 90, 100, 400))
        assertEquals(0.25f to "1 KB unpacked", UnpackProgress.of(Packed.GZIP, null, 25, 100, 1024))
        assertEquals(0f to "0 B unpacked", UnpackProgress.of(Packed.BZIP2, null, 0, 0, 0))
    }

    /** An empty file taken from a ZIP (size 0): the bar follows the packed bytes read, never 0 / 0. */
    @Test fun anEmptyFileFollowsThePackedBytes() {
        assertEquals(1f to "0 B of 0 B unpacked", UnpackProgress.of(Packed.ZIP, 0, 100, 100, 0))
    }
}
