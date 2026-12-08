package com.nikakvo.phonedrive.data

/** Pure helpers for reading the partitions of a disk image in [Detect]. No I/O here (unit tested on Linux). */
object PartitionReads {
    /**
     * Byte ranges of the boot sector ("b<i>", 120 bytes) and ext magic ("e<i>", 2 bytes) of every partition in
     * [starts] (byte offsets) that lies inside an image of [size] bytes. <i> is the partition's index in [starts],
     * also when an earlier partition lies past the end and is skipped.
     */
    fun ranges(starts: List<Long>, size: Long): List<Triple<String, Long, Int>> =
        starts.withIndex().filter { it.value + 1082 <= size }.flatMap { (i, off) ->
            listOf(Triple("b$i", off, 120), Triple("e$i", off + 1080, 2))
        }

    /**
     * Start of the partition whose file system is listed first in [Content.fileSystems] (the first one
     * where [hasFs] is true), else of the first partition: the drive label is read there.
     */
    fun fsStart(starts: List<Long>, hasFs: (Int) -> Boolean): Long = starts[starts.indices.firstOrNull(hasFs) ?: 0]
}
