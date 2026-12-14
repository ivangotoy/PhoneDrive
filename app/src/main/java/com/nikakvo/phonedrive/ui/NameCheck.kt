package com.nikakvo.phonedrive.ui

/** Name check of Create image and New folder, pure (unit tested on Linux). */
object NameCheck {
    /**
     * Why [name] (as typed; it is trimmed first) cannot be a file or folder name, or null when it can. An empty name
     * gives null too: the dialogs keep their button off until something is typed. A control character (newline,
     * tab, ...) is refused: the image list and the folder picker skip names with a line break.
     */
    fun problem(name: String): String? {
        val t = name.trim()
        return when {
            t.isEmpty() -> null
            t.contains('/') -> "The name cannot contain /"
            t.startsWith(".") -> "The name cannot start with a dot"
            t.any { it.isISOControl() } -> "The name cannot contain control characters"
            else -> null
        }
    }
}
