package com.nikakvo.phonedrive.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikakvo.phonedrive.data.ChecksumType
import com.nikakvo.phonedrive.data.Content
import com.nikakvo.phonedrive.data.Expected
import com.nikakvo.phonedrive.data.Family
import com.nikakvo.phonedrive.data.FsLayout
import com.nikakvo.phonedrive.data.FamilyFilter
import com.nikakvo.phonedrive.data.ListView
import com.nikakvo.phonedrive.data.Packed
import com.nikakvo.phonedrive.data.Unpack as Unpacker
import com.nikakvo.phonedrive.data.UnpackPlan
import com.nikakvo.phonedrive.data.ZipChoice
import com.nikakvo.phonedrive.data.ZipEntryRefused
import com.nikakvo.phonedrive.data.ZipItem
import com.nikakvo.phonedrive.data.SortBy
import com.nikakvo.phonedrive.data.Kind
import com.nikakvo.phonedrive.data.ImageFile
import com.nikakvo.phonedrive.data.Paths
import com.nikakvo.phonedrive.ui.ExpectedChecksum
import com.nikakvo.phonedrive.ui.MainViewModel
import com.nikakvo.phonedrive.ui.Screen
import com.nikakvo.phonedrive.ui.formatDate
import com.nikakvo.phonedrive.ui.formatSize
import com.nikakvo.phonedrive.data.Detect
import com.nikakvo.phonedrive.ui.theme.Accent
import com.nikakvo.phonedrive.ui.theme.AccentSoft
import com.nikakvo.phonedrive.ui.theme.OnAccent
import com.nikakvo.phonedrive.ui.theme.OnAccentSoft
import com.nikakvo.phonedrive.ui.theme.WindowsBlue
import com.nikakvo.phonedrive.ui.theme.LinuxYellow
import com.nikakvo.phonedrive.ui.theme.DataTeal
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.nikakvo.phonedrive.ui.theme.ChoiceExfat
import com.nikakvo.phonedrive.ui.theme.ChoiceFat32
import com.nikakvo.phonedrive.ui.theme.ChoiceNone
import com.nikakvo.phonedrive.ui.theme.Divider
import com.nikakvo.phonedrive.ui.theme.Bad
import com.nikakvo.phonedrive.ui.theme.Ok
import com.nikakvo.phonedrive.ui.theme.familyColor
import com.nikakvo.phonedrive.ui.theme.TextSecondary
import com.nikakvo.phonedrive.ui.theme.modeColor
import com.nikakvo.phonedrive.ui.theme.Warn
import com.nikakvo.phonedrive.usb.BootTarget
import com.nikakvo.phonedrive.usb.CD_CAP_BYTES
import com.nikakvo.phonedrive.usb.CD_MIN_BYTES
import com.nikakvo.phonedrive.usb.HostMode
import com.nikakvo.phonedrive.usb.KeyPhase
import com.nikakvo.phonedrive.usb.KeySession
import com.nikakvo.phonedrive.ui.linkReason
import com.nikakvo.phonedrive.usb.Link
import com.nikakvo.phonedrive.usb.UsbState

private sealed interface Dlg {
    data class Host(val img: ImageFile) : Dlg
    data class ConfirmWritable(val img: ImageFile, val lun: Int) : Dlg
    data class Eject(val img: ImageFile, val lun: Int) : Dlg
    data class Menu(val img: ImageFile) : Dlg
    data class Rename(val img: ImageFile) : Dlg
    data class Resize(val img: ImageFile) : Dlg
    data class ConfirmErase(
        val img: ImageFile, val bytes: Long, val fs: FsLayout.Fs?, val table: FsLayout.Table, val label: String,
    ) : Dlg
    data class Delete(val img: ImageFile) : Dlg
    data class Shortcut(val img: ImageFile) : Dlg
    data class Unpack(val img: ImageFile, val packed: Packed) : Dlg
    data class ChecksumPick(val img: ImageFile) : Dlg
    data class ChecksumResult(val img: ImageFile, val type: ChecksumType, val hash: String) : Dlg
    data class Info(val title: String, val text: String) : Dlg
    data class VerifyResult(val img: ImageFile, val expected: Expected, val actual: String) : Dlg
}

fun modeIcon(mode: HostMode): ImageVector = when (mode) {
    HostMode.READ_ONLY -> Icons.Filled.Lock
    HostMode.WRITABLE -> Icons.Outlined.Edit
    HostMode.CDROM -> Icons.Filled.Album
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainScreen(vm: MainViewModel, go: (Screen) -> Unit) {
    val usb by vm.usb.collectAsStateWithLifecycle()
    val images by vm.images.collectAsStateWithLifecycle()
    val listError by vm.listError.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val created by vm.created.collectAsStateWithLifecycle()
    val hasCdrom by vm.hasCdrom.collectAsStateWithLifecycle()
    val contents by vm.contents.collectAsStateWithLifecycle()
    val cdCapped by vm.cdCapped.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val bootPage by vm.bootPage.collectAsStateWithLifecycle()
    val keySession by vm.keySession.collectAsStateWithLifecycle()
    // Back goes from Boot menu / BIOS setup to the list first.
    BackHandler(enabled = bootPage != null) { vm.setBootPage(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    var picking by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    // Back closes an open side menu, not the app.
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    fun close(then: () -> Unit) { scope.launch { drawer.close() }; then() }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            PhoneDriveDrawer(
                usb = usb,
                current = "Images",
                items = drawerItems(
                    hasFolder = settings.imageDir.isNotEmpty(),
                    onImages = { close { vm.setBootPage(null) } },
                    onStatus = { close { go(Screen.STATUS) } },
                    onCreate = { close { go(Screen.CREATE) } },
                    onFolder = { close { picking = true } },
                    onSettings = { close { go(Screen.SETTINGS) } },
                    onHelp = { close { go(Screen.HELP) } },
                    onAbout = { close { go(Screen.ABOUT) } },
                    onRelease = { close { runCatching { uri.openUri("https://github.com/nikakvo/PhoneDrive/releases/latest") } } },
                ),
            )
        },
    ) {
    Scaffold(
        topBar = {
            PdTopBar("PhoneDrive", onMenu = { scope.launch { drawer.open() } }, actions = {
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        SortBy.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.label) },
                                leadingIcon = {
                                    if (s == settings.sortBy) Icon(Icons.Filled.Check, null)
                                    else Spacer(Modifier.size(24.dp))
                                },
                                onClick = { vm.setSortBy(s); sortMenu = false },
                            )
                        }
                    }
                }
                IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Refresh") }
            })
        },
        floatingActionButton = {
            // Creating needs a folder: no + until one is chosen. Not over the key pad either.
            if (settings.imageDir.isNotEmpty() && bootPage == null) {
                FloatingActionButton(
                    onClick = { go(Screen.CREATE) }, containerColor = Accent, contentColor = OnAccent,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(Icons.Filled.Add, "Create blank image")
                }
            }
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { pad ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad)) {
            // A phone in landscape or a small split window: the card, the chips and the buttons scroll with the content,
            // or a large font leaves no room for it.
            val low = maxHeight < 440.dp
            val err = listError
            // Family filter chips: only when the detected images have more than one family.
            val families = images.mapNotNull { img -> contents[img.rootPath]?.family?.let { img.rootPath to it } }.toMap()
            val present = FamilyFilter.entries.filter { f -> f != FamilyFilter.ALL && images.any { f.matches(families[it.rootPath]) } }
            val shown = ListView.apply(images, families, settings.sortBy, filter)
            val head: @Composable () -> Unit = {
                Column {
                    // Same height all the time on the page with the key pad: the keys must not move under the finger.
                    StatusRow(usb, fixedHeight = bootPage != null) { go(Screen.STATUS) }
                    if (err == null && images.isNotEmpty() && (present.size > 1 || filter != FamilyFilter.ALL || bootPage != null)) {
                        // With Boot menu or BIOS setup open no chip is selected; each one leads back to its list.
                        FilterRow(filter.takeIf { bootPage == null }, listOf(FamilyFilter.ALL) + present,
                            { f -> images.count { f.matches(families[it.rootPath]) } }) { vm.setFilter(it); vm.setBootPage(null) }
                    }
                    BootRow(bootPage, keySession, vm::tapBoot)
                }
            }
            // The part of the head that scrolls with the content, null when it stays above it.
            val top = head.takeIf { low }
            Column(Modifier.fillMaxSize()) {
                if (!low) head()
                val page = bootPage
                if (page != null) BootKeyPage(vm, page, top, onImages = { vm.setBootPage(null) }, onHelp = { go(Screen.HELP) })
                else when {
                    !settings.loaded -> top?.invoke()
                    settings.imageDir.isEmpty() -> EmptyState(
                        "Choose a folder for your images",
                        "PhoneDrive lists the .iso and .img files of one folder in the phone's internal storage. Choose " +
                            "a folder you already have (DriveDroid used \"iso\") or create a new one.",
                        top, action = "CHOOSE FOLDER",
                    ) { picking = true }
                    err != null -> EmptyState("Images folder not found", err, top, action = "CHOOSE FOLDER") { picking = true }
                    images.isEmpty() -> EmptyState(
                        "No images yet",
                        "Put .iso or .img files into ${settings.imageDir}, or tap + to create a blank image.",
                        top,
                    )
                    shown.isEmpty() -> EmptyState(
                        "Nothing to show",
                        "No image in ${settings.imageDir} matches the filter \"${filter.label}\".",
                        top, action = "SHOW ALL",
                    ) { vm.setFilter(FamilyFilter.ALL) }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(top = if (low) 0.dp else 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (top != null) item(key = "head") { top() }
                        items(shown, key = { it.rootPath }) { img ->
                            val hostedLun = usb?.lunOf(img.rootPath)
                            val hostedMode = hostedLun?.mode
                            val content = contents[img.rootPath]
                            val packed = content?.packed
                            Box(Modifier.padding(horizontal = 12.dp)) { ImageRow(
                                img = img,
                                content = content,
                                summary = content?.let { rowSummary(img, it, cdCapped) },
                                hostedMode = hostedMode,
                                // With two drives the chip also says which one.
                                driveNo = if (usb?.hasSecond == true) hostedLun?.let { it.index + 1 } else null,
                                onClick = {
                                    dlg = when {
                                        hostedLun != null -> Dlg.Eject(img, hostedLun.index)
                                        packed != null -> Dlg.Unpack(img, packed)
                                        content != null && !content.hostable -> Dlg.Info(img.name, notHostableText(content))
                                        else -> Dlg.Host(img)
                                    }
                                },
                                onLongClick = { dlg = Dlg.Menu(img) },
                            ) }
                        }
                    }
                }
            }
        }
    }
    }

    if (picking) FolderPicker(
        vm = vm,
        start = settings.imageDir,
        onDismiss = { picking = false },
        onPick = { vm.setImageDir(it); picking = false },
    )

    when (val d = dlg) {
        null -> {}
        is Dlg.Host -> HostSheet(
            img = d.img,
            content = contents[d.img.rootPath],
            cdCapped = cdCapped,
            cdromAvailable = hasCdrom,
            usb = usb,
            twoDrives = settings.twoDrives,
            onDismiss = { dlg = null },
            onPick = { mode, lun ->
                // Writing changes the file. Warn unless PhoneDrive created this image for exactly that.
                dlg = if (mode == HostMode.WRITABLE && d.img.rootPath !in created) Dlg.ConfirmWritable(d.img, lun)
                else { vm.host(d.img, mode, lun); null }
            },
        )
        is Dlg.ConfirmWritable -> PdDialog(
            onDismissRequest = { dlg = null },
            icon = { Icon(Icons.Filled.Warning, null, tint = Warn) },
            title = { Text("Host writable?") },
            text = {
                val iso = contents[d.img.rootPath]?.cdromUseful ?: d.img.isIso
                Text(
                    "In writable mode the PC can change ${d.img.name}. Windows alone already writes to every " +
                        "writable drive (for example a \"System Volume Information\" folder)" +
                        (if (iso) ", so an ISO will no longer match its original checksum." else ", so the image will not stay exactly as it is now.") +
                        "\n\nUse Read-only USB" + (if (iso) " or CD-ROM" else "") + " to keep the image unchanged."
                )
            },
            confirmButton = { TextButton(onClick = { vm.host(d.img, HostMode.WRITABLE, d.lun); dlg = null }) { Text("HOST WRITABLE") } },
            dismissButton = { TextButton(onClick = { vm.host(d.img, HostMode.READ_ONLY, d.lun); dlg = null }) { Text("READ-ONLY") } },
        )
        is Dlg.Eject -> PdDialog(
            onDismissRequest = { dlg = null },
            title = { FileName(d.img.name, prefix = "Eject ", suffix = "?") },
            text = {
                val other = usb?.drives?.any { it.index != d.lun } == true
                Text("Eject the drive on the PC first if files are still being copied to it." +
                    if (other) "\n\nThe other drive stays connected." else "")
            },
            confirmButton = { TextButton(onClick = { vm.eject(d.lun); dlg = null }) { Text("EJECT") } },
            dismissButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
        )
        is Dlg.Menu -> {
            val hosted = usb?.lunOf(d.img.rootPath) != null
            PdDialog(
                onDismissRequest = { dlg = null },
                title = { FileName(d.img.name) },
                text = {
                    Column {
                        if (hosted) Text(
                            "This image is hosted. Eject it to rename, resize or delete it.",
                            color = Warn, modifier = Modifier.padding(bottom = 8.dp),
                        )
                        MenuItem("Verify against checksum list") {
                            dlg = null
                            vm.verify(d.img) { exp, actual -> dlg = Dlg.VerifyResult(d.img, exp, actual) }
                        }
                        MenuItem("Calculate checksum") { dlg = Dlg.ChecksumPick(d.img) }
                        contents[d.img.rootPath]?.packed?.let { p -> MenuItem("Unpack") { dlg = Dlg.Unpack(d.img, p) } }
                        if (contents[d.img.rootPath]?.hostable != false && vm.shortcutsSupported())
                            MenuItem("Add to home screen") { dlg = Dlg.Shortcut(d.img) }
                        MenuItem("Rename", enabled = !hosted) { dlg = Dlg.Rename(d.img) }
                        // A packed file (gzip, ZIP, 7-Zip...) is not a disk: growing it would only break it.
                        if (contents[d.img.rootPath]?.kind != Kind.COMPRESSED)
                            MenuItem("Resize (grow)", enabled = !hosted) { dlg = Dlg.Resize(d.img) }
                        MenuItem("Delete", enabled = !hosted) { dlg = Dlg.Delete(d.img) }
                    }
                },
                confirmButton = { TextButton(onClick = { dlg = null }) { Text("CLOSE") } },
            )
        }
        is Dlg.Rename -> {
            var name by remember(d) { mutableStateOf(d.img.name) }
            val target = com.nikakvo.phonedrive.ui.RenameName.target(name, d.img.name)
            val problem = com.nikakvo.phonedrive.ui.RenameProblem.of(name, d.img.name, images.map { it.name })
            val valid = target != null && problem == null
            val rename = { target?.let { vm.rename(d.img, it) }; dlg = null }
            PdDialog(
                onDismissRequest = { dlg = null },
                title = { Text("Rename image") },
                text = {
                    // In landscape the keyboard covers the buttons: its own Done key renames too.
                    OutlinedTextField(
                        name, { name = it }, singleLine = true, label = { Text("File name") },
                        isError = problem != null, supportingText = { problem?.let { Text(it) } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (valid) rename() else defaultKeyboardAction(ImeAction.Done)
                        }),
                    )
                },
                confirmButton = {
                    TextButton(enabled = valid, onClick = rename) { Text("RENAME") }
                },
                dismissButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
            )
        }
        is Dlg.Resize -> {
            val content = contents[d.img.rootPath]
            val table = content?.let { eraseTable(it) }
            var text by remember(d) { mutableStateOf("") }
            var unit by remember(d) { mutableStateOf(SizeUnit.GB) }
            var erase by remember(d) { mutableStateOf(false) }
            val startFs = when (content?.fileSystems?.firstOrNull()) {
                "exFAT" -> FsLayout.Fs.EXFAT
                "FAT32" -> FsLayout.Fs.FAT32
                else -> null
            }
            var fs by remember(d) { mutableStateOf(startFs) }
            var driveLabel by remember(d) { mutableStateOf("") }
            LaunchedEffect(d) { if (content != null && startFs != null) driveLabel = vm.labelOf(d.img, content) }
            val bytes = parseSize(text, unit)
            val valid = bytes != null && bytes > d.img.size
            val keepText = when {
                content?.kind == Kind.GPT_DISK || content?.kind == Kind.MBR_DISK ->
                    "The partition and its files stay as they are; the new space is left empty after it. Windows can " +
                        "extend an NTFS partition into it (Disk Management - Extend Volume); FAT32 and exFAT need a tool " +
                        "such as GParted."
                content?.kind == Kind.VOLUME -> "The file system and its files stay as they are, at their old size."
                else -> "The new space is added at the end of the image."
            }
            PdDialog(
                onDismissRequest = { dlg = null },
                title = { FileName(d.img.name, prefix = "Resize ") },
                text = {
                    Column {
                        Text("Current size: ${formatSize(d.img.size)}")
                        Spacer(Modifier.height(12.dp))
                        SizeField("New size", text, { text = it }, unit, { unit = it })
                        Spacer(Modifier.height(4.dp))
                        Text("Only growing is possible.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (table == null) {
                            Spacer(Modifier.height(8.dp))
                            Text(keepText, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Spacer(Modifier.height(8.dp))
                            ChoiceRow(!erase, "Keep the files", keepText) { erase = false }
                            ChoiceRow(erase, "Erase and use the full size",
                                "Starts again from nothing: " + (if (table == FsLayout.Table.NONE) "a new file system"
                                else "a new ${table.label} partition table and partition") +
                                    " over the whole new size. All files in the image are deleted.") { erase = true }
                            if (erase) {
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AccentChip(fs == FsLayout.Fs.EXFAT, ChoiceExfat, "exFAT") { fs = FsLayout.Fs.EXFAT }
                                    AccentChip(fs == FsLayout.Fs.FAT32, ChoiceFat32, "FAT32") { fs = FsLayout.Fs.FAT32 }
                                    AccentChip(fs == null, ChoiceNone, "Blank") { fs = null }
                                }
                                val f = fs
                                if (f != null) OutlinedTextField(
                                    driveLabel, { driveLabel = it }, singleLine = true,
                                    label = { Text("Drive label") },
                                    isError = driveLabel.isNotEmpty() && !FsLayout.labelValid(FsLayout.cleanLabel(driveLabel, f), f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) else Text(
                                    if (table == FsLayout.Table.NONE) "The image becomes all zeros, like a new USB stick."
                                    else "One empty partition: host it as Writable USB and format it on the PC (for example NTFS).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = valid, onClick = {
                        dlg = if (erase && table != null) Dlg.ConfirmErase(d.img, bytes!!, fs, table, driveLabel.trim())
                        else { vm.grow(d.img, bytes!!); null }
                    }) { Text(if (erase) "NEXT" else "RESIZE") }
                },
                dismissButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
            )
        }
        is Dlg.ConfirmErase -> PdDialog(
            onDismissRequest = { dlg = null },
            icon = { Icon(Icons.Filled.Warning, null, tint = Bad) },
            title = { FileName(d.img.name, prefix = "Erase ", suffix = "?") },
            text = {
                Text("Every file in the image is deleted and it becomes ${formatSize(d.bytes)} " + when {
                    d.fs != null -> "of empty ${d.fs.label}" + if (d.label.isNotEmpty()) " named \"${d.label}\"." else "."
                    d.table == FsLayout.Table.NONE -> "of zeros."
                    else -> "with one empty partition."
                } + " This cannot be undone.")
            },
            confirmButton = {
                TextButton(onClick = { vm.reformat(d.img, d.bytes, d.fs, d.table, d.label); dlg = null }) {
                    Text("ERASE AND RESIZE", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
        )
        is Dlg.Shortcut -> {
            val content = contents[d.img.rootPath]
            val cdNote = cdromNote(d.img, content, cdCapped)
            PdDialog(
                onDismissRequest = { dlg = null },
                title = { Text("Add to home screen") },
                text = {
                    Column {
                        Text("A home screen icon that hosts ${d.img.name} with one tap. Choose the mode:",
                            modifier = Modifier.padding(bottom = 8.dp))
                        listOf(HostMode.READ_ONLY, HostMode.WRITABLE, HostMode.CDROM).forEach { m ->
                            if (m == HostMode.CDROM && !hasCdrom) return@forEach
                            val note = when {
                                m == HostMode.CDROM -> cdNote
                                m == HostMode.WRITABLE && d.img.rootPath !in created ->
                                    "the PC can change the image with every tap"
                                else -> null
                            }
                            SheetOption(m, note, padded = false) { vm.pinShortcut(d.img, it); dlg = null }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
            )
        }
        is Dlg.Unpack -> {
            var plan by remember(d) { mutableStateOf<UnpackPlan?>(null) }
            var error by remember(d) { mutableStateOf<String?>(null) }
            var deleteAfter by remember(d) { mutableStateOf(false) }
            // A ZIP of several files: the file chosen in the list re-plans name, size and space (fork).
            var chosen by remember(d) { mutableStateOf<String?>(null) }
            var zipFiles by remember(d) { mutableStateOf(emptyList<ZipItem>()) }
            var pickOpen by remember(d) { mutableStateOf(false) }
            LaunchedEffect(d, chosen) {
                plan = null; error = null
                val r = vm.unpackPlan(d.img, d.packed, chosen)
                ensureActive()   // another file was chosen meanwhile: this answer is stale
                r.onSuccess { plan = it; zipFiles = it.zipFiles }.onFailure { e ->
                    (e as? ZipEntryRefused)?.let { zipFiles = it.files }   // another file can still be chosen
                    error = e.message ?: "Cannot unpack this file."
                }
            }
            val p = plan
            val need = p?.let { (it.size ?: d.img.size) + Unpacker.RESERVE }
            val free = p?.free
            val tooBig = free != null && need != null && free < need
            PdDialog(
                onDismissRequest = { dlg = null },
                title = { FileName(d.img.name, prefix = "Unpack ", suffix = "?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (zipFiles.size > 1) Box {
                            val cur = zipFiles.firstOrNull { it.name == chosen } ?: zipFiles.first()
                            Text(
                                "File in the ZIP: ${ZipChoice.label(cur)} (${formatSize(cur.size)}) - CHANGE",
                                Modifier.clickable { pickOpen = true },
                                color = MaterialTheme.colorScheme.primary,
                            )
                            DropdownMenu(expanded = pickOpen, onDismissRequest = { pickOpen = false }) {
                                zipFiles.forEach { f ->
                                    DropdownMenuItem(
                                        text = { Text("${ZipChoice.label(f)} (${formatSize(f.size)})") },
                                        onClick = { pickOpen = false; chosen = f.name },
                                    )
                                }
                            }
                        }
                        when {
                            error != null -> Text(error.orEmpty(), color = Bad)
                            p == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Text("Reading ${d.packed.label} file...")
                            }
                            else -> {
                                if (zipFiles.size <= 1) p.zipEntry?.let { Text("File in the ZIP: ${ZipChoice.label(it)}") }
                                Text("New image: ${p.outName}")
                                // zstd: the size is the first frame's; a file of several frames unpacks to more (fork)
                                val zstd = p.packed == Packed.ZSTD
                                Text("Size after unpacking: " + (p.size?.let { (if (zstd) "at least " else "") + formatSize(it) }
                                    ?: "not known before unpacking - often several times ${formatSize(d.img.size)}"))
                                p.free?.let { Text("Free on the phone: ${formatSize(it)}") }
                                if (tooBig) Text(
                                    "Not enough space: the phone needs ${formatSize(need)} free (the image plus " +
                                        "${formatSize(Unpacker.RESERVE)} kept free).",
                                    color = Bad,
                                ) else if (p.size == null || zstd) Text(
                                    (if (p.free == null) "If the space runs out" else
                                        "If less than ${formatSize(Unpacker.RESERVE)} would stay free") +
                                        ", unpacking stops and nothing is kept.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    Modifier.fillMaxWidth().clickable { deleteAfter = !deleteAfter },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = deleteAfter, onCheckedChange = { deleteAfter = it })
                                    Text("Delete ${d.img.name} after unpacking")
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = p != null && !tooBig, onClick = {
                        p?.let { vm.unpack(d.img, it, deleteAfter) }; dlg = null
                    }) { Text("UNPACK") }
                },
                dismissButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
            )
        }
        is Dlg.Delete -> PdDialog(
            onDismissRequest = { dlg = null },
            title = { FileName(d.img.name, prefix = "Delete ", suffix = "?") },
            text = { Text("The file (${formatSize(d.img.size)}) is deleted from the phone. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { vm.delete(d.img); dlg = null }) { Text("DELETE", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
        )
        is Dlg.ChecksumPick -> PdDialog(
            onDismissRequest = { dlg = null },
            title = { Text("Choose a checksum type") },
            text = {
                Column {
                    ChecksumType.entries.forEach { t ->
                        MenuItem(t.label) {
                            dlg = null
                            vm.checksum(d.img, t) { hash -> dlg = Dlg.ChecksumResult(d.img, t, hash) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dlg = null }) { Text("CANCEL") } },
        )
        is Dlg.ChecksumResult -> {
            val copyText = rememberCopyText()
            // Optional checksum to compare with, pasted from the download page (fork).
            var pasted by remember(d) { mutableStateOf("") }
            val check = ExpectedChecksum.check(pasted, d.type, d.hash)
            PdDialog(
                onDismissRequest = { dlg = null },
                title = { FileName(d.img.name, prefix = "${d.type.label} of ") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectionContainer { Text(d.hash, fontFamily = FontFamily.Monospace) }
                        OutlinedTextField(
                            pasted, { pasted = it }, label = { Text("Expected checksum (optional)") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val match = check.verdict == ExpectedChecksum.Verdict.MATCH
                        val other = check.found?.label
                        val line = when (check.verdict) {
                            ExpectedChecksum.Verdict.EMPTY -> null
                            ExpectedChecksum.Verdict.MATCH -> "Checksum matches"
                            ExpectedChecksum.Verdict.MISMATCH -> "Checksum MISMATCH: the image differs from the file " +
                                "this checksum is for. It was changed or damaged, or the checksum is for another version."
                            ExpectedChecksum.Verdict.OTHER_TYPE -> "This checksum is $other, not ${d.type.label}. " +
                                "Calculate $other to compare it."
                            ExpectedChecksum.Verdict.NO_CHECKSUM -> "No checksum found: a ${d.type.label} checksum is " +
                                "${ExpectedChecksum.length(d.type)} characters 0-9 and a-f."
                        }
                        if (line != null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (match) Icons.Filled.CheckCircle else Icons.Filled.Error, null,
                                tint = if (match) Ok else Bad, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(line, color = if (match) Ok else Bad)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dlg = null }) { Text("CLOSE") } },
                dismissButton = { TextButton(onClick = { copyText(d.hash) }) { Text("COPY") } },
            )
        }
        is Dlg.VerifyResult -> {
            val notListed = d.expected.hash.isEmpty()
            val match = !notListed && d.expected.hash.equals(d.actual, ignoreCase = true)
            PdDialog(
                onDismissRequest = { dlg = null },
                icon = {
                    Icon(if (match) Icons.Filled.CheckCircle else Icons.Filled.Error, null, tint = if (match) Ok else Bad)
                },
                title = {
                    Text(
                        when { match -> "Checksum matches"; notListed -> "Not in any checksum list"; else -> "Checksum MISMATCH" },
                        color = if (match) Ok else Bad,
                    )
                },
                text = {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                when {
                                    match && d.expected.listedName != null ->
                                        "${d.img.name} is exactly ${d.expected.listedName} from ${d.expected.source} " +
                                            "(the image was renamed after download)."
                                    match -> "${d.img.name} is exactly the file described in ${d.expected.source}."
                                    notListed -> "No line in ${d.expected.source} has the name ${d.img.name}, and its " +
                                        "${d.expected.type.label} is not in any of these lists either. The image was changed " +
                                        "or damaged, or the lists are for other files or versions."
                                    else -> "${d.img.name} differs from the file described in ${d.expected.source}. " +
                                        "It was changed or damaged, or the list is for another version."
                                }
                            )
                            if (!notListed) {
                                Text("Expected (${d.expected.type.label})", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(d.expected.hash, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Actual" + if (notListed) " (${d.expected.type.label})" else "", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(d.actual, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                                color = if (match) Ok else Bad)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dlg = null }) { Text("CLOSE") } },
            )
        }
        is Dlg.Info -> PdDialog(
            onDismissRequest = { dlg = null },
            title = { FileName(d.title) },
            text = { Text(d.text) },
            confirmButton = { TextButton(onClick = { dlg = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun MenuItem(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp),
    )
}

@Composable
fun StatusRow(usb: UsbState?, fixedHeight: Boolean = false, onClick: () -> Unit) {
    // Banner colour only from real state: green = the PC really has the drive, amber = loaded but not
    // (yet) visible to the PC, grey = nothing hosted.
    val color = when {
        usb == null || !usb.loaded -> MaterialTheme.colorScheme.onSurfaceVariant
        usb.exposed && usb.link == Link.CONNECTED -> Ok
        else -> Warn
    }
    val bg = when (color) {
        Ok -> Color(0xFF13231C)
        Warn -> Color(0xFF2A2214)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val edge = when (color) {
        Ok -> Color(0xFF1F3A2D)
        Warn -> Color(0xFF4A3A1C)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    // A card: coloured dot, what is hosted, and an arrow to the Status screen.
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp).clip(RoundedCornerShape(18.dp))
            .background(bg).border(1.dp, edge, RoundedCornerShape(18.dp)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        if (usb == null || !usb.loaded) Text(
            if (usb == null) "Reading USB state..." else "Not hosting any images",
            color = color, modifier = Modifier.weight(1f),
        ) else Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            // Every text the card can show with these drives stands invisible behind the real one: its height stays the same.
            if (fixedHeight) StatusWords.all.forEach { w -> StatusNames(usb, w, Modifier.alpha(0f).clearAndSetSemantics {}) }
            StatusNames(usb, when {
                !usb.linked -> StatusWords.notVisible
                color == Ok -> StatusWords.hosting
                else -> StatusWords.of(usb.link)
            })
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Status", tint = color.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
    }
}

/** What stands around the names in the status card. */
private data class StatusWords(val prefix: String, val suffix: String = "", val withModes: Boolean = false) {
    companion object {
        val hosting = StatusWords("Hosting ", withModes = true)
        val notVisible = StatusWords("Loaded ", " - not visible to the PC")
        fun of(l: Link) = StatusWords(linkReason(l).replaceFirstChar { it.uppercase() } + " - ")
        val all = listOf(hosting, notVisible) + Link.entries.map(::of)
    }
}

@Composable
private fun StatusNames(usb: UsbState, w: StatusWords, modifier: Modifier = Modifier) = HostedNames(
    usb, w.withModes, modifier, prefix = w.prefix, suffix = w.suffix,
    color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
)

/**
 * Icon and colour for a detected content kind (null = not detected yet). The shape tells disc from disk, the
 * colour of ISOs and disks tells Windows / Linux / data (grey = not known).
 */
private fun kindIcon(img: ImageFile, c: Content?): Pair<ImageVector, Color> = when (c?.kind) {
    Kind.HYBRID_ISO, Kind.ISO -> Icons.Outlined.Album to (familyColor(c.family) ?: TextSecondary)
    Kind.GPT_DISK, Kind.MBR_DISK, Kind.VOLUME, Kind.VHD_FIXED -> Icons.Filled.SdStorage to (familyColor(c.family) ?: TextSecondary)
    Kind.VENTOY -> Icons.Filled.Apps to Warn
    Kind.BLANK -> Icons.Outlined.SdStorage to TextSecondary
    Kind.DMG -> Icons.Filled.Laptop to TextSecondary
    Kind.COMPRESSED -> Icons.Filled.FolderZip to Warn
    Kind.UNSUPPORTED -> Icons.Filled.Block to TextSecondary
    Kind.CHECKSUMS -> Icons.Outlined.Description to TextSecondary
    Kind.UNKNOWN -> Icons.AutoMirrored.Outlined.HelpOutline to TextSecondary
    null -> (if (img.isIso) Icons.Outlined.Album else Icons.Filled.SdStorage) to TextSecondary
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImageRow(
    img: ImageFile,
    content: Content?,
    summary: String?,
    hostedMode: HostMode?,
    driveNo: Int? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val mc = hostedMode?.let { modeColor(it) }
    val shape = RoundedCornerShape(16.dp)
    // A card per image; the hosted one is tinted and outlined in its mode's colour.
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(mc?.copy(alpha = 0.10f)?.compositeOver(MaterialTheme.colorScheme.surfaceContainer)
                ?: MaterialTheme.colorScheme.surfaceContainer)
            .then(if (mc != null) Modifier.border(1.dp, mc.copy(alpha = 0.45f), shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val (icon, tint) = kindIcon(img, content)
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background((mc ?: tint).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = mc ?: tint, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                FileName(img.name, fontWeight = FontWeight.Medium)
                val line = (summary ?: "Checking...") + " - " + formatDate(img.modified)
                val bad = line.indexOf(Detect.TOO_BIG.trim())
                val family = content?.family ?: Family.NONE
                Text(
                    buildAnnotatedString {
                        // The family word in its colour (the word is always there, so colour is never the only sign)
                        if (family != Family.NONE) {
                            withStyle(SpanStyle(color = familyColor(family) ?: TextSecondary, fontWeight = FontWeight.SemiBold)) {
                                append(family.label)
                            }
                            append(" - ")
                        }
                        // "(damaged: ...)" in red so it stands out in a long list
                        if (bad < 0) append(line) else {
                            append(line.substring(0, bad))
                            withStyle(SpanStyle(color = Bad)) { append(Detect.TOO_BIG.trim()) }
                            append(line.substring(bad + Detect.TOO_BIG.trim().length))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(formatSize(img.size), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (hostedMode != null && mc != null) ModeChip(hostedMode, mc, driveNo)
            }
        }
    }
}

/** One row of family filter chips with the number of images for each. */
@Composable
private fun FilterRow(
    selected: FamilyFilter?,
    options: List<FamilyFilter>,
    count: (FamilyFilter) -> Int,
    onPick: (FamilyFilter) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { f ->
            val dot = when (f) {
                FamilyFilter.WINDOWS -> WindowsBlue
                FamilyFilter.LINUX -> LinuxYellow
                FamilyFilter.DATA -> DataTeal
                else -> null
            }
            FilterChip(
                selected = f == selected,
                onClick = { onPick(f) },
                label = { Text("${f.label} ${count(f)}") },
                leadingIcon = dot?.let { c -> { Box(Modifier.size(8.dp).clip(CircleShape).background(c)) } },
                shape = RoundedCornerShape(20.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = AccentSoft, selectedLabelColor = OnAccentSoft,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true, selected = f == selected,
                    borderColor = MaterialTheme.colorScheme.outlineVariant, selectedBorderColor = Accent,
                ),
            )
        }
    }
}

/**
 * Boot menu and BIOS setup, side by side under the family chips. Grey = off, cyan = its page is open (choose the
 * computer), amber = the keyboard is being connected, green with a check mark = on: PhoneDrive waits for the PC or
 * presses the key. Green only when the script on the phone has reported it.
 */
@Composable
private fun BootRow(selected: BootTarget?, session: KeySession, onTap: (BootTarget) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BootTarget.entries.forEach { t ->
            val active = session.active && session.target == t
            val on = active && session.phase != KeyPhase.ADDING
            val tint = when {
                on -> Ok
                active -> Warn
                t == selected -> Accent
                else -> TextSecondary
            }
            val lit = active || t == selected
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                    .background(if (lit) tint.copy(alpha = 0.16f) else Color.Transparent)
                    .border(1.dp, if (lit) tint else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .clickable { onTap(t) }.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when {
                        on -> Icons.Filled.CheckCircle
                        t == BootTarget.BOOT_MENU -> Icons.Outlined.Keyboard
                        else -> Icons.Outlined.Memory
                    },
                    if (on) "On" else null, tint = tint, modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(t.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun ModeChip(mode: HostMode, color: Color, driveNo: Int? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.22f)).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(modeIcon(mode), null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(mode.short + (driveNo?.let { " ($it)" } ?: ""), color = color, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun EmptyState(
    title: String, text: String, top: (@Composable () -> Unit)?, action: String? = null, onAction: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize(), contentAlignment = if (top == null) Alignment.Center else Alignment.TopCenter) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            top?.invoke()
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (action != null) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onAction,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                    ) { Text(action) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HostSheet(
    img: ImageFile,
    content: Content?,
    cdCapped: Boolean?,
    cdromAvailable: Boolean,
    usb: UsbState?,
    twoDrives: Boolean,
    onDismiss: () -> Unit,
    onPick: (HostMode, Int) -> Unit,
) {
    val cdNote = cdromNote(img, content, cdCapped)
    // Only with the option on: a left-over lun.1 with the option off is not offered (it is removed on the next host).
    // Drive 2 can be chosen when it exists, or when PhoneDrive will add it now (nothing hosted yet).
    val showDrives = twoDrives
    val secondReady = usb?.hasSecond == true || usb?.loaded != true
    val firstFree = usb?.luns?.firstOrNull { it.index == 0 }?.loaded != true
    var lun by remember { mutableStateOf(if (!firstFree && showDrives && secondReady) 1 else 0) }
    // Compact: one line per mode (like DriveDroid's host menu), image name and detected content on top.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text("Host image", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp))
            // The name on its own line, cut in the middle, so two long names that differ at the end stay apart.
            // The summary is the same text as the row, so header, row and CD-ROM line never disagree.
            FileName(img.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp).padding(top = 2.dp))
            Text(content?.let { rowSummary(img, it, cdCapped) } ?: "Checking...", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp))
            if (showDrives) {
                // Segmented Drive 1 / Drive 2 switch; "swap" when that drive already holds an image.
                Row(
                    Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.background)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(4.dp)
                        .height(IntrinsicSize.Min),
                ) {
                    listOf(0, 1).forEach { i ->
                        val held = usb?.luns?.firstOrNull { it.index == i }?.file?.substringAfterLast('/')
                        val on = lun == i
                        val enabled = i == 0 || secondReady
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                                .background(if (on) AccentSoft else Color.Transparent)
                                .then(if (on) Modifier.border(1.dp, Accent, RoundedCornerShape(12.dp)) else Modifier)
                                .clickable(enabled = enabled) { lun = i }.padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "Drive ${i + 1}" + (if (!held.isNullOrEmpty()) " - swap" else ""),
                                color = when { on -> OnAccentSoft; enabled -> TextSecondary; else -> TextSecondary.copy(alpha = 0.4f) },
                                fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                if (!secondReady) Text(
                    "Drive 2 is added the next time PhoneDrive switches to mass storage: eject every drive first.",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            // A plain ISO (no partition table) only works as CD-ROM, so CD-ROM goes first for it.
            val order = if (content?.kind == Kind.ISO && cdNote == null) listOf(HostMode.CDROM, HostMode.READ_ONLY, HostMode.WRITABLE)
            else listOf(HostMode.READ_ONLY, HostMode.WRITABLE, HostMode.CDROM)
            order.forEach { m ->
                when {
                    m == HostMode.CDROM && !cdromAvailable -> {}
                    m == HostMode.CDROM && cdNote != null -> SheetOption(m, cdNote, drive = lun) { onPick(it, lun) }
                    else -> SheetOption(m, null, drive = lun) { onPick(it, lun) }
                }
            }
        }
    }
}

@Composable
private fun SheetOption(mode: HostMode, note: String?, padded: Boolean = true, drive: Int = 0, onPick: (HostMode) -> Unit) {
    val c = modeColor(mode)
    // Icon in a tile of the mode's colour, the mode and one line about it (or why it would not work).
    Row(
        Modifier.fillMaxWidth().padding(horizontal = if (padded) 12.dp else 0.dp).clip(RoundedCornerShape(14.dp))
            .clickable { onPick(mode) }.padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = if (note == null) 0.16f else 0.08f)),
            contentAlignment = Alignment.Center,
        ) { Icon(modeIcon(mode), null, tint = if (note == null) c else c.copy(alpha = 0.5f), modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(mode.label + if (drive > 0) " on Drive ${drive + 1}" else "", fontWeight = FontWeight.Medium,
                color = if (note == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                note ?: when (mode) {
                    HostMode.READ_ONLY -> "The PC can read it, never change it"
                    HostMode.WRITABLE -> "The PC can change the image"
                    HostMode.CDROM -> "A CD/DVD drive - for ISOs"
                },
                style = MaterialTheme.typography.bodySmall, color = TextSecondary,
            )
        }
    }
}

/**
 * Partition table to keep when the image is erased to its full size, or null when that choice is not offered:
 * a GPT or MBR disk with one partition, or a file system without a table. Ventoy, ISOs and disks with
 * more partitions only grow.
 */
private fun eraseTable(c: Content): FsLayout.Table? = when {
    c.kind == Kind.GPT_DISK && c.partitions == 1 -> FsLayout.Table.GPT
    c.kind == Kind.MBR_DISK && c.partitions == 1 -> FsLayout.Table.MBR
    c.kind == Kind.VOLUME -> FsLayout.Table.NONE
    else -> null
}

/** One choice with a radio button, its title and a short text under it. */
@Composable
private fun ChoiceRow(selected: Boolean, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.padding(top = 12.dp)) {
            Text(title)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun notHostableText(c: Content): String = when (c.kind) {
    Kind.COMPRESSED -> "${c.summary}.\n\nThe PC cannot read a compressed file as a drive, and PhoneDrive cannot unpack " +
        "7-Zip files (the format cannot be read from start to end in one go). Unpack it to an .img or .iso on the PC or " +
        "with a file manager on the phone, then host that file."
    Kind.CHECKSUMS -> "This is a checksum list, not an image. Long-press an image and choose \"Verify against " +
        "checksum list\" to compare the image with it."
    else -> "${c.summary}.\n\nThis kind of file is not a disk image the PC can use over USB."
}

/** Why CD-ROM will not work for this image, or null when it will. */
private fun cdromNote(img: ImageFile, c: Content?, cdCapped: Boolean?): String? = when {
    c != null && !c.cdromUseful -> "drive will be empty - not an ISO"
    img.size < CD_MIN_BYTES -> "too small for CD-ROM (under 600 KB)"
    img.size > CD_CAP_BYTES && cdCapped == true -> "this kernel shows only the first 2.3 GB - use Read-only USB"
    img.size > CD_CAP_BYTES && cdCapped == null -> "may show only the first 2.3 GB on this kernel"
    else -> null
}

/** Row subtitle: the detected content, adjusted when CD-ROM cannot work on this kernel. */
private fun rowSummary(img: ImageFile, c: Content, cdCapped: Boolean?): String {
    val big = img.size > CD_CAP_BYTES && cdCapped == true
    return when {
        c.kind == Kind.HYBRID_ISO && big -> "Hybrid ISO - use Read-only USB"
        c.kind == Kind.ISO && big -> "ISO image - too big for CD-ROM on this kernel"
        c.kind == Kind.ISO && img.size < CD_MIN_BYTES -> "ISO image - too small for CD-ROM"
        else -> c.summary
    }
}
