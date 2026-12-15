package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell.q

/**
 * Root script of [Images.rename] (fork). On storage that ignores case (casefolded shared storage) the new name of a
 * case-only change ("kali.iso" -> "Kali.iso") already "exists": it is the image itself. A plain rename then changes
 * nothing (rename(2) succeeds on the same entry, GNU mv refuses), so such a change goes through a second name.
 */
internal object RenameScript {
    const val EXISTS = "A file with this name already exists."

    /** The temporary name of a two-step rename to [target]: visible, so a rename cut off halfway can be seen. */
    fun step(target: String): String = "$target.phonedrive-rename"

    /**
     * Renames [source] to [target] in the same folder. Exits 17 with [EXISTS] when [target] is another file. When
     * [target] is [source] itself under another name, it renames to [step] first, then to [target]; if [target] is
     * still there after the first step it was a second hard link, not the same entry: the image goes back and the
     * rename is refused. A failed second step moves the image back too.
     */
    fun of(source: String, target: String): String {
        val x = step(target)
        return """
            S=${q(source)}; T=${q(target)}; X=${q(x)}
            [ -e "${'$'}T" ] || { mv "${'$'}S" "${'$'}T"; exit; }
            [ "${'$'}T" -ef "${'$'}S" ] || { echo ${q(EXISTS)}; exit 17; }
            [ -e "${'$'}X" ] && { printf '%s\n' ${q("${Paths.name(x)} is in the way: rename or delete it first.")}; exit 17; }
            mv "${'$'}S" "${'$'}X" || exit 1
            [ -e "${'$'}T" ] && { mv "${'$'}X" "${'$'}S"; echo ${q(EXISTS)}; exit 17; }
            mv "${'$'}X" "${'$'}T" || { mv "${'$'}X" "${'$'}S"; exit 1; }
            exit 0
        """.trimIndent()
    }
}
