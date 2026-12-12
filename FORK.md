# PhoneDrive fork

This repository is a fork of [nikakvo/PhoneDrive](https://github.com/nikakvo/PhoneDrive) (MIT). The app is
upstream's PhoneDrive with the fixes listed below. This fork builds and signs its own APK releases. The README,
BUILD.md and the in-app links all describe upstream.

## Releases

Releases are published at <https://git.digtvbg.com/ivangotoy/PhoneDrive/releases>:

- tag `v<versionName>-ci<run>`, for example `v1.2.0-ci2`;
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

- Detection: in a disk image cut short, each partition's boot sector stays paired with its own partition, so
  file systems, the "file system bigger than its space" warning and the family are no longer mixed up.
- Resize with "Erase and use the full size" reads the drive label from the partition that holds the first file
  system listed, for example the EFI partition after a BIOS boot partition.
- Rename checks the trimmed name that is actually used.
- The image list is read again when any drive is ejected, not only Drive 1.
- Unpack quotes the image name in its root script: a crafted file name inside a ZIP can no longer run commands
  as root. Control characters in a name inside a ZIP become `_`.
- The image list and the folder picker skip names that hold a line break (newline or carriage return). The app
  reads root output line by line, so such a name could add a made-up row whose path is chosen by whoever named
  the file, and Delete, Rename or Host would then act on that path as root.
- Rename, Create image and New folder refuse a name with a control character (newline, tab, ...). A folder
  that already has such a name keeps working.
- Root scripts print folder names and write the hosted image's path with printf, not echo: a folder named `-n`
  no longer disappears from the folder picker, and the phone's shell no longer changes names with a backslash.
- Unpack drops the dots at the start of the name of the file inside a ZIP (`.disk.img` -> `disk.img`). The image
  list skips names that start with a dot, so the unpacked image used space but could not be seen or deleted.
- Unpack with "Delete after" says the packed file was deleted only when it was; otherwise it says why it could not
  be deleted.
- Each unpack first removes every unpack temp file (`.phonedrive-unpack-*.part`) in the images folder, so a
  temp file left behind when the app was killed or the phone restarted during an unpack does not stay forever.
- The pid file of a long root job and the scratch file system made while creating an image are kept in the app's
  own cache folder, not in /data/local/tmp. The adb shell user can write /data/local/tmp, so it could have swapped
  them for links and made root overwrite or read a file of its choice, or stop a process of its choice on Cancel.
- Cancel stops only a long root job this app has running now. A pid file left by a job that never ended (phone
  restarted, root shell killed) names a process that may be another one by now: it is removed before the next job
  starts, and Cancel with no job running stops nothing.
- When the kernel refuses an image and putting the USB mode back fails too, the app keeps the old USB mode, so
  the next Eject can still put it back.
- Ejecting every drive empties each drive on its own: a drive the PC still holds no longer keeps the other
  drive loaded. The USB mode goes back only when every drive is empty.
- Calculate checksum and Verify show a progress bar and the amount checked instead of only a spinner. Root reads
  how far the hashing tool is in the image (its file offset in /proc). Where that cannot be read, the dialog keeps
  its spinner.
- JVM tests cover the whole detection pipeline on generated images, the checksum-list lookup behind Verify,
  root command quoting and the small format and path helpers. They also cover the token and path check of a
  "Host <image>" home screen shortcut, the one request another app can send to make PhoneDrive host a file. They also cover how the app reads root shell output
  for the USB gadget, its drives and link state (also ejecting every drive while the PC holds one), and for the images folder (file list, free space, sub-folders).
  They also cover Unpack's plan on ZIP, ZIP64, xz and zstd files built in the tests: output name (also for a file inside a ZIP whose name starts with a dot), exact size and
  the refusals. `RootShell.run` and `RootShell.runLong` go through replaceable runners so these tests can feed
  canned output. The image list, folder picker and unpack temp-file cleanup scripts also run with a real `sh` on
  test folders (also folder names such as `-n` or with a backslash). So do the long root jobs, through the real pid-file wrapper: Create (blank, and FAT32 with no
  table, MBR or GPT, read back by detection; names with a control character refused, also for a new folder), Erase and use the full size, Resize, Checksum, and Cancel of a
  running checksum, and a left-over pid file that Cancel leaves alone. So does reading how far a running checksum is, from a process that holds the image open.

To build it yourself, see [BUILD.md](BUILD.md).
