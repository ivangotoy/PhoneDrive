package com.nikakvo.phonedrive.ui

import com.nikakvo.phonedrive.usb.BootTarget
import com.nikakvo.phonedrive.usb.Brand
import com.nikakvo.phonedrive.usb.KeyPhase
import com.nikakvo.phonedrive.usb.KeySession

/** Title and text of the state card on the Boot menu / BIOS setup page while the keyboard is there or being added. */
data class KeyText(val title: String, val text: String) {
    companion object {
        fun of(s: KeySession): KeyText = when (s.phase) {
            KeyPhase.IDLE -> KeyText("Keyboard connected", "The PC sees the phone as a USB drive and a keyboard.")
            KeyPhase.ADDING -> KeyText("Connecting the keyboard...", "The drive re-connects for about a second.")
            KeyPhase.WAIT_RESTART -> KeyText("Restart the PC now", "PhoneDrive ${s.plan?.will} when it starts again. " +
                "Is it starting right now? Tap PRESS NOW.")
            KeyPhase.WAIT_START -> KeyText("Waiting for the PC to start", "Turn the PC on and keep the cable connected. " +
                "PhoneDrive ${s.plan?.will}.")
            KeyPhase.SENDING -> KeyText(s.plan?.doing(s.step).orEmpty(), "Look at the PC. " +
                (if (s.target == BootTarget.BIOS) "BIOS" else "Boot menu") + " open? Go on with the keys below or its own keyboard.")
            KeyPhase.DONE -> KeyText("Keys sent", (if (s.target == BootTarget.BIOS) "In the BIOS go on with the keys below or " +
                "the PC's own keyboard. " else "In the boot menu choose the drive that starts with \"PhoneDrv\". ") +
                "PhoneDrive cannot see the PC's screen.")
            KeyPhase.TIMEOUT -> KeyText("The PC did not start", "PhoneDrive stopped waiting after 30 minutes.")
        }

        /**
         * Every text the card can show with this [brand], for both buttons. The card is as high as the longest of them,
         * so nothing below moves when the state changes.
         */
        fun all(brand: Brand?): List<KeyText> {
            val none = listOf(KeySession())
            val runs = if (brand == null) emptyList() else BootTarget.entries.flatMap { t ->
                val plan = brand.plan(t)
                KeyPhase.entries.flatMap { p ->
                    if (p == KeyPhase.SENDING) plan.steps.indices.map { KeySession(p, t, plan, it) } else listOf(KeySession(p, t, plan))
                }
            }
            return (none + runs).map(::of).distinct()
        }
    }
}
