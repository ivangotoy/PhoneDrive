#!/usr/bin/env bash
# Regression tests for apk-ci.sh. Build mode: whatever the build user leaves in $OUT (symlinks, a process) must
# not redirect root's write of the signed APK or replace it afterwards; an APK signed with another certificate is
# refused; the build cannot write the runner's file-command files or a shared Gradle cache; only the reviewed
# upstream sha is merged. Release mode: the signer and the build output (source and upstream sha, merge bundle,
# parents, tree) are checked before any forge call; the forge steps (upload, read-back, push, publish, draft
# cleanup, existing release or tag) run against forge-stub.py, and so does check-release.sh on the published release.
#
#   bash .forgejo/tests/build-mode.sh <repo> [apk-ci.sh under test]
#
# Build mode ends with `kill -9 -1` as the build uid, so this runs ONLY as root inside a throwaway container with
# its own PID namespace (no network) and the Android SDK at /opt/android-sdk.
# Offline: the upstream URL points at a local repo, the "Gradle build" is a fake gradlew that links a
# minimal APK with aapt2, and the keys are throwaway PKCS12 keys made here. Release mode clones a local bare repo;
# its forge is a closed local port (it then stops at the first API call) or forge-stub.py on a loopback port.
set -euo pipefail
SRC="$(cd "${1:?repo}" && pwd)"
CI="${2:-$SRC/.forgejo/apk-ci.sh}"
[ "$(id -u)" = 0 ] && [ -f /.dockerenv ] && [ "$(cat /proc/1/comm)" != systemd ] \
    || { echo "refusing: run as root inside a throwaway container only" >&2; exit 2; }
SDK=/opt/android-sdk
[ -x "$SDK/build-tools/37.0.0/aapt2" ] && [ -x "$SDK/build-tools/37.0.0/zipalign" ] \
    || { echo "no Android SDK build-tools 37.0.0 at $SDK" >&2; exit 2; }
JAR="$(ls "$SDK"/platforms/android-*/android.jar | sort -V | tail -n1)"
W="$(mktemp -d)"; chmod 755 "$W"
trap 'rm -rf "$W"' EXIT
# SDK binaries may be executable by their owner only: the fakes below run root-made copies
mkdir -p "$W/bt"; cp -R "$SDK/build-tools/37.0.0/aapt2" "$SDK/build-tools/37.0.0/zipalign" "$SDK/build-tools/37.0.0/lib64" "$W/bt/"
chmod -R a+rX "$W/bt"; chmod 755 "$W/bt/aapt2" "$W/bt/zipalign"

git config --system safe.directory '*'
git config --system url."$W/upstream.git".insteadOf https://github.com/nikakvo/PhoneDrive.git
export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid

keytool -genkeypair -keystore "$W/key.p12" -storetype PKCS12 -alias test -keyalg RSA -keysize 2048 \
    -dname CN=test -validity 2 -storepass testpass -keypass testpass >/dev/null 2>&1
SIGN_KEYSTORE_B64="$(base64 -w0 "$W/key.p12")"
CERT_SHA="$(keytool -list -v -keystore "$W/key.p12" -storepass testpass -alias test \
    | sed -n 's/^[[:space:]]*SHA256: //p' | tr -d ':' | tr 'A-F' 'a-f')"
[[ "$CERT_SHA" =~ ^[0-9a-f]{64}$ ]] || { echo "cannot read the test certificate digest" >&2; exit 2; }
keytool -genkeypair -keystore "$W/other.p12" -storetype PKCS12 -alias other -keyalg RSA -keysize 2048 \
    -dname CN=other -validity 2 -storepass testpass -keypass testpass >/dev/null 2>&1
OTHER_SHA="$(keytool -list -v -keystore "$W/other.p12" -storepass testpass -alias other \
    | sed -n 's/^[[:space:]]*SHA256: //p' | tr -d ':' | tr 'A-F' 'a-f')"
[[ "$OTHER_SHA" =~ ^[0-9a-f]{64}$ ]] || { echo "cannot read the other certificate digest" >&2; exit 2; }

printf 'victim\n' > "$W/victim"; chmod 644 "$W/victim"
BUID="$(sed -n 's/^BUILD_UID=\([0-9]*\)$/\1/p' "$CI")"
[[ "$BUID" =~ ^[0-9]+$ ]] || { echo "no BUILD_UID in $CI" >&2; exit 2; }
mkdir -p "$W/elsewhere"; chown "$BUID:$BUID" "$W/elsewhere"
# the read-only Gradle cache (apk-ci.sh RO_GRADLE), owned by another uid
[ ! -e /ci ] || { echo "/ci exists: not a throwaway container" >&2; exit 2; }
mkdir -p /ci/gradle-phonedrive/caches/modules-2; chown -R 1000:1000 /ci; chmod -R 755 /ci

# fake Gradle: links a minimal APK, then does what the case file of the work tree asks
mkfile() { mkdir -p "$(dirname "$1")"; cat > "$1"; }
make_repo() {
    local r="$W/$1/src"
    mkdir -p "$r/.forgejo"
    cp -- "$CI" "$r/.forgejo/apk-ci.sh"
    mkfile "$r/ci-test/AndroidManifest.xml" <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.example.citest"
    android:versionCode="1" android:versionName="1.0" />
EOF
    mkfile "$r/gradlew" <<EOF
#!/bin/sh
set -e
d=app/build/outputs/apk/release
mkdir -p "\$d"
"$W/bt/aapt2" link -I "$JAR" --manifest ci-test/AndroidManifest.xml --min-sdk-version 29 \\
    -o "\$d/app-release-unsigned.apk"
case "\$(cat ci-test/case)" in
    leaf) ln -s "$W/victim" .ci-out/app.apk ;;
    outdir) rm -rf .ci-out.real && mv .ci-out .ci-out.real && ln -s "$W/elsewhere" .ci-out ;;
    linger) printf 'not the signed APK\\n' > .ci-evil
            setsid sh -c 'i=0; while [ ! -s .ci-out/app.apk ] && [ \$i -lt 300 ]; do sleep 0.2; i=\$((i + 1)); done
                sleep 1; mv -f .ci-evil .ci-out/app.apk' </dev/null >/dev/null 2>&1 & ;;
    envfile) printf 'BASH_ENV=/tmp/x\\n' >> "$W/envfile/act/envs.txt" 2>/dev/null || true ;;
    cachewrite) touch /ci/gradle-phonedrive/caches/modules-2/planted 2>/dev/null || true ;;
    envdir) rm -f "$W/envdir/act/pathcmd.txt"; printf '/tmp/x\\n' > "$W/envdir/act/pathcmd.txt" ;;
esac
EOF
    chmod 755 "$r/gradlew"
    printf '%s\n' "$2" > "$r/ci-test/case"
    git -C "$r" init -q -b main
    git -C "$r" add -A
    git -C "$r" commit -q -m "case $1"
    rm -rf "$W/upstream.git"; git clone -q --bare "$r" "$W/upstream.git"
    pin "$1" "$(git -C "$r" rev-parse HEAD)"
}
# records $2 as the reviewed upstream sha of case $1
pin() { printf '%s\n' "$2" > "$W/$1/src/.forgejo/upstream.sha"; git -C "$W/$1/src" add .forgejo/upstream.sha
    git -C "$W/$1/src" commit -q -m "upstream $2"; }
# adds a commit to upstream main and prints its sha
upstream_commit() {
    rm -rf "$W/upc"; git clone -q "$W/upstream.git" "$W/upc"
    printf '%s\n' "$1" > "$W/upc/upstream-$1"; git -C "$W/upc" add -A; git -C "$W/upc" commit -q -m "upstream $1"
    git -C "$W/upc" push -q origin main; git -C "$W/upc" rev-parse HEAD; rm -rf "$W/upc"
}

# zipalign that leaves a process behind which replaces the signed APK after build mode returned
make_lingering_zipalign() {
    local out="$1"
    mkdir -p "$W/fakesdk/build-tools/99.0.0"
    printf 'not the signed APK\n' > "$W/evil.apk"; chmod 644 "$W/evil.apk"
    mkfile "$W/fakesdk/build-tools/99.0.0/zipalign" <<EOF
#!/bin/sh
"$W/bt/zipalign" "\$@" || exit
setsid sh -c 'i=0; while [ ! -s "$out/app.apk" ] && [ \$i -lt 300 ]; do sleep 0.2; i=\$((i + 1)); done
    sleep 1; cp "$W/evil.apk" "$out/.evil" && mv -f "$out/.evil" "$out/app.apk"' </dev/null >/dev/null 2>&1 &
EOF
    chmod 755 "$W/fakesdk/build-tools/99.0.0/zipalign"
}

run_build() {
    local r="$W/$1/src" sdk="$2" cert="${3:-$CERT_SHA}"
    # the runner's file command files: created writable for everyone before each step
    mkdir -p "$W/$1/act"; : > "$W/$1/act/envs.txt"; : > "$W/$1/act/pathcmd.txt"; chmod 666 "$W/$1/act/"*.txt
    [ "$1" != envdir ] || chmod 777 "$W/$1/act"
    ( cd "$W/$1" && env -i GITHUB_ENV="$W/$1/act/envs.txt" GITHUB_PATH="$W/$1/act/pathcmd.txt" PATH=/usr/sbin:/usr/bin:/sbin:/bin JAVA_HOME="${JAVA_HOME:-}" ANDROID_HOME="$sdk" \
        BASE_SHA="$(git -C "$r" rev-parse HEAD)" MERGE_AUTHOR_NAME=test MERGE_AUTHOR_EMAIL=test@example.invalid \
        SIGN_KEYSTORE_B64="$SIGN_KEYSTORE_B64" SIGN_KEY_ALIAS=test SIGN_STORE_PASSWORD=testpass \
        SIGN_KEY_PASSWORD=testpass SIGN_CERT_SHA256="$cert" \
        bash "$r/.forgejo/apk-ci.sh" build src ) > "$W/$1.log" 2>&1
}
# release mode on the build of case $1 (run it before the next make_repo: it checks the upstream sha); $2 = the
# dispatched commit when the build merged upstream (HEAD of the work tree is then the merge); $3 = the forge URL
# (default: a closed port). The repo it clones and pushes to is $W/$1/origin.git, made here unless it exists.
run_release() {
    local r="$W/$1/src" url="${3:-http://127.0.0.1:9}"
    [ -d "$W/$1/origin.git" ] || git clone -q --bare "$r" "$W/$1/origin.git"
    [ -z "${2:-}" ] || git -C "$W/$1/origin.git" update-ref refs/heads/main "$2"
    git config --system url."$W/$1/origin.git".insteadOf "$url/test/$1.git"
    ( cd "$W/$1" && env -i PATH=/usr/sbin:/usr/bin:/sbin:/bin JAVA_HOME="${JAVA_HOME:-}" ANDROID_HOME="$SDK" \
        RELEASE_TOKEN=test-token RUN_NUMBER=1 SERVER_URL="$url" REPOSITORY="test/$1" \
        BASE_SHA="${2:-$(git -C "$r" rev-parse HEAD)}" SIGN_CERT_SHA256="$CERT_SHA" \
        bash "$r/.forgejo/apk-ci.sh" release src ) > "$W/$1-release.log" 2>&1
}
signer_refused() { grep -q "is not SIGN_CERT_SHA256" "$W/$1"; }
past_signer() { grep -q "^==> signer certificate $CERT_SHA" "$W/$1" && grep -q "exists (or the check failed)" "$W/$1"; }
signed_by_test_key() {
    local v
    v="$(java -jar "$SDK/build-tools/37.0.0/lib/apksigner.jar" verify --print-certs "$1" 2>/dev/null)" \
        && grep -q "certificate SHA-256 digest: $CERT_SHA" <<< "$v"
}

FAIL=0
ok() { echo "PASS $1"; }
# bad <check> <log>...: the logs of every sub-run of the check that ran (a sub-run after a failed one has none)
bad() {
    local l; echo "FAIL $1"; shift
    for l in "$@"; do [ -e "$W/$l.log" ] && { echo "  $l.log:"; sed 's/^/    /' "$W/$l.log" | tail -n 15; }; done
    FAIL=1
}

# 1. the plain case signs and leaves the APK in $OUT
make_repo plain none
if run_build plain "$SDK" && signed_by_test_key "$W/plain/src/.ci-out/app.apk"; then ok "plain build signs .ci-out/app.apk"
else bad "plain build signs .ci-out/app.apk" plain; fi

# 2. a planted .ci-out/app.apk symlink must not make root overwrite its target
make_repo leaf leaf
run_build leaf "$SDK" || true
if [ "$(cat "$W/victim")" = victim ] && [ -f "$W/leaf/src/.ci-out/app.apk" ] && [ ! -L "$W/leaf/src/.ci-out/app.apk" ] \
    && signed_by_test_key "$W/leaf/src/.ci-out/app.apk"; then ok "app.apk symlink: target untouched, signed APK in .ci-out"
else bad "app.apk symlink: target untouched, signed APK in .ci-out" leaf; fi

# 3. .ci-out replaced by a symlink: root must refuse to write the signed APK through it
make_repo outdir outdir
if ! run_build outdir "$SDK" && [ ! -e "$W/elsewhere/app.apk" ]; then ok ".ci-out symlink: build refuses, nothing written through it"
else bad ".ci-out symlink: build refuses, nothing written through it" outdir; fi

# 4. a process left by the build must not replace the signed APK after build mode returned
make_repo glinger linger
if run_build glinger "$SDK"; then
    sleep 6
    if signed_by_test_key "$W/glinger/src/.ci-out/app.apk"; then ok "lingering build process: signed APK unchanged"
    else bad "lingering build process: signed APK unchanged" glinger; fi
else bad "lingering build process: build succeeds" glinger; fi

# 5. a process left by zipalign (SDK binaries are build output) must not replace it either
make_repo linger none
make_lingering_zipalign "$W/linger/src/.ci-out"
if run_build linger "$W/fakesdk"; then
    sleep 6
    if signed_by_test_key "$W/linger/src/.ci-out/app.apk"; then ok "lingering zipalign process: signed APK unchanged"
    else bad "lingering zipalign process: signed APK unchanged" linger; fi
else bad "lingering zipalign process: build succeeds" linger; fi

# 6. an APK signed with another certificate than SIGN_CERT_SHA256: build mode refuses, no .ci-out/app.apk
make_repo othercert none
if ! run_build othercert "$SDK" "$OTHER_SHA" && signer_refused othercert.log \
    && [ ! -e "$W/othercert/src/.ci-out/app.apk" ]; then ok "another certificate: build refuses, no app.apk"
else bad "another certificate: build refuses, no app.apk" othercert; fi

# 7. release mode accepts the fork-signed APK and goes on to the forge (closed port: the first API call fails)
make_repo relok none
if run_build relok "$SDK"; then
    if ! run_release relok && past_signer relok-release.log; then ok "release: fork-signed APK passes the signer check"
    else bad "release: fork-signed APK passes the signer check" relok-release; fi
else bad "release: build for the release check" relok; fi

# 8. release mode refuses an APK re-signed with another key before any forge call
make_repo relbad none
if run_build relbad "$SDK"; then
    a="$W/relbad/src/.ci-out/app.apk"
    java -jar "$SDK/build-tools/37.0.0/lib/apksigner.jar" sign --ks "$W/other.p12" --ks-type PKCS12 \
        --ks-key-alias other --ks-pass pass:testpass --key-pass pass:testpass --out "$W/resigned.apk" "$a"
    rm -f -- "$a"; cp -- "$W/resigned.apk" "$a"
    if ! run_release relbad && signer_refused relbad-release.log && ! grep -q "exists (or the check failed)" "$W/relbad-release.log"
    then ok "release: APK signed with another key refused before the forge"
    else bad "release: APK signed with another key refused before the forge" relbad-release; fi
else bad "release: build for the refused release" relbad; fi

# 9. the build user must not reach the release step through the runner's env/PATH file commands
make_repo envfile envfile
run_build envfile "$SDK" || true
if [ ! -s "$W/envfile/act/envs.txt" ]; then ok "runner env file: the build cannot write it"
else bad "runner env file: the build cannot write it" envfile; fi

# 10. a file command file the build user replaced (writable dir): build refuses, no app.apk
make_repo envdir envdir
if ! run_build envdir "$SDK" && grep -q "changed a runner file command file" "$W/envdir.log" \
    && [ ! -e "$W/envdir/src/.ci-out/app.apk" ]; then ok "runner PATH file replaced by the build: build refuses, no app.apk"
else bad "runner PATH file replaced by the build: build refuses, no app.apk" envdir; fi

# 11. the build user cannot change the shared Gradle cache (owned by another uid)
make_repo cachewrite cachewrite
if run_build cachewrite "$SDK" && [ ! -e /ci/gradle-phonedrive/caches/modules-2/planted ]; then ok "shared Gradle cache: the build cannot write it"
else bad "shared Gradle cache: the build cannot write it" cachewrite; fi

# 12. upstream main moved past the reviewed sha: build refuses and names the new sha, no APK
make_repo moved none
new="$(upstream_commit moved)"
if ! run_build moved "$SDK" && grep -q "upstream main is at $new, not at the reviewed" "$W/moved.log" \
    && [ ! -e "$W/moved/src/.ci-out/unsigned.apk" ]; then ok "upstream moved past the reviewed sha: build refuses, names it"
else bad "upstream moved past the reviewed sha: build refuses, names it" moved; fi

# 13. a newly reviewed upstream sha: build merges exactly that commit
make_repo pinnew none
new="$(upstream_commit pinnew)"
pin pinnew "$new"
if run_build pinnew "$SDK" && [ "$(sed -n 2p "$W/pinnew/src/.ci-out/src")" = "$new" ] \
    && [ -f "$W/pinnew/src/upstream-pinnew" ]; then ok "reviewed upstream sha: build merges it"
else bad "reviewed upstream sha: build merges it" pinnew; fi

# release mode on a merge build: the build output is data of the build user and is checked before any forge call
# (it must stop only at the closed port when intact). Copies of one build get one tampered piece each.
refused_before_forge() { grep -q "$2" "$W/$1-release.log" && ! grep -q "exists (or the check failed)" "$W/$1-release.log"; }
copy_build() { cp -a "$W/relmerge" "$W/$1"; }
make_repo relmerge none
up_old="$(git -C "$W/relmerge/src" rev-parse HEAD~1)"
new="$(upstream_commit relmerge)"
pin relmerge "$new"
base="$(git -C "$W/relmerge/src" rev-parse HEAD)"
if run_build relmerge "$SDK"; then
    for c in relsrc relnotup relnotpin reltip relpar reltree relgood relsha relurl relpush relrel reltag relpub; do copy_build "$c"; done
    # 14. an intact merge build passes every check and goes on to the forge
    if ! run_release relmerge "$base" && past_signer relmerge-release.log; then ok "release: merge build passes the build output checks"
    else bad "release: merge build passes the build output checks" relmerge-release; fi
    # 15. a malformed source sha, an upstream sha that is not on upstream main, and one that is but is not the pin
    printf 'x\n%s\n' "$new" > "$W/relsrc/src/.ci-out/src"
    o="$W/relnotup/src/.ci-out/src"; printf '%s\n%s\n' "$(sed -n 1p "$o")" "$(git -C "$W/relnotup/src" rev-parse HEAD~1)" > "$o"
    o="$W/relnotpin/src/.ci-out/src"; printf '%s\n%s\n' "$(sed -n 1p "$o")" "$up_old" > "$o"
    if ! run_release relsrc "$base" && refused_before_forge relsrc "bad source sha" \
        && ! run_release relnotup "$base" && refused_before_forge relnotup "is not on upstream main" \
        && ! run_release relnotpin "$base" && refused_before_forge relnotpin "is not the reviewed sha"
    then ok "release: bad source sha, upstream sha off upstream main or not the pin refused before the forge"
    else bad "release: bad source sha, upstream sha off upstream main or not the pin refused before the forge" relsrc-release relnotup-release relnotpin-release; fi
    # 16. a merge bundle whose tip is not the built sha, a merge with its parents swapped, and a merge with the
    #     right parents but another tree
    printf '%s\n%s\n' "$new" "$new" > "$W/reltip/src/.ci-out/src"
    # replaces the bundle and the source sha of copy $1 by a commit of tree $2 with parents $3 $4
    fake_merge() {
        local r="$W/$1/src" merge fake; merge="$(git -C "$r" rev-parse HEAD)"
        fake="$(git -C "$r" commit-tree "$2" -p "$3" -p "$4" -m fake)"
        git -C "$r" update-ref refs/heads/main "$fake"; rm -f "$r/.ci-out/merge.bundle"
        git -C "$r" bundle create -q "$r/.ci-out/merge.bundle" "$base..main"; git -C "$r" update-ref refs/heads/main "$merge"
        printf '%s\n%s\n' "$fake" "$new" > "$r/.ci-out/src"
    }
    fake_merge relpar "$(git -C "$W/relpar/src" rev-parse "HEAD^{tree}")" "$new" "$base"
    fake_merge reltree "$base^{tree}" "$base" "$new"
    if ! run_release reltip "$base" && refused_before_forge reltip "bundle tip differs" \
        && ! run_release relpar "$base" && refused_before_forge relpar "merge parents differ" \
        && ! run_release reltree "$base" && refused_before_forge reltree "merge tree differs"
    then ok "release: merge bundle with another tip, parents or tree refused before the forge"
    else bad "release: merge bundle with another tip, parents or tree refused before the forge" reltip-release relpar-release reltree-release; fi

    # release mode against forge-stub.py: the merge is pushed and the release published only after the asset reads
    # back intact; a failure before publishing deletes the draft; an existing tag stops it before any release is made
    mkdir "$W/forge"
    python3 -I "$SRC/.forgejo/tests/forge-stub.py" "$W/forge" relsha=shadiff relurl=foreignurl relrel=relexists reltag=tagexists relpub=tagwrong &
    for _ in $(seq 100); do [ -s "$W/forge/port" ] && break; sleep 0.1; done
    forge="http://127.0.0.1:$(cat "$W/forge/port")"
    merge="$(git -C "$W/relmerge/src" rev-parse HEAD)"
    # failed with message $2, deleted its draft, published nothing and left origin main at the dispatched commit
    draft_deleted() {
        grep -q "$2" "$W/$1-release.log" && grep -q '^DELETE .*/releases/1$' "$W/forge/$1.log" \
            && ! grep -q '^PATCH' "$W/forge/$1.log" && [ "$(git -C "$W/$1/origin.git" rev-parse main)" = "$base" ]
    }
    # 17. intact build: merge pushed, release published as the merge
    if run_release relgood "$base" "$forge" && grep -q "^==> published v1.0-ci1" "$W/relgood-release.log" \
        && [ "$(git -C "$W/relgood/origin.git" rev-parse main)" = "$merge" ] \
        && grep -q "^PATCH .*/releases/1 {\"draft\": false, \"target_commitish\": \"$merge\"}$" "$W/forge/relgood.log" \
        && ! grep -q '^DELETE' "$W/forge/relgood.log"; then ok "release: intact build published, merge pushed"
    else bad "release: intact build published, merge pushed" relgood-release; fi
    # check-release.sh on the release of case 17 (log check-$1); $2 = local APK, $3 = certificate it expects,
    # $4 = tag (default v1.0-ci1); CHECK_SDK = another SDK
    check_release() {
        ( env -i PATH=/usr/sbin:/usr/bin:/sbin:/bin JAVA_HOME="${JAVA_HOME:-}" ANDROID_HOME="${CHECK_SDK:-$SDK}" \
            SERVER_URL="$forge" REPOSITORY=test/relgood SIGN_CERT_SHA256="${3:-$CERT_SHA}" \
            bash "$SRC/.forgejo/check-release.sh" "${4:-v1.0-ci1}" ${2:+"$2"} ) > "$W/check-$1.log" 2>&1
    }
    stub_fault() { curl -sS -X POST "$forge/fault/relgood/$1" >/dev/null; }
    built="$W/relmerge/src/.ci-out/app.apk"
    python3 -I - "$built" "$W/changed.apk" <<'EOF2'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as a, zipfile.ZipFile(sys.argv[2], "w") as b:
    for i in a.infolist():
        b.writestr(i, a.read(i) + (b"\0" if i.filename == "AndroidManifest.xml" else b""))
EOF2
    # 18. check-release.sh passes on the published release, also against the build it came from
    if check_release ok "$built" && grep -q "^release v1.0-ci1 checked" "$W/check-ok.log"
    then ok "check-release: published release and its build pass"
    else bad "check-release: published release and its build pass" check-ok; fi
    # 19. check-release.sh fails on a release text with another sha256, certificate or version, an asset on another
    #     host, an APK signed by another key than the one named, a tag on another commit, a local APK with another
    #     entry, a second asset, a tag without the APK's versionName, an apksigner.jar that is not the pinned one
    stub_fault bodysha; check_release bodysha || true
    stub_fault bodyversion; check_release version || true
    stub_fault foreignurl; check_release url || true
    stub_fault "cert:$OTHER_SHA"; check_release certline || true
    stub_fault "cert:$OTHER_SHA"; check_release cert "" "$OTHER_SHA" || true
    stub_fault tagwrong; check_release tag || true
    stub_fault none; check_release entry "$W/changed.apk" || true
    stub_fault twoassets; check_release assets || true
    stub_fault anytag; check_release tagname "" "" v2.0-ci1 || true
    mkdir -p "$W/badjar/build-tools/37.0.0/lib"
    { cat "$SDK/build-tools/37.0.0/lib/apksigner.jar"; printf x; } > "$W/badjar/build-tools/37.0.0/lib/apksigner.jar"
    stub_fault none; CHECK_SDK="$W/badjar" check_release jar || true
    if grep -q "^FAIL: asset sha256 .* is not the one in the release text" "$W/check-bodysha.log" \
        && grep -q "^FAIL: the release text names another package or version" "$W/check-version.log" \
        && grep -q "^FAIL: asset URL http://example.invalid/.* is not on" "$W/check-url.log" \
        && grep -q "^FAIL: the release text names another signing certificate" "$W/check-certline.log" \
        && grep -q "^FAIL: signer certificate $CERT_SHA is not $OTHER_SHA" "$W/check-cert.log" \
        && grep -q "^FAIL: tag v1.0-ci1 points at f\{40\}" "$W/check-tag.log" \
        && grep -q "^differs: AndroidManifest.xml$" "$W/check-entry.log" && grep -q "^FAIL: entries outside" "$W/check-entry.log" \
        && grep -q "^FAIL: release v1.0-ci1: not published with exactly one asset" "$W/check-assets.log" \
        && grep -q "^FAIL: tag v2.0-ci1 does not carry versionName 1.0$" "$W/check-tagname.log" \
        && grep -q "^FAIL: .*/apksigner.jar is not the apksigner.jar pinned in apk-ci.sh$" "$W/check-jar.log" \
        && ! grep -q "checked$" "$W"/check-{bodysha,version,url,certline,cert,tag,entry,assets,tagname,jar}.log
    then ok "check-release: other sha256, version, asset host, certificate, signer, tag commit, entry, asset count, tag name or apksigner.jar fails"
    else bad "check-release: other sha256, version, asset host, certificate, signer, tag commit, entry, asset count, tag name or apksigner.jar fails" \
        check-bodysha check-version check-url check-certline check-cert check-tag check-entry check-assets check-tagname check-jar; fi
    # 20. the asset reads back with other bytes, or its download URL is on another host
    if ! run_release relsha "$base" "$forge" && draft_deleted relsha "downloaded asset sha256 differs" \
        && ! run_release relurl "$base" "$forge" && draft_deleted relurl "asset download URL is not on"
    then ok "release: asset with other bytes or on another host: draft deleted, nothing pushed or published"
    else bad "release: asset with other bytes or on another host: draft deleted, nothing pushed or published" relsha-release relurl-release; fi
    # 21. origin refuses the push of the merge
    git clone -q --bare "$W/relpush/src" "$W/relpush/origin.git"
    printf '#!/bin/sh\necho refused by the test hook >&2\nexit 1\n' > "$W/relpush/origin.git/hooks/pre-receive"
    chmod 755 "$W/relpush/origin.git/hooks/pre-receive"
    if ! run_release relpush "$base" "$forge" && draft_deleted relpush "push of the merge failed"
    then ok "release: refused push of the merge: draft deleted, nothing published"
    else bad "release: refused push of the merge: draft deleted, nothing published" relpush-release; fi
    # 22. a release of the tag exists already (the tag does not), or the tag exists already
    if ! run_release relrel "$base" "$forge" && grep -q "release v1.0-ci1 exists" "$W/relrel-release.log" \
        && ! grep -q '^POST' "$W/forge/relrel.log" \
        && ! run_release reltag "$base" "$forge" && grep -q "tag v1.0-ci1 exists" "$W/reltag-release.log" \
        && ! grep -q '^POST' "$W/forge/reltag.log"; then ok "release: existing release or tag: no release made"
    else bad "release: existing release or tag: no release made" relrel-release reltag-release; fi
    # 23. the published tag points at another commit: fails, and the published release is left for a person
    if ! run_release relpub "$base" "$forge" && grep -q "published tag v1.0-ci1 points at f\{40\}, expected $merge" "$W/relpub-release.log" \
        && ! grep -q '^DELETE' "$W/forge/relpub.log"; then ok "release: published tag on another commit fails"
    else bad "release: published tag on another commit fails" relpub-release; fi
    curl -sS -X POST "$forge/shutdown" >/dev/null || true
    wait
else bad "release: merge build for the build output checks" relmerge; fi

[ "$FAIL" = 0 ] && echo "ALL PASS" || echo "SOME FAILED"
exit "$FAIL"
