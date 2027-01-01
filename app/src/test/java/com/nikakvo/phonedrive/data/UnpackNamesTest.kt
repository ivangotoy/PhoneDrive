package com.nikakvo.phonedrive.data

import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Invisible and right-to-left characters in the names of a ZIP's files (fork): none reaches the Unpack dialog or the
 * name of the new image, every other character stays, and the file is still found by its real name.
 */
class UnpackNamesTest {
    private val rootRunner = RootShell.runner
    @After fun restore() { RootShell.runner = rootRunner }

    /** Default_Ignorable_Code_Point, whole, as DerivedCoreProperties.txt of unicode.org lists it. */
    private val ignorable = listOf(0xAD..0xAD, 0x34F..0x34F, 0x61C..0x61C, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180F,
        0x200B..0x200F, 0x202A..0x202E, 0x2060..0x206F, 0x3164..0x3164, 0xFE00..0xFE0F, 0xFEFF..0xFEFF, 0xFFA0..0xFFA0,
        0xFFF0..0xFFF8, 0x1BCA0..0x1BCA3, 0x1D173..0x1D17A, 0xE0000..0xE0FFF)

    /** That, Unicode category Cf and the line and paragraph separators, also outside the first 65536 code points. */
    private fun hides(cp: Int) = Character.getType(cp) == Character.FORMAT.toInt() || cp == 0x2028 || cp == 0x2029 ||
        ignorable.any { cp in it }
    private fun hidden(s: String) = s.codePoints().anyMatch(::hides)
    private fun esc(s: String) = s.codePoints().toArray().joinToString("") { if (it in 0x20..0x7E) it.toChar().toString() else "<%X>".format(it) }
    private fun str(cp: Int) = String(Character.toChars(cp))

    private fun out(entry: String, taken: List<String> = emptyList()) = PackedFiles.outName("x.zip", Packed.ZIP, entry, taken)
    private fun label(entry: String) = ZipChoice.label(ZipItem(entry, 1, 1, 0, false))

    private val allHidden = (0..Character.MAX_CODE_POINT).filter(::hides)

    @Test fun noHiddenCharacterReachesTheDialogOrTheNewName() {
        // the list is the real one: soft hyphen, zero width space, override, isolate, BOM, language tag, tag letter
        assertTrue(allHidden.containsAll(listOf(0xAD, 0x200B, 0x202E, 0x2028, 0x2029, 0x2066, 0xFEFF, 0xE0001, 0xE0061)))
        val name = allHidden.filter { hidden(out("dir/ka${str(it)}li.iso")) }
        val shown = allHidden.filter { hidden(label("dir/ka${str(it)}li.iso")) }
        assertEquals("in the new name", "", name.joinToString(" ") { "%X".format(it) })
        assertEquals("in the dialog", "", shown.joinToString(" ") { "%X".format(it) })
        // replaced, not left out; a variation selector behind an emoji too
        val other = ignorable.flatten().filter { out("ka${str(it)}li.iso") != "ka_li.iso" || label("ka${str(it)}li.iso") != "ka_li.iso" }
        assertEquals("not as _", "", other.joinToString(" ") { "%X".format(it) })
        assertEquals("\u2764_.img", out("dir/\u2764\uFE0F.img"))
        assertEquals("dir/\u2764_.img", label("dir/\u2764\uFE0F.img"))
    }

    /** Taken names are compared with the cleaned name: the new image never gets the name of one that is there. */
    @Test fun aCleanedNameThatIsTakenIsNumbered() {
        for (evil in listOf("kali\u200B.iso", "\u202Ekali.iso", "ka${str(0xE0061)}li.iso", "kali\u2028.iso")) {
            val clean = out(evil)
            assertFalse(esc(clean), hidden(clean))
            assertTrue(esc(clean), clean.endsWith(".iso"))
            val two = clean.removeSuffix(".iso") + " (2).iso"
            assertEquals(esc(evil), two, out(evil, listOf(clean.uppercase())))
            assertEquals(esc(evil), clean.removeSuffix(".iso") + " (3).iso", out(evil, listOf(clean, two)))
        }
    }

    /** A hidden character before the dot: without it the name starts with a dot, and the image list hides such files. */
    @Test fun aHiddenCharacterBeforeADotGivesAShownName() {
        for (h in listOf("\u200B", "\u202E", "\uFEFF", "\u2029", str(0xE0001)))
            for (evil in listOf("$h.disk.img", ".$h.disk.img", "dir/$h..$h.disk.img", h, "$h$h", "$h.", ".$h", "$h..", " $h")) {
                val o = out(evil)
                assertFalse("${esc(evil)} -> ${esc(o)}", hidden(o) || o.startsWith(".") || o.substringBeforeLast('.').isBlank())
            }
    }

    /** Letters, digits, combining marks, spaces and symbols of every script stay, also outside the first 65536. */
    @Test fun everyOtherCharacterStays() {
        val spaces = setOf(Character.SPACE_SEPARATOR.toInt())
        val marks = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK).map { it.toInt() }
        val symbols = setOf(Character.OTHER_SYMBOL, Character.MODIFIER_SYMBOL, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL).map { it.toInt() }
        val changed = (0x20..Character.MAX_CODE_POINT).filter { cp ->
            val t = Character.getType(cp)
            if (hides(cp)) return@filter false
            if (!Character.isLetterOrDigit(cp) && t !in spaces && t !in marks && t !in symbols) return@filter false
            val n = "a${str(cp)}b.img"
            out("dir/$n") != n || label("dir/$n") != "dir/$n"
        }
        assertEquals("", changed.joinToString(" ") { "%X".format(it) })
        for (n in listOf("Образ 24.04.img", "صورة.iso", "תמונה.iso", "e\u0301te\u0301.img", "डिस्क.img", "a\u00A0b\u3000c.img",
            "\uD83D\uDE00 \uD83C\uDDE7\uD83C\uDDEC.img", "\uD840\uDC00.img")) {
            assertEquals(n, out("dir/$n"))
            assertEquals("dir/$n", label("dir/$n"))
        }
    }

    /** A ZIP of ([name], that many bytes), planned by [Unpack.plan]: root reads come from its bytes. */
    private fun plan(vararg entries: Pair<String, Int>, entry: String? = null, flags: Int? = null, method: Int? = null): Result<UnpackPlan> {
        val o = ByteArrayOutputStream()
        ZipOutputStream(o).use { z -> for ((name, n) in entries) { z.putNextEntry(ZipEntry(name)); z.write(ByteArray(n)); z.closeEntry() } }
        val b = o.toByteArray()
        for (i in 0..b.size - 46) if (b[i] == 0x50.toByte() && b[i + 1] == 0x4b.toByte() && b[i + 2] == 1.toByte() && b[i + 3] == 2.toByte()) {
            flags?.let { b[i + 8] = it.toByte() }
            method?.let { b[i + 10] = it.toByte() }
        }
        val xxd = Regex("""xxd -p -s (\d+) -l (\d+) .*""")
        RootShell.runner = { cmd ->
            val m = xxd.matchEntire(cmd)
            if (m == null) ShellResult(0, listOf("1000000 4096"), emptyList()) else {
                val from = m.groupValues[1].toInt()
                val to = minOf(from + m.groupValues[2].toInt(), b.size)
                ShellResult(0, listOf(b.copyOfRange(from, to).joinToString("") { "%02x".format(it) }), emptyList())
            }
        }
        val img = ImageFile("/data/media/0/iso/x.zip", "x.zip", b.size.toLong(), 0)
        return runBlocking { Unpack.plan(img, Packed.ZIP, emptyList(), "/sdcard/iso", entry) }
    }

    /** The dialog also shows why a file is refused, with its name. */
    @Test fun aRefusalShowsNoHiddenCharacter() {
        for (r in listOf(plan("ka\u202Eli.iso" to 10, flags = 1), plan("ka\u202Eli.iso" to 10, method = 14))) {
            val text = r.exceptionOrNull()?.message.orEmpty()
            assertTrue(text, text.endsWith("Unpack it on the PC."))
            assertFalse(esc(text), hidden(text))
        }
    }

    /** Only the shown text is cleaned: two files that look the same are both listed, and each is taken by its real name. */
    @Test fun thePlanKeepsTheRealNameInTheZip() {
        val evil = "kali\u200B.iso"
        val all = arrayOf("kali.iso" to 30, evil to 20)
        for ((name, size) in all) {
            val p = plan(*all, entry = name).getOrThrow()
            assertEquals(name, p.zipEntry?.name)
            assertEquals(size.toLong(), p.size)
            assertEquals(all.map { it.first }, p.zipFiles.map { it.name })
        }
    }

    /** The only file of a ZIP has its own line in the dialog (read from the source: no Compose in the JVM tests). */
    @Test fun theDialogShowsNoRawNameOfAZipFile() {
        val src = File("src/main/java/com/nikakvo/phonedrive/ui").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        val shown = Regex("""File in the ZIP: \$(\{[^}]*\}|\w+)""").findAll(src).map { it.groupValues[1] }.toList()
        assertTrue("no 'File in the ZIP' line found", shown.isNotEmpty())
        assertEquals(emptyList<String>(), shown.filter { Regex("""\{[\w.?!]*\.(name|baseName)\}""").matches(it) })
    }
}
