package com.nikakvo.phonedrive.ui

/** Shortens long file names in the middle, pure (unit tested on Linux). */
object NameCut {
    /**
     * [name] cut to at most [max] characters with "…" in the middle, so the end stays visible: two long names that
     * differ only at the end ("x.img", "x (2).img") still look different. The last [tail] characters are kept
     * (at most half of [max]); a character pair (emoji) is never split.
     */
    fun middle(name: String, max: Int, tail: Int = 14): String {
        if (name.length <= max) return name
        var t = minOf(tail, max / 2).coerceAtLeast(1)
        var head = (max - t - 1).coerceAtLeast(1)
        if (Character.isHighSurrogate(name[head - 1])) head--
        if (Character.isLowSurrogate(name[name.length - t])) t--
        return name.take(head) + "…" + name.takeLast(t)
    }
}
