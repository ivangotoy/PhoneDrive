package com.nikakvo.phonedrive.ui

/** Rename dialog check, pure (unit tested on Linux). */
object RenameName {
    /**
     * The new file name for [input] (trimmed, as it is renamed to), or null when it cannot be used. A control
     * character (newline, tab, ...) is refused: the image list skips names with a line break.
     */
    fun target(input: String, current: String): String? {
        val t = input.trim()
        return t.takeIf {
            it.isNotEmpty() && !it.contains('/') && it != current && !it.startsWith(".") && it.none { c -> c.isISOControl() }
        }
    }
}
