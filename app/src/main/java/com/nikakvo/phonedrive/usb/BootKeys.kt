package com.nikakvo.phonedrive.usb

/** A key of the USB boot keyboard: HID usage code (page 7) and modifier bits. */
enum class Key(val label: String, val usage: Int, val modifiers: Int = 0) {
    ESC("Esc", 0x29), DEL("Del", 0x4C), TAB("Tab", 0x2B), SPACE("Space", 0x2C), ENTER("Enter", 0x28),
    F1("F1", 0x3A), F2("F2", 0x3B), F3("F3", 0x3C), F4("F4", 0x3D), F5("F5", 0x3E), F6("F6", 0x3F),
    F7("F7", 0x40), F8("F8", 0x41), F9("F9", 0x42), F10("F10", 0x43), F11("F11", 0x44), F12("F12", 0x45),
    UP("Up", 0x52), DOWN("Down", 0x51), LEFT("Left", 0x50), RIGHT("Right", 0x4F),
    PAGE_UP("PgUp", 0x4B), PAGE_DOWN("PgDn", 0x4E),
    /** The + and - of the number pad: they mean the same on every keyboard layout. */
    PLUS("+", 0x57), MINUS("-", 0x56),
    /** Left Ctrl + left Alt + Del. */
    CTRL_ALT_DEL("Ctrl+Alt+Del", 0x4C, 0x05);

    /** The 8-byte boot report with this key down: modifiers, reserved, six key slots. */
    fun report(): ByteArray = byteArrayOf(modifiers.toByte(), 0, usage.toByte(), 0, 0, 0, 0, 0)

    /** File name of the report in the app's cache folder. */
    val file: String get() = "key-${name.lowercase()}.bin"
}

/** One part of an automatic key press: [key] tapped again and again, or held down, for [seconds]. */
data class KeyStep(val key: Key, val seconds: Int, val hold: Boolean = false)

/** What to press for the boot menu or the BIOS setup. */
data class KeyPlan(val steps: List<KeyStep>) {
    /** "F12", "Esc, then F9", "hold Esc". */
    val label: String
        get() = steps.joinToString(", then ") { (if (it.hold) "hold " else "") + it.key.label }

    /** What PhoneDrive will do: "presses F12", "holds Esc down", "presses Esc, then F9". */
    val will: String get() = if (steps.first().hold) "holds ${steps.first().key.label} down" else "presses $label"

    /** What it does in step [i]: "Pressing F9", "Holding Esc down". */
    fun doing(i: Int): String = (steps.getOrNull(i) ?: steps.first()).let {
        if (it.hold) "Holding ${it.key.label} down" else "Pressing ${it.key.label}"
    }

    companion object {
        fun tap(k: Key) = KeyPlan(listOf(KeyStep(k, 20)))
        fun hold(k: Key) = KeyPlan(listOf(KeyStep(k, 10, hold = true)))
        /** [first] opens a start menu, [then] is chosen in it. */
        fun menu(first: Key, then: Key) = KeyPlan(listOf(KeyStep(first, 5), KeyStep(then, 15)))
    }
}

enum class BootTarget(val label: String) { BOOT_MENU("Boot menu"), BIOS("BIOS setup") }

/**
 * Start keys per computer brand, from the makers' support pages and manuals where they say it. Models differ, so
 * the key pad offers every key too. Not in the list: Microsoft Surface (volume buttons, no keyboard key).
 */
enum class Brand(val label: String, val bootMenu: KeyPlan, val bios: KeyPlan, val note: String? = null) {
    ACER("Acer", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F2),
        "On many Acer models the F12 menu is off at first: open BIOS setup and turn on \"F12 Boot Menu\" (Main page)."),
    ASROCK("ASRock (mainboard)", KeyPlan.tap(Key.F11), KeyPlan.tap(Key.F2)),
    ASUS_LAPTOP("ASUS laptop, all-in-one", KeyPlan.hold(Key.ESC), KeyPlan.hold(Key.F2)),
    ASUS_BOARD("ASUS desktop, mainboard", KeyPlan.tap(Key.F8), KeyPlan.tap(Key.F2)),
    DELL("Dell, Alienware", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F2),
        "The F12 menu of a Dell also has an entry for BIOS setup."),
    FUJITSU("Fujitsu", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F2)),
    GIGABYTE("Gigabyte, AORUS (mainboard)", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.DEL)),
    HP("HP, Compaq", KeyPlan.menu(Key.ESC, Key.F9), KeyPlan.menu(Key.ESC, Key.F10)),
    HUAWEI("Huawei, Honor", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F2)),
    LENOVO_IDEAPAD("Lenovo IdeaPad, Yoga, Legion", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F2)),
    LENOVO_THINK("Lenovo ThinkPad, desktops", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F1),
        "Some ThinkPads want Enter first: tap Enter on the key pad at the Lenovo logo, then F1 or F12."),
    LG("LG gram", KeyPlan.tap(Key.F10), KeyPlan.tap(Key.F2)),
    MSI("MSI", KeyPlan.tap(Key.F11), KeyPlan.tap(Key.DEL)),
    SAMSUNG("Samsung", KeyPlan.tap(Key.F10), KeyPlan.tap(Key.F2),
        "Samsung laptops from before 2012 use Esc for the boot menu: use the key pad."),
    TOSHIBA("Toshiba, Dynabook", KeyPlan.tap(Key.F12), KeyPlan.tap(Key.F2));

    /** The name without the other models, for a narrow button: "Lenovo IdeaPad", "ASUS desktop". */
    val short: String get() = label.substringBefore(',').substringBefore(" (")

    fun plan(t: BootTarget) = if (t == BootTarget.BOOT_MENU) bootMenu else bios

    companion object {
        fun of(name: String?): Brand? = entries.firstOrNull { it.name == name }
    }
}

/**
 * What [KeyScripts.LOG_FILE] says about one run: the first line is from the app ([head]), the others are what the
 * script reported. [end] = how it ended by itself, null while it runs, when it was stopped or cut off.
 */
data class KeyLog(val id: String, val target: BootTarget, val plan: KeyPlan, val pid: Int?, val end: KeyPhase?) {
    companion object {
        fun head(id: String, target: BootTarget, brand: Brand?) = "run=$id ${target.name} ${brand?.name}"

        fun of(lines: List<String>): KeyLog? {
            val head = lines.firstOrNull().orEmpty().split(' ')
            val id = head[0].takeIf { it.startsWith("run=") }?.removePrefix("run=")?.ifEmpty { null } ?: return null
            val target = BootTarget.entries.firstOrNull { it.name == head.getOrNull(1) } ?: return null
            val plan = Brand.of(head.getOrNull(2))?.plan(target) ?: return null
            return KeyLog(
                id, target, plan,
                pid = lines.firstOrNull { it.startsWith("pid=") }?.removePrefix("pid=")?.toIntOrNull(),
                end = when (lines.last()) {
                    "end=done" -> KeyPhase.DONE
                    "end=timeout" -> KeyPhase.TIMEOUT
                    else -> null
                },
            )
        }
    }
}

/**
 * Shell scripts for the USB keyboard (a second function next to mass storage in the gadget). Pure text, so the
 * tests can run them with sh on a folder that looks like configfs.
 *
 * Measured rules behind them:
 * - The kernel links a function only while the gadget is detached, and the vendor USB service attaches it again by
 *   itself 0.1-1.7 s later: detach and link belong right next to each other.
 * - The keyboard must be gone before any change of sys.usb.config: the vendor service would sort it before adb.
 * - The kernel holds one report. A write that succeeds means "queued": the report before it was taken by the PC.
 *   So every key press must end with a release that was accepted, or the PC repeats the key without end.
 * - Taking the keyboard away re-connects the drive too, so it is never done by itself after the keys were sent.
 */
object KeyScripts {
    const val NAME = "hid.phonedrive"
    const val RUN_FILE = "phonedrive.key"
    /** What the running script has reported, line by line, for the app when it was restarted meanwhile. */
    const val LOG_FILE = "phonedrive-key.log"
    const val DESC_FILE = "key-desc.bin"
    /** Where the release was kept up to now. Nothing reads it any more (fork); the tests damage it to show that. */
    const val UP_FILE = "key-release.bin"
    /** Content of [RUN_FILE] that ends everything at once, without waiting for the PC to take a release. */
    const val OFF = "off"

    /** Standard 63-byte report descriptor of a boot keyboard (USB HID 1.11, appendix B). */
    val DESCRIPTOR: ByteArray = intArrayOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01,
        0x75, 0x01, 0x95, 0x08, 0x81, 0x02, 0x95, 0x01, 0x75, 0x08, 0x81, 0x03, 0x95, 0x05, 0x75, 0x01,
        0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x91, 0x02, 0x95, 0x01, 0x75, 0x03, 0x91, 0x03, 0x95, 0x06,
        0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00, 0xC0,
    ).map { it.toByte() }.toByteArray()

    private fun q(s: String) = com.nikakvo.phonedrive.root.RootShell.q(s)

    /** Waits (max ~3 s) until the vendor service has attached the gadget again; attaches it itself after that. */
    private const val WAIT_BOUND = """
i=0
while [ ${'$'}i -lt 60 ] && [ -z "${'$'}(cat "${'$'}G/UDC" 2>/dev/null)" ]; do sleep 0.05; i=${'$'}((i + 1)); done
[ -z "${'$'}(cat "${'$'}G/UDC" 2>/dev/null)" ] && [ -n "${'$'}U" ] && echo "${'$'}U" > "${'$'}G/UDC" 2>/dev/null
"""

    /**
     * Adds the keyboard next to the mass storage function [function] of [gadget]. Does nothing when it is there.
     * The descriptor and the reports are files in [dir]. Prints "udc=...", "was=<state before>" and "node=/dev/hidgN".
     */
    fun add(gadget: String, function: String, dir: String): String = """
G=${q(gadget)}; H="${'$'}G/functions/$NAME"; R=${q(dir)}; F=${q(function.substringAfterLast('/'))}
U=${'$'}(cat "${'$'}G/UDC" 2>/dev/null); u=${'$'}U
[ -n "${'$'}u" ] || u=${'$'}(ls /sys/class/udc 2>/dev/null | head -n 1)
# The link to the PC before anything changes: tells a running PC from one that is off.
echo "udc=${'$'}u"; echo "was=${'$'}(cat "/sys/class/udc/${'$'}u/state" 2>/dev/null)"
C=
for l in "${'$'}G"/configs/*/*; do
  [ -L "${'$'}l" ] || continue
  case "${'$'}(readlink "${'$'}l")" in
    */$NAME) node=${'$'}(cat "${'$'}H/dev"); echo "node=/dev/hidg${'$'}{node#*:}"; exit 0 ;;
    */"${'$'}F") C=${'$'}{l%/*} ;;
  esac
done
[ -n "${'$'}C" ] || { echo "Host an image first."; exit 2; }
[ -d "${'$'}H" ] && rmdir "${'$'}H" 2>/dev/null
[ -d "${'$'}H" ] || mkdir "${'$'}H" 2>/dev/null || { echo "This kernel has no USB keyboard support (CONFIG_USB_CONFIGFS_F_HID)."; exit 3; }
echo 1 > "${'$'}H/protocol"; echo 1 > "${'$'}H/subclass"; echo 8 > "${'$'}H/report_length"
[ -e "${'$'}H/no_out_endpoint" ] && echo 1 > "${'$'}H/no_out_endpoint" 2>/dev/null
cat "${'$'}R/$DESC_FILE" > "${'$'}H/report_desc"
# Read it back: a wrong descriptor gives a device the PC never uses.
cat "${'$'}H/report_desc" | cmp -s - "${'$'}R/$DESC_FILE" || { rmdir "${'$'}H"; echo "The kernel did not take the keyboard description."; exit 4; }
node=${'$'}(cat "${'$'}H/dev"); node=/dev/hidg${'$'}{node#*:}
[ -f "${'$'}node" ] && rm -f "${'$'}node"
ok=0
for t in 1 2 3; do
  echo > "${'$'}G/UDC" 2>/dev/null; ln -s "${'$'}H" "${'$'}C/$NAME" 2>/dev/null && { ok=1; break; }
  sleep 0.1
done
$WAIT_BOUND
[ ${'$'}ok = 1 ] || { rmdir "${'$'}H"; echo "The kernel refused to add the keyboard."; exit 5; }
i=0
while [ ${'$'}i -lt 40 ] && [ ! -c "${'$'}node" ]; do sleep 0.05; i=${'$'}((i + 1)); done
[ -c "${'$'}node" ] || { rm "${'$'}C/$NAME"; rmdir "${'$'}H"; $WAIT_BOUND
  echo "The keyboard was added, but Android made no device file for it."; exit 6; }
echo "node=${'$'}node"
""".trim()

    /**
     * Takes the keyboard away again. Removing the link detaches the gadget by itself; nothing is done when there is
     * no keyboard. Ends when the gadget is attached again, so a change of the USB mode can follow.
     */
    fun remove(gadget: String): String = """
G=${q(gadget)}; H="${'$'}G/functions/$NAME"
if [ -d "${'$'}H" ]; then
  U=${'$'}(cat "${'$'}G/UDC" 2>/dev/null)
  for l in "${'$'}G"/configs/*/$NAME; do
    [ -L "${'$'}l" ] || continue
    rm "${'$'}l"
$WAIT_BOUND
  done
  rmdir "${'$'}H" 2>/dev/null
fi
""".trim()

    /** Helpers for writing keys: st = USB state, rep = one report from a file (max 0.25 s), up = release until it is accepted. */
    private fun writer(dir: String, node: String, stateFile: String) = """
R=${q(dir)}; N=${q(node)}; S=${q(stateFile)}
st() { s=; { read -r s < "${'$'}S"; } 2>/dev/null; }
run() { c=; { read -r c < "${'$'}R/$RUN_FILE"; } 2>/dev/null; }
# A release is 8 zero bytes from /dev/zero (fork): a file in the cache folder can be gone or empty just then.
# -c: without the check dd would make a plain file when the keyboard is already gone.
rep() { [ -c "${'$'}N" ] && timeout 0.25 dd if="${'$'}1" of="${'$'}N" bs=8 count=1 2>/dev/null; }
up() {
  k=0
  while [ ${'$'}k -lt 300 ]; do
    rep /dev/zero && return 0
    run; [ "${'$'}c" = $OFF ] && return 1
    st; [ "${'$'}s" = configured ] || return 1
    sleep 0.1; k=${'$'}((k + 1))
  done
  return 1
}
""".trim()

    /** One key from the key pad: down and up. Prints ok, refused (the PC does not read the keyboard) or nopc. */
    fun press(key: Key, dir: String, node: String, stateFile: String): String = writer(dir, node, stateFile) + "\n" + """
st; [ "${'$'}s" = configured ] || { echo nopc; exit 0; }
if rep "${'$'}R/${key.file}"; then x=ok; else x=refused; fi
up || x=refused
echo ${'$'}x
""".trim()

    /**
     * Waits for the PC to start and presses the keys of [plan]. Prints one line per event:
     * phase=restart (the PC runs: restart it), phase=start (waiting for the PC to start), phase=send:N (step N),
     * end=done | stopped | timeout. Ends when [RUN_FILE] no longer holds [id].
     *
     * [noPc]: the port had power for seconds before the keyboard was added and nobody took the phone. A running system
     * would have, so the PC is off or just starting, and the first "configured" is the firmware.
     * [wasUp]: the PC had a link to the phone before the keyboard was added.
     *
     * The PC runs already (link up): its restart shows as "not attached" once; the next "configured" is the firmware.
     * The PC is off: the first "configured" is the firmware - except right after the cable got power ([HOTPLUG]),
     * then it was plugged into a running PC, and that one must restart first.
     */
    fun runner(
        plan: KeyPlan, id: String, dir: String, node: String, stateFile: String, now: Boolean, wasUp: Boolean, noPc: Boolean = false,
        powerFile: String = "/sys/class/power_supply/usb/online",
    ): String = buildString {
        append("ID=${q(id)}; P=${q(powerFile)}\n")
        append(writer(dir, node, stateFile)).append('\n')
        append("""
trap '' HUP PIPE
say() { echo "${'$'}1"; echo "${'$'}1" >> "${'$'}R/$LOG_FILE"; }
say "pid=${'$'}${'$'}"
# Out of the app's process group, so the system does not freeze or end this with the app.
for f in /sys/fs/cgroup/cgroup.procs /dev/cpuctl/cgroup.procs /dev/cpuset/cgroup.procs; do echo ${'$'}${'$'} > ${'$'}f; done 2>/dev/null
# Hundredths of a second, last 6 digits of the seconds with a 1 in front: the phone's shell counts in 32 bits.
now() { read -r u x < /proc/uptime; w=000000${'$'}{u%.*}; w=${'$'}{w#"${'$'}{w%??????}"}; T=1${'$'}w${'$'}{u#*.}; }
# Time since ${'$'}1; the 11-day wrap-around counts as "over".
since() { now; D=${'$'}((T - ${'$'}1)); [ ${'$'}D -ge 0 ] || D=99999999; }
pw() { p=; { read -r p < "${'$'}P"; } 2>/dev/null; }
alive() { run; [ "${'$'}c" = "${'$'}ID" ] || { say end=stopped; exit 0; }; }
""".trim()).append('\n')
        if (!now) append("""
# Adding the keyboard re-connected the phone: a running PC is back in about a second. That is not its start.
now; T0=${'$'}T; s=
while [ ${if (noPc) 0 else 1} = 1 ]; do
  alive; pw; st
  [ "${'$'}s" = configured ] && break
  since ${'$'}T0; [ ${'$'}D -ge ${if (wasUp) SETTLE_UP else SETTLE} ] && break
  [ "${'$'}p" = 0 ] && break
  sleep 0.05
done
while :; do
  case "${'$'}s" in
    configured|suspended|addressed|default)
      say phase=restart
      while :; do
        alive; st; [ "${'$'}s" = "not attached" ] && break
        since ${'$'}T0; [ ${'$'}D -gt $WAIT_MAX ] && { say end=timeout; exit 0; }
        sleep 0.05
      done ;;
  esac
  say phase=start
  off=0; tp=
  while :; do
    alive; pw; st
    if [ "${'$'}p" = 0 ]; then off=1; tp=; elif [ ${'$'}off = 1 ] && [ -z "${'$'}tp" ]; then now; tp=${'$'}T; fi
    [ "${'$'}s" = configured ] && break
    since ${'$'}T0; [ ${'$'}D -gt $WAIT_MAX ] && { say end=timeout; exit 0; }
    sleep 0.05
  done
  [ -n "${'$'}tp" ] || break
  since ${'$'}tp; [ ${'$'}D -ge $HOTPLUG ] && break
done
""".trim()).append('\n')
        append("rep /dev/zero\n")
        plan.steps.forEachIndexed { i, step ->
            append("""
say phase=send:$i
now; T1=${'$'}T
while :; do
  since ${'$'}T1; [ ${'$'}D -ge ${step.seconds * 100} ] && break
  run; [ "${'$'}c" = "${'$'}ID" ] || { up; say end=stopped; exit 0; }
  st
  if [ "${'$'}s" = configured ]; then
    rep "${'$'}R/${step.key.file}"
    ${if (step.hold) ":" else "up"}
  fi
  sleep 0.25
done
${if (step.hold) "up" else ":"}
""".trim()).append('\n')
        }
        append("say end=done\n")
    }

    /** Give up waiting for the PC after 30 minutes (hundredths of a second). */
    const val WAIT_MAX = 180000
    /** How long a PC that was there before may take to set the phone up again, and one that was not. */
    const val SETTLE_UP = 1000
    const val SETTLE = 300
    /** Configured faster than this after the cable got power = plugged into a PC that was already running. */
    const val HOTPLUG = 150
}
