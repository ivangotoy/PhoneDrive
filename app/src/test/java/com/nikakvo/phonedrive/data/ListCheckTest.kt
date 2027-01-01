package com.nikakvo.phonedrive.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verify against several checksum lists ([ListCheck]): green only when every list that names the image agrees. */
class ListCheckTest {
    private val rootReader = Images.readText
    @After fun restore() { Images.readText = rootReader }

    private val sha256 = "ab".repeat(32)
    private val other256 = "cd".repeat(32)
    private val md5 = "ef".repeat(16)
    private val otherMd5 = "01".repeat(16)
    private val img = file("kali.iso")

    /** The checksums that were calculated, in order. */
    private val calculated = ArrayList<ChecksumType>()

    private fun file(name: String) = ImageFile("/data/media/0/iso/$name", name, 100, 0)

    /** What Verify gets for the image, whose checksums are [sha256] and [md5], with these [lists] (name to text). */
    private fun check(vararg lists: Pair<String, String>, fails: ChecksumType? = null): Result<Pair<Expected, String>>? {
        val texts = lists.associate { (n, t) -> "/data/media/0/iso/$n" to t }
        Images.readText = { path -> texts[path] ?: error("not a list: $path") }
        calculated.clear()
        return runBlocking {
            ListCheck.of(img, listOf(img) + lists.map { file(it.first) }) { type ->
                calculated += type
                if (type == fails) Result.failure(Exception("read error"))
                else Result.success(if (type == ChecksumType.MD5) md5 else sha256)
            }
        }
    }

    @Test fun aListThatCameWithTheImageDoesNotHideTheOfficialOne() {
        val r = check("kali.iso.md5" to "$md5  kali.iso", "SHA256SUMS" to "$other256  kali.iso")
        assertEquals(Expected(ChecksumType.SHA256, other256, "SHA256SUMS") to sha256, r?.getOrThrow())
    }

    @Test fun sameTypeInTwoListsIsCalculatedOnce() {
        val r = check("kali.iso.sha256" to sha256, "SHA256SUMS" to "$other256  kali.iso")
        assertEquals(Expected(ChecksumType.SHA256, other256, "SHA256SUMS") to sha256, r?.getOrThrow())
        assertEquals(listOf(ChecksumType.SHA256), calculated)
    }

    @Test fun listsThatAgreeNameTheFirst() {
        val r = check("SHA256SUMS" to "$sha256  kali.iso", "kali.iso.md5" to "$md5  kali.iso")
        assertEquals(Expected(ChecksumType.MD5, md5, "kali.iso.md5") to md5, r?.getOrThrow())
        assertEquals(listOf(ChecksumType.MD5, ChecksumType.SHA256), calculated)
    }

    @Test fun nothingIsCalculatedAfterAContradiction() {
        val r = check("kali.iso.md5" to "$otherMd5  kali.iso", "SHA256SUMS" to "$sha256  kali.iso")
        assertEquals(Expected(ChecksumType.MD5, otherMd5, "kali.iso.md5") to md5, r?.getOrThrow())
        assertEquals(listOf(ChecksumType.MD5), calculated)
    }

    @Test fun oneLineThatFitsIsEnoughInOneList() {
        val r = check("SHA256SUMS" to "$other256  old/kali.iso\n$sha256  new/kali.iso")
        assertEquals(Expected(ChecksumType.SHA256, sha256, "SHA256SUMS") to sha256, r?.getOrThrow())
    }

    @Test fun bareChecksumOfThePackedFileSaysNothingAgainstAnotherList() {
        val r = check("SHA256SUMS" to "$sha256  kali.iso", "kali.iso.sha256" to sha256, "kali.iso.xz.sha256" to other256)
        assertEquals(Expected(ChecksumType.SHA256, sha256, "kali.iso.sha256") to sha256, r?.getOrThrow())
    }

    @Test fun aFailedSecondCalculationIsNeverAMatch() {
        val r = check("kali.iso.md5" to "$md5  kali.iso", "SHA256SUMS" to "$sha256  kali.iso", fails = ChecksumType.SHA256)
        assertTrue(r != null && r.isFailure)
    }

    @Test fun noListNamesTheImage() {
        assertNull(check("SHA256SUMS" to "$sha256  ubuntu.iso"))
        assertEquals(emptyList<ChecksumType>(), calculated)
    }
}
