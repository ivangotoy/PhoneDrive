package com.nikakvo.phonedrive.data

/**
 * Verify against every checksum list that names the image, not only the first (fork): a list that came with the
 * image must not hide an official SHA256SUMS that says otherwise.
 */
internal object ListCheck {
    /** What follows the image's name in the name of its own list: ".sha256", ".md5sum.txt", "-SHA256SUMS". */
    private val ownEnding = Regex("(?i)[-_.](sha1|sha256|sha512|md5|checksum)(s|sums?)?(\\..*)?")

    /**
     * null when no list among [files] names [img]. Else the first list that contradicts the image, or, when all
     * agree, what [Images.findExpected] returns; with it the checksum calculated for its type. In one list, one
     * matching line of each type is enough (the same file name in two folders). [checksum] runs once per type at
     * most, and not again after a contradiction.
     */
    suspend fun of(
        img: ImageFile, files: List<ImageFile>, checksum: suspend (ChecksumType) -> Result<String>,
    ): Result<Pair<Expected, String>>? {
        val lines = ArrayList<Expected>()
        Images.findExpected(img, files) { e, bare ->
            // A bare checksum in kali.iso.xz.sha256 is that of the packed file: it says nothing against another list.
            if (!bare || lines.isEmpty() || e.source == lines[0].source || ownEnding.matches(e.source.drop(img.name.length))) lines += e
            false
        }
        if (lines.isEmpty()) return null
        val actual = HashMap<ChecksumType, String>()
        for (same in lines.groupBy { it.source to it.type }.values) {
            val e = same.first()
            val hash = actual[e.type]
                ?: checksum(e.type).getOrElse { return Result.failure(it) }.lowercase().also { actual[e.type] = it }
            if (same.none { it.hash == hash }) return Result.success(e to hash)
        }
        val hash = actual.getValue(lines[0].type)
        return Result.success(lines[0].copy(hash = hash) to hash)
    }
}
