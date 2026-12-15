package com.nikakvo.phonedrive.data

/** The size check after unpacking, pure (fork). */
internal object UnpackSize {
    /**
     * Why [written] bytes do not match the size known before unpacking ([expected], null = not known), or null.
     * zstd tells only the size of its first frame (PackedFiles.zstdContentSize), and a file of several frames
     * unpacks to all of them: more bytes are fine there, fewer mean a damaged or cut file.
     */
    fun problem(packed: Packed, expected: Long?, written: Long): String? = when {
        expected == null || written == expected -> null
        packed == Packed.ZSTD && written > expected -> null
        else -> "The unpacked image has $written bytes, $expected were expected. The file may be damaged."
    }
}
