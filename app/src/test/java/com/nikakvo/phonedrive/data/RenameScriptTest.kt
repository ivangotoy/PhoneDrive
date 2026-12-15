package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/**
 * [Images.rename] on a real sh (fork, [RenameScript]). A case-only change must end with exactly the new name, also
 * where the folder ignores case (run this class with java.io.tmpdir on a casefolded folder to see that case).
 */
class RenameScriptTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rootRunner = RootShell.runner
    private lateinit var dir: File

    @Before fun realShell() {
        dir = tmp.newFolder("iso")
        RootShell.runner = { cmd ->
            val p = ProcessBuilder("sh", "-c", cmd).start()
            val out = p.inputStream.bufferedReader().readLines()
            val err = p.errorStream.bufferedReader().readLines()
            ShellResult(p.waitFor(), out, err)
        }
    }

    @After fun restore() { RootShell.runner = rootRunner }

    private fun file(name: String, text: String) = File(dir, name).also { it.writeText(text) }
    private fun names() = dir.list()!!.sorted()
    private fun rename(from: String, to: String) = runBlocking { Images.rename(File(dir, from).path, to) }

    @Test fun plainRename() {
        file("a.iso", "a")
        assertEquals(File(dir, "b.iso").path, rename("a.iso", "b.iso").getOrThrow())
        assertEquals(listOf("b.iso"), names())
        assertEquals("a", File(dir, "b.iso").readText())
    }

    @Test fun onlyTheCaseChanges() {
        file("kali.iso", "kali")
        assertEquals(File(dir, "Kali.iso").path, rename("kali.iso", "Kali.iso").getOrThrow())
        assertEquals(listOf("Kali.iso"), names())
        assertEquals("kali", File(dir, "Kali.iso").readText())
    }

    @Test fun anotherFileWithTheNameIsRefused() {
        file("a.iso", "a")
        file("b.iso", "b")
        assertEquals(RenameScript.EXISTS, rename("a.iso", "b.iso").exceptionOrNull()?.message)
        assertEquals(listOf("a.iso", "b.iso"), names())
        assertEquals("b", File(dir, "b.iso").readText())
    }

    /** A second hard link is the same file but another entry: refused, and both names stay. */
    @Test fun aSecondHardLinkIsRefusedAndKept() {
        val a = file("a.iso", "a")
        Files.createLink(File(dir, "b.iso").toPath(), a.toPath())
        assertEquals(RenameScript.EXISTS, rename("a.iso", "b.iso").exceptionOrNull()?.message)
        assertEquals(listOf("a.iso", "b.iso"), names())
    }

    /** A file with the step name is never overwritten: the rename is refused with its name, nothing moves. */
    @Test fun aFileWithTheStepNameIsInTheWay() {
        val a = file("a.iso", "a")
        Files.createLink(File(dir, "b.iso").toPath(), a.toPath())
        file("b.iso.phonedrive-rename", "keep")
        assertEquals(
            "b.iso.phonedrive-rename is in the way: rename or delete it first.",
            rename("a.iso", "b.iso").exceptionOrNull()?.message,
        )
        assertEquals(listOf("a.iso", "b.iso", "b.iso.phonedrive-rename"), names())
        assertEquals("keep", File(dir, "b.iso.phonedrive-rename").readText())
    }

    @Test fun theStepNameIsVisibleAndNextToTheTarget() {
        assertEquals("/data/media/0/iso/Kali.iso.phonedrive-rename", RenameScript.step("/data/media/0/iso/Kali.iso"))
        assertTrue(RenameScript.of("/x/kali.iso", "/x/Kali.iso").contains("'/x/Kali.iso.phonedrive-rename'"))
    }
}
