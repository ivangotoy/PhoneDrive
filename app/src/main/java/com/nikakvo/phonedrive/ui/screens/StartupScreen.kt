package com.nikakvo.phonedrive.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nikakvo.phonedrive.ui.Startup

@Composable
fun StartupScreen(state: Startup, onRetry: () -> Unit) {
    Scaffold(topBar = { PdTopBar("PhoneDrive") }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (state) {
                    Startup.CHECKING, Startup.READY -> {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text("Checking root access...")
                    }
                    Startup.NO_ROOT -> Message(
                        { Icon(Icons.Filled.Block, null, Modifier.size(56.dp)) },
                        "Root access required",
                        "PhoneDrive needs root to expose images over USB. Allow PhoneDrive in your root manager " +
                            "and tap Retry.\n\nSukiSU and KernelSU do not ask: open the manager, go to Superuser, " +
                            "turn PhoneDrive on. Magisk shows a prompt - choose Grant.",
                        onRetry,
                    )
                    Startup.NO_GADGET -> Message(
                        { Icon(Icons.Filled.UsbOff, null, Modifier.size(56.dp)) },
                        "USB mass storage not supported",
                        "No USB mass storage function (mass_storage.*) was found in /config/usb_gadget. " +
                            "The kernel needs CONFIG_USB_CONFIGFS_MASS_STORAGE.",
                        onRetry,
                    )
                }
            }
        }
    }
}

@Composable
private fun Message(icon: @Composable () -> Unit, title: String, text: String, onRetry: () -> Unit) {
    icon()
    Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(24.dp))
    Button(onClick = onRetry) { Text("Retry") }
}
