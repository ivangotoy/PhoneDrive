package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.usb.BootTarget
import com.nikakvo.phonedrive.usb.Brand
import com.nikakvo.phonedrive.usb.KeyPhase
import com.nikakvo.phonedrive.usb.KeySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyTextTest {
    @Test fun everyStateIsInTheListTheHeightComesFrom() {
        Brand.entries.forEach { b ->
            val all = KeyText.all(b)
            assertTrue(KeyText.of(KeySession()) in all)
            BootTarget.entries.forEach { t ->
                KeyPhase.entries.forEach { p ->
                    b.plan(t).steps.indices.forEach { i ->
                        val k = KeyText.of(KeySession(p, t, b.plan(t), i))
                        assertTrue("$b $t $p $i", k in all && k.title.isNotEmpty() && "null" !in k.text)
                    }
                }
            }
        }
        assertEquals(listOf(KeyText.of(KeySession())), KeyText.all(null))
    }
}
