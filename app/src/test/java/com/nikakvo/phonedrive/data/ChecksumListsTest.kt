package com.nikakvo.phonedrive.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Verify against checksum list: [Images.findExpected] and [Images.allListed] on list files given here. */
class ChecksumListsTest {
    private val rootReader = Images.readText
    @After fun restore() { Images.readText = rootReader }

    private val sha256 = "ab".repeat(32)
    private val other256 = "cd".repeat(32)
    private val md5 = "ef".repeat(16)

    private fun file(name: String, size: Long = 100) = ImageFile("/data/media/0/iso/$name", name, size, 0)

    /** The folder: [lists] (name to text) next to the images; returns all files, lists included. */
    private fun folder(vararg lists: Pair<String, String>, images: List<String> = listOf("kali.iso")): List<ImageFile> {
        val texts = lists.associate { (n, t) -> "/data/media/0/iso/$n" to t }
        Images.readText = { path -> texts[path] ?: error("not a list: $path") }
        return images.map { file(it) } + lists.map { file(it.first) }
    }

    private fun expected(img: String, files: List<ImageFile>) = runBlocking { Images.findExpected(file(img), files) }

    @Test fun gnuLinesWithBinaryMarkAndPaths() {
        for (line in listOf("$sha256  kali.iso", "$sha256 *kali.iso", "$sha256  ./kali.iso", "$sha256  sub/dir/kali.iso")) {
            val e = expected("kali.iso", folder("SHA256SUMS" to "$other256  other.iso\n$line\n"))
            assertEquals(line, Expected(ChecksumType.SHA256, sha256, "SHA256SUMS"), e)
        }
    }

    @Test fun bsdLineUpperCaseHexAndNameCase() {
        val e = expected("Kali.ISO", folder("CHECKSUM" to "# comment\nSHA256 (kali.iso) = ${sha256.uppercase()}\n"))
        assertEquals(Expected(ChecksumType.SHA256, sha256, "CHECKSUM"), e)
    }

    @Test fun algorithmFromTheHashLength() {
        assertEquals(ChecksumType.MD5, expected("kali.iso", folder("MD5SUMS" to "$md5  kali.iso"))?.type)
    }

    @Test fun bareHashOnlyInTheImagesOwnList() {
        assertEquals(Expected(ChecksumType.SHA256, sha256, "kali.iso.sha256"), expected("kali.iso", folder("kali.iso.sha256" to "$sha256\n")))
        assertNull(expected("kali.iso", folder("SHA256SUMS" to "$sha256\n")))
    }

    @Test fun ownListComesFirst() {
        val e = expected("kali.iso", folder("SHA256SUMS" to "$other256  kali.iso", "kali.iso.sha256" to "$sha256  kali.iso"))
        assertEquals("kali.iso.sha256", e?.source)
        assertEquals(sha256, e?.hash)
    }

    @Test fun noLineForTheImageOrTooBigList() {
        assertNull(expected("kali.iso", folder("SHA256SUMS" to "$sha256  ubuntu.iso\n")))
        val files = folder("SHA256SUMS" to "$sha256  kali.iso").map { if (it.name == "SHA256SUMS") it.copy(size = 2L * 1024 * 1024) else it }
        assertNull(expected("kali.iso", files))
    }

    @Test fun everyListedChecksumByAlgorithm() {
        val files = folder(
            "SHA256SUMS" to "$sha256 *kali.iso\nSHA256 (ubuntu.iso) = ${other256.uppercase()}\n$sha256\n",
            "MD5SUMS" to "$md5  dir/old.img",
        )
        val all = runBlocking { Images.allListed(files) }
        assertEquals(mapOf(sha256 to ("kali.iso" to "SHA256SUMS"), other256 to ("ubuntu.iso" to "SHA256SUMS")), all[ChecksumType.SHA256])
        assertEquals(mapOf(md5 to ("old.img" to "MD5SUMS")), all[ChecksumType.MD5])
    }
}
