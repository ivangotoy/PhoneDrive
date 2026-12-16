package com.nikakvo.phonedrive.data

import org.apache.commons.compress.archivers.zip.UnicodePathExtraField
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipEncodingHelper
import java.util.zip.CRC32

/**
 * A ZIP entry's name from its central-directory record, decoded the way Unpack.run's
 * ZipArchiveInputStream(.., "UTF-8", true, true) decodes the local header's, so the run finds the entry the plan names
 * (fork). The raw bytes are read as UTF-8 ('?' for bytes that are not UTF-8), whether flag bit 11 is set or not.
 * Without bit 11, an Info-ZIP Unicode Path extra field (0x7075) whose CRC-32 matches the raw bytes gives the name.
 * When "version needed" names MS-DOS and the name has no '/', each '\' becomes '/' (ZipArchiveEntry.setName).
 */
internal object ZipName {
    private val utf8 = ZipEncodingHelper.getZipEncoding("UTF-8")

    fun of(raw: ByteArray, flags: Long, needed: Long, extra: ByteArray): String {
        var name = utf8.decode(raw)
        if (flags and 0x800L == 0L) unicodePath(raw, extra)?.let { name = it }
        return if ((needed shr 8) and 0x0FL == 0L && '/' !in name) name.replace('\\', '/') else name
    }

    private fun unicodePath(raw: ByteArray, extra: ByteArray): String? = runCatching {
        val field = ZipArchiveEntry("x").apply { setExtra(extra) }.getExtraField(UnicodePathExtraField.UPATH_ID)
        val f = field as? UnicodePathExtraField ?: return null
        if (CRC32().apply { update(raw) }.value == f.nameCRC32) utf8.decode(f.unicodeName) else null
    }.getOrNull()
}
