package com.nikakvo.phonedrive.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikakvo.phonedrive.data.Paths
import kotlinx.coroutines.launch
import com.nikakvo.phonedrive.ui.MainViewModel
import com.nikakvo.phonedrive.ui.NameCheck
import com.nikakvo.phonedrive.ui.Screen
import com.nikakvo.phonedrive.ui.theme.Divider

@Composable
fun SettingsScreen(vm: MainViewModel, go: (Screen) -> Unit, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hasNofua by vm.hasNofua.collectAsStateWithLifecycle()
    val hasMaxSpeed by vm.hasMaxSpeed.collectAsStateWithLifecycle()
    var pickingSpeed by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    Scaffold(topBar = { PdTopBar("Settings", onBack = onBack) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            SectionHeader("Images")
            SettingRow("Images folder", settings.imageDir.ifEmpty { "Not chosen yet - tap to choose or create one" }) { picking = true }
            HorizontalDivider(color = Divider)

            SectionHeader("Hosting")
            SwitchRow(
                "Keep awake",
                "Keep the CPU running while an image is hosted and the cable is in, so long copies are never interrupted.",
                settings.keepAwake,
                vm::setKeepAwake,
            )
            SwitchRow(
                "Fast writes (Writable USB)",
                if (hasNofua) "Faster copies to a Writable image. The phone saves the data a few seconds later, so " +
                    "always eject before you unplug. Applies the next time an image is hosted."
                else "Not available: this kernel has no nofua setting for USB mass storage.",
                settings.fastWrites && hasNofua,
                vm::setFastWrites,
                enabled = hasNofua,
            )
            SwitchRow(
                "Two drives at once",
                "Adds Drive 2, so two images are on the PC together (for example Windows setup and a driver " +
                    "drive). The host menu then lets you choose the drive. Takes effect the next time nothing is hosted.",
                settings.twoDrives,
                vm::setTwoDrives,
            )
            SettingRow(
                "USB speed",
                if (hasMaxSpeed) speedName(settings.usbSpeed) + ". Applies the next time nothing is hosted."
                else "Not available: this kernel has no USB speed setting.",
                enabled = hasMaxSpeed,
            ) { pickingSpeed = true }
            HorizontalDivider(color = Divider)

            SectionHeader("Information")
            SettingRow("Help", "How PhoneDrive works, modes and tips") { go(Screen.HELP) }
            SettingRow("About PhoneDrive", "Version, license, privacy") { go(Screen.ABOUT) }
        }
    }

    if (pickingSpeed) PdDialog(
        onDismissRequest = { pickingSpeed = false },
        title = { Text("USB speed") },
        text = {
            Column {
                Text("The fastest speed the phone offers to the PC while hosting. USB 2.0 can help when the link keeps " +
                    "dropping on a long or poor cable; it is slower. When the drive is ejected, the phone's own setting " +
                    "comes back.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                speedChoices.forEach { v ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.setUsbSpeed(v); pickingSpeed = false }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = settings.usbSpeed == v, onClick = { vm.setUsbSpeed(v); pickingSpeed = false })
                        Text(speedName(v))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickingSpeed = false }) { Text("CLOSE") } },
    )

    if (picking) FolderPicker(
        vm = vm,
        start = settings.imageDir,
        onDismiss = { picking = false },
        onPick = { vm.setImageDir(it); picking = false },
    )
}

@Composable
fun SettingRow(title: String, summary: String, enabled: Boolean = true, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.5f
    Column(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        Text(summary, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
    }
}

/** The USB speed choices: "" = leave the phone's own setting. */
private val speedChoices = listOf("", "super-speed-plus", "super-speed", "high-speed")

private fun speedName(v: String) = when (v) {
    "super-speed-plus" -> "USB 3.2 (10 Gbit/s)"
    "super-speed" -> "USB 3.0 (5 Gbit/s)"
    "high-speed" -> "USB 2.0 (480 Mbit/s)"
    else -> "Phone default"
}

@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    // A missing kernel feature greys the row out; the summary then says why.
    val alpha = if (enabled) 1f else 0.5f
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            Text(summary, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/**
 * Root-based folder browser, limited to the internal shared storage (/storage/emulated/0). Starts there when no
 * folder is chosen yet. NEW FOLDER makes a folder in the folder shown and opens it.
 */
@Composable
fun FolderPicker(vm: MainViewModel, start: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val top = Paths.STORAGE_TOP
    var dir by remember { mutableStateOf(if (start.startsWith(top)) start else top) }
    var subs by remember { mutableStateOf<List<String>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    LaunchedEffect(dir, reload) { subs = vm.subDirs(dir); scroll.scrollTo(0) }

    PdDialog(
        onDismissRequest = onDismiss,
        scroll = scroll,
        title = { Text("Images folder") },
        text = {
            Column {
                Text(if (dir == top) "$dir (internal storage)" else dir,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(8.dp))
                FolderRow("New folder", Icons.Filled.CreateNewFolder) { naming = true }
                if (dir != top) FolderRow("..", Icons.AutoMirrored.Filled.ArrowBack) { dir = dir.substringBeforeLast('/') }
                subs.forEach { name -> FolderRow(name, Icons.Filled.Folder) { dir = "$dir/$name" } }
                if (subs.isEmpty()) Text("No sub-folders", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onPick(dir) }) { Text("USE THIS FOLDER") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL") } },
    )

    if (naming) NewFolderDialog(
        existing = subs,
        onDismiss = { naming = false },
        onCreate = { name, onError ->
            scope.launch {
                vm.createFolder(dir, name)
                    .onSuccess { path -> naming = false; dir = path; reload += 1 }
                    .onFailure { onError(it.message ?: "Could not create the folder.") }
            }
        },
    )
}

@Composable
private fun NewFolderDialog(existing: List<String>, onDismiss: () -> Unit, onCreate: (String, (String) -> Unit) -> Unit) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val trimmed = name.trim()
    val nameCheck = NameCheck.problem(trimmed)
    val problem = when {
        trimmed.isEmpty() -> null
        nameCheck != null -> nameCheck
        existing.any { it.equals(trimmed, ignoreCase = true) } -> "A folder with this name already exists"
        else -> null
    }
    val valid = trimmed.isNotEmpty() && problem == null
    val create = { onCreate(trimmed) { error = it } }
    PdDialog(
        onDismissRequest = onDismiss,
        title = { Text("New folder") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                label = { Text("Folder name") },
                singleLine = true,
                isError = problem != null || error != null,
                supportingText = { (problem ?: error)?.let { Text(it) } },
                // In landscape the keyboard covers the buttons: its own Done key creates the folder too.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) create() else defaultKeyboardAction(ImeAction.Done) }),
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = create) {
                Text("CREATE")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL") } },
    )
}

@Composable
private fun FolderRow(name: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(name)
    }
}
