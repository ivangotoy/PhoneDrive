package com.nikakvo.phonedrive.usb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BootKeysTest {
    @Test fun reportsAreEightBytesWithTheUsageCode() {
        assertArrayEquals(byteArrayOf(0, 0, 0x45, 0, 0, 0, 0, 0), Key.F12.report())
        assertArrayEquals(byteArrayOf(5, 0, 0x4C, 0, 0, 0, 0, 0), Key.CTRL_ALT_DEL.report())
        // The descriptor allows usages up to 0x65 only.
        Key.entries.forEach { assertTrue(it.name, it.report().size == 8 && it.usage in 4..0x65) }
        assertEquals(Key.entries.size, Key.entries.map { it.file }.toSet().size)
    }

    @Test fun functionKeysAreInOrder() {
        val f = (1..12).map { Key.valueOf("F$it") }
        assertEquals((0x3A..0x45).toList(), f.map { it.usage })
        assertEquals((1..12).map { "F$it" }, f.map { it.label })
    }

    @Test fun descriptorIsTheStandardBootKeyboard() {
        assertEquals(63, KeyScripts.DESCRIPTOR.size)
        assertEquals(
            "05010906a101050719e029e71500250175019508810295017508810395057501050819012905910295017503910395067508" +
                "150025650507190029658100c0",
            KeyScripts.DESCRIPTOR.joinToString("") { "%02x".format(it) },
        )
    }

    @Test fun planLabels() {
        assertEquals("F12", Brand.ACER.bootMenu.label)
        assertEquals("Esc, then F9", Brand.HP.plan(BootTarget.BOOT_MENU).label)
        assertEquals("Esc, then F10", Brand.HP.plan(BootTarget.BIOS).label)
        assertEquals("hold Esc", Brand.ASUS_LAPTOP.bootMenu.label)
    }

    @Test fun sentences() {
        assertEquals("presses F12", Brand.ACER.bootMenu.will)
        assertEquals("presses Esc, then F9", Brand.HP.bootMenu.will)
        assertEquals("holds Esc down", Brand.ASUS_LAPTOP.bootMenu.will)
        assertEquals("Pressing F9", Brand.HP.bootMenu.doing(1))
        assertEquals("Holding Esc down", Brand.ASUS_LAPTOP.bootMenu.doing(0))
    }

    @Test fun quietPort() {
        fun st(state: String, power: String, udc: String = "x") = UsbState(supported = true, udc = udc, udcState = state, power = power)
        val q = QuietPort()
        q.update(st("not attached", "0"), 0); assertEquals(false, q.noPc(9000))
        q.update(st("not attached", "1"), 10000); q.update(st("not attached", "1"), 12000)
        assertEquals(false, q.noPc(12999)); assertEquals(true, q.noPc(13000))
        q.update(st("configured", "1"), 14000); assertEquals(false, q.noPc(20000))
        q.update(st("not attached", "1", udc = ""), 21000); assertEquals(false, q.noPc(30000))
    }

    @Test fun shortBrandNames() {
        assertEquals("Lenovo IdeaPad", Brand.LENOVO_IDEAPAD.short)
        assertEquals("Gigabyte", Brand.GIGABYTE.short)
        assertEquals("MSI", Brand.MSI.short)
        assertEquals(Brand.entries.size, Brand.entries.map { it.short }.toSet().size)
    }

    @Test fun logTellsARestartedAppWhatHappened() {
        val head = KeyLog.head("17-1", BootTarget.BIOS, Brand.HP)
        val run = KeyLog("17-1", BootTarget.BIOS, Brand.HP.bios, 4711, null)
        assertEquals(run, KeyLog.of(listOf(head, "pid=4711", "phase=restart", "phase=start", "phase=send:0")))
        assertEquals(run.copy(end = KeyPhase.DONE), KeyLog.of(listOf(head, "pid=4711", "phase=send:0", "phase=send:1", "end=done")))
        assertEquals(run.copy(end = KeyPhase.TIMEOUT), KeyLog.of(listOf(head, "pid=4711", "phase=start", "end=timeout")))
        assertEquals(null, KeyLog.of(listOf(head, "pid=4711", "end=stopped"))?.end)
        assertEquals(null, KeyLog.of(listOf(head))?.pid)
        listOf(emptyList(), listOf(""), listOf("pid=1"), listOf("run= BIOS HP"), listOf("run=1 BIOS null"), listOf("run=1"))
            .forEach { assertEquals(null, KeyLog.of(it)) }
    }

    @Test fun storedBrand() {
        assertEquals(Brand.DELL, Brand.of("DELL"))
        assertEquals(null, Brand.of(""))
        assertEquals(null, Brand.of("GONE"))
    }
}
