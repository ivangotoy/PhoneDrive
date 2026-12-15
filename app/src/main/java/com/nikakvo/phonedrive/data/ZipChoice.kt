package com.nikakvo.phonedrive.data

/**
 * Unpack.plan's refusal of the ZIP file it would take (password, compression method), with the ZIP's files
 * ([ZipChoice.files]), so the dialog can still offer another one (fork).
 */
class ZipEntryRefused(msg: String, val files: List<ZipItem>) : Exception(msg)

/** Which file of a ZIP Unpack takes: the list the Unpack dialog offers and the file it unpacks, pure (fork). */
internal object ZipChoice {
    private fun isImage(f: ZipItem) = PackedFiles.imageExts.any { f.name.endsWith(it, ignoreCase = true) }

    /**
     * The files of the ZIP (folders left out): image-like files first, each group largest first, the ZIP's order
     * kept between equal sizes. The first one is the file Unpack takes when none is chosen ([PackedFiles.chooseEntry]).
     */
    fun files(items: List<ZipItem>): List<ZipItem> {
        val files = items.filter { !it.name.endsWith("/") }
        val (images, others) = files.partition(::isImage)
        return images.sortedByDescending { it.size } + others.sortedByDescending { it.size }
    }

    /** The file to unpack: the file named [chosen] when the ZIP has it, else the one [PackedFiles.chooseEntry] takes. */
    fun pick(items: List<ZipItem>, chosen: String?): ZipItem? =
        chosen?.let { name -> items.firstOrNull { it.name == name && !it.name.endsWith("/") } }
            ?: PackedFiles.chooseEntry(items)

    /** How the dialog shows [item]: its path in the ZIP with control characters as '_' (as in the unpacked name). */
    fun label(item: ZipItem): String = UnpackScript.cleanName(item.name)
}
