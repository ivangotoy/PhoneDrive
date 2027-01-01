package com.nikakvo.phonedrive.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nikakvo.phonedrive.PhoneDriveApp
import com.nikakvo.phonedrive.data.ChecksumType
import com.nikakvo.phonedrive.data.Content
import com.nikakvo.phonedrive.data.Detect
import com.nikakvo.phonedrive.data.Expected
import com.nikakvo.phonedrive.data.FamilyFilter
import com.nikakvo.phonedrive.data.SortBy
import com.nikakvo.phonedrive.data.ImageFile
import com.nikakvo.phonedrive.data.FsLayout
import com.nikakvo.phonedrive.data.Images
import com.nikakvo.phonedrive.data.ListCheck
import com.nikakvo.phonedrive.data.Packed
import com.nikakvo.phonedrive.data.Unpack
import com.nikakvo.phonedrive.data.UnpackPlan
import com.nikakvo.phonedrive.data.Settings
import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.usb.BootKey
import com.nikakvo.phonedrive.usb.BootTarget
import com.nikakvo.phonedrive.usb.Brand
import com.nikakvo.phonedrive.usb.Gadget
import com.nikakvo.phonedrive.usb.HostController
import com.nikakvo.phonedrive.usb.HostMode
import com.nikakvo.phonedrive.usb.Key
import com.nikakvo.phonedrive.usb.KeyPhase
import com.nikakvo.phonedrive.usb.KeySession
import com.nikakvo.phonedrive.usb.UsbMonitor
import com.nikakvo.phonedrive.usb.UsbState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Startup { CHECKING, NO_ROOT, NO_GADGET, READY }

/** A long-running job shown in a dialog (create, resize, checksum). */
/**
 * A running job. [progress] 0..1 = a bar with real progress (steps done of all steps), null = spinner only;
 * [step] = the step that runs now.
 */
data class Busy(val title: String, val cancellable: Boolean, val progress: Float? = null, val step: String? = null)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = PhoneDriveApp.prefs

    val usb: StateFlow<UsbState?> = UsbMonitor.state
    val settings: StateFlow<Settings> = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    private val kernelFlow = MutableStateFlow<String?>(null)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val cdCapped: StateFlow<Boolean?> = kernelFlow
        .flatMapLatest { k -> if (k == null) flowOf(null) else prefs.cdCapped(k) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val created: StateFlow<Set<String>> = prefs.createdImages.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _startup = MutableStateFlow(Startup.CHECKING)
    val startup = _startup.asStateFlow()

    private val _images = MutableStateFlow<List<ImageFile>>(emptyList())
    val images = _images.asStateFlow()

    private val _listError = MutableStateFlow<String?>(null)
    val listError = _listError.asStateFlow()

    private val _hasCdrom = MutableStateFlow(true)
    val hasCdrom = _hasCdrom.asStateFlow()

    private val _hasNofua = MutableStateFlow(true)
    val hasNofua = _hasNofua.asStateFlow()

    private val _hasMaxSpeed = MutableStateFlow(true)
    val hasMaxSpeed = _hasMaxSpeed.asStateFlow()

    private val _hasKeyboard = MutableStateFlow(true)
    val hasKeyboard = _hasKeyboard.asStateFlow()

    /** Detected content per image (key: root path). Cached by path + size + mtime. */
    private val _contents = MutableStateFlow<Map<String, Content>>(emptyMap())
    val contents = _contents.asStateFlow()
    private val detectCache = HashMap<String, Pair<String, Content>>()
    private var detectJob: Job? = null

    private val _free = MutableStateFlow<Long?>(null)
    val free = _free.asStateFlow()

    private val _busy = MutableStateFlow<Busy?>(null)
    val busy = _busy.asStateFlow()

    /** One-shot messages for the snackbar. */
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    /** A file name for a message: long ones are cut in the middle, or they push the message off a low screen. */
    private fun short(name: String) = NameCut.middle(name, 40)

    private fun say(text: String?) { if (!text.isNullOrBlank()) _messages.trySend(text) }

    init {
        start()
        // After an eject (from the app, the notification or the tile) the PC may have changed the image
        // (writable host, format): reload the list so size, date and the content line are read again.
        // Unchanged files come from the detection cache, so this is cheap.
        viewModelScope.launch {
            var last = emptySet<String>()
            UsbMonitor.state.collect { s ->
                val f = s?.drives?.map { it.file }?.toSet() ?: return@collect
                if ((last - f).isNotEmpty() && _startup.value == Startup.READY) refresh()
                last = f
            }
        }
    }

    fun start() {
        viewModelScope.launch {
            _startup.value = Startup.CHECKING
            if (!RootShell.hasRoot()) { _startup.value = Startup.NO_ROOT; return@launch }
            val paths = Gadget.paths()
            if (paths == null) { _startup.value = Startup.NO_GADGET; return@launch }
            _hasCdrom.value = paths.hasCdrom
            _hasNofua.value = paths.hasNofua
            _hasMaxSpeed.value = paths.hasMaxSpeed
            _hasKeyboard.value = paths.hasKeyboard
            kernelFlow.value = Gadget.kernel()
            _startup.value = Startup.READY
            runShortcut()
            // No folder is made by itself: on the first start the user chooses or creates one.
            refresh()
            // An image may still be hosted from before (app was closed); bring the notification back.
            val s = Gadget.readState()
            if (s.loaded) HostController.ensureService(getApplication())
            // A boot key from before may still be waiting for the PC.
            if (s.keyboard) {
                BootKey.adopt()
                // The PC ejected the last image while the app was away (fork): no service runs that would stop the key.
                if (s.luns.isNotEmpty() && !s.loaded) BootKey.ejected()
            }
        }
    }

    /**
     * Retry on the "Root access required" screen. KernelSU/SukiSU give root only to app processes started after
     * root was allowed: a process that started while it was off stays without root. So when root is still missing,
     * [restart] restarts the app process (one tap = one restart, no loop).
     */
    fun retry(restart: () -> Unit) {
        viewModelScope.launch {
            _startup.value = Startup.CHECKING
            if (RootShell.hasRoot()) start() else restart()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val dir = prefs.current().imageDir
            if (dir.isEmpty()) {
                _images.value = emptyList(); _listError.value = null; _free.value = null
                return@launch
            }
            Images.list(dir)
                .onSuccess { _images.value = it; _listError.value = null; detectAll(it) }
                .onFailure { _images.value = emptyList(); _listError.value = it.message }
            _free.value = Images.freeSpace(dir)
        }
    }

    /** Detects the content of every image in the background, reusing results for unchanged files. */
    private fun detectAll(list: List<ImageFile>) {
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            val known = HashMap<String, Content>()
            list.forEach { img -> detectCache[img.rootPath]?.takeIf { it.first == key(img) }?.let { known[img.rootPath] = it.second } }
            _contents.value = known.toMap()
            for (img in list) {
                if (known.containsKey(img.rootPath)) continue
                val c = runCatching { Detect.detect(img) }.getOrNull() ?: continue
                detectCache[img.rootPath] = key(img) to c
                known[img.rootPath] = c
                _contents.value = known.toMap()
            }
        }
    }

    private fun key(img: ImageFile) = "${img.size}|${img.modified}"

    /** Compares the image with the checksum list next to it. [onResult] gets (expected, actual) or null + message. */
    fun verify(img: ImageFile, onResult: (Expected, String) -> Unit) {
        viewModelScope.launch {
            val exp = Images.findExpected(img, _images.value)
            if (exp == null) {
                val lists = _images.value.filter { Detect.isChecksumFile(it.name) }.map { it.name }
                if (lists.isEmpty()) {
                    say("No checksum found for ${short(img.name)}. Put the official SHA256SUMS, or a .sha256 file with the name of the image, into the same folder.")
                    return@launch
                }
                // No line has this name (the image was renamed after download): calculate the checksum once and
                // look it up among ALL checksums of the lists here.
                val listed = Images.allListed(_images.value)
                val type = listed.maxByOrNull { (t, m) -> m.size * 10 + (if (t == ChecksumType.SHA256) 1 else 0) }?.key
                if (type == null) { say("The checksum lists here have no lines PhoneDrive can read."); return@launch }
                _busy.value = Busy("Calculating ${type.label} of ${img.name} to find it in ${lists.size} list(s)...", cancellable = true)
                checksumWithProgress(img, type)
                    .onSuccess { actual ->
                        val hit = listed[type]?.get(actual.lowercase())
                        val shown = lists.take(3).joinToString(", ") + if (lists.size > 3) ", ..." else ""
                        val e = if (hit != null) Expected(type, actual.lowercase(), hit.second, listedName = hit.first)
                        else Expected(type, "", shown)
                        onResult(e, actual.lowercase())
                    }
                    .onFailure { say(it.message) }
                _busy.value = null
                return@launch
            }
            // Every list that names the image must agree (fork).
            ListCheck.of(img, _images.value) { type ->
                _busy.value = Busy("Checking ${img.name} against ${exp.source}...", cancellable = true)
                checksumWithProgress(img, type)
            }
                ?.onSuccess { (e, actual) -> onResult(e, actual) }
                ?.onFailure { say(it.message) }
            _busy.value = null
        }
    }

    fun host(img: ImageFile, mode: HostMode, lun: Int = 0) {
        viewModelScope.launch {
            HostController.host(getApplication(), img.rootPath, mode, lun)
                .onSuccess { warn -> say(warn ?: "Hosting ${short(img.name)} (${mode.short}" + (if (lun > 0) ", Drive ${lun + 1})" else ")")) }
                .onFailure { say(it.message) }
        }
    }

    /** Ejects drive [lun], or every drive when null. */
    fun eject(lun: Int? = null) {
        viewModelScope.launch {
            HostController.eject(lun)
                .onSuccess { say("Ejected") }
                .onFailure { say(it.message) }
        }
    }

    /** Creates an empty image. Calls [onCreated] with the new file so the screen can offer to host it. */
    fun create(
        fileName: String, size: Long, fs: FsLayout.Fs?, table: FsLayout.Table, label: String,
        onError: (String) -> Unit, onCreated: (ImageFile) -> Unit,
    ) {
        // With a file system or a table: whole MiB, so the partition (from 1 MiB) ends on a MiB boundary too.
        val bytes = if (fs == null && table == FsLayout.Table.NONE) size else size - size % (1024L * 1024)
        val title = when {
            fs == null && table == FsLayout.Table.NONE -> "Creating $fileName..."
            fs == null -> "Creating $fileName with a ${table.label} partition table..."
            table == FsLayout.Table.NONE -> "Creating $fileName with ${fs.label}, no partition table..."
            else -> "Creating $fileName with ${table.label} and ${fs.label}..."
        }
        val steps = Images.formatSteps(fs, table)
        viewModelScope.launch {
            if (prefs.current().imageDir.isEmpty()) { onError("Choose an images folder first (Settings - Images folder)."); return@launch }
            _busy.value = Busy(title, cancellable = false, progress = 0f, step = null)
            val dir = prefs.current().imageDir
            Images.createFormatted(dir, fileName, bytes, fs, table, label, getApplication<Application>().cacheDir) { i ->
                _busy.value = Busy(title, false, progress = i.toFloat() / steps.size,
                    step = "Step ${i + 1} of ${steps.size}: ${steps[i]}")
            }
                .onSuccess { path ->
                    // Every step has finished: show the full bar for a moment, then the "Image created" dialog.
                    _busy.value = Busy(title, false, progress = 1f, step = "Done - the image is ready")
                    delay(500)
                    prefs.addCreated(path)
                    refresh()
                    onCreated(ImageFile(path, fileName, bytes, System.currentTimeMillis() / 1000))
                }
                .onFailure { onError(it.message ?: "Creating the image failed.") }
            _busy.value = null
        }
    }

    fun grow(img: ImageFile, bytes: Long) {
        viewModelScope.launch {
            _busy.value = Busy("Resizing ${img.name}...", cancellable = false)
            Images.grow(img.rootPath, bytes)
                .onSuccess { say("${short(img.name)} is now ${formatSize(bytes)}") }
                .onFailure { say(it.message) }
            _busy.value = null
            refresh()
        }
    }

    /**
     * Resize with "Erase and use the full size": grows [img] to [size] and makes a new [table] + [fs] (null = an
     * empty partition, or all zeros with no table) over the whole size. Progress like Create image.
     */
    fun reformat(img: ImageFile, size: Long, fs: FsLayout.Fs?, table: FsLayout.Table, label: String) {
        val bytes = if (fs == null && table == FsLayout.Table.NONE) size else size - size % (1024L * 1024)
        val title = "Erasing ${img.name} and growing it to ${formatSize(bytes)}..."
        val steps = Images.formatSteps(fs, table)
        viewModelScope.launch {
            _busy.value = Busy(title, cancellable = false, progress = 0f, step = null)
            Images.reformat(img.rootPath, bytes, fs, table, label, getApplication<Application>().cacheDir) { i ->
                _busy.value = Busy(title, false, progress = i.toFloat() / steps.size,
                    step = "Step ${i + 1} of ${steps.size}: ${steps[i]}")
            }
                .onSuccess {
                    // Made by PhoneDrive now: hosting it Writable needs no checksum warning.
                    prefs.addCreated(img.rootPath)
                    _busy.value = Busy(title, false, progress = 1f, step = "Done")
                    delay(500)
                    say("${short(img.name)} is now ${formatSize(bytes)}, " + when {
                        fs != null -> "empty ${fs.label}"
                        table == FsLayout.Table.NONE -> "blank"
                        else -> "one empty partition - format it on the PC"
                    })
                }
                .onFailure { say(it.message) }
            _busy.value = null
            refresh()
        }
    }

    /** Drive label of the image's file system (FAT32 / exFAT), "" when there is none. */
    suspend fun labelOf(img: ImageFile, c: Content): String {
        val fs = c.fileSystems.firstOrNull() ?: return ""
        return runCatching { Images.currentLabel(img.rootPath, c.partStart, fs) }.getOrDefault("")
    }

    fun rename(img: ImageFile, newName: String) {
        viewModelScope.launch {
            Images.rename(img.rootPath, newName)
                .onSuccess {
                    prefs.renameCreated(img.rootPath, it)
                    Shortcuts.renamed(getApplication(), img.rootPath, it)
                    say("Renamed to ${short(newName)}")
                }
                .onFailure { say(it.message) }
            refresh()
        }
    }

    fun delete(img: ImageFile) {
        viewModelScope.launch {
            Images.delete(img.rootPath)
                .onSuccess {
                    prefs.removeCreated(img.rootPath)
                    say("Deleted ${short(img.name)}")
                }
                .onFailure { say(it.message) }
            refresh()
        }
    }

    fun checksum(img: ImageFile, type: ChecksumType, onResult: (String) -> Unit) {
        viewModelScope.launch {
            _busy.value = Busy("Calculating ${type.label} of ${img.name}...", cancellable = true)
            checksumWithProgress(img, type)
                .onSuccess(onResult)
                .onFailure { say(it.message) }
            _busy.value = null
        }
    }

    /** [Images.checksum] with a progress bar under the current dialog title (fork, [ChecksumProgress]). */
    private suspend fun checksumWithProgress(img: ImageFile, type: ChecksumType): Result<String> {
        val title = _busy.value?.title.orEmpty()
        return ChecksumProgress.track(img.rootPath, img.size, { p, step -> _busy.value = Busy(title, true, p, step) }) {
            Images.checksum(img.rootPath, type)
        }
    }

    fun cancelBusy() {
        Unpack.cancel()
        viewModelScope.launch { Images.cancelJob() }
    }

    /** What unpacking [img] will do (name, size, free space), or why it cannot. */
    suspend fun unpackPlan(img: ImageFile, packed: Packed, zipEntry: String? = null): Result<UnpackPlan> =
        Unpack.plan(img, packed, images.value.map { it.name }, prefs.current().imageDir, zipEntry)

    /** Unpacks [img] into an image next to it, with progress and Cancel. [deleteAfter] removes [img] when done. */
    fun unpack(img: ImageFile, plan: UnpackPlan, deleteAfter: Boolean) {
        viewModelScope.launch {
            val title = "Unpacking ${img.name}..."
            _busy.value = Busy(title, cancellable = true, progress = 0f, step = null)
            Unpack.run(getApplication(), img, plan) { read, total, written ->
                val (progress, step) = UnpackProgress.of(plan.packed, plan.size, read, total, written)
                _busy.value = Busy(title, cancellable = true, progress = progress, step = step)
            }
                .onSuccess {
                    _busy.value = Busy(title, false, progress = 1f, step = "Done - ${plan.outName} is ready")
                    delay(500)
                    // Says "deleted" only when it was, as Delete does (fork).
                    val deleted = if (deleteAfter) Images.delete(img.rootPath)
                        .onSuccess { prefs.removeCreated(img.rootPath) }
                        .fold({ ", ${short(img.name)} deleted" }, { ", ${short(img.name)} could not be deleted: ${it.message}" }) else ""
                    say("Unpacked to ${short(plan.outName)}$deleted")
                }
                .onFailure { say(it.message) }
            _busy.value = null
            refresh()
        }
    }

    fun setImageDir(dir: String) {
        viewModelScope.launch {
            prefs.setImageDir(dir)
            Images.ensureDir(dir)
            refresh()
        }
    }

    fun setKeepAwake(v: Boolean) { viewModelScope.launch { prefs.setKeepAwake(v) } }
    fun setFastWrites(v: Boolean) { viewModelScope.launch { prefs.setFastWrites(v) } }
    fun setSortBy(v: SortBy) { viewModelScope.launch { prefs.setSortBy(v) } }
    fun setTwoDrives(v: Boolean) { viewModelScope.launch { prefs.setTwoDrives(v) } }
    fun setUsbSpeed(v: String) { viewModelScope.launch { prefs.setUsbSpeed(v) } }

    /** Boot menu / BIOS setup shown on the main screen in place of the list, null = the list (always at the start). */
    private val _bootPage = MutableStateFlow<BootTarget?>(null)
    val bootPage = _bootPage.asStateFlow()
    fun setBootPage(v: BootTarget?) { _bootPage.value = v }

    /** The list of computer brands is open on the Boot menu / BIOS setup page. */
    private val _pickBrand = MutableStateFlow(false)
    val pickBrand = _pickBrand.asStateFlow()
    fun setPickBrand(v: Boolean) { _pickBrand.value = v }

    /**
     * A tap on Boot menu or BIOS setup: the first opens its page (choose the computer), the second turns the boot
     * key on, the third turns it off. From the list the first tap always opens the page, so nothing goes off by accident.
     */
    fun tapBoot(t: BootTarget) {
        val s = BootKey.session.value
        val brand = Brand.of(settings.value.bootBrand)
        val u = usb.value
        when {
            _bootPage.value != t -> _bootPage.value = t
            s.active && s.target == t -> stopBootKey()
            !_hasKeyboard.value -> say("This kernel has no USB keyboard support.")
            brand == null -> _pickBrand.value = true
            u?.loaded != true || !u.linked -> say("Host an image first, then tap ${t.label} again.")
            else -> bootKey(brand, t)
        }
    }

    // Boot key: the phone as a USB keyboard.
    val keySession: StateFlow<KeySession> = BootKey.session
    fun setBootBrand(v: Brand) { viewModelScope.launch { prefs.setBootBrand(v.name) } }
    fun bootKey(brand: Brand, target: BootTarget, now: Boolean = false) {
        viewModelScope.launch { BootKey.start(target, brand.plan(target), now).onFailure { say(it.message) } }
    }
    /** Does not wait for the PC any longer: presses the keys of the running boot key right away. */
    fun bootKeyNow() {
        val s = BootKey.session.value
        val target = s.target ?: return
        val plan = s.plan ?: return
        viewModelScope.launch { BootKey.start(target, plan, now = true).onFailure { say(it.message) } }
    }
    /**
     * Off. While PhoneDrive only waits, the keyboard goes too. Once keys were sent it stays: the PC may be starting
     * from the drive, and taking the keyboard away re-connects the drive.
     */
    fun stopBootKey() {
        viewModelScope.launch {
            val phase = BootKey.session.value.phase
            // The second it takes to connect cannot be cut short.
            if (phase == KeyPhase.ADDING) return@launch
            if (phase == KeyPhase.WAIT_RESTART || phase == KeyPhase.WAIT_START) BootKey.remove().onFailure { say(it.message) }
            else BootKey.stop()
        }
    }
    fun connectKeyboard() { viewModelScope.launch { BootKey.connect().onFailure { say(it.message) } } }
    fun removeKeyboard() { viewModelScope.launch { BootKey.remove().onFailure { say(it.message) } } }
    fun pressKey(key: Key) { viewModelScope.launch { BootKey.press(key).onFailure { say(it.message) } } }

    fun shortcutsSupported() = Shortcuts.supported(getApplication())

    /** Asks the launcher to add a "Host <image>" shortcut to the home screen. */
    fun pinShortcut(img: ImageFile, mode: HostMode) {
        viewModelScope.launch {
            if (!Shortcuts.pin(getApplication(), img, mode, prefs.shortcutToken()))
                say("This home screen app does not support shortcuts.")
            // The launcher may still refuse it silently (HyperOS asks first and says no after a few seconds).
            else say("If no icon appears, allow PhoneDrive to add home screen shortcuts in its app settings.")
        }
    }

    /** A "Host <image>" shortcut was tapped: hosts the image once PhoneDrive is ready (root checked). */
    private var pendingShortcut: android.content.Intent? = null
    /** Counts shortcut taps, so the activity can go back to the main screen for each one. */
    private val _shortcutTaps = MutableStateFlow(0)
    val shortcutTaps = _shortcutTaps.asStateFlow()
    fun onShortcut(intent: android.content.Intent?) {
        if (intent?.action != Shortcuts.ACTION_HOST) return
        _shortcutTaps.value += 1
        _bootPage.value = null
        pendingShortcut = intent
        if (_startup.value == Startup.READY) runShortcut()
    }

    private fun runShortcut() {
        val intent = pendingShortcut ?: return
        pendingShortcut = null
        viewModelScope.launch {
            val (path, mode) = Shortcuts.parse(intent, prefs.existingShortcutToken()) ?: return@launch
            val name = path.substringAfterLast('/')
            if (!RootShell.run("[ -f ${RootShell.q(path)} ]").ok) {
                say("${short(name)} was not found. It was renamed, moved or deleted: remove this shortcut.")
                return@launch
            }
            if (usb.value?.lunOf(path)?.mode == mode) { say("${short(name)} is already hosted (${mode.short})"); return@launch }
            HostController.host(getApplication(), path, mode)
                .onSuccess { warn -> say(warn ?: "Hosting ${short(name)} (${mode.short})") }
                .onFailure { say(it.message) }
        }
    }

    /** Family filter of the list: only for this run of the app, it always starts with All. */
    private val _filter = MutableStateFlow(FamilyFilter.ALL)
    val filter = _filter.asStateFlow()
    fun setFilter(v: FamilyFilter) { _filter.value = v }

    suspend fun subDirs(dir: String) = Images.subDirs(dir)

    /** Makes the folder [name] inside [parent] (owner and SELinux label like a normal user folder). */
    suspend fun createFolder(parent: String, name: String): Result<String> {
        val path = "$parent/$name"
        return Images.ensureDir(path).map { path }
    }

    suspend fun currentDir() = prefs.settings.first().imageDir
}
