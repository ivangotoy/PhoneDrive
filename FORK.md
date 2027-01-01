# PhoneDrive fork

This repository is a fork of [nikakvo/PhoneDrive](https://github.com/nikakvo/PhoneDrive) (MIT). The app is
upstream's PhoneDrive with the changes listed below. This fork builds and signs its own APK releases. The README,
BUILD.md and the in-app links all describe upstream.

## Releases

Releases are published at <https://git.digtvbg.com/ivangotoy/PhoneDrive/releases>:

- tag `v<versionName>-ci<run>`, for example `v1.2.1-ci10`;
- one asset, `PhoneDrive-<tag>.apk`;
- the release text lists the upstream commit that was merged, the APK's sha256 and the signing certificate.

The version name and versionCode are upstream's own. The `-ci<run>` part of the tag tells fork builds apart.

## Signing key

The APK is signed with the fork's own key. Its certificate SHA-256 is:

```
76061b53a09f2859dcd168ef137cd5eaed3da18052bafe126556e6d488a48447
```

Android does not install an APK over an app signed with another key. To switch from an upstream build (or from
your own build) to a fork build, uninstall PhoneDrive first. Uninstalling removes the app's settings, such as the
images folder choice. The images themselves stay in the phone's storage.

To check a downloaded APK, use `apksigner` from the Android SDK build-tools:

```
sha256sum PhoneDrive-<tag>.apk
apksigner verify --print-certs PhoneDrive-<tag>.apk
```

- The sha256 must match the release text.
- `apksigner` must print `Verifies` and one signer with `certificate SHA-256 digest:` equal to the value above.

`.forgejo/check-release.sh <tag> [local.apk]` does these checks on a published release, using anonymous API calls.
It also checks the package and version against the release text and the tag, and that the tag points at the
commit the release text names. With a local APK, for example your own build of that commit, it also compares
every entry outside `META-INF/`. It needs curl, python3, java and `ANDROID_HOME` with build-tools 37.0.0 (see its
header).

[Obtainium](https://github.com/ImranR98/Obtainium) can be pointed at this repository: add
`https://git.digtvbg.com/ivangotoy/PhoneDrive` with the override source "Forgejo (Codeberg)". Obtainium's per-app
options include expected signing certificate hashes, so the certificate above can be entered there.

## How a release is built

`.forgejo/workflows/apk-release.yml` is started by hand (workflow_dispatch). The logic is in
`.forgejo/apk-ci.sh`:

1. Clone the dispatched commit.
2. As an unprivileged user that owns nothing outside the work tree, with no signing key and a scrubbed
   environment:
   - merge the reviewed upstream commit recorded in `.forgejo/upstream.sha` (the release stops while upstream
     `main` is at any other commit, and when the merge conflicts);
   - run the unit tests (failing tests stop the release);
   - build the unsigned release APK.
3. Stop every process of that user. Stop if the build changed the runner's files that pass environment
   variables or PATH entries to the release step. Zipalign a copy of the APK, then sign it as root with the fork key through a
   pinned `apksigner.jar`.
4. Check that the result has exactly one signer with the certificate above. The release step checks its own copy
   of the APK again before it calls the forge.
5. Upload the APK to a draft release and download it back, then compare the sha256. Push the upstream merge to
   `main`, then publish. The release step uses the `PHONEDRIVE_RELEASE_TOKEN` secret.

New upstream commits reach a release only after review: record the reviewed upstream sha in
`.forgejo/upstream.sha` and commit it.

The only workflow on this forge is `apk-release`, started by hand: a push or pull request here runs no tests (the
GitHub Actions run that BUILD.md describes is upstream's). The unit tests run inside every release build.

`.forgejo/tests/build-mode.sh` tests `apk-ci.sh` offline. It runs only as root inside a throwaway container (see
its header). It covers:

- the signing and signer checks, in the build and again in the release step;
- the build user's limits: it cannot redirect or replace the signed APK, or write the runner's file-command files
  or a shared Gradle cache;
- the upstream pin: the build merges only the reviewed sha;
- the release step's checks of the build output: source and upstream sha, merge bundle, parents and tree;
- the release step's forge calls against a local stub (`.forgejo/tests/forge-stub.py`): an intact release, an
  asset that reads back changed or from another host, a refused push, an existing release or tag, and a
  published tag on another commit;
- `check-release.sh` against the stub's published release: it passes, and it fails on another sha256,
  version or certificate in the release text, an asset on another host, another signer, a tag on another
  commit, a local APK with a changed entry, a second asset, a tag without the APK's version name, and an
  `apksigner.jar` that is not the pinned one.

## Fork changes to the app

Upstream 1.3.0 already includes the fixes this fork sent upstream, and upstream's own versions of the control-character
and leading-dot fixes. On top of the upstream version pinned in `.forgejo/upstream.sha`, the fork changes:

- Root scripts print folder names and Unpack's "already exists" text with printf, not echo, and the USB gadget code
  reads its state and writes the drive name and the hosted image's path with printf. A folder named `-n` no longer
  disappears from the folder picker, and the phone's shell no longer changes names with a backslash.
- Cancel stops only a long root job this app has running now. A pid file left by a job that never ended (phone
  restarted, root shell killed) names a process that may be another one by now: it is removed before the next job
  starts, and Cancel with no job running stops nothing.
- Ejecting every drive empties each drive on its own: a drive the PC still holds no longer keeps the other drive
  loaded. The USB mode goes back, and the Boot key keyboard is taken away, only when every drive is empty.
  Any eject in PhoneDrive stops a waiting Boot key, also that of one drive of two: it could press its key into the
  running PC.
- When the PC ejects the last image, a waiting Boot key stops too, instead of pressing its key at the next start or in
  the next PC. While another drive still holds an image it goes on waiting. When Android ended the app before that
  eject, the key stops as soon as PhoneDrive is opened again; if it is not opened, the key goes on waiting, for the 30
  minutes it waits at most, and is still pressed when a PC starts in that time. A USB state that could not be read no
  longer ends the notification, so an eject on the PC after it is still noticed.
- A Boot key or key pad key is always let go, also when Android emptied the cache folder or a file there is damaged, and
  Boot key starts again after the cache was emptied while it waited.
- When the kernel refuses an image and putting the USB mode back fails too, the app keeps the old USB mode, so the
  next Eject can still put it back.
- Calculate checksum and Verify show a progress bar and the amount checked instead of only a spinner. Root reads how
  far the hashing tool is in the image (its file offset in /proc). Where that cannot be read, the dialog keeps its
  spinner.
- Unpack with "Delete after" says the packed file was deleted only when it was; otherwise it says why it could not
  be deleted.
- Creating an image or a folder refuses a name with a control character also below the dialogs (Images.create and
  Images.ensureDir), with the dialogs' text. A folder that already has such a name keeps working.
- Verify shows a match only when every checksum list that names the image agrees, not just the first one it finds.
- A Host intent of another app that carries a class PhoneDrive does not have no longer ends the app (Android 10 to 12L).
- Help's "Checksum list" row names every checksum list Verify reads.
- Renaming an image to the same name in another case ("kali.iso" -> "Kali.iso") also works where the phone's
  storage ignores case: it goes through a second name, `<new name>.phonedrive-rename`, then to the new name. Another
  file with the new name, or a second hard link to the image, is still refused.
- Unpack takes a zstd file made of several frames (for example two .zst files joined): it unpacks to more than its
  first frame says, which is no longer refused as damaged. Fewer bytes than that still are.
- For a zstd file, whose size before unpacking is only its first frame's, the Unpack dialog says "Size after
  unpacking: at least <size>" and that unpacking stops if less than 256 MB would stay free, and the progress bar
  follows the packed file read. Before, it showed the first frame's size as the whole size, and the progress stopped
  at 100% with "500 B of 300 B unpacked".
- Sizes always show a dot and Western digits ("1.5 GB"), like the rest of the English UI, whatever the phone language.
- A size just under the next unit shows in that unit: "1 MB", not "1024 KB" (the same for MB, GB and TB).
- Rename shows why a name cannot be used, with the texts of Create image, and refuses the name of another image
  (case ignored) before the tap instead of after it.
- Eject from the Quick Settings tile says why when it is refused (for example "The PC is still using the drive"),
  like Eject in the notification. Before, the tile showed nothing and kept its Eject label.
- The Calculate checksum result has an optional Expected checksum field. A checksum pasted from a download page
  shows Match or MISMATCH under the result. The first run of hex characters with a checksum's length counts, so a
  whole `hash  name` line works too; a checksum of another type, or text with none, says so.
- Unpack of a ZIP that holds several files lists them in its dialog (name and size, image files first, largest
  first) and unpacks the one you choose, with its name, size and space check. With no choice it takes the same file
  as before (the largest image). Before, only that file could be unpacked on the phone. A name the ZIP lists twice
  counts once, as its first entry, the one unpacking finds.
- Unpack of a ZIP checks the CRC-32 of the file it wrote against the one in the ZIP's central directory and refuses
  a damaged file ("The unpacked image does not match the ZIP's CRC-32 checksum"), keeping nothing. Before, a damaged
  file of the right length became an image without an error: the ZIP reader computes the CRC-32 but never compares
  it. gzip, xz, bzip2 and zstd already check their data while unpacking.
- Unpack of a ZIP whose file names are not marked UTF-8 finds the file it shows. This covers ZIPs from macOS
  Archive Utility (UTF-8 names without the mark), ZIPs from old Windows tools with an Info-ZIP Unicode Path field,
  and ZIPs from old PowerShell (a `\` between folders). Before, the dialog showed a garbled name and unpacking
  failed with "<name> was not found in the ZIP": the dialog read names one way and unpacking another. A name in an
  old code page with no Unicode Path field shows `?` for the characters that are not UTF-8.
- Unpack keeps the 256 MB free also when the unpacked size is not known before (gzip, bzip2, zstd of several frames) or
  a ZIP lies about it: it stops before the image would take them, and keeps nothing. Before, only the dialog checked.
- Invisible and right-to-left characters in the name of a ZIP's file show as `_` in the Unpack dialog, in its errors
  and in the new image's name, like control characters. Before, such a name could look like that of another image.
  Invisible are Unicode's format characters (Cf) and all it calls Default_Ignorable_Code_Point, so also the variation
  selector behind some emoji. Spaces, blank symbols (U+2800) and letters that look alike in two scripts stay: with
  those a name can still look like another.
- Cancel also stops Unpack while it skips the files before the chosen one in a ZIP. Before, it had no effect until then.
- With the cable out an image that stays hosted no longer drains the battery: "Keep awake" keeps the phone awake only
  while the cable is in, and the USB state is read every 30 s instead of every 3 s (every second while the app is
  open, as before). Plugging in is noticed at once, through Android's own USB and power messages. A Boot key that
  waits for the PC keeps the phone awake with the cable out too, for the 30 minutes it waits at most.

The fork's own JVM tests:

- the long root jobs on a real `sh`, through the real pid-file wrapper: Create (blank, and FAT32 with no table, MBR or
  GPT, read back by detection; names with a control character refused, also for a new folder), Erase and use the full
  size, Resize, Checksum and Cancel of a running checksum (`RootShell.runLong` goes through a replaceable
  `RootShell.longRunner` for this);
- a left-over pid file that Cancel leaves alone;
- how far a running checksum is, read from a process that holds the image open;
- the token and path check of a "Host <image>" home screen shortcut, the one request another app can send to make
  PhoneDrive host a file;
- ejecting every drive while the PC holds one; the Boot key keyboard goes only with the last drive and before the USB
  mode changes, and every eject stops a waiting Boot key first (read from the source);
- a pressed key is let go without the release's file, with an empty or cut-off one, and while the PC does not read; the
  script's log stays the app's own file;
- a Boot key from before the app was ended is taken up again, and stopped when no drive holds an image any more (read
  from the source);
- folder names such as `-n` or with a backslash in the folder picker;
- the output name of a file inside a ZIP whose name starts with a dot, through Unpack's plan;
- the reason the Rename dialog shows for a name;
- Rename on a real `sh`: a plain rename, a case-only change, and another file or a second hard link refused (the
  case-ignoring case runs when java.io.tmpdir is on a casefolded folder);
- the size check after unpacking, with a zstd file of two frames;
- the progress of an unpack, with a zstd file that unpacks to more than its first frame, and with an empty file from
  a ZIP;
- sizes just under the next unit, and sizes under another phone language;
- the Expected checksum field: match in any case, mismatch, a pasted line, another type, and text with no checksum;
- Verify with several checksum lists: one that disagrees, lists that agree, a failed calculation, and each type calculated
  once;
- a "Host <image>" intent whose extras cannot be read;
- the files of a ZIP the Unpack dialog lists and the one it takes when none is chosen (a name the ZIP lists twice
  counts once, as its first entry), and through Unpack's plan the chosen file's name, size and refusal text, and the
  list a refused file still brings;
- the CRC-32 check of a file unpacked from a ZIP, with ZIPs streamed as Unpack reads them: an intact file passes
  (also with a CRC-32 above 0x7FFFFFFF), a damaged stored or deflated file of the right length is refused, a chosen
  file and a name the ZIP lists twice use that file's own CRC-32, and the CRC-32 read from both test ZIPs;
- the names of ZIP files not marked UTF-8, through Unpack's plan and streamed as Unpack reads them: UTF-8 bytes, a
  code page with a Unicode Path field (and one whose checksum does not fit), a marked name with such a field, and a
  `\` between folders on MS-DOS and Unix;
- invisible and right-to-left characters in the names of a ZIP's files: none in the dialog, a refusal or the new name,
  every other character stays, and the file is still found by its real name;
- with the cable out: no wake lock and rare readings of the USB state, and neither with the cable in; a waiting Boot
  key keeps the wake lock in both cases.

Upstream's tests cover the rest.

To build it yourself, see [BUILD.md](BUILD.md).
