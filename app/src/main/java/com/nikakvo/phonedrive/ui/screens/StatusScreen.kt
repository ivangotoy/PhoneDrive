package com.nikakvo.phonedrive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikakvo.phonedrive.data.Paths
import com.nikakvo.phonedrive.ui.MainViewModel
import com.nikakvo.phonedrive.ui.isSuperSpeed
import com.nikakvo.phonedrive.ui.speedLabel
import com.nikakvo.phonedrive.ui.theme.Bad
import com.nikakvo.phonedrive.ui.theme.Accent
import com.nikakvo.phonedrive.ui.theme.OnAccent
import com.nikakvo.phonedrive.ui.theme.Ok
import com.nikakvo.phonedrive.ui.theme.Warn
import com.nikakvo.phonedrive.ui.theme.modeColor
import com.nikakvo.phonedrive.usb.HostMode
import com.nikakvo.phonedrive.usb.Lun
import com.nikakvo.phonedrive.usb.Link
import com.nikakvo.phonedrive.usb.UsbState

@Composable
fun StatusScreen(vm: MainViewModel, onBack: () -> Unit) {
    val usb by vm.usb.collectAsStateWithLifecycle()
    val images by vm.images.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = usb

    Scaffold(
        topBar = { PdTopBar("Status", onBack = onBack) },
    ) { pad ->
        // The snackbar sits below the content, not over it, so it never hides a line (like the USB 3 hint).
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // phone - usb - pc, each lit by the real state
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Smartphone, "Phone", Modifier.size(48.dp), tint = s?.mode?.let { modeColor(it) } ?: Color.White)
                    Icon(Icons.Filled.Usb, "USB", Modifier.size(40.dp), tint = linkColor(s))
                    Icon(Icons.Filled.Laptop, "PC", Modifier.size(48.dp), tint = if (s?.link == Link.CONNECTED) Ok else Color.White)
                }

                // One card per drive: Drive 1, and Drive 2 when it exists.
                val luns = s?.luns?.ifEmpty { null } ?: listOf(Lun(0))
                luns.forEach { lun ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(lun.label, style = MaterialTheme.typography.titleMedium)
                        if (s == null) {
                            Text("Reading USB state...")
                        } else if (!lun.loaded) {
                            Text("No image", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val size = images.firstOrNull { it.rootPath == lun.file }?.size
                            InfoLine("Image", Paths.name(lun.file))
                            InfoLine("Path", Paths.toUser(lun.file))
                            if (size != null) InfoLine("Size", com.nikakvo.phonedrive.ui.formatSize(size))
                            InfoLine("Mode", lun.mode?.label.orEmpty(), lun.mode?.let { modeColor(it) } ?: MaterialTheme.colorScheme.onSurface)
                            if (lun.mode == HostMode.WRITABLE) InfoLine(
                                "Writes",
                                if (lun.nofua) "Fast - eject before you unplug" else "Safe - every forced write is saved at once",
                            )
                            InfoLine(
                                "Visible to the PC",
                                visibleText(s),
                                if (s.exposed && s.link == Link.CONNECTED) Ok else Warn,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { vm.eject(lun.index) },
                            enabled = lun.loaded,
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                        ) {
                            Icon(Icons.Filled.Eject, null)
                            Spacer(Modifier.width(8.dp))
                            Text("EJECT")
                        }
                    }
                }
                }

                if (s != null) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("USB connection", style = MaterialTheme.typography.titleMedium)
                        InfoLine(
                            "PC",
                            when (s.link) {
                                Link.CONNECTED -> "Connected"
                                Link.WAITING -> "Cable connected, waiting for the PC"
                                Link.RECONNECTING -> "Reconnecting the USB port..."
                                Link.POWER_ONLY -> "Power only - no USB data link. A charger or a charge-only cable: use a " +
                                    "data cable and a PC port"
                                Link.DROPPING -> "The USB link keeps dropping - try another cable or port"
                                Link.NO_CABLE -> "Cable not connected"
                            },
                            if (s.link == Link.CONNECTED) Ok else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        InfoLine(
                            "Speed",
                            when {
                                s.link == Link.DROPPING -> "unstable"
                                s.link == Link.CONNECTED || (s.link == Link.WAITING && s.dataLink) -> speedLabel(s.speed)
                                else -> speedLabel("")
                            },
                        )
                        if (s.link == Link.CONNECTED && !isSuperSpeed(s.speed) && isSuperSpeed(s.maxSpeed)) {
                            Text(
                                if (settings.usbSpeed == "high-speed" && s.loaded)
                                    "USB 2.0 because Settings - USB speed is set to USB 2.0."
                                else "The phone supports ${speedLabel(s.maxSpeed)}, but this connection runs at USB 2.0. " +
                                    "A USB 3 cable and a USB 3 port on the PC (often blue or marked SS) make copying much faster.",
                                color = if (settings.usbSpeed == "high-speed" && s.loaded) MaterialTheme.colorScheme.onSurfaceVariant else Warn,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        InfoLine("Keyboard for the boot menu", if (s.keyboard) "Connected" else "Not connected")
                        InfoLine("USB mode", s.usbConfig.ifEmpty { "-" })
                        InfoLine("Controller", s.udc.ifEmpty { "not bound" })
                    }
                }
            }
            SnackbarHost(LocalSnackbar.current)
        }
    }
}

/** "Visible to the PC" - the drive counts as visible only when the PC has really set it up. */
private fun visibleText(s: UsbState): String = when {
    !s.linked -> "No - the USB port is not in mass storage mode"
    else -> when (s.link) {
        Link.CONNECTED -> if (s.exposed) "Yes" else "No - the USB port is not in mass storage mode"
        Link.WAITING -> "Not yet - waiting for the PC to set up the drive"
        Link.RECONNECTING -> "Not right now - the phone is reconnecting the USB port"
        Link.POWER_ONLY -> "No - the phone gets USB power, but there is no data link to a PC"
        Link.DROPPING -> "On and off - the USB link keeps dropping"
        Link.NO_CABLE -> "No - the cable is not connected"
    }
}

/** USB icon: from the same link state as the texts, so icon and texts never disagree (fix6 N6). */
private fun linkColor(s: UsbState?): Color = when {
    s == null || !s.loaded -> Color.White
    s.link == Link.NO_CABLE -> Bad
    s.exposed && s.link == Link.CONNECTED -> Ok
    s.exposed -> Warn
    else -> Bad
}

@Composable
private fun InfoLine(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    // Label above the value, so long values (paths) are never squeezed.
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, color = color)
    }
}
