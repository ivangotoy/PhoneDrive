package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell.q

/**
 * Root shell scripts of [Images] that print one folder entry per line (fork). The app reads root shell output line
 * by line, and libsu ends a line at '\n' and at '\r': a name holding either one would be read as several rows, with
 * a path chosen by whoever named the file. Such names are skipped. Names are printed with printf: echo drops "-n",
 * and dash and Android's mksh expand backslash sequences in it.
 */
internal object ListScript {
    private const val SKIP_LINE_BREAKS = "case \"\$f\" in *'\n'*|*'\r'*) continue ;; esac"

    /** "size|mtime|path" of every regular, non-hidden file in [dir]; exits 2 when [dir] is not a folder. */
    fun files(dir: String): String = "D=${q(dir)}\n" +
        "[ -d \"\$D\" ] || exit 2\n" +
        "for f in \"\$D\"/*; do\n" +
        "  $SKIP_LINE_BREAKS\n" +
        "  [ -f \"\$f\" ] || continue\n" +
        "  stat -c '%s|%Y|%n' \"\$f\"\n" +
        "done\n" +
        "exit 0"

    /** The name of every non-hidden sub-folder of [dir]. */
    fun dirs(dir: String): String =
        "for f in ${q(dir)}/*; do $SKIP_LINE_BREAKS; [ -d \"\$f\" ] && printf '%s\\n' \"\${f##*/}\"; done; exit 0"
}
