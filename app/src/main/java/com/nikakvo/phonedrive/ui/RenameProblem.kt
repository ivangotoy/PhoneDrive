package com.nikakvo.phonedrive.ui

/** Why a name cannot be used in the Rename dialog, shown under the field like in Create image (fork). */
object RenameProblem {
    /**
     * The reason [input] (trimmed, as it is renamed to) cannot be the new name of the image [current], or null. Null
     * also for an empty or unchanged name: the RENAME button is off then, without a message. [names] are the names in
     * the images folder; [current] itself is skipped, so a change of case only ("kali.iso" -> "Kali.iso") is allowed.
     */
    fun of(input: String, current: String, names: Collection<String>): String? {
        val t = input.trim()
        if (t.isEmpty() || t == current) return null
        NameCheck.problem(t)?.let { return it }
        if (names.any { it != current && it.equals(t, ignoreCase = true) }) return "An image with this name already exists"
        return null
    }
}
