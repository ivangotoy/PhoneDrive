package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.data.ChecksumType
import com.nikakvo.phonedrive.ui.ExpectedChecksum.Check
import com.nikakvo.phonedrive.ui.ExpectedChecksum.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/** The "Expected checksum" field of the Calculate checksum result ([ExpectedChecksum], fork). */
class ExpectedChecksumTest {
    private val sha256 = "0123456789abcdef".repeat(4)
    private val other256 = "fedcba9876543210".repeat(4)
    private val sha1 = "ab".repeat(20)

    private fun check(pasted: String, type: ChecksumType = ChecksumType.SHA256, actual: String = sha256) =
        ExpectedChecksum.check(pasted, type, actual)

    @Test fun sameChecksumMatchesInAnyCase() {
        assertEquals(Check(Verdict.MATCH, ChecksumType.SHA256), check(sha256))
        assertEquals(Check(Verdict.MATCH, ChecksumType.SHA256), check(sha256.uppercase()))
        assertEquals(Check(Verdict.MATCH, ChecksumType.SHA256), check("  $sha256\n"))
    }

    @Test fun anotherChecksumOfTheSameTypeIsAMismatch() {
        assertEquals(Check(Verdict.MISMATCH, ChecksumType.SHA256), check(other256))
    }

    /** A whole checksum list line or page text: the first hex run of a checksum length counts, names do not. */
    @Test fun aPastedLineGivesItsChecksum() {
        assertEquals(Verdict.MATCH, check("$sha256  kali-linux-2026.3-installer-amd64.iso").verdict)
        assertEquals(Verdict.MATCH, check("$sha256 *kali.iso").verdict)
        assertEquals(Verdict.MATCH, check("SHA256 (kali.iso) = $sha256").verdict)
        assertEquals(Verdict.MATCH, check("sha256: $sha256").verdict)
        assertEquals(Verdict.MISMATCH, check("$other256  $sha256.iso").verdict)
    }

    @Test fun aChecksumOfAnotherTypeSaysWhichOne() {
        assertEquals(Check(Verdict.OTHER_TYPE, ChecksumType.SHA1), check(sha1))
        assertEquals(Check(Verdict.OTHER_TYPE, ChecksumType.SHA256), check(sha256, ChecksumType.MD5, "ef".repeat(16)))
    }

    @Test fun textWithoutAChecksumLength() {
        assertEquals(Check(Verdict.NO_CHECKSUM), check(sha256.dropLast(1)))
        assertEquals(Check(Verdict.NO_CHECKSUM), check(sha256 + "0"))
        assertEquals(Check(Verdict.NO_CHECKSUM), check("not a checksum"))
        assertEquals(Check(Verdict.EMPTY), check(""))
        assertEquals(Check(Verdict.EMPTY), check("   "))
    }

    @Test fun lengthOfEveryType() {
        for (t in ChecksumType.entries) assertEquals(t.name, t, ChecksumType.byLength(ExpectedChecksum.length(t)))
    }
}
