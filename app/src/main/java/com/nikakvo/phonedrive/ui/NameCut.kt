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

    /** Names are never cut shorter than this. */
    const val MIN = 8

    /**
     * Several names in one text: [names] with something after each ("(CD-ROM)"), joined by " + ". Name i is cut to at
     * most [limits] i characters.
     */
    fun join(names: List<Pair<String, String>>, limits: List<Int>): String =
        names.mapIndexed { i, (name, after) -> middle(name, limits[i]) + after }.joinToString(" + ")

    /**
     * How long each name may be, so that the text [fits]: names of these [lengths], cut as little as possible. First
     * one limit for all, so the longest name gives way first; then every name, the shortest first, takes back what
     * there is still room for. So a short name next to a long one stays whole.
     */
    fun limits(lengths: List<Int>, fits: (List<Int>) -> Boolean): List<Int> {
        if (fits(lengths)) return lengths
        val all = longest(MIN, lengths.maxOrNull() ?: MIN) { m -> fits(lengths.map { minOf(it, m) }) }
        val out = lengths.map { minOf(it, all) }.toMutableList()
        lengths.indices.sortedBy { lengths[it] }.forEach { i ->
            if (out[i] < lengths[i]) out[i] = longest(out[i], lengths[i]) { m -> fits(out.toList().mapIndexed { k, v -> if (k == i) m else v }) }
        }
        return out
    }

    /**
     * [limits] for a text of [lines] lines. Where even the shortest names are too long for it (a large font, two drives
     * with their modes), the text gets as many more lines as it needs, so nothing after the names is lost.
     */
    fun cut(lengths: List<Int>, lines: Int, fits: (List<Int>, Int) -> Boolean): Pair<List<Int>, Int> {
        for (n in lines..lines + MORE_LINES) {
            val l = limits(lengths) { fits(it, n) }
            if (fits(l, n)) return l to n
        }
        return limits(lengths) { false } to lines + MORE_LINES
    }

    private const val MORE_LINES = 6

    /** The longest limit from [min] to [max] that [ok] takes, [min] when there is none. */
    private fun longest(min: Int, max: Int, ok: (Int) -> Boolean): Int {
        if (max <= min || ok(max)) return maxOf(min, max)
        var lo = min
        var hi = max
        while (hi - lo > 1) {
            val m = (lo + hi) / 2
            if (ok(m)) lo = m else hi = m
        }
        // Lines break at spaces and hyphens, so a slightly longer name can fit where a shorter one did not.
        for (m in minOf(max - 1, lo + 6) downTo lo + 1) if (ok(m)) return m
        return lo
    }
}
