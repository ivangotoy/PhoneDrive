package com.nikakvo.phonedrive.data

/**
 * The name of an image or folder PhoneDrive makes (Create, New folder) (fork). Like Rename it refuses control
 * characters: the image list and the folder picker skip names with a line break, so such an image would take its
 * space unseen, and a folder path with one would break every line of the list.
 */
internal object NewName {
    /** The same text as the Create image and New folder dialogs (ui/NameCheck). */
    const val CONTROL = "The name cannot contain control characters"

    fun hasControl(name: String): Boolean = name.any { it.isISOControl() }
}
