package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PartitionReadsTest {
    @Test fun keysFollowThePartitionIndex() {
        // a truncated image: the first table entry points past its end, the second one inside it
        val r = PartitionReads.ranges(listOf(10L * 1024 * 1024, 1024L * 1024), 4L * 1024 * 1024)
        assertEquals(
            listOf(Triple("b1", 1024L * 1024, 120), Triple("e1", 1024L * 1024 + 1080, 2)),
            r,
        )
    }

    @Test fun allInside() {
        val r = PartitionReads.ranges(listOf(1024L * 1024, 2L * 1024 * 1024), 4L * 1024 * 1024)
        assertEquals(listOf("b0", "e0", "b1", "e1"), r.map { it.first })
    }

    @Test fun lastByteCounts() {
        assertEquals(2, PartitionReads.ranges(listOf(0L), 1082).size)
        assertEquals(0, PartitionReads.ranges(listOf(0L), 1081).size)
    }

    @Test fun fsStartIsThePartitionWithTheFirstFileSystem() {
        // GPT disk: BIOS boot partition (no file system) first, then the EFI system partition (FAT32)
        val starts = listOf(1024L * 1024, 2L * 1024 * 1024)
        assertEquals(2L * 1024 * 1024, PartitionReads.fsStart(starts) { it == 1 })
        assertEquals(1024L * 1024, PartitionReads.fsStart(starts) { true })
        assertEquals(1024L * 1024, PartitionReads.fsStart(starts) { false })
    }
}
