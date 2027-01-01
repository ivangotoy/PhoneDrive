package com.nikakvo.phonedrive.usb

import com.nikakvo.phonedrive.BuildConfig
import com.nikakvo.phonedrive.root.RootShell
import com.nikakvo.phonedrive.root.RootShell.q
import kotlinx.coroutines.delay

enum class HostMode(val label: String, val short: String) {
    READ_ONLY("Read-only USB", "Read-only"),
    WRITABLE("Writable USB", "Writable"),
    CDROM("CD-ROM", "CD-ROM"),
}

/** Where the USB mass storage function of this phone lives in configfs. */
data class GadgetPaths(
    val gadget: String,      // e.g. /config/usb_gadget/g1
    val function: String,    // e.g. /config/usb_gadget/g1/functions/mass_storage.0
    val lun: String,         // e.g. .../mass_storage.0/lun.0
    val hasCdrom: Boolean,
    val hasForcedEject: Boolean,
    /** lun.N/nofua exists: the kernel can ignore the PC's "write through" (FUA) requests. */
    val hasNofua: Boolean = false,
    /** The gadget has a writable max_speed (the USB speed the phone offers to the PC). */
    val hasMaxSpeed: Boolean = false,
    /** False only when the kernel's own configuration says it has no USB keyboard function (f_hid). */
    val hasKeyboard: Boolean = true,
) {
    fun lunPath(i: Int) = "$function/lun.$i"
}

/** One drive (LUN) of the mass storage function: Drive [index] + 1 in the app. */
data class Lun(
    val index: Int,
    val file: String = "",          // root path of the loaded image, "" = empty
    val readOnly: Boolean = false,
    val cdrom: Boolean = false,
    /** nofua = 1: fast writes (the phone does not flush every forced write at once). */
    val nofua: Boolean = false,
) {
    val loaded get() = file.isNotEmpty()
    val mode: HostMode?
        get() = when {
            !loaded -> null
            cdrom -> HostMode.CDROM
            readOnly -> HostMode.READ_ONLY
            else -> HostMode.WRITABLE
        }
    val label get() = "Drive ${index + 1}"
}

/** Real USB state, read straight from configfs and sysfs. Nothing here is guessed. */
data class UsbState(
    val supported: Boolean = false,
    /** lun.0, and lun.1 when the second drive exists. */
    val luns: List<Lun> = emptyList(),
    val udc: String = "",           // USB controller the gadget is bound to, "" = unbound
    val udcState: String = "",      // "configured" = the PC has set the device up
    val speed: String = "",         // current_speed, e.g. high-speed / super-speed
    val maxSpeed: String = "",
    val linked: Boolean = false,    // mass storage function is part of the active USB configuration
    val keyboard: Boolean = false,  // PhoneDrive's USB keyboard is part of it too (Boot key)
    val usbConfig: String = "",     // sys.usb.config
    val power: String = "",         // /sys/class/power_supply/usb/online: "1" = USB power present, "" = not readable
    /** Set by [UsbMonitor]: power without a data link has lasted long enough to call it [Link.POWER_ONLY]. */
    val powerOnlySettled: Boolean = false,
    /** Set by [UsbMonitor]: with USB power in, the link state changed again and again in the last seconds. */
    val unstable: Boolean = false,
    /** Set by [UsbMonitor] for a moment: keep showing this link through a short gap (see [LinkTracker]). */
    val hold: Link? = null,
) {
    /** The drives that hold an image. */
    val drives get() = luns.filter { it.loaded }
    val loaded get() = drives.isNotEmpty()
    /** The first loaded drive's image and mode (for the single-line banner, notification and tile). */
    val file get() = drives.firstOrNull()?.file.orEmpty()
    val mode: HostMode? get() = drives.firstOrNull()?.mode
    /** The drive [rootFile] is loaded on, or null. */
    fun lunOf(rootFile: String): Lun? = drives.firstOrNull { it.file == rootFile }
    /** lun.1 exists (Two drives at once). */
    val hasSecond get() = luns.any { it.index == 1 }
    /** File name(s) of what is hosted: "a.iso", or "a.iso + b.img" with two drives. */
    val names get() = drives.joinToString(" + ") { it.file.substringAfterLast('/') }
    /** The image is loaded AND the phone is presenting the drive on the USB port. */
    val exposed get() = loaded && linked && udc.isNotEmpty()
    /**
     * A USB data link to a host is up: the controller state says the host has reset/addressed/configured it.
     * Only the state counts - dwc3 keeps an old current_speed after a soft disconnect.
     */
    val dataLink get() = udcState in LINK_STATES
    /** An image is loaded and the cable is in: the phone has to stay awake for the PC. */
    val cabled get() = loaded && link != Link.NO_CABLE
    val pcReady get() = udcState == "configured"
    /** USB power, controller bound, no data link (raw, before [UsbMonitor] waits to see that it lasts). */
    val powerNoData get() = udc.isNotEmpty() && !dataLink && power == "1"
    /** The one connection state every screen, the banner and the notification show. */
    val link: Link
        get() = hold ?: when {
            unstable && power == "1" -> Link.DROPPING
            udc.isEmpty() -> if (power == "1") Link.RECONNECTING else Link.NO_CABLE
            pcReady -> Link.CONNECTED
            dataLink -> Link.WAITING
            power == "1" -> if (powerOnlySettled) Link.POWER_ONLY else Link.WAITING
            else -> Link.NO_CABLE
        }
}

private val LINK_STATES = setOf("default", "addressed", "configured", "suspended")

/** Connection to the PC, from real values only (UDC binding, UDC state, USB power). */
enum class Link {
    /** The PC has set the device up. */
    CONNECTED,
    /** A data link is up, or the cable was just plugged in: the PC has not finished setting the device up. */
    WAITING,
    /** The controller is unbound for a moment while the phone's USB service re-attaches it (cable in). */
    RECONNECTING,
    /** USB power for a few seconds already, but no data link: a charger or a charge-only cable. */
    POWER_ONLY,
    /** USB power stays, but the link keeps dropping (bad cable/port, or something re-switching USB). */
    DROPPING,
    /** No USB power and no data link. */
    NO_CABLE,
}

/** [cdCapped]: after a CD-ROM host of an image larger than [CD_CAP_BYTES]: true = the kernel cut it, false = full size. */
data class HostOutcome(
    val prevUsbConfig: String?, val warning: String?, val cdCapped: Boolean? = null,
    /** max_speed before PhoneDrive changed it (only when it changed it), to put back on eject. */
    val speed0: String? = null,
)

/** max_speed values the USB speed setting offers (kernel names), fastest first. */
val SPEEDS = listOf("super-speed-plus", "super-speed", "high-speed")

/** Mainline f_mass_storage shows at most 256*60*75-1 sectors (about 2.36 GB) of a CD-ROM image. */
const val CD_CAP_BYTES = 1151999L * 2048
/** The kernel refuses CD-ROM images smaller than 300 sectors. */
const val CD_MIN_BYTES = 300L * 2048

object Gadget {

    @Volatile private var cached: GadgetPaths? = null
    @Volatile private var kernelId: String? = null

    /** Kernel release + build string; changes whenever another kernel is flashed. */
    suspend fun kernel(): String = kernelId ?: RootShell.run("uname -r -v").text.trim().also { kernelId = it }

    /** Finds the mass storage function, preferring the gadget that is bound to the USB controller. */
    suspend fun paths(): GadgetPaths? {
        cached?.let { return it }
        val r = RootShell.run(
            """
            for c in /config /sys/kernel/config; do [ -d ${'$'}c/usb_gadget ] && break; done
            best=""
            for g in ${'$'}c/usb_gadget/*; do
              for f in ${'$'}g/functions/mass_storage.*; do
                [ -d "${'$'}f/lun.0" ] || continue
                if [ -n "${'$'}(cat ${'$'}g/UDC 2>/dev/null)" ]; then best="${'$'}g|${'$'}f"; break 2; fi
                [ -z "${'$'}best" ] && best="${'$'}g|${'$'}f"
              done
            done
            [ -n "${'$'}best" ] || exit 1
            echo "${'$'}best"
            L="${'$'}{best#*\|}/lun.0"  # \| : a bare | in the pattern is not matched by mksh
            [ -e "${'$'}L/cdrom" ] && echo cdrom=1 || echo cdrom=0
            [ -e "${'$'}L/forced_eject" ] && echo forced=1 || echo forced=0
            [ -e "${'$'}L/nofua" ] && echo nofua=1 || echo nofua=0
            [ -e "${'$'}{best%%\|*}/max_speed" ] && echo maxspeed=1 || echo maxspeed=0
            # Only reads the kernel configuration: trying to make the function can crash some kernels.
            k=${'$'}(zcat /proc/config.gz 2>/dev/null | grep -E 'CONFIG_USB_CONFIGFS(_F_HID)?[ =]')
            case "${'$'}k" in *CONFIG_USB_CONFIGFS_F_HID=[ym]*) ;; *CONFIG_USB_CONFIGFS=*) echo keyboard=0 ;; esac
            """.trimIndent()
        )
        if (!r.ok || r.out.isEmpty()) return null
        val (g, f) = r.out[0].split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        if (f.isEmpty()) return null
        return GadgetPaths(
            gadget = g,
            function = f,
            lun = "$f/lun.0",
            hasCdrom = r.out.contains("cdrom=1"),
            hasForcedEject = r.out.contains("forced=1"),
            hasNofua = r.out.contains("nofua=1"),
            hasMaxSpeed = r.out.contains("maxspeed=1"),
            hasKeyboard = !r.out.contains("keyboard=0"),
        ).also { cached = it }
    }

    suspend fun readState(): UsbState {
        val p = paths() ?: return UsbState(supported = false)
        val fn = p.function.substringAfterLast('/')
        val r = RootShell.run(
            """
            G=${q(p.gadget)}; F=${q(p.function)}
            U=${'$'}(cat ${'$'}G/UDC 2>/dev/null)
            for i in 0 1; do
              L=${'$'}F/lun.${'$'}i
              [ -d ${'$'}L ] || continue
              echo "lun${'$'}i=1"
              printf '%s\n' "file${'$'}i=${'$'}(cat ${'$'}L/file 2>/dev/null)"
              echo "ro${'$'}i=${'$'}(cat ${'$'}L/ro 2>/dev/null)"
              echo "cdrom${'$'}i=${'$'}(cat ${'$'}L/cdrom 2>/dev/null)"
              echo "nofua${'$'}i=${'$'}(cat ${'$'}L/nofua 2>/dev/null)"
            done
            echo "udc=${'$'}U"
            if [ -n "${'$'}U" ]; then
              echo "udcstate=${'$'}(cat /sys/class/udc/${'$'}U/state 2>/dev/null)"
              echo "speed=${'$'}(cat /sys/class/udc/${'$'}U/current_speed 2>/dev/null)"
              echo "maxspeed=${'$'}(cat /sys/class/udc/${'$'}U/maximum_speed 2>/dev/null)"
            fi
            linked=0
            for c in ${'$'}G/configs/*; do
              for l in ${'$'}c/*; do
                [ -L "${'$'}l" ] || continue
                case "${'$'}(readlink "${'$'}l")" in */${fn}) linked=1 ;; esac
              done
            done
            echo "linked=${'$'}linked"
            for l in ${'$'}G/configs/*/${KeyScripts.NAME}; do [ -L "${'$'}l" ] && echo "keyboard=1"; done
            echo "usbconfig=${'$'}(getprop sys.usb.config)"
            echo "power=${'$'}(cat /sys/class/power_supply/usb/online 2>/dev/null)"
            """.trimIndent()
        )
        val kv = r.out.mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1).trim()
        }.toMap()
        return UsbState(
            supported = true,
            luns = (0..1).filter { kv["lun$it"] == "1" }.map {
                Lun(it, kv["file$it"].orEmpty(), kv["ro$it"] == "1", kv["cdrom$it"] == "1", kv["nofua$it"] == "1")
            },
            udc = kv["udc"].orEmpty(),
            udcState = kv["udcstate"].orEmpty(),
            speed = kv["speed"].orEmpty(),
            maxSpeed = kv["maxspeed"].orEmpty(),
            linked = kv["linked"] == "1",
            keyboard = kv["keyboard"] == "1",
            usbConfig = kv["usbconfig"].orEmpty(),
            power = kv["power"].orEmpty(),
        )
    }

    /**
     * Clears the LUN. On kernels with forced_eject (lun.N/forced_eject, write-only) that comes first: it drops a
     * medium-removal lock the PC may hold and empties the LUN in one step, without disconnecting the drive.
     * Otherwise the file is cleared normally, and if the PC holds the lock (the kernel answers EBUSY) the gadget is
     * detached from the USB controller for a moment (that resets the lock), the file cleared and attached again.
     */
    private fun ejectLunScript(p: GadgetPaths, lun: Int = 0) = """
        L=${q(p.lunPath(lun))}; G=${q(p.gadget)}
        if [ -n "${'$'}(cat ${'$'}L/file)" ]; then
          # Fast writes on: switching nofua back to 0 makes the kernel flush the open image to storage first.
          [ "${'$'}(cat ${'$'}L/nofua 2>/dev/null)" = 1 ] && echo 0 > ${'$'}L/nofua 2>/dev/null
          [ -e ${'$'}L/forced_eject ] && echo 1 > ${'$'}L/forced_eject 2>/dev/null
          if [ -n "${'$'}(cat ${'$'}L/file)" ] && ! echo > ${'$'}L/file 2>/dev/null; then
            U=${'$'}(cat ${'$'}G/UDC 2>/dev/null)
            if [ -n "${'$'}U" ]; then
              echo > ${'$'}G/UDC; sleep 0.3
              echo > ${'$'}L/file 2>/dev/null
              echo "${'$'}U" > ${'$'}G/UDC
            fi
          fi
        fi
        [ -z "${'$'}(cat ${'$'}L/file)" ] || { echo "The PC is still using the drive. Eject it on the PC and try again."; exit 3; }
    """.trimIndent()

    /**
     * SCSI INQUIRY text the PC shows as the drive name: 8 vendor + 16 product + 4 revision characters (ASCII).
     * Windows then shows e.g. "PhoneDrv Kali Live USB Device" instead of "Linux File-Stor Gadget".
     */
    fun inquiryFor(rootFile: String): String = "PhoneDrv" + DriveName.of(rootFile).padEnd(16) + DriveName.revision(BuildConfig.VERSION_NAME)

    /**
     * Hosts [rootFile] (a /data/media/... path) in [mode] on drive [lun] (0 = Drive 1, 1 = Drive 2).
     * An image already on that drive is swapped out without leaving USB mass storage mode.
     * [fastWrites] sets nofua=1 for a Writable image (kernels with lun.N/nofua); every other host sets it to 0.
     * [twoDrives]: lun.1 is made when PhoneDrive switches to mass storage (the kernel allows it only while the
     * function is not active); an unused one is removed then when the option is off.
     * [speed]: max_speed to set when switching to mass storage ("" = leave it), one of [SPEEDS].
     */
    suspend fun host(
        rootFile: String, mode: HostMode, fastWrites: Boolean = false, lun: Int = 0,
        twoDrives: Boolean = false, speed: String = "",
    ): Result<HostOutcome> {
        val p = paths() ?: return Result.failure(Exception("This kernel has no USB mass storage support."))
        if (mode == HostMode.CDROM && !p.hasCdrom)
            return Result.failure(Exception("This kernel has no CD-ROM emulation."))
        val ro = if (mode == HostMode.WRITABLE) 0 else 1
        val cd = if (mode == HostMode.CDROM) 1 else 0
        val nf = if (mode == HostMode.WRITABLE && fastWrites) 1 else 0
        val sp = speed.takeIf { p.hasMaxSpeed && it in SPEEDS }.orEmpty()
        val second = if (twoDrives || lun == 1) 1 else 0
        val r = RootShell.run(
            """
            P=${q(rootFile)}; F=${q(p.function)}; G=${q(p.gadget)}
            [ -f "${'$'}P" ] || { echo "Image file not found."; exit 2; }
            if [ $cd = 1 ] && [ "${'$'}(stat -c %s "${'$'}P")" -lt $CD_MIN_BYTES ]; then
              echo "Too small for CD-ROM (the kernel needs at least 600 KB). Use Read-only USB."; exit 7
            fi
            prev=${'$'}(getprop sys.usb.config)
            case "${'$'}prev" in *mass_storage*) inms=1 ;; *) inms=0 ;; esac
            if [ ${'$'}inms = 0 ]; then
              # Not in mass storage mode yet: the function is not active, so lun.1 can be made or removed now.
              # A left-over keyboard must go before the mode is switched.
              ${KeyScripts.remove(p.gadget)}
              if [ $second = 1 ]; then
                [ -d ${'$'}F/lun.1 ] || mkdir ${'$'}F/lun.1 2>/dev/null || echo "nosecond"
                if [ -d ${'$'}F/lun.1 ] && [ -z "${'$'}(cat ${'$'}F/lun.1/file 2>/dev/null)" ]; then
                  [ -e ${'$'}F/lun.1/cdrom ] && echo 0 > ${'$'}F/lun.1/cdrom 2>/dev/null
                  echo 0 > ${'$'}F/lun.1/ro 2>/dev/null
                  echo 1 > ${'$'}F/lun.1/removable 2>/dev/null
                fi
              elif [ -d ${'$'}F/lun.1 ] && [ -z "${'$'}(cat ${'$'}F/lun.1/file 2>/dev/null)" ]; then
                rmdir ${'$'}F/lun.1 2>/dev/null
              fi
            fi
            [ $lun = 0 ] || [ -d ${'$'}F/lun.$lun ] || { echo "Drive ${lun + 1} is not there yet. Eject every drive and host again: PhoneDrive adds it when it switches to mass storage."; exit 8; }
            ${ejectLunScript(p, lun)}
            [ -e ${'$'}L/inquiry_string ] && printf '%s\n' ${q(inquiryFor(rootFile))} > ${'$'}L/inquiry_string 2>/dev/null
            if [ -e ${'$'}L/cdrom ]; then echo $cd > ${'$'}L/cdrom || { echo "Could not set the CD-ROM flag."; exit 4; }; fi
            echo $ro > ${'$'}L/ro || { echo "Could not set the read-only flag."; exit 5; }
            [ -e ${'$'}L/nofua ] && echo $nf > ${'$'}L/nofua 2>/dev/null
            # printf is a separate program on the phone (toybox): its own write error would replace this message
            printf '%s\n' "${'$'}P" 2>/dev/null > ${'$'}L/file || { echo "The kernel refused to open the image."; exit 6; }
            echo "prev=${'$'}prev"
            if [ ${'$'}inms = 1 ]; then
              # Already in mass storage mode (a swap, a second drive, or an empty drive after a refused host): the
              # PC reads the device type (CD or disk) and the drive name only when the device connects, so it would
              # keep the old ones. Re-attach the gadget to the controller once (about 0.5 s) so the PC sees them.
              U=${'$'}(cat ${'$'}G/UDC 2>/dev/null)
              if [ -n "${'$'}U" ]; then
                echo > ${'$'}G/UDC; sleep 0.5
                # The vendor USB service may have attached it again by itself in the meantime: never attach twice.
                [ -z "${'$'}(cat ${'$'}G/UDC 2>/dev/null)" ] && echo "${'$'}U" > ${'$'}G/UDC 2>/dev/null
                echo reattached
              fi
            elif [ -n "$sp" ] && [ "${'$'}(cat ${'$'}G/max_speed 2>/dev/null)" != "$sp" ]; then
              # max_speed can only be written while the gadget is detached; the vendor USB service attaches it
              # again when the mode is switched right after this.
              echo "speed0=${'$'}(cat ${'$'}G/max_speed)"
              echo > ${'$'}G/UDC 2>/dev/null
              echo $sp > ${'$'}G/max_speed 2>/dev/null || echo "nospeed"
            fi
            exit 0
            """.trimIndent()
        )
        if (!r.ok) return Result.failure(Exception(r.errorText.ifEmpty { "Hosting failed (code ${r.code})." }))
        val prev = r.out.firstOrNull { it.startsWith("prev=") }?.removePrefix("prev=")?.trim().orEmpty()
        val speed0 = r.out.firstOrNull { it.startsWith("speed0=") }?.removePrefix("speed0=")?.trim()
            ?.takeIf { "nospeed" !in r.out }
        val alreadyMassStorage = prev.contains("mass_storage")
        if (!alreadyMassStorage) RootShell.run("setprop sys.usb.config mass_storage")

        // Wait (max ~4 s) until the vendor USB stack has really put the drive on the port.
        var exposed = false
        for (i in 0 until 20) {
            delay(200)
            val s = readState()
            if (s.exposed && s.lunOf(rootFile) != null) { exposed = true; break }
        }
        var warning = if (exposed) null
        else "The image is loaded, but the phone did not switch its USB port to mass storage mode."
        if (warning == null && "nosecond" in r.out)
            warning = "The kernel refused a second drive, so only Drive 1 is there."
        if (warning == null && "nospeed" in r.out)
            warning = "The kernel refused the USB speed setting, so the phone offers its normal speed."

        // CD-ROM of a big image: the kernel says "file too big ... using only first N blocks" when it caps it.
        var cdCapped: Boolean? = null
        if (mode == HostMode.CDROM) {
            val size = RootShell.run("stat -c %s ${q(rootFile)}").out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            if (size > CD_CAP_BYTES) {
                val d = RootShell.run("dmesg 2>/dev/null | grep -F ${q("file too big: $rootFile")} | tail -1")
                cdCapped = d.out.any { it.isNotBlank() }
                if (cdCapped == true) warning = "This kernel shows only the first 2.3 GB of a CD-ROM image, so " +
                    "${rootFile.substringAfterLast('/')} will not work as CD-ROM. Host it as Read-only USB."
            }
        }
        return Result.success(HostOutcome(if (alreadyMassStorage) null else prev.ifEmpty { null }, warning, cdCapped, speed0))
    }

    /**
     * Puts the USB mode back. With a saved mode from before hosting it is always set again: while the cable is out
     * HyperOS switches the gadget to MTP by itself and would bring mass storage back on replug.
     * Without a saved mode (hosted by another app) only a mass storage mode is changed, to MTP.
     * [speed0]: the max_speed from before PhoneDrive changed it, written back first (the gadget must be detached
     * for that; the mode switch attaches it again).
     */
    private fun restoreScript(p: GadgetPaths, restoreTo: String?, speed0: String?): String {
        val saved = restoreTo?.takeIf { it.isNotBlank() && !it.contains("mass_storage") }
        val sp = speed0?.takeIf { it in SPEEDS && p.hasMaxSpeed }
        val speed = if (sp == null) "" else """
            G=${q(p.gadget)}
            if [ "${'$'}(cat ${'$'}G/max_speed 2>/dev/null)" != "$sp" ]; then
              echo > ${'$'}G/UDC 2>/dev/null; echo $sp > ${'$'}G/max_speed 2>/dev/null
            fi
        """.trimIndent() + "\n"
        return speed + if (saved != null) "setprop sys.usb.config ${q(saved)}"
        else "case \"${'$'}(getprop sys.usb.config)\" in *mass_storage*) setprop sys.usb.config mtp ;; esac"
    }

    /** Empties drive [lun] and puts its flags back to a plain disk. */
    private fun clearLunScript(p: GadgetPaths, lun: Int) = """
        ${ejectLunScript(p, lun)}
        echo 0 > ${'$'}L/ro 2>/dev/null
        [ -e ${'$'}L/cdrom ] && echo 0 > ${'$'}L/cdrom 2>/dev/null
        [ -e ${'$'}L/nofua ] && echo 0 > ${'$'}L/nofua 2>/dev/null
        [ -e ${'$'}L/inquiry_string ] && echo > ${'$'}L/inquiry_string 2>/dev/null
    """.trimIndent()

    /**
     * Ejects drive [lun] (null = every drive). While another drive still holds an image the phone stays in mass
     * storage mode (the PC sees that drive go empty, nothing re-connects). When no drive is left, the USB mode goes
     * back to [restoreTo] (the mode before hosting), max_speed back to [speed0], and lun.1 is removed once the
     * function is no longer active. Returns true when the USB mode was put back.
     */
    suspend fun eject(restoreTo: String?, lun: Int? = null, speed0: String? = null): Result<Boolean> {
        val p = paths() ?: return Result.failure(Exception("This kernel has no USB mass storage support."))
        val s = readState()
        val all = s.luns.map { it.index }.ifEmpty { listOf(0) }
        val targets = if (lun == null) all else listOf(lun)
        val fn = p.function.substringAfterLast('/')
        // One root call per drive (fork): a drive the PC still holds ends only its own script (exit 3), the other
        // drives are still emptied. The USB mode goes back only when every drive is empty.
        val held = targets.map { RootShell.run(clearLunScript(p, it) + "\nexit 0") }.filterNot { it.ok }
        held.firstOrNull()?.let { return Result.failure(Exception(it.errorText.ifEmpty { "Eject failed." })) }
        if (s.drives.any { it.index !in targets }) return Result.success(false)
        val r = RootShell.run(
            buildString {
                // The keyboard goes before the USB mode changes: with it in place the vendor USB service mixes up the
                // new one. After the drives (fork): a refused eject leaves the keyboard and the drive as they are.
                append(KeyScripts.remove(p.gadget)).append('\n')
                append("sync\n")
                append(restoreScript(p, restoreTo, speed0)).append('\n')
                // lun.1 can only go once the vendor USB service has taken mass storage out (max ~3 s);
                // removing it while active would make the kernel drop the whole USB device.
                append(
                    """
                    F=${q(p.function)}; G=${q(p.gadget)}
                    if [ -d ${'$'}F/lun.1 ]; then
                      for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
                        on=0
                        for l in ${'$'}G/configs/*/*; do
                          [ -L "${'$'}l" ] && case "${'$'}(readlink "${'$'}l")" in */$fn) on=1 ;; esac
                        done
                        [ ${'$'}on = 0 ] && { rmdir ${'$'}F/lun.1 2>/dev/null; break; }
                        sleep 0.2
                      done
                    fi
                    """.trimIndent()
                ).append('\n')
                append("exit 0")
            }
        )
        return if (r.ok) Result.success(true) else Result.failure(Exception(r.errorText.ifEmpty { "Eject failed." }))
    }
}
