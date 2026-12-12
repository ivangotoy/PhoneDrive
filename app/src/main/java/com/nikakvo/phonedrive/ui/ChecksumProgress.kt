package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.data.RootTmp
import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.RootShell.q
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * How far a running checksum is (fork). The long job's pid is in [RootTmp.job] (the runLong wrapper writes it, then
 * execs the hashing tool), so root can read the offset of the tool's open file: the `pos:` line of
 * /proc/<pid>/fdinfo/<fd> for the fd that links to the image. When that cannot be read, nothing is reported and
 * the dialog keeps its spinner.
 */
internal object ChecksumProgress {

    /** Root script: prints the bytes the job in [jobFile] has read of [rootPath], or nothing. */
    fun script(rootPath: String, jobFile: String): String = """
        P=${'$'}(cat ${q(jobFile)} 2>/dev/null)
        case "${'$'}P" in ''|*[!0-9]*) exit 0 ;; esac
        T=${'$'}(readlink -f ${q(rootPath)} 2>/dev/null) || exit 0
        for f in /proc/${'$'}P/fd/*; do
            [ "${'$'}(readlink "${'$'}f" 2>/dev/null)" = "${'$'}T" ] || continue
            while read -r k v; do
                [ "${'$'}k" = pos: ] && { echo "${'$'}v"; exit 0; }
            done 2>/dev/null < "/proc/${'$'}P/fdinfo/${'$'}{f##*/}"
            exit 0
        done
        exit 0
    """.trimIndent()

    /** Bytes read from the script's output: null unless it is exactly one whole number. */
    fun parse(out: List<String>): Long? = out.singleOrNull()?.trim()?.takeIf { it.all(Char::isDigit) }?.toLongOrNull()

    /** (fraction, step text) for [read] bytes of [size], or null (keep the spinner) while nothing is known. */
    fun progress(read: Long?, size: Long): Pair<Float, String>? {
        if (read == null || read <= 0 || size <= 0) return null
        return (read.toFloat() / size).coerceIn(0f, 1f) to "${formatSize(read)} of ${formatSize(size)} checked"
    }

    /** Progress of the running checksum of [rootPath] ([size] bytes), or null. */
    suspend fun read(rootPath: String, size: Long): Pair<Float, String>? =
        progress(parse(RootShell.run(script(rootPath, RootTmp.job)).out), size)

    /**
     * Runs [hash] and, while it runs, reports its progress to [onProgress] every [everyMs]. No report comes after
     * this returns, so the caller can close the dialog right away.
     */
    suspend fun <T> track(
        rootPath: String, size: Long, onProgress: (Float, String) -> Unit, everyMs: Long = 1000, hash: suspend () -> T,
    ): T = coroutineScope {
        val poll = launch {
            while (true) {
                delay(everyMs)
                runCatching { read(rootPath, size) }.getOrNull()?.let { (f, step) -> onProgress(f, step) }
            }
        }
        try { hash() } finally { poll.cancel() }
    }
}
