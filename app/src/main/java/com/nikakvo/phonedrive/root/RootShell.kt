package com.nikakvo.phonedrive.root

import com.topjohnwu.superuser.CallbackList
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor

/** Result of one root shell command. */
data class ShellResult(val code: Int, val out: List<String>, val err: List<String>) {
    val ok get() = code == 0
    val text get() = out.joinToString("\n")
    val errorText get() = (err.ifEmpty { out }).joinToString("\n").trim()
}

object RootShell {

    /** Single-quote a value for sh. */
    fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** Configure libsu once, before the first shell is created. */
    fun init() {
        Shell.enableVerboseLogging = false
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                // Global mount namespace: /data/media paths and configfs look the same as for the kernel.
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(15)
        )
    }

    /** True when the main shell has root. Asks for root the first time. */
    suspend fun hasRoot(): Boolean = withContext(Dispatchers.IO) {
        // A shell cached after a denied request stays non-root; drop it so Retry asks again.
        Shell.getCachedShell()?.let { if (!it.isRoot) runCatching { it.close() } }
        runCatching { Shell.getShell().isRoot }.getOrDefault(false)
    }

    /** Runs a short command on the shared main root shell. */
    suspend fun run(cmd: String): ShellResult = withContext(Dispatchers.IO) { runner(cmd) }

    /** The call behind [run]: libsu by default, canned shell output in the JVM tests. */
    internal var runner: (String) -> ShellResult = { cmd ->
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        // Run in a subshell: the scripts end with `exit N`, and an exit in the shared shell would kill it
        // before libsu prints its end marker (the result code is then lost and the shell has to restart).
        val r = Shell.cmd(subshell(cmd)).to(out, err).exec()
        ShellResult(r.code, out, err)
    }

    private fun subshell(cmd: String) = "(\n$cmd\n)"

    /**
     * Runs a long command (checksum, creating a big image) in its own root shell,
     * so the main shell stays free for the live status. [jobFile] lets [cancel] stop it.
     * [cmd] must be ONE command: it is exec'd (so Cancel kills the command itself). Pass a script as
     * `sh -c '<script>'`, otherwise only its first command runs.
     */
    suspend fun runLong(cmd: String, jobFile: String): ShellResult = withContext(Dispatchers.IO) {
        val wrapped = "sh -c ${q("echo \$\$ > ${q(jobFile)}; exec $cmd")}; rc=\$?; rm -f ${q(jobFile)}; exit \$rc"
        // A job file of a job that never ended (phone restarted, root shell killed) holds a pid another process may
        // have by now: it goes before this job counts as running (fork).
        runner("rm -f ${q(jobFile)}")
        longJobs.incrementAndGet()
        try { longRunner(subshell(wrapped)) } finally { longJobs.decrementAndGet() }
    }

    /** [runLong] jobs of this process running now (fork): [cancel] kills nothing while there is none. */
    private val longJobs = java.util.concurrent.atomic.AtomicInteger(0)

    /** The call behind [runLong]: its own libsu root shell by default, a real sh in the JVM tests (fork). */
    internal var longRunner: (String) -> ShellResult = { script ->
        val shell = Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).build()
        try {
            val out = ArrayList<String>()
            val err = ArrayList<String>()
            val r = shell.newJob().add(script).to(out, err).exec()
            ShellResult(r.code, out, err)
        } finally {
            runCatching { shell.close() }
        }
    }

    @Volatile private var second: Shell? = null

    /** Like [run], but on a second shell: for short commands that may have to wait, so the live status goes on. */
    suspend fun runOwn(cmd: String): ShellResult = withContext(Dispatchers.IO) {
        val shell = second?.takeIf { it.isAlive }
            ?: Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).build().also { second = it }
        val out = ArrayList<String>()
        val err = ArrayList<String>()
        val r = shell.newJob().add(subshell(cmd)).to(out, err).exec()
        ShellResult(r.code, out, err)
    }

    /** Runs [script] in its own root shell and process and gives every line it prints to [onLine] at once. */
    suspend fun stream(script: String, onLine: (String) -> Unit): Int = withContext(Dispatchers.IO) {
        val shell = Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).build()
        try {
            val out = object : CallbackList<String>(Executor { it.run() }) {
                override fun onAddElement(e: String?) { e?.let(onLine) }
            }
            // Its own input: it must not read the commands of the shell it was started from.
            shell.newJob().add("sh -c ${q(script)} < /dev/null").to(out, ArrayList<String>()).exec().code
        } finally {
            runCatching { shell.close() }
        }
    }

    /** Stops a job started with [runLong]. Without one running, a left-over job file names no job of ours. */
    suspend fun cancel(jobFile: String) {
        if (longJobs.get() == 0) return
        run("[ -f ${q(jobFile)} ] && kill \$(cat ${q(jobFile)}) 2>/dev/null; rm -f ${q(jobFile)}")
    }
}
