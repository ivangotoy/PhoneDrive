package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataHelpersTest {
    @Test fun formatStepsFollowTheChoice() {
        assertEquals(listOf("Reserving the space"), Images.formatSteps(null, FsLayout.Table.NONE))
        assertEquals(listOf("Reserving the space", "Writing the partition table"), Images.formatSteps(null, FsLayout.Table.GPT))
        assertEquals(
            listOf("Reserving the space", "Making the file system", "Checking the file system", "Copying it into the image",
                "Comparing the copy"),
            Images.formatSteps(FsLayout.Fs.FAT32, FsLayout.Table.NONE),
        )
        assertEquals(6, Images.formatSteps(FsLayout.Fs.EXFAT, FsLayout.Table.MBR).size)
        assertEquals("Writing the partition table", Images.formatSteps(FsLayout.Fs.EXFAT, FsLayout.Table.MBR).last())
    }

    @Test fun checksumTypeFromHexLength() {
        assertEquals(ChecksumType.SHA256, ChecksumType.byLength(64))
        assertEquals(ChecksumType.SHA1, ChecksumType.byLength(40))
        assertEquals(ChecksumType.MD5, ChecksumType.byLength(32))
        assertEquals(ChecksumType.SHA512, ChecksumType.byLength(128))
        assertNull(ChecksumType.byLength(63))
    }

    @Test fun checksumListNames() {
        for (n in listOf("SHA256SUMS", "sha256sum", "MD5SUMS", "kali-2026.3-SHA256SUMS.txt", "Fedora-WS-Live-41-CHECKSUM",
            "x.iso.sha256", "x.iso.md5sum", "x.iso.SHA512", "x.iso.sha1.txt")) assertTrue(n, Detect.isChecksumFile(n))
        for (n in listOf("mychecksum.img", "ubuntu.iso", "sha256.iso", "x.sha256.img")) assertFalse(n, Detect.isChecksumFile(n))
    }

    @Test fun sortOrderFromItsStoredName() {
        assertEquals(SortBy.SIZE_DESC, SortBy.of("SIZE_DESC"))
        assertEquals(SortBy.NAME_ASC, SortBy.of(null))
        assertEquals(SortBy.NAME_ASC, SortBy.of("bogus"))
    }
}
