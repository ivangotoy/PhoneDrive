package com.nikakvo.phonedrive.usb

import com.nikakvo.phonedrive.service.wantsAwake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** With the cable out PhoneDrive lets the phone sleep: no wake lock ([UsbState.cabled]) and few readings ([pollMs]). */
class CableOutTest {
    private fun st(state: String, power: String, udc: String = "a600000.dwc3", file: String = "/data/media/0/iso/x.img") =
        UsbState(supported = true, luns = listOf(Lun(0, file)), udc = udc, udcState = state, linked = true, power = power)

    private val out = st("not attached", "0")

    @Test fun cableOutLetsThePhoneSleep() {
        assertEquals(Link.NO_CABLE, out.link)
        assertFalse(out.cabled)
        assertFalse(st("", "0", udc = "").cabled)
    }

    @Test fun everyOtherLinkKeepsItAwake() {
        val states = listOf(
            st("configured", "1"), st("configured", ""), st("suspended", "1"), st("addressed", "1"), st("not attached", "1"),
            st("", "1", udc = ""), st("not attached", "1").copy(powerOnlySettled = true), st("configured", "1").copy(unstable = true),
        )
        assertEquals(Link.entries.toSet() - Link.NO_CABLE, states.map { it.link }.toSet())
        states.forEach { assertTrue("${it.link}", it.cabled) }
    }

    @Test fun nothingHostedKeepsNothingAwake() = assertFalse(st("configured", "1", file = "").cabled)

    @Test fun aWaitingBootKeyKeepsItAwakeWithTheCableOut() {
        // A PC that is off often gives no USB power: the phone must still see it start.
        assertTrue(wantsAwake(out, bootKey = true, keepAwake = false))
        assertFalse(wantsAwake(out, bootKey = false, keepAwake = true))
        assertTrue(wantsAwake(st("configured", "1"), bootKey = false, keepAwake = true))
        assertFalse(wantsAwake(st("configured", "1"), bootKey = false, keepAwake = false))
        assertFalse(wantsAwake(st("configured", "1", file = ""), bootKey = true, keepAwake = true))
        assertFalse(wantsAwake(null, bootKey = true, keepAwake = true))
    }

    @Test fun readingsAreRareOnlyWithTheCableOutAndNoScreen() {
        assertEquals(30000L, pollMs(onScreen = false, out))
        assertEquals(1000L, pollMs(onScreen = true, out))
        assertEquals(3000L, pollMs(onScreen = false, st("configured", "1")))
        assertEquals(3000L, pollMs(onScreen = false, st("not attached", "1")))
        assertEquals(3000L, pollMs(onScreen = false, null))
    }
}
