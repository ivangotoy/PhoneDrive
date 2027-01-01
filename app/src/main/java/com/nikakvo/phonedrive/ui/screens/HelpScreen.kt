package com.nikakvo.phonedrive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikakvo.phonedrive.ui.theme.Accent
import com.nikakvo.phonedrive.ui.theme.OnAccent
import com.nikakvo.phonedrive.ui.theme.Divider
import kotlinx.coroutines.launch

private sealed interface Block {
    data class P(val text: String) : Block
    data class Rows(val rows: List<Pair<String, String>>) : Block
    data class Cmd(val title: String, val cmd: String) : Block
    /** A tappable line that opens [url] in the user's browser. */
    data class Link(val text: String, val url: String) : Block
}

private data class Section(val title: String, val blocks: List<Block>)

private val sections = listOf(
    Section("What PhoneDrive does", listOf(
        Block.P(
            "PhoneDrive turns your rooted phone into a USB drive for a PC. Pick an image file (.iso or .img) " +
                "stored on the phone and the PC sees it as a USB stick or a CD/DVD drive. You can boot the PC " +
                "from it in the BIOS/UEFI boot menu or just open its files in the operating system."
        ),
        Block.P("PhoneDrive has no internet permission, no ads and no tracking. It never goes online."),
        Block.P("The menu button at the top left opens the side menu: Status, Create image, Images folder, Settings, " +
            "Help, About and Check for new release (opens the latest release page in your browser)."),
    )),
    Section("What you need", listOf(
        Block.Rows(listOf(
            "Root" to "SukiSU, KernelSU, Magisk or another root solution. Allow PhoneDrive when asked.",
            "Kernel support" to "USB mass storage in configfs (CONFIG_USB_CONFIGFS_MASS_STORAGE). Most phones have it.",
            "USB cable" to "Between the phone and the PC. A USB 3 cable and port make copying much faster.",
        )),
    )),
    Section("Images folder", listOf(
        Block.P(
            "PhoneDrive lists every file in one folder of the phone's internal storage. On the first start it asks " +
                "you to choose one: pick a folder you already have (DriveDroid used /storage/emulated/0/iso) or tap " +
                "New folder to make one. Change it any time in Settings - Images folder. Copy ISO files there with " +
                "any file manager, or create images with the + button."
        ),
    )),
    Section("What the list shows", listOf(
        Block.P("PhoneDrive looks inside every file (only its first and last bytes) and shows what it really is:"),
        Block.Rows(listOf(
            "Hybrid ISO - USB or CD" to "An ISO with a partition table (most Linux ISOs). Works as Read-only USB and as CD-ROM.",
            "ISO image - use CD-ROM" to "A plain ISO without a partition table. Only CD-ROM mode shows its files.",
            "GPT disk / MBR disk" to "A disk image with partitions, e.g. made with Rufus. The file systems found are listed. " +
                "\"empty partition\" = a partition with no file system yet: host it Writable and format it on the PC. " +
                "\"damaged\" means a file system is bigger than its partition - the PC cannot read it.",
            "NTFS volume (no partition table)" to "A single file system without partitions (also exFAT or FAT32 " +
                "volume). Windows opens it fine; some programs, TVs and firmware need a partition table.",
            "Ventoy disk" to "A multiboot disk made with Ventoy.",
            "Blank - no file system yet" to "A new, empty image. Host it Writable and write to it from the PC.",
            "VHD (fixed)" to "A raw disk with a small VHD footer at the end. Works like a disk image.",
            "Apple DMG" to "Only uncompressed DMGs work; most downloaded DMGs are compressed and must be converted first.",
            "Compressed / archive" to "gzip, xz, bzip2, zstd or ZIP: tap it to unpack it into an image next to it (see " +
                "Image tools). 7-Zip cannot be unpacked by PhoneDrive - unpack it on the PC.",
            "Cannot be hosted" to "WIM/ESD, QCOW2, VHDX and dynamic VHD files are not raw disks.",
            "Checksum list" to "SHA1SUMS, SHA256SUMS, SHA512SUMS, MD5SUMS or CHECKSUMS files (also without the last S, " +
                "after a prefix ending in -, _ or . and with any ending, like kali-SHA256SUMS.txt) and *.sha1 / *.sha256 / " +
                "*.sha512 / *.md5 files (also ending in sum or .txt, like x.iso.sha256sum), in upper or lower case, used " +
                "by Verify against checksum list.",
        )),
        Block.P("The first word and the colour of the type icon show what an image is for:"),
        Block.Rows(listOf(
            "Windows (blue)" to "A Windows ISO, or a disk image with Windows setup or recovery files (for example made " +
                "with Rufus).",
            "Linux (yellow)" to "A Linux ISO or a disk image with a Linux system (also any image with an ext4 partition).",
            "Data (teal)" to "A file system with no Windows or Linux boot files - a drive for your files.",
            "No word (grey icon)" to "Not known: blank images, empty partitions, other systems.",
        )),
        Block.P("PhoneDrive finds this from the drive label and the folder names at the top of the image " +
            "(for example sources and bootmgr for Windows, casper or live for Linux), never from the file name."),
        Block.P("Sort the list with the sort button at the top (name, size or date, either way round; PhoneDrive " +
            "keeps your choice). When the folder holds images of more than one family, chips above the list filter it " +
            "(All, Windows, Linux, Data, Other) with the number of images in each. The filter always starts at All."),
        Block.P("The hosted image's card is tinted and outlined in its mode's colour, with a chip: green = Read-only, " +
            "orange = Writable, purple = CD-ROM. The status card at the top turns green when the PC really has the " +
            "drive, amber while it is loaded but not visible yet; tap it for the Status screen."),
    )),
    Section("Hosting modes", listOf(
        Block.P("Tap an image and choose how the PC should see it:"),
        Block.Rows(listOf(
            "Read-only USB" to "A USB stick the PC can read but never change. The safe default, and the mode to boot " +
                "from: hybrid ISOs and Rufus-written images boot this way with their full size.",
            "Writable USB" to "A USB stick the PC can write to. Needed when Rufus writes an ISO to a blank image. " +
                "Windows writes small files to every writable drive, so an ISO hosted this way stops matching its " +
                "original checksum - PhoneDrive warns before that. A Live system booted from a writable image also " +
                "writes into it.",
            "CD-ROM" to "A CD/DVD drive. For real ISO 9660/UDF images (Windows and most Linux ISOs). " +
                "A disk image (.img) shows up as an empty drive in this mode. Most kernels show only the first 2.3 GB " +
                "of a CD-ROM image (a kernel limit), so bigger ISOs fail to boot or install part way - PhoneDrive " +
                "learns this from the kernel after the first try and then suggests Read-only USB. Images under " +
                "600 KB are too small for CD-ROM.",
        )),
        Block.P("Tap the hosted image again (or use Eject in the notification or the Quick Settings tile) to eject it. " +
            "Choosing another image swaps it in: the drive re-connects for about half a second, because the PC reads " +
            "the drive type (CD or disk) and its name only when it connects."),
        Block.P("The PC shows the drive with the image name (16 characters at most), for example \"PhoneDrv Kali 2026.3 " +
            "Live USB Device\" in Windows. To fit, PhoneDrive drops separators and version numbers and shortens long " +
            "words, keeping the words that tell your images apart."),
    )),
    Section("Two drives at once", listOf(
        Block.P("Settings - Two drives at once adds Drive 2, so the PC sees two drives together - for example a " +
            "Windows ISO as CD-ROM on Drive 1 and a writable drive with SSD or RAID drivers on Drive 2 " +
            "for \"Load driver\" in Windows setup. Off by default."),
        Block.Rows(listOf(
            "Choosing the drive" to "With the option on, the host menu shows Drive 1 and Drive 2 above the " +
                "modes. Each drive has its own mode (Read-only, Writable or CD-ROM) and name on the PC.",
            "When it is added" to "The kernel can add a drive only while the phone is not in mass storage mode, so " +
                "Drive 2 appears the next time you host with nothing hosted. Until it gets an image the PC shows " +
                "it as an empty removable drive.",
            "Eject" to "Ejecting one drive empties only that one; the other stays on the PC without reconnecting. " +
                "Ejecting the last one puts the USB mode back. The notification and the tile eject both.",
            "Hosting while the other drive is busy" to "The PC learns a drive's type (CD or disk) and name only when the " +
                "phone connects, so hosting on one drive reconnects both for about half a second. Wait until a copy to " +
                "the other drive has finished.",
        )),
    )),
    Section("Boot key: the phone as a keyboard", listOf(
        Block.P("To start from the phone, a PC needs its boot menu, and that opens with a key (F12, Esc, F11...) in the " +
            "first seconds after power on. With Boot key the phone is a USB drive and a USB keyboard at the same time and " +
            "presses that key for you. It works with a running PC and with one that is off, also when nothing on its " +
            "disk starts any more."),
        Block.P(
            "1. Host the ISO or image to start from.\n" +
                "2. Tap Boot menu or BIOS setup above the list (cyan) and choose the brand of the PC.\n" +
                "3. Tap the same button again: green with a check mark = on. The drive re-connects for about a second.\n" +
                "4. Restart the PC, or turn it on. PhoneDrive waits up to 30 minutes for it and then presses the key for " +
                "10 to 20 seconds.\n" +
                "5. In the boot menu choose the drive that starts with PhoneDrv - with the PC's keyboard or the key pad on the phone."
        ),
        Block.Rows(listOf(
            "The kernel must support it" to "The phone's kernel needs the USB keyboard function (built with " +
                "CONFIG_USB_CONFIGFS_F_HID). Current GKI kernels (5.15 and newer) have it, older or custom ones may not. Without it " +
                "the Boot menu page says \"Not available\" and only Boot key is missing: hosting images works as always. To check, " +
                "see \"Does the kernel support Boot key?\" in Manual commands.",
            "Fast Boot must be off" to "With Fast Boot (Ultra Fast Boot) on, many PCs ignore every USB keyboard at start. " +
                "Turn it off once in the BIOS, with the PC's own keyboard.",
            "The boot menu does not open" to "It may be turned off in the BIOS. Use BIOS setup and look for an option such as " +
                "\"F12 Boot Menu\" (Acer), or put the USB drive first in the boot order there. PhoneDrive cannot see the PC's " +
                "screen, so it cannot know which menu opened.",
            "The menu opens, but the image does not start" to "Secure Boot in the BIOS lets only signed systems start, and some " +
                "Linux images are not (Kali, for example). Open BIOS setup, turn Secure Boot off and start again from the phone. " +
                "Turn it on again afterwards, unless the system you installed needs it off. If Windows uses BitLocker or device " +
                "encryption, have its recovery key at hand before you change it: Windows may ask for the key.",
            "Without a key, from Windows" to "Hold Shift and click Restart, then \"Use a device\" (boot menu), or Troubleshoot - " +
                "Advanced options - UEFI Firmware Settings (BIOS).",
            "Keys by brand" to "They come from the makers' support pages where these name them, but models differ. " +
                "PhoneDrive was tested with an Acer laptop. HP (Esc, then a second key) and ASUS laptops (key held down) " +
                "need their own way of pressing, made after the makers' instructions and not tested on a real one.",
            "Turning it off" to "Tap the green button a third time (from the list the first tap opens its page). Nothing is on by " +
                "itself: hosting alone gives the PC no keyboard. Some PCs do not accept a USB keyboard at start - just leave it off for those.",
            "Back to the images" to "Tap All, Windows, Linux or Data, or go back. A green button goes on waiting. Hosting another " +
                "image turns it off, because the drive re-connects: turn it on again after that.",
            "Press now" to "PRESS NOW skips the waiting. Use it when PhoneDrive still says \"Restart the PC now\" although " +
                "the PC is already starting.",
            "Key pad" to "Any key for a brand that is not in the list, arrows and Enter for menus, Space for \"Press any key to boot " +
                "from CD or DVD\" and Ctrl+Alt+Del to restart a PC that hangs at a start screen. Keys also go to a " +
                "running Windows.",
            "The keyboard stays connected" to "Until you eject the image. Taking it away re-connects the drive for about a " +
                "second, which can break a system that is just starting from the phone, so PhoneDrive never does it by itself.",
            "Microsoft Surface" to "Opens these menus with its volume buttons, so a keyboard cannot do it.",
        )),
    )),
    Section("Creating images", listOf(
        Block.P("Tap + to create a new image. The full size is reserved on the phone right away. Choose a file system " +
            "and a partition table - every pair works."),
        Block.Rows(listOf(
            "None (blank)" to "No file system. With GPT or MBR the image gets one empty partition: host it as Writable " +
                "USB and the PC offers to format it (NTFS, exFAT or FAT32) - best for a big drive with programs and " +
                "files. With partition table None it is all zeros, for Rufus, Ventoy or other tools that write a " +
                "whole disk.",
            "exFAT" to "Ready to use as a drive for files: Windows, macOS and Linux read and write it, and files can be " +
                "bigger than 4 GB.",
            "FAT32" to "Works almost everywhere, also UEFI firmware, TVs and car radios, but no file can be bigger than " +
                "4 GB. At least 64 MB, at most 2 TB.",
            "NTFS" to "Create a blank image (None) with GPT or MBR, host it as Writable USB and format the drive as NTFS " +
                "on the PC. PhoneDrive shows the NTFS after you eject it.",
        )),
        Block.P("Partition table - one partition from 1 MB to the end, the way Windows makes a USB stick:"),
        Block.Rows(listOf(
            "GPT" to "The default. What current PCs and Macs use: Windows 10 and 11, macOS, Linux and UEFI firmware. " +
                "The partition gets the type \"Microsoft basic data\", like one Windows makes.",
            "MBR" to "The older table, at most 2 TB. Choose it for Windows 7, old BIOS PCs, TVs, car radios and other " +
                "players that do not read GPT.",
            "None" to "No partition table. A blank image stays all zeros (Rufus and Ventoy make their own table: Rufus " +
                "\"Partition scheme\", Ventoy \"Partition Style\"). exFAT or FAT32 start at the first sector " +
                "(\"superfloppy\", how Windows formats some USB sticks): computers read it, but some programs, TVs and " +
                "firmware expect a partition table - if something does not work with such a drive, use GPT or MBR.",
        )),
        Block.Rows(listOf(
            "Drive label" to "At most 11 characters - the file systems have room for no more. With GPT the partition gets the same name. exFAT takes any letters, " +
                "also Cyrillic, but none of \" * / : < > ? \\ |. FAT32 takes only A-Z, 0-9, spaces, _ and -, and the " +
                "PC shows it in capitals. NTFS, formatted on the PC, allows up to 32 characters.",
        )),
        Block.P("While the image is made, a bar shows each step as it finishes (reserve the space, make the file " +
            "system, check it with the phone's own fsck, copy it into the image, compare the copy, write the partition " +
            "table). A blank image has only the steps it needs (1 with no table, 2 with GPT or MBR), a file system with no " +
            "table 5. If any step fails, the half-made image is deleted and the reason is shown above the CREATE button."),
    )),
    Section("Writing an ISO with Rufus", listOf(
        Block.P(
            "1. Tap + and create a blank image (File system: None, Partition table: None) a bit larger than the ISO " +
                "(for example 8 GB for a Windows ISO).\n" +
                "2. Host it as Writable USB (PhoneDrive offers this right after creating it).\n" +
                "3. On the PC, open Rufus, select the new drive and your ISO, choose the Partition scheme (GPT for UEFI " +
                "PCs, MBR for old BIOS PCs) and press START.\n" +
                "4. When Rufus is done, eject the drive on the PC, then eject it in PhoneDrive.\n" +
                "5. From now on host it as Read-only USB to boot from it - it stays exactly as Rufus wrote it."
        ),
        Block.P(
            "For a big drive with installers or other files, create a blank image with GPT instead and format it as " +
                "NTFS on the PC - or create it with exFAT right away."
        ),
        Block.P(
            "Ventoy works the same way: install Ventoy on the blank image from the PC, then copy ISOs onto it."
        ),
    )),
    Section("Linux ISOs", listOf(
        Block.P(
            "Most Linux ISOs (Kali, Ubuntu, Debian, Fedora...) are hybrid images and boot directly - no Rufus " +
                "needed. Put the .iso in the images folder and host it as Read-only USB or CD-ROM."
        ),
        Block.P("If a PC refuses to start one, turn Secure Boot off in its BIOS: not every Linux is signed for it (Kali is not)."),
    )),
    Section("Status, speed and notification", listOf(
        Block.P(
            "The status line on the main screen and the Status screen are read live from the kernel, every second. " +
                "\"Hosting\" is shown only when the image is loaded AND the USB port really presents the drive."
        ),
        Block.Rows(listOf(
            "PC" to "Connected = the PC has set the drive up. Waiting = cable in, PC not ready yet. Reconnecting = the " +
                "phone is re-attaching its USB port for a moment. Power only = the phone charges from the cable, but " +
                "there is no USB data link (a charger or a charge-only cable). Keeps dropping = the cable stays in, " +
                "but the link comes and goes. Cable not connected = no USB power and no data link: the cable is " +
                "out or broken.",
            "Speed" to "The real link speed. If it says USB 2.0 although the phone supports USB 3, try another cable or port.",
            "Notification" to "Stays while an image is hosted and has an Eject button.",
            "Quick Settings tile" to "Add the PhoneDrive tile to see what is hosted and eject it with one tap.",
            "Keep awake" to "Keeps the CPU running while hosting with the cable in (Settings). On by default.",
            "USB speed" to "Settings - USB speed: the fastest speed the phone offers to the PC while hosting (Phone default, " +
                "USB 3.2, USB 3.0 or USB 2.0). USB 2.0 can help when the link keeps dropping on a long or poor cable. Set " +
                "when PhoneDrive switches to mass storage; the phone's own setting comes back when the last drive is " +
                "ejected. Greyed out when the kernel has no max_speed setting.",
            "Fast writes" to "Settings - Fast writes (Writable USB). Off by default. The PC asks for some writes to be saved " +
                "at once (\"write through\", Windows does it for every USB stick); with this on, the phone keeps them " +
                "in memory and saves them a few seconds later, so copying to a Writable image is faster. Eject in " +
                "PhoneDrive (or on the PC) before you unplug: Eject saves everything first. Unplugging the cable alone " +
                "loses nothing as long as the phone keeps running - only a phone crash or restart in those seconds " +
                "would. Applies the next time an image is hosted; the Status screen shows Writes: Fast or Safe. Greyed " +
                "out when the kernel has no nofua setting.",
        )),
        Block.P("When an image is ejected, PhoneDrive puts the USB mode back to what it was before hosting."),
    )),
    Section("Image tools", listOf(
        Block.P("Long-press an image:"),
        Block.Rows(listOf(
            "Verify against checksum list" to "Put the official SHA256SUMS (or <image>.sha256) next to the image. " +
                "PhoneDrive finds the line for the image, calculates the checksum and shows Match or MISMATCH. " +
                "When several lists name the image, all of them must match. " +
                "A renamed image has no line with its name, so PhoneDrive looks its checksum up among all lines " +
                "and tells you which original file it is - or that it is in no list.",
            "Calculate checksum" to "SHA-256, SHA-1, MD5 or SHA-512 of the image. Here and in Verify, a bar shows how much " +
                "of the image is checked so far. Paste the checksum from the download page into Expected checksum " +
                "under the result to see Match or MISMATCH; a whole line with the file name also works.",
            "Unpack" to "For gzip, xz, bzip2, zstd and ZIP files (also by tapping them). PhoneDrive unpacks them itself, " +
                "no tools on the phone needed. The new image gets the name without .gz/.xz/... (from a ZIP: the image " +
                "inside it, or its largest file; when the ZIP holds several files, tap the file name to choose another). " +
                "The size after unpacking is known in advance for ZIP and xz files, and " +
                "for most zstd files at least the size of their first part (a zstd file can hold more); PhoneDrive " +
                "checks the free space first and always keeps 256 MB free. The image is written " +
                "under a hidden name and appears only when it is complete, so Cancel or a full phone leave nothing " +
                "behind. A file whose data does not match its checksum in the archive (CRC-32 in a ZIP) is refused as " +
                "damaged. Tick \"Delete ... after unpacking\" to remove the packed file when it is done.",
            "Rename" to "Changes the file name. When a name cannot be used, the reason shows under the field.",
            "Resize (grow)" to "Makes the image bigger. Keep the files: the partition and its files stay as they " +
                "are and the new space is left empty after it - formatting the drive on the PC does not use it. Windows " +
                "can extend an NTFS partition into it (Disk Management, Extend Volume); for FAT32 or exFAT use a " +
                "partition tool such as GParted. On a GPT disk the backup partition table is no longer at the end after " +
                "growing; Windows moves it there when the image is hosted as Writable USB, gdisk or parted fix it on " +
                "Linux. Erase and use the full size (an image with one partition, or a file system without a partition " +
                "table): every file in the image is deleted and it gets a new, empty exFAT, FAT32 or blank partition " +
                "over the whole new size, keeping the drive label.",
            "Add to home screen" to "A home screen icon that hosts the image in the mode you choose with one tap. " +
                "Renaming the image in PhoneDrive keeps the icon working; after a delete, tapping it says the image is " +
                "gone. HyperOS asks first and says no by itself after a few seconds: if no icon appears, allow " +
                "PhoneDrive to add home screen shortcuts in its app settings.",
            "Delete" to "Deletes the file from the phone.",
        )),
        Block.P("Rename, resize and delete are locked while the image is hosted."),
    )),
    Section("Troubleshooting", listOf(
        Block.Rows(listOf(
            "PC shows nothing" to "Check the Status screen. Try another cable or port, and make sure the image is hosted.",
            "Unknown USB Device (Device Descriptor Request Failed)" to "Windows lost the phone and keeps failing until it " +
                "is restarted - another port or the phone's restart does not help. Restart Windows. With the Developer " +
                "Options Persist module, see its section below.",
            "Status says Power only" to "The cable charges the phone but carries no data, or it is plugged into a " +
                "charger. Use a data cable and a USB port of the PC.",
            "Status says the link keeps dropping" to "Try another cable or port. Apps or modules that switch USB " +
                "debugging or the USB mode on and off when a PC is plugged in can also make the link drop.",
            "CD drive is empty" to "The image is not an ISO 9660/UDF image. Host it as Read-only USB instead.",
            "The PC does not start from the drive" to "Secure Boot may block the image: see \"The menu opens, but the image does " +
                "not start\" in the Boot key section.",
            "CD-ROM boot stops part way" to "The image is bigger than 2.3 GB and this kernel shows only that much in " +
                "CD-ROM mode. Host it as Read-only USB, or use a kernel without this limit.",
            "Cannot eject" to "If the PC locks the drive, PhoneDrive still ejects it: kernels with forced_eject free " +
                "it directly, on other kernels PhoneDrive disconnects the drive from the PC for a moment. If that also " +
                "fails, eject it on the PC first, then try again.",
            "Slow copying" to "See the Speed line. USB 2.0 is limited to about 35-40 MB/s in practice. Copying to a " +
                "Writable image gets faster with Settings - Fast writes.",
        )),
    )),
    Section("Developer Options Persist", listOf(
        Block.P("If you use the Developer Options Persist module, turn OFF its option \"USB debugging only while a " +
            "computer is connected\". It switches USB debugging off and on every time the link drops, and each switch " +
            "makes Android rebuild the USB functions - right while PhoneDrive reconnects a drive (a swap, a second " +
            "drive). The PC can then lose the phone (\"Unknown USB Device - Device Descriptor Request Failed\") until " +
            "Windows is restarted. With the option off, PhoneDrive and the module work together fine."),
        Block.Link("Developer Options Persist on GitHub", "https://github.com/nikakvo/developer-option-persist"),
    )),
    Section("Extras and what they need", listOf(
        Block.P("Read-only, Writable and CD-ROM work on any kernel with USB mass storage in configfs. Some extras need " +
            "more; PhoneDrive checks at start and greys out what the kernel lacks:"),
        Block.Rows(listOf(
            "Fast writes" to "lun.N/nofua - in every current kernel.",
            "Two drives at once" to "More than one LUN in mass_storage - standard in every kernel.",
            "USB speed" to "The gadget's max_speed setting - in every current kernel (configfs).",
            "Boot key" to "USB keyboard function (CONFIG_USB_CONFIGFS_F_HID) - in every current GKI kernel.",
            "Eject while the PC locks the drive" to "forced_eject (Linux 6.0 and newer, or backported). Without it " +
                "PhoneDrive reconnects the drive for a moment instead.",
            "CD-ROM images bigger than 2.3 GB" to "A kernel patch that is not in standard Linux. Without it, host big ISOs " +
                "as Read-only USB.",
        )),
    )),
    Section("Manual commands", listOf(
        Block.P("For checking from a terminal (Termux or adb shell). Paths are for most Qualcomm phones."),
        Block.Cmd("Show the hosted image", "su -c '/system/bin/cat /config/usb_gadget/g1/functions/mass_storage.0/lun.0/file'"),
        Block.Cmd("Show the drive name the PC sees", "su -c '/system/bin/cat /config/usb_gadget/g1/functions/mass_storage.0/lun.0/inquiry_string'"),
        Block.Cmd("Show the image on Drive 2", "su -c '/system/bin/cat /config/usb_gadget/g1/functions/mass_storage.0/lun.1/file'"),
        Block.Cmd("Does the kernel support Boot key? (=y or =m: yes; \"is not set\" or nothing: no)",
            "su -c '/system/bin/zcat /proc/config.gz | /system/bin/grep CONFIG_USB_CONFIGFS_F_HID'"),
        Block.Cmd("Is the keyboard connected? (hid.phonedrive in the list)", "su -c '/system/bin/ls /config/usb_gadget/g1/configs/b.1'"),
        Block.Cmd("Show the USB speed the phone offers", "su -c '/system/bin/cat /config/usb_gadget/g1/max_speed'"),
        Block.Cmd("Is Fast writes on? (1 = on)", "su -c '/system/bin/cat /config/usb_gadget/g1/functions/mass_storage.0/lun.0/nofua'"),
        Block.Cmd("Does the kernel have forced_eject?", "su -c '/system/bin/ls -l /config/usb_gadget/g1/functions/mass_storage.0/lun.0/forced_eject'"),
        Block.Cmd("Show the USB link speed", "su -c '/system/bin/cat /sys/class/udc/$(/system/bin/cat /config/usb_gadget/g1/UDC)/current_speed'"),
    )),
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showTop by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    Scaffold(
        topBar = { PdTopBar("Help", onBack = onBack) },
        floatingActionButton = {
            if (showTop) SmallFloatingActionButton(
                onClick = { scope.launch { list.animateScrollToItem(0) } },
                containerColor = Accent, contentColor = OnAccent,
            ) { Icon(Icons.Filled.KeyboardArrowUp, "Back to top") }
        },
    ) { pad ->
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(pad)) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text("Contents", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    sections.forEachIndexed { i, s ->
                        Text(
                            "${i + 1}. ${s.title}",
                            modifier = Modifier.fillMaxWidth()
                                .clickable { scope.launch { list.animateScrollToItem(i + 1) } }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
                HorizontalDivider(color = Divider)
            }
            sections.forEachIndexed { i, s ->
                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${i + 1}. ${s.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        s.blocks.forEach { b -> BlockView(b) }
                    }
                    HorizontalDivider(color = Divider)
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun BlockView(b: Block) {
    when (b) {
        is Block.P -> Text(b.text, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f))
        is Block.Rows -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            b.rows.forEach { (name, text) ->
                // Text below the name, never squeezed beside it.
                Column {
                    Text(name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        is Block.Cmd -> CommandBox(b.title, b.cmd)
        is Block.Link -> {
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            Row(
                Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(b.url) } }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(b.text, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in browser",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Mac-style terminal box with a COPY button. */
@Composable
private fun CommandBox(title: String, cmd: String) {
    val copyText = rememberCopyText()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF111113))) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF2B2B2F)).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840)).forEach {
                Box(Modifier.padding(end = 6.dp).size(10.dp).clip(CircleShape).background(it))
            }
            Text(title, style = MaterialTheme.typography.labelMedium, color = Color(0xFFB0B0B6),
                modifier = Modifier.weight(1f).padding(start = 4.dp))
            TextButton(onClick = { copyText(cmd) }) {
                Text("COPY", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
            }
        }
        Text(cmd, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFFE6E6E6),
            modifier = Modifier.padding(12.dp))
    }
}
