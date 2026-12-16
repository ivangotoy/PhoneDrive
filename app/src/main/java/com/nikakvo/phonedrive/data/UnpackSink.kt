package com.nikakvo.phonedrive.data

import java.io.OutputStream
import java.util.zip.CRC32

/**
 * Where Unpack.run writes the unpacked bytes (fork). For a file taken from a ZIP it also counts them into a CRC-32, and
 * [problem] compares that with the CRC-32 of the plan's entry ([ZipItem.crc], from the ZIP's central directory):
 * commons-compress ZipArchiveInputStream computes the CRC-32 but never checks it, and deflate has no check of its own.
 * gzip, xz, bzip2 and zstd check their data in their own decoders, so for them nothing is counted.
 */
class UnpackSink(private val out: OutputStream, private val plan: UnpackPlan) {
    private val crc = if (plan.packed == Packed.ZIP) CRC32() else null

    /** Writes [n] bytes of [buf]; only bytes the write took are counted. */
    fun write(buf: ByteArray, n: Int) {
        out.write(buf, 0, n)
        crc?.update(buf, 0, n)
    }

    /** The refusal when the bytes written do not match the entry's CRC-32 (both unsigned), null when they do. */
    fun problem(): String? {
        val c = crc ?: return null
        return if ((c.value and 0xFFFFFFFFL) == (plan.zipEntry?.crc ?: -1L)) null else DAMAGED
    }

    companion object {
        const val DAMAGED = "The unpacked image does not match the ZIP's CRC-32 checksum. The file may be damaged. Nothing was kept."
    }
}
