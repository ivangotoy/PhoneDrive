package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UnpackScriptTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Runs the finish script with sh in [cwd] for [outName] (a ZIP entry base name: no '/'). */
    private fun finish(cwd: File, outName: String, targetExists: Boolean): Pair<Int, String> {
        val dir = File(cwd, "images").apply { mkdirs() }
        val part = File(dir, ".phonedrive-unpack-$outName.part").apply { writeText("data") }
        val target = File(dir, outName)
        if (targetExists) target.writeText("old")
        val p = ProcessBuilder("sh", "-c", UnpackScript.finish(part.path, target.path, dir.path, outName))
            .directory(cwd).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        return p.waitFor() to out
    }

    @Test fun hostileNamesRunNoCommand() {
        for ((name, exists) in listOf(
            "x\"; }; touch injected; { echo \".img" to false,
            "x\"; }; touch injected; { echo \".img" to true,
            "y\$(touch injected).img" to true,
            "z`touch injected`.img" to true,
            "w'; touch injected; echo '.img" to true,
        )) {
            val cwd = tmp.newFolder()
            val (code, out) = finish(cwd, name, exists)
            assertFalse("command from <$name> ran", File(cwd, "injected").exists())
            if (exists) {
                assertEquals("<$name>", 17, code)
                assertEquals("$name already exists.", out.trim())
            } else {
                assertEquals("<$name>: $out", 0, code)
                assertTrue(File(cwd, "images/$name").isFile)
            }
        }
    }

    @Test fun plainNameIsRenamed() {
        val cwd = tmp.newFolder()
        val (code, _) = finish(cwd, "ubuntu 24.04.img", false)
        assertEquals(0, code)
        assertEquals("data", File(cwd, "images/ubuntu 24.04.img").readText())
        assertFalse(File(cwd, "images/.phonedrive-unpack-ubuntu 24.04.img.part").exists())
    }

    @Test fun clearPartsRemovesEveryUnpackTempFileAndNothingElse() {
        val dir = File(tmp.newFolder(), "my 'images'").apply { mkdirs() }
        val parts = listOf(".phonedrive-unpack-a.img.part", ".phonedrive-unpack-killed (2).iso.part", ".phonedrive-unpack-b\nc.img.part")
        val kept = listOf("a.img", ".phonedrive-unpack-a.img", "phonedrive-unpack-x.part", ".hidden.part", "x.part")
        for (n in parts + kept) File(dir, n).writeText("data")
        File(dir, ".phonedrive-unpack-sub.part").mkdir()
        val p = ProcessBuilder("sh", "-c", UnpackScript.clearParts(dir.path)).redirectErrorStream(true).start()
        p.inputStream.readBytes()
        p.waitFor()
        for (n in parts) assertFalse("<$n> left", File(dir, n).exists())
        for (n in kept) assertTrue("<$n> removed", File(dir, n).isFile)
        assertTrue(File(dir, ".phonedrive-unpack-sub.part").isDirectory)
        // a folder without leftovers: nothing to remove, no error
        val empty = tmp.newFolder()
        val q = ProcessBuilder("sh", "-c", UnpackScript.clearParts(empty.path)).redirectErrorStream(true).start()
        assertEquals("", q.inputStream.readBytes().toString(Charsets.UTF_8))
        assertEquals(0, q.waitFor())
    }

    @Test fun controlCharactersLeaveUnpackNames() {
        assertEquals("a_1|2|init.img", PackedFiles.outName("x.zip", Packed.ZIP, "dir/a\n1|2|init.img", emptyList()))
        assertEquals("b_c.iso", PackedFiles.outName("b\tc.iso.gz", Packed.GZIP, null, emptyList()))
        assertEquals("ubuntu 24.04.img", PackedFiles.outName("ubuntu 24.04.img.xz", Packed.XZ, null, emptyList()))
    }
}
