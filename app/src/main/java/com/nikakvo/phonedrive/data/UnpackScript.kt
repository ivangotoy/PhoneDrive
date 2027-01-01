package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell.q

/** Root shell script of [Unpack]. Every name in it is quoted: a ZIP entry name is data from the archive. */
internal object UnpackScript {

    /**
     * Gives the unpacked temp file [tmp] the owner, mode and SELinux label of [dir], then renames it to [target].
     * Exits 17 with "<[outName]> already exists." when [target] appeared meanwhile.
     */
    fun finish(tmp: String, target: String, dir: String, outName: String): String = """
        T=${q(tmp)}; F=${q(target)}
        [ -e "${'$'}F" ] && { printf '%s\n' ${q("$outName already exists.")}; exit 17; }
        chown ${'$'}(stat -c '%u:%g' ${q(dir)}) "${'$'}T" 2>/dev/null
        chmod 0660 "${'$'}T" 2>/dev/null
        chcon "${'$'}(stat -c %C ${q(dir)})" "${'$'}T" 2>/dev/null || restorecon "${'$'}T" 2>/dev/null
        mv "${'$'}T" "${'$'}F" || exit 1
        exit 0
    """.trimIndent()

    /**
     * Removes every unpack temp file in [dir]: also those of an unpack the app did not survive (killed, phone
     * restarted), which nothing else removes. Only one unpack runs at a time, so none of them is in use.
     */
    fun clearParts(dir: String): String = "rm -f -- ${q(dir)}/.phonedrive-unpack-*.part"

    /**
     * [name] with every control character (newline, tab, ...) as '_': a line-based list must see one name per line.
     * So is every invisible or right-to-left character (Unicode category Cf, [ignorable]) and U+2028 and U+2029: with
     * one of them a name looks like another (fork). Goes by code point, as some of them are surrogate pairs.
     */
    fun cleanName(name: String): String = buildString {
        for (c in name.codePoints()) when (Character.getType(c).toByte()) {
            Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> append('_')
            else -> if (ignorable.any { c in it }) append('_') else appendCodePoint(c)
        }
    }

    /**
     * Unicode's Default_Ignorable_Code_Point (drawn as nothing) outside category Cf: fillers, variation selectors, also
     * the one behind an emoji, and unassigned ones. From DerivedCoreProperties.txt, as no call gives it (fork).
     */
    private val ignorable = listOf(
        0x034F..0x034F, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180D, 0x180F..0x180F, 0x2065..0x2065, 0x3164..0x3164,
        0xFE00..0xFE0F, 0xFFA0..0xFFA0, 0xFFF0..0xFFF8, 0xE0000..0xE0000, 0xE0002..0xE001F, 0xE0080..0xE0FFF,
    )
}
