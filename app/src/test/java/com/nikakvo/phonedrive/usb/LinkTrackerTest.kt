package com.nikakvo.phonedrive.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Link timelines measured on the phone (fix3/fix4 test rounds), replayed through LinkTracker. */
class LinkTrackerTest {
    private val udc = "a600000.dwc3"
    private fun st(state: String, power: String, bound: Boolean = true, speed: String = "high-speed") = UsbState(
        supported = true, luns = listOf(Lun(0, "/data/media/0/iso/x.img", readOnly = true)), udc = if (bound) udc else "",
        udcState = state, speed = speed, maxSpeed = if (bound) "super-speed-plus" else "", linked = true, power = power,
    )

    @Test fun connected() {
        assertEquals(Link.CONNECTED, LinkTracker().settle(st("configured", "1"), 0).link)
    }

    @Test fun cableOutWithHalRebind() {
        // fix4 step 5: UDC empty with online=1 for 0.6 s, then online=0, then the HAL re-binds the UDC.
        val t = LinkTracker()
        t.settle(st("configured", "1"), 0)
        assertEquals(Link.CONNECTED, t.settle(st("not attached", "1", bound = false), 1000).link)   // G3 grace
        assertEquals(Link.NO_CABLE, t.settle(st("not attached", "0", bound = false), 2000).link)
        assertEquals(Link.NO_CABLE, t.settle(st("not attached", "0"), 3000).link)
        assertEquals(Link.NO_CABLE, t.settle(st("not attached", "0"), 60000).link)
    }

    @Test fun chargerBecomesPowerOnlyAfter3s() {
        val t = LinkTracker()
        assertEquals(Link.WAITING, t.settle(st("not attached", "1", speed = "UNKNOWN"), 0).link)
        assertEquals(Link.WAITING, t.settle(st("not attached", "1", speed = "UNKNOWN"), 2000).link)
        assertEquals(Link.POWER_ONLY, t.settle(st("not attached", "1", speed = "UNKNOWN"), 3000).link)
    }

    @Test fun plugInToPcNeverShowsPowerOnly() {
        val t = LinkTracker()
        t.settle(st("not attached", "0", speed = "UNKNOWN"), 0)
        assertEquals(Link.WAITING, t.settle(st("not attached", "1", speed = "UNKNOWN"), 1000).link)
        assertEquals(Link.WAITING, t.settle(st("addressed", "1"), 2000).link)
        assertEquals(Link.CONNECTED, t.settle(st("configured", "1"), 2500).link)
    }

    @Test fun staleSpeedIsNotADataLink() {
        val s = LinkTracker().settle(st("not attached", "1", speed = "high-speed"), 0)
        assertEquals(false, s.dataLink)
        assertEquals(Link.WAITING, s.link)
    }

    @Test fun shortGapAfterConnectedIsHeldThenShown() {
        // fix4 step 7: soft disconnect, UDC empty ~1.5 s with the cable in.
        val t = LinkTracker()
        t.settle(st("configured", "1"), 0)
        assertEquals(Link.CONNECTED, t.settle(st("", "1", bound = false), 500).link)
        assertEquals(Link.RECONNECTING, t.settle(st("", "1", bound = false), 1700).link)
        assertEquals(Link.CONNECTED, t.settle(st("configured", "1"), 2500).link)
    }

    /** fix5 step 5: during the short-gap grace every field agrees (Status, Speed, Visible, notification). */
    @Test fun graceKeepsTheWholeConnectedReading() {
        val t = LinkTracker()
        t.settle(st("configured", "1"), 0)
        val unbound = t.settle(st("", "1", bound = false, speed = "UNKNOWN"), 300)
        assertEquals(Link.CONNECTED, unbound.link)
        assertTrue(unbound.exposed)
        assertTrue(unbound.pcReady)
        assertEquals("high-speed", unbound.speed)
        assertEquals("super-speed-plus", unbound.maxSpeed)   // fix6 N5: the USB 3 hint must not blink
        val bound = t.settle(st("not attached", "1", speed = "UNKNOWN"), 900)
        assertEquals(Link.CONNECTED, bound.link)
        assertEquals("high-speed", bound.speed)
        // after the grace: the real reading again
        val after = t.settle(st("not attached", "1", speed = "UNKNOWN"), 1500)
        assertEquals(Link.WAITING, after.link)
        assertEquals("UNKNOWN", after.speed)
        assertEquals(false, after.pcReady)
        // the file, mode and mass storage link stay the live values the whole time
        assertTrue(unbound.loaded && unbound.mode == HostMode.READ_ONLY && unbound.linked)
    }

    @Test fun reconnectingWhenNotComingFromConnected() {
        assertEquals(Link.RECONNECTING, LinkTracker().settle(st("", "1", bound = false), 0).link)
    }

    /** fix4 step 9 run 2 (captures/s9b-link-timeline.txt): CD-ROM host, swap, swap, EJECT within 13 s. */
    @Test fun ownHostSwapEjectIsNotDropping() {
        val t = LinkTracker()
        val start = 16000L
        val actions = listOf(16200L, 21100L, 25700L, 29400L)   // s9b-actions.txt
        val timeline = listOf(
            15000L to st("configured", "1"),
            16337L to st("not attached", "1", bound = false), 16932L to st("not attached", "1"),
            17235L to st("addressed", "1"), 17545L to st("configured", "1"), 18767L to st("configured", "1"),
            21416L to st("not attached", "1", bound = false), 21721L to st("not attached", "1"),
            22039L to st("addressed", "1"), 22365L to st("configured", "1"), 23552L to st("configured", "1"),
            25918L to st("not attached", "1"), 26208L to st("configured", "1"), 26805L to st("configured", "1"),
            29684L to st("not attached", "1", bound = false), 30297L to st("not attached", "1"),
            30592L to st("configured", "1"),
        )
        var ai = 0
        val seen = mutableListOf<Link>()
        // sample every 250 ms (denser than the app's 1 s poll = worst case for counting)
        var now = start - 1000
        var ti = 0
        var cur = timeline[0].second
        while (now <= 46000L) {
            while (ai < actions.size && actions[ai] <= now) { t.expect(actions[ai]); ai++ }
            while (ti < timeline.size && timeline[ti].first <= now) { cur = timeline[ti].second; ti++ }
            seen += t.settle(cur, now).link
            now += 250
        }
        assertTrue("never dropping: $seen", Link.DROPPING !in seen)
        assertTrue(Link.POWER_ONLY !in seen)
        assertEquals(Link.CONNECTED, seen.last())
    }

    @Test fun softDisconnectLoopIsDroppingAndClears() {
        // fix4 step 8: a disconnect every 3 s (UDC empty ~1 s, then not attached -> addressed -> configured).
        val t = LinkTracker()
        var s: UsbState? = null
        var now = 0L
        repeat(15) {
            s = t.settle(st("configured", "1"), now)
            s = t.settle(st("", "1", bound = false), now + 1000)
            s = t.settle(st("not attached", "1"), now + 2000)
            now += 3000
        }
        assertEquals(Link.DROPPING, s!!.link)
        assertEquals(Link.DROPPING, t.settle(st("configured", "1"), now).link)   // still in the window
        var last: UsbState? = null
        while (now <= 45000 + LinkTracker.WINDOW_MS + 1000) { last = t.settle(st("configured", "1"), now); now += 1000 }
        assertEquals(Link.CONNECTED, last!!.link)
    }

    @Test fun yellowCableLoopPolledEverySecondIsDropping() {
        // fix2 Part B: period 1.93 s, configured only ~0.2 s; a 1 s poll sees a mix of states.
        val t = LinkTracker()
        val loop = listOf(st("configured", "1"), st("not attached", "1"), st("default", "1"), st("", "1", bound = false))
        var s: UsbState? = null
        for (i in 0 until 15) s = t.settle(loop[i % loop.size], i * 1000L)
        assertEquals(Link.DROPPING, s!!.link)
    }

    @Test fun cableOutClearsDropping() {
        val t = LinkTracker()
        val loop = listOf(st("configured", "1"), st("not attached", "1"))
        for (i in 0 until 12) t.settle(loop[i % 2], i * 1000L)
        assertEquals(Link.NO_CABLE, t.settle(st("not attached", "0", speed = "UNKNOWN"), 12500).link)
    }

    @Test fun twoDrives() {
        val s = UsbState(
            supported = true,
            luns = listOf(Lun(0), Lun(1, "/data/media/0/iso/drivers.img")),
            udc = udc, udcState = "configured", linked = true, power = "1",
        )
        assertEquals(true, s.loaded)
        assertEquals(true, s.hasSecond)
        assertEquals("/data/media/0/iso/drivers.img", s.file)
        assertEquals(1, s.lunOf("/data/media/0/iso/drivers.img")?.index)
        assertEquals(null, s.lunOf("/data/media/0/iso/x.img"))
        assertEquals(HostMode.WRITABLE, s.mode)
        assertEquals(true, s.exposed)
    }
}
