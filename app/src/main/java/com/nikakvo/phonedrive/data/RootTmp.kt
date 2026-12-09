package com.nikakvo.phonedrive.data

/**
 * Files root writes and reads back during a job (fork): the pid file of a long job and the scratch file system of
 * Create. They live in the app's own cache folder, set from the Application. /data/local/tmp is writable by the adb
 * shell user (0771 shell shell): there it could swap them for symlinks or edit the pid, and root would then write,
 * read or kill what it chose.
 */
internal object RootTmp {
    /** The app's cache folder (Context.cacheDir); "" until the Application sets it. */
    @Volatile var dir: String = ""

    private fun base(): String = dir.ifEmpty { error("RootTmp.dir is not set") }

    val job: String get() = "${base()}/phonedrive.job"
    val fs: String get() = "${base()}/phonedrive-fs.tmp"
}
