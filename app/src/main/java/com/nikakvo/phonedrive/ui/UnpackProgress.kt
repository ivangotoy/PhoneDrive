package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.data.Packed

/**
 * The progress bar and step line of a running unpack, pure (fork). A zstd file's size known before unpacking is only
 * its first frame's (Unpack.plan), and a file of several frames unpacks to more: its bar follows the packed bytes
 * read, like gzip and bzip2, and its step line drops " of <size>" once more than that is written.
 */
internal object UnpackProgress {
    /** (fraction, step text) after [read] of [total] packed bytes and [written] unpacked bytes; [size] = plan size. */
    fun of(packed: Packed, size: Long?, read: Long, total: Long, written: Long): Pair<Float, String> {
        val zstd = packed == Packed.ZSTD
        val fraction = if (!zstd && size != null && size > 0) (written.toFloat() / size).coerceIn(0f, 1f)
        else if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else 0f
        val of = size?.takeIf { !zstd || written <= it }?.let { " of " + formatSize(it) } ?: ""
        return fraction to formatSize(written) + of + " unpacked"
    }
}
