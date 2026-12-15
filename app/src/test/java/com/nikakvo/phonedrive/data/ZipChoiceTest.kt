package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The files of a ZIP the Unpack dialog offers and the one Unpack takes ([ZipChoice], fork). */
class ZipChoiceTest {
    private fun item(name: String, size: Long) = ZipItem(name, size, size / 2, 8, false)

    private val readme = item("readme.txt", 50_000)
    private val disk = item("win/disk.img", 9_000)
    private val drivers = item("drivers/drivers.IMG", 3_000)
    private val folder = item("win/", 0)
    private val iso = item("x.iso", 9_000)
    private val notes = item("notes.txt", 50_000)

    @Test fun imageFilesFirstEachLargestFirstFoldersLeftOut() {
        assertEquals(listOf(disk, drivers, readme), ZipChoice.files(listOf(readme, folder, drivers, disk)))
        // equal sizes keep the ZIP's order
        assertEquals(listOf(disk, iso, drivers, readme, notes), ZipChoice.files(listOf(readme, disk, notes, drivers, iso)))
        assertEquals(emptyList<ZipItem>(), ZipChoice.files(listOf(folder)))
    }

    /** No choice made: exactly the file Unpack took before (PackedFiles.chooseEntry), and first in the list. */
    @Test fun theDefaultIsTheFormerPickAndHeadsTheList() {
        for (items in listOf(
            listOf(readme, folder, drivers, disk), listOf(readme, disk, notes, drivers, iso), listOf(iso, disk),
            listOf(readme, notes), listOf(notes, readme), listOf(folder, drivers), listOf(readme),
        )) {
            val before = PackedFiles.chooseEntry(items)
            assertEquals(items.toString(), before, ZipChoice.pick(items, null))
            assertEquals(items.toString(), before, ZipChoice.files(items).first())
        }
        assertNull(ZipChoice.pick(listOf(folder), null))
    }

    @Test fun theChosenFileIsTaken() {
        val items = listOf(readme, folder, drivers, disk)
        assertEquals(drivers, ZipChoice.pick(items, "drivers/drivers.IMG"))
        assertEquals(readme, ZipChoice.pick(items, "readme.txt"))
    }

    @Test fun aNameNotInTheZipOrAFolderGivesTheDefault() {
        val items = listOf(readme, folder, drivers, disk)
        assertEquals(disk, ZipChoice.pick(items, "other.img"))
        assertEquals(disk, ZipChoice.pick(items, "win/"))
        assertEquals(disk, ZipChoice.pick(items, "drivers/drivers.img"))
    }

    /**
     * A name the ZIP lists twice: Unpack's run finds the first entry with that name, so the list shows that one only
     * and it is the one taken, chosen or not, even when the later entry is larger.
     */
    @Test fun aNameListedTwiceIsItsFirstEntryOnly() {
        val first = item("a.img", 1_000)
        val later = item("a.img", 5_000)
        val items = listOf(first, readme, later)
        assertEquals(listOf(first, readme), ZipChoice.files(items))
        assertEquals(first, ZipChoice.pick(items, null))
        for (row in ZipChoice.files(items)) assertEquals(row.name, row, ZipChoice.pick(items, row.name))
    }

    @Test fun labelsShowControlCharactersAsInTheUnpackedName() {
        assertEquals("dir/a_1|2|init.img", ZipChoice.label(item("dir/a\n1|2|init.img", 1)))
        assertEquals("b_c.iso", ZipChoice.label(item("b\rc.iso", 1)))
    }
}
