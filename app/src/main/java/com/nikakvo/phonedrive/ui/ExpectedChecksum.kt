package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.data.ChecksumType

/**
 * The "Expected checksum" field of the Calculate checksum result (fork): compares a pasted checksum with the result.
 * The pasted text is not read as a checksum list line: the first run of hex characters with the length of a
 * checksum ([ChecksumType.byLength]) is the expected checksum, anything else (a file name, "SHA256:") is ignored.
 */
object ExpectedChecksum {
    enum class Verdict { EMPTY, NO_CHECKSUM, OTHER_TYPE, MATCH, MISMATCH }

    /** [Verdict] of [pasted] against [actual] of [type]; [found] is the pasted checksum's own type, if any. */
    data class Check(val verdict: Verdict, val found: ChecksumType? = null)

    private val hexRun = Regex("[0-9a-fA-F]+")

    /** Hex characters in a checksum of [type]. */
    fun length(type: ChecksumType) = when (type) {
        ChecksumType.SHA256 -> 64
        ChecksumType.SHA1 -> 40
        ChecksumType.MD5 -> 32
        ChecksumType.SHA512 -> 128
    }

    fun check(pasted: String, type: ChecksumType, actual: String): Check {
        if (pasted.isBlank()) return Check(Verdict.EMPTY)
        val hash = hexRun.findAll(pasted).map { it.value }.firstOrNull { ChecksumType.byLength(it.length) != null }
            ?: return Check(Verdict.NO_CHECKSUM)
        val found = ChecksumType.byLength(hash.length)
        return when {
            found != type -> Check(Verdict.OTHER_TYPE, found)
            hash.equals(actual, ignoreCase = true) -> Check(Verdict.MATCH, found)
            else -> Check(Verdict.MISMATCH, found)
        }
    }
}
