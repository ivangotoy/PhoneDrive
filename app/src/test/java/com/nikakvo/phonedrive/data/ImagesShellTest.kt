package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** [Images.list], [Images.freeSpace] and [Images.subDirs] on canned root shell output, and on a real sh. */
class ImagesShellTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootRunner = RootShell.runner
    @After fun restore() { RootShell.runner = rootRunner }

    private var script = ""

    private fun shell(code: Int, vararg out: String, err: List<String> = emptyList()) {
        RootShell.runner = { cmd -> script = cmd; ShellResult(code, out.toList(), err) }
    }

    @Test fun listParsesStatLinesAndSortsByName() {
        shell(
            0,
            "1048576|1700000000|/data/media/0/iso/b.img",
            "2048|1700000001|/data/media/0/iso/C|b.iso",
            "not a stat line",
            "x|1|/data/media/0/iso/c.img",
            "10||/data/media/0/iso/d.img",
        )
        val list = runBlocking { Images.list("/sdcard/iso") }.getOrThrow()
        assertEquals(
            listOf(
                ImageFile("/data/media/0/iso/b.img", "b.img", 1048576, 1700000000),
                ImageFile("/data/media/0/iso/C|b.iso", "C|b.iso", 2048, 1700000001),
                ImageFile("/data/media/0/iso/d.img", "d.img", 10, 0),
            ),
            list,
        )
        assertTrue(script.startsWith("D='/data/media/0/iso'\n"))
    }

    @Test fun listFailures() {
        shell(2)
        assertEquals(
            "The images folder does not exist: /sdcard/iso",
            runBlocking { Images.list("/sdcard/iso") }.exceptionOrNull()?.message,
        )
        shell(1, err = listOf("stat: Permission denied"))
        assertEquals("stat: Permission denied", runBlocking { Images.list("/sdcard/iso") }.exceptionOrNull()?.message)
        shell(1)
        assertEquals("Could not read the images folder.", runBlocking { Images.list("/sdcard/iso") }.exceptionOrNull()?.message)
    }

    @Test fun freeSpaceIsAvailableBlocksTimesBlockSize() {
        shell(0, " 12345  4096 ")
        assertEquals(12345L * 4096, runBlocking { Images.freeSpace("/sdcard/iso") })
        assertEquals("stat -f -c '%a %S' '/data/media/0/iso'", script)
        for (out in listOf(arrayOf<String>(), arrayOf("abc 4096"), arrayOf("12345"))) {
            shell(1, *out)
            assertNull(out.joinToString(), runBlocking { Images.freeSpace("/sdcard/iso") })
        }
    }

    /** Runs the root commands with sh here; output split into lines as libsu does it (BufferedReader.readLine). */
    private fun realShell() {
        RootShell.runner = { cmd ->
            val p = ProcessBuilder("sh", "-c", cmd).start()
            val out = p.inputStream.bufferedReader().readLines()
            val err = p.errorStream.bufferedReader().readLines()
            ShellResult(p.waitFor(), out, err)
        }
    }

    @Test fun namesWithALineBreakForgeNoRows() {
        realShell()
        val d = tmp.newFolder("images")
        File(d, "real.img").writeText("1234")
        // without the skip each of these would also give a row "init" (relative path, 4096 bytes)
        File(d, "evil\n4096|0|init").writeText("x")
        File(d, "evil\r4096|0|init").writeText("x")
        File(d, "sub").mkdir()
        File(d, "phantom\nother").mkdir()
        File(d, "phantom\rother").mkdir()
        val list = runBlocking { Images.list(d.path) }.getOrThrow()
        assertEquals(listOf("${d.path}/real.img" to 4L), list.map { it.rootPath to it.size })
        assertEquals(listOf("sub"), runBlocking { Images.subDirs(d.path) })
        assertEquals(
            "The images folder does not exist: ${d.path}/none",
            runBlocking { Images.list("${d.path}/none") }.exceptionOrNull()?.message,
        )
    }

    /** echo would drop "-n" (every sh), and dash and Android's mksh would turn a backslash sequence into other names. */
    @Test fun folderNamesAreListedExactly() {
        realShell()
        val d = tmp.newFolder("top")
        val names = listOf("-n", "-e", "a\\nb", "back\\slash", "c\\c", "plain")
        names.forEach { File(d, it).mkdir() }
        assertEquals(names.sortedBy { it.lowercase() }, runBlocking { Images.subDirs(d.path) })
    }

    @Test fun subDirsSkipsHiddenAndBlankAndSortsByName() {
        shell(0, "zeta", ".hidden", "", "Beta", "alpha")
        assertEquals(listOf("alpha", "Beta", "zeta"), runBlocking { Images.subDirs("/sdcard") })
        assertTrue(script.startsWith("for f in '/data/media/0'/*;"))
    }

    @Test fun gptPartitionIsNamedLikeTheDrive() {
        fun name(label: String): String {
            val bytes = 64L * 1024 * 1024
            val head = Images.tableChunks(
                FsLayout.Table.GPT, bytes, FsLayout.partitionSectors(bytes, FsLayout.Table.GPT), 0x07, label,
            ).first().bytes
            // First entry in sector 2, the name at byte 56, 36 UTF-16 characters.
            return String(head, 1024 + 56, 72, Charsets.UTF_16LE).trimEnd('\u0000')
        }
        assertEquals("ПРОГРАМИ", name("ПРОГРАМИ"))
        assertEquals("Basic data partition", name(""))
    }
}
