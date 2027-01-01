package com.nikakvo.phonedrive.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikakvo.phonedrive.data.FsLayout
import com.nikakvo.phonedrive.data.ImageFile
import com.nikakvo.phonedrive.ui.MainViewModel
import com.nikakvo.phonedrive.ui.NameCheck
import com.nikakvo.phonedrive.ui.formatSize
import com.nikakvo.phonedrive.ui.theme.Accent
import com.nikakvo.phonedrive.ui.theme.OnAccent
import com.nikakvo.phonedrive.ui.theme.ChoiceExfat
import com.nikakvo.phonedrive.ui.theme.ChoiceFat32
import com.nikakvo.phonedrive.ui.theme.ChoiceGpt
import com.nikakvo.phonedrive.ui.theme.ChoiceMbr
import com.nikakvo.phonedrive.ui.theme.ChoiceNone
import com.nikakvo.phonedrive.usb.HostMode

private val presetsGb = listOf(1, 2, 4, 8, 16, 32, 64, 128)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateImageScreen(vm: MainViewModel, onBack: () -> Unit) {
    val free by vm.free.collectAsStateWithLifecycle()
    val images by vm.images.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var name by remember { mutableStateOf("") }
    var sizeText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(SizeUnit.GB) }
    var createdImg by remember { mutableStateOf<ImageFile?>(null) }
    var fs by remember { mutableStateOf<FsLayout.Fs?>(null) }
    var label by remember { mutableStateOf("PHONEDRIVE") }
    var table by remember { mutableStateOf(FsLayout.Table.GPT) }
    var createError by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    // A create error appears above CREATE and makes the page taller: scroll so CREATE stays in view (fix6 N8).
    LaunchedEffect(createError) { if (createError != null) scroll.animateScrollTo(scroll.maxValue) }

    val fileName = name.trim().let { if (it.isEmpty() || it.endsWith(".img", true)) it else "$it.img" }
    val bytes = parseSize(sizeText, unit)
    val freeNow = free
    val nameCheck = NameCheck.problem(name)
    val nameError = when {
        name.isBlank() -> null
        nameCheck != null -> nameCheck
        images.any { it.name.equals(fileName, true) } -> "An image with this name already exists"
        else -> null
    }
    val sizeError = when {
        sizeText.isBlank() -> null
        bytes == null -> if (sizeNumber(sizeText) != null) "At least 1 MB" else "Enter a size"
        bytes < 1024L * 1024 -> "At least 1 MB"
        freeNow != null && bytes > freeNow - 256L * 1024 * 1024 -> "Not enough free space"
        table != FsLayout.Table.NONE && FsLayout.partitionSectors(bytes, table) < FsLayout.PART_START ->
            if (table == FsLayout.Table.GPT) "At least 3 MB with GPT" else "At least 2 MB with MBR"
        fs == FsLayout.Fs.FAT32 && bytes < FsLayout.FAT32_MIN_BYTES -> "FAT32 needs at least 64 MB"
        fs == FsLayout.Fs.EXFAT && bytes < FsLayout.EXFAT_MIN_BYTES -> "exFAT needs at least 8 MB"
        fs == FsLayout.Fs.FAT32 && FsLayout.partitionSectors(bytes, table) > FsLayout.MBR_MAX_SECTORS -> "FAT32 can be at most 2 TB"
        FsLayout.partitionSectors(bytes, table) > FsLayout.tableMaxSectors(table) -> "At most 2 TB with MBR - choose GPT"
        else -> null
    }
    val labelError = when (fs) {
        null -> null
        FsLayout.Fs.FAT32 -> if (FsLayout.labelValid(label, FsLayout.Fs.FAT32)) null else "FAT32: up to 11 of A-Z, 0-9, spaces, _ or -"
        FsLayout.Fs.EXFAT -> if (FsLayout.labelValid(label, FsLayout.Fs.EXFAT)) null else "Up to 11 characters, none of \" * / : < > ? \\ |"
    }
    val valid = name.isNotBlank() && nameError == null && bytes != null && sizeError == null && labelError == null
    val create = {
        if (valid) {
            createError = null
            vm.create(fileName, bytes, fs, table, label, onError = { createError = it }) { name = ""; sizeText = ""; createdImg = it }
        }
    }

    Scaffold(
        topBar = {
            PdTopBar("Create image", onBack = onBack, actions = {
                IconButton(onClick = create, enabled = valid) { Icon(Icons.Filled.Check, "Create") }
            })
        },
    ) { pad ->
        // The snackbar sits below the form, not over the CREATE button.
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; createError = null },
                    label = { Text("File name") },
                    suffix = { if (!name.endsWith(".img", true)) Text(".img") },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = { nameError?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column {
                    SizeField("Size", sizeText, { sizeText = it; createError = null }, unit, { unit = it }, Modifier.fillMaxWidth())
                    if (sizeError != null) Text(sizeError, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetsGb.forEach { gb ->
                        FilterChip(
                            selected = unit == SizeUnit.GB && sizeText == gb.toString(),
                            onClick = { unit = SizeUnit.GB; sizeText = gb.toString() },
                            label = { Text("$gb GB") },
                        )
                    }
                }
                Text("File system", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccentChip(fs == null, ChoiceNone, "None (blank)") { fs = null; createError = null }
                    AccentChip(fs == FsLayout.Fs.EXFAT, ChoiceExfat, "exFAT") { fs = FsLayout.Fs.EXFAT; createError = null }
                    AccentChip(fs == FsLayout.Fs.FAT32, ChoiceFat32, "FAT32") { fs = FsLayout.Fs.FAT32; createError = null }
                }
                Text("Partition table", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsLayout.Table.entries.forEach { t ->
                        val accent = when (t) {
                            FsLayout.Table.GPT -> ChoiceGpt
                            FsLayout.Table.MBR -> ChoiceMbr
                            FsLayout.Table.NONE -> ChoiceNone
                        }
                        AccentChip(table == t, accent, t.label) { table = t; createError = null }
                    }
                }
                if (fs != null) {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(FsLayout.LABEL_MAX); createError = null },
                        label = { Text("Drive label") },
                        singleLine = true,
                        isError = labelError != null,
                        supportingText = {
                            Text(labelError ?: if (fs == FsLayout.Fs.FAT32) "Up to 11 of A-Z, 0-9, spaces, _ or - (shown in capitals)"
                            else "Up to 11 characters, any letters (also Cyrillic)")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "Free space: ${free?.let { formatSize(it) } ?: "unknown"}\nFolder: ${settings.imageDir}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    explanation(fs, table) +
                        "\n\nThe full size is reserved on the phone right away, so writing to it can never run out of space halfway.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                createError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = create, enabled = valid,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                    ) { Text("CREATE") }
                }
            }
            SnackbarHost(LocalSnackbar.current)
        }
    }

    createdImg?.let { img ->
        PdDialog(
            onDismissRequest = { createdImg = null; onBack() },
            title = { Text("Image created") },
            text = {
                // fs and table still hold the choice this image was made with: only name and size are cleared.
                Text("${img.name} (${formatSize(img.size)}) is ready. " +
                    if (fs == null && table != FsLayout.Table.NONE) "Its partition is still empty: the PC has to format it " +
                        "(for example NTFS) before files can be copied. Host it now as Writable USB, so the PC can do that?"
                    else "Host it now as Writable USB so the PC can write to it?")
            },
            confirmButton = {
                TextButton(onClick = { vm.host(img, HostMode.WRITABLE); createdImg = null; onBack() }) { Text("HOST WRITABLE") }
            },
            dismissButton = { TextButton(onClick = { createdImg = null; onBack() }) { Text("LATER") } },
        )
    }
}

/** A choice chip with its own [accent] while selected (fill, text and border), neutral when not. */
@Composable
fun AccentChip(selected: Boolean, accent: Color, text: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = accent.copy(alpha = 0.20f),
            selectedLabelColor = accent,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            selectedBorderColor = accent,
            selectedBorderWidth = 1.dp,
        ),
    )
}

/** What the image will be, for every file system / partition table pair. */
private fun explanation(fs: FsLayout.Fs?, table: FsLayout.Table): String {
    val what = when {
        fs == null && table == FsLayout.Table.NONE -> "The image is all zeros, with no partition table and no file system - " +
            "like a brand new USB stick. For Rufus, Ventoy or other tools that write a whole disk: they make their own " +
            "partition table (Rufus: Partition scheme, Ventoy: Partition Style)."
        fs == null -> "The image gets ${table.article} ${table.label} partition table with one empty partition. Host it as " +
            "Writable USB and the PC offers to format it - choose NTFS, exFAT or FAT32 there. Best for a big drive with " +
            "your programs and files."
        table == FsLayout.Table.NONE -> "The image gets ${fs.label} from the first sector, with no partition table " +
            "(\"superfloppy\", the way Windows formats some USB sticks). Windows, macOS and Linux read it, but some " +
            "programs, TVs and firmware expect a partition table - choose GPT or MBR unless you need this."
        fs == FsLayout.Fs.EXFAT -> "The image gets ${table.article} ${table.label} partition table with one exFAT partition, " +
            "ready to use: host it as Writable USB and copy files to it. exFAT works on Windows, macOS and Linux and has " +
            "no 4 GB file limit. For NTFS, choose None (blank) as file system and format it on the PC."
        else -> "The image gets ${table.article} ${table.label} partition table with one FAT32 partition, ready to use: " +
            "host it as Writable USB and copy files to it. FAT32 works almost everywhere (also UEFI firmware), but no " +
            "file can be bigger than 4 GB."
    }
    val tableText = when (table) {
        FsLayout.Table.GPT -> "GPT is what current PCs and Macs use (Windows 10/11, macOS, Linux)."
        FsLayout.Table.MBR -> "MBR is the older table: choose it for Windows 7, old BIOS PCs, TVs, car radios and other " +
            "players that do not read GPT. At most 2 TB."
        FsLayout.Table.NONE -> null
    }
    return if (tableText == null) what else "$what\n\n$tableText"
}
