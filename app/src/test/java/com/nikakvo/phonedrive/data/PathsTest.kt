package com.nikakvo.phonedrive.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PathsTest {
    @Test fun userPathsMapToDataMedia() {
        assertEquals("/data/media/0/iso", Paths.toRoot("/storage/emulated/0/iso"))
        assertEquals("/data/media/0/iso", Paths.toRoot("/storage/emulated/0/iso/"))
        assertEquals("/data/media/0", Paths.toRoot("/storage/emulated/0"))
        assertEquals("/data/media/10/a b", Paths.toRoot("/storage/emulated/10/a b"))
        assertEquals("/data/media/0/iso", Paths.toRoot("/sdcard/iso"))
        assertEquals("/data/media/0", Paths.toRoot("/sdcard"))
        assertEquals("/data/media/0/iso", Paths.toRoot("/storage/self/primary/iso"))
    }

    @Test fun otherPathsStay() {
        assertEquals("/storage/emulated/0x/iso", Paths.toRoot("/storage/emulated/0x/iso"))
        assertEquals("/sdcardx/iso", Paths.toRoot("/sdcardx/iso"))
        assertEquals("/storage/1234-5678/iso", Paths.toRoot("/storage/1234-5678/iso"))
        assertEquals("/", Paths.toRoot("/"))
    }

    @Test fun rootPathsMapBackForTheUser() {
        assertEquals("/storage/emulated/0/iso/a.img", Paths.toUser("/data/media/0/iso/a.img"))
        assertEquals("/storage/emulated/0", Paths.toUser("/data/media/0"))
        assertEquals("/data/local/tmp/x", Paths.toUser("/data/local/tmp/x"))
        assertEquals("/data/media/0/iso", Paths.toRoot(Paths.toUser("/data/media/0/iso")))
    }

    @Test fun nameIsTheLastPart() {
        assertEquals("a.img", Paths.name("/data/media/0/iso/a.img"))
        assertEquals("iso", Paths.name("/data/media/0/iso/"))
    }
}
