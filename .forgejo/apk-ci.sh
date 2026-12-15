#!/usr/bin/env bash
# PhoneDrive fork: APK release pipeline (workflow: .forgejo/workflows/apk-release.yml).
#
#   apk-ci.sh build <workdir>       root in the job container: runs build-user as an unprivileged
#                                   user with a scrubbed environment (no signing key), then signs
#                                   the APK with the fork key and the pinned apksigner.jar
#   apk-ci.sh build-user <workdir>  unprivileged: merge the reviewed upstream sha, run the unit tests, build
#                                   the unsigned release APK -> $OUT/unsigned.apk
#   apk-ci.sh release <workdir>     forge token: check the APK signer -> draft release -> upload ->
#                                   download back and compare sha256 -> push the merge to main -> publish
#
# The release step runs this script as fetched from the dispatched commit, never the copy in the
# build workspace. A failure before publish deletes the draft.
set -euo pipefail
export GIT_HTTP_LOW_SPEED_LIMIT="${GIT_HTTP_LOW_SPEED_LIMIT:-1024}" GIT_HTTP_LOW_SPEED_TIME="${GIT_HTTP_LOW_SPEED_TIME:-60}"

MODE="${1:?mode}"; WORK="$(cd "${2:?workdir}" && pwd)"
UPSTREAM_URL=https://github.com/nikakvo/PhoneDrive.git
UPSTREAM_BRANCH=main
# the upstream commit the fork has reviewed: a release merges exactly this one and refuses while upstream
# main is anywhere else (review the new upstream commits, then record the new sha here)
UPSTREAM_PIN=.forgejo/upstream.sha
# the build uid owns nothing outside its work tree: shared caches and the SDK are read-only for it
BUILD_UID=1001
# PhoneDrive's own Gradle home, mounted read-only into this job at /ci/gradle-phonedrive (nothing in this pipeline
# writes it; whether other jobs can is up to the runner's config), used for the wrapper distribution and the
# dependency cache; the runner's shared /ci/gradle is not read
RO_GRADLE=/ci/gradle-phonedrive
OUT="$WORK/.ci-out"
# fork signing certificate (SHA-256 of the DER) the signed APK must carry
SIGN_CERT_SHA256="${SIGN_CERT_SHA256:-76061b53a09f2859dcd168ef137cd5eaed3da18052bafe126556e6d488a48447}"
APKSIGNER_JAR=/opt/android-sdk/build-tools/37.0.0/lib/apksigner.jar
APKSIGNER_JAR_SHA256=2defad215d7ff52968a409cde528cdaef7918b115e276b8e3378ca7a178e4180
JAVA="${JAVA_HOME_21:-${JAVA_HOME:-/usr}}/bin/java"

log() { printf '==> %s\n' "$*" >&2; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
sha() { sha256sum "$1" | cut -d' ' -f1; }
jget() { python3 -I -c 'import json,sys;d=json.load(sys.stdin)
for k in sys.argv[1].split("."): d=d[int(k)] if k.isdigit() else d[k]
print(d)' "$1"; }
# the pinned apksigner.jar, copied into the root-only dir $1 and checked there
pinned_jar() {
    cp -- "$APKSIGNER_JAR" "$1/apksigner.jar"
    [ "$(sha "$1/apksigner.jar")" = "$APKSIGNER_JAR_SHA256" ] || die "$APKSIGNER_JAR is not the pinned apksigner.jar"
}
# fails unless APK $1 verifies with exactly one signer whose certificate is SIGN_CERT_SHA256; $2 = root-only dir
# holding the pinned jar (pinned_jar). java never sees RELEASE_TOKEN.
check_signer() {
    local apk="$1" dir="$2" cert
    [[ "$SIGN_CERT_SHA256" =~ ^[0-9a-f]{64}$ ]] || die "SIGN_CERT_SHA256 is not a SHA-256 digest"
    (cd "$dir" && env -u RELEASE_TOKEN "$JAVA" -Djava.io.tmpdir="$dir" -jar "$dir/apksigner.jar" verify \
        --print-certs --verbose "$apk") > "$dir/verify" 2>&1 \
        || { cat "$dir/verify" >&2; die "the signed APK does not verify"; }
    grep -qx 'Verifies' "$dir/verify" && grep -qx 'Number of signers: 1' "$dir/verify" \
        || { cat "$dir/verify" >&2; die "the signed APK does not have exactly one signer"; }
    cert="$(sed -n 's/^.*[Ss]igner.*: certificate SHA-256 digest: \([0-9a-f]\{64\}\)$/\1/p' "$dir/verify" | sort -u)"
    [ "$cert" = "$SIGN_CERT_SHA256" ] || die "signer certificate ${cert:-(none)} is not SIGN_CERT_SHA256 $SIGN_CERT_SHA256: nothing is published"
}
build_tool() { printf '%s\n' "${ANDROID_HOME:-/opt/android-sdk}"/build-tools/*/"$1" | sort -V | tail -n1; }
# copies build tool $1 (and its lib64/) into the new root-owned dir $2 and prints the copy's path: SDK binaries
# may be executable by their owner only, and the build user runs the copy
tool_copy() {
    local t; t="$(build_tool "$1")"
    mkdir -m 0755 "$2"; cp -- "$t" "$2/$1"; chmod 0755 "$2/$1"
    [ ! -d "${t%/*}/lib64" ] || { cp -R -- "${t%/*}/lib64" "$2/lib64"; chmod -R a+rX "$2/lib64"; }
    printf '%s\n' "$2/$1"
}
# SDK binaries are build output (whoever can write the SDK chose them): run them as the build user
# with an empty environment
as_builder() { setpriv --reuid="$BUILD_UID" --regid="$BUILD_UID" --clear-groups env -i "$@"; }
# kills every process of the build user and fails unless none is left within 30 s (zombies aside): procps kill
# needs "--" before -1, and kill -1 itself exits non-zero when there was nothing to kill
kill_builder() {
    local p st left nl=$'\n'
    local re_uid="${nl}Uid:[[:space:]]+([0-9]+[[:space:]]+)*${BUILD_UID}[[:space:]]" re_zombie="${nl}State:[[:space:]]+Z"
    for _ in $(seq 150); do
        setpriv --reuid="$BUILD_UID" --regid="$BUILD_UID" --clear-groups kill -9 -- -1 2>/dev/null || true
        left=""
        for p in /proc/[0-9]*; do
            st="$(cat "$p/status" 2>/dev/null)" || continue
            [[ "$nl$st$nl" =~ $re_uid ]] || continue
            [[ "$nl$st" =~ $re_zombie ]] && continue
            left="$left ${p#/proc/}"
        done
        [ -z "$left" ] && return 0
        sleep 0.2
    done
    die "processes of uid $BUILD_UID survived kill -9:$left"
}

if [ "$MODE" = build-user ]; then
    cd "$WORK"
    BASE_SHA="${BASE_SHA:-$(git rev-parse HEAD)}"
    rm -rf "$OUT"; mkdir -p "$OUT"
    printf '.ci-out/\n.ci-home/\n' >> .git/info/exclude
    git checkout -q -B main "$BASE_SHA"
    GIT_AUTHOR_NAME="${MERGE_AUTHOR_NAME:-apk-ci}" GIT_AUTHOR_EMAIL="${MERGE_AUTHOR_EMAIL:-apk-ci@localhost}"
    export GIT_AUTHOR_NAME GIT_AUTHOR_EMAIL GIT_COMMITTER_NAME="$GIT_AUTHOR_NAME" GIT_COMMITTER_EMAIL="$GIT_AUTHOR_EMAIL"

    UP_SHA="$(cat "$UPSTREAM_PIN" 2>/dev/null)" || true
    [[ "$UP_SHA" =~ ^[0-9a-f]{40}$ ]] || die "$UPSTREAM_PIN does not hold the reviewed upstream sha (40 hex)"
    log "merging $UPSTREAM_URL $UPSTREAM_BRANCH at the reviewed $UP_SHA"
    git fetch -q --no-tags "$UPSTREAM_URL" "+refs/heads/$UPSTREAM_BRANCH:refs/ci/upstream"
    UP_HEAD="$(git rev-parse refs/ci/upstream)"
    [ "$UP_HEAD" = "$UP_SHA" ] || die "upstream $UPSTREAM_BRANCH is at $UP_HEAD, not at the reviewed $UP_SHA: review the upstream changes, then record $UP_HEAD in $UPSTREAM_PIN"
    if git merge-base --is-ancestor "$UP_SHA" HEAD; then
        log "upstream $UP_SHA already merged"
    else
        git merge -q --no-ff --no-edit -m "Merge nikakvo/PhoneDrive $UPSTREAM_BRANCH ${UP_SHA:0:12}" "$UP_SHA" \
            || die "merge conflict with upstream $UP_SHA: resolve by hand"
    fi
    SRC_SHA="$(git rev-parse HEAD)"
    [ "$SRC_SHA" = "$BASE_SHA" ] || git bundle create -q "$OUT/merge.bundle" "$BASE_SHA..main"
    printf '%s\n%s\n' "$SRC_SHA" "$UP_SHA" > "$OUT/src"

    # no keystore.properties and no sign_* Gradle properties: the release APK is built unsigned;
    # the unit tests fail the build before anything is signed or published
    [ ! -e keystore.properties ] || die "keystore.properties is in the tree"
    export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$WORK/.ci-home/gradle}"
    dist=""; w=gradle/wrapper/gradle-wrapper.properties
    [ ! -f "$w" ] || dist="$(sed -n 's#^distributionUrl=.*/\([A-Za-z0-9._-]*\)\.zip$#\1#p' "$w")"
    if [ -n "$dist" ] && [ -d "$RO_GRADLE/wrapper/dists/$dist" ] && [ ! -e "$GRADLE_USER_HOME/wrapper/dists/$dist" ]; then
        mkdir -p "$GRADLE_USER_HOME/wrapper/dists"
        cp -R -- "$RO_GRADLE/wrapper/dists/$dist" "$GRADLE_USER_HOME/wrapper/dists/"
    fi
    log "unit tests + release APK"
    chmod +x gradlew
    ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleRelease >&2
    d=app/build/outputs/apk/release
    mapfile -t apks < <(find "$d" -maxdepth 1 -name '*.apk')
    [ "${#apks[@]}" = 1 ] || die "expected one release APK in $d, found ${#apks[@]}"
    cp -- "${apks[0]}" "$OUT/unsigned.apk"
    log "built $OUT/unsigned.apk sha256 $(sha "$OUT/unsigned.apk")"
    exit 0
fi

if [ "$MODE" = build ]; then
    : "${BASE_SHA:?}"
    name="${MERGE_AUTHOR_NAME:-}"
    [[ -n "${name//[[:space:]]/}" && ! "$name" =~ [[:cntrl:]] ]] \
        || die "MERGE_AUTHOR_NAME is not set or not a plain name"
    [[ "${MERGE_AUTHOR_EMAIL:-}" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]+$ ]] \
        || die "MERGE_AUTHOR_EMAIL is not set or not a plain e-mail address"
    for v in SIGN_KEYSTORE_B64 SIGN_KEY_ALIAS SIGN_STORE_PASSWORD SIGN_KEY_PASSWORD; do
        [ -n "${!v:-}" ] || die "$v is not set"
    done
    [[ "$SIGN_CERT_SHA256" =~ ^[0-9a-f]{64}$ ]] || die "SIGN_CERT_SHA256 is not a SHA-256 digest"
    # shell variables only from here on: the build user never sees the key or its passwords
    export -n SIGN_KEYSTORE_B64 SIGN_KEY_ALIAS SIGN_STORE_PASSWORD SIGN_KEY_PASSWORD
    export MERGE_AUTHOR_NAME MERGE_AUTHOR_EMAIL
    # the runner applies what a step writes to these files to the later steps (env, PATH), and it creates them
    # writable for everyone: the build user must not reach the release step through them
    STEP_DIR="$(pwd)" cmd_files=()
    for v in GITHUB_ENV GITHUB_PATH GITHUB_OUTPUT GITHUB_STATE FORGEJO_ENV FORGEJO_PATH FORGEJO_OUTPUT FORGEJO_STATE; do
        [ -n "${!v:-}" ] && [ -f "${!v}" ] && [ ! -L "${!v}" ] && cmd_files+=("${!v}")
    done
    cmd_state() { local f; for f in ${cmd_files[@]+"${cmd_files[@]}"}; do
        stat -c '%n %F %u %a %s' -- "$f" 2>&1; sha256sum -- "$f" 2>&1; done; }
    for f in ${cmd_files[@]+"${cmd_files[@]}"}; do chmod go-w -- "$f"; done
    cmd_before="$(cmd_state)"
    cd "$WORK"
    mkdir -p "$WORK/.ci-home"
    chown -R "$BUILD_UID:$BUILD_UID" "$WORK"
    log "building $BASE_SHA as uid $BUILD_UID"
    (   keep=" PATH JAVA_HOME BASE_SHA MERGE_AUTHOR_NAME MERGE_AUTHOR_EMAIL GIT_HTTP_LOW_SPEED_LIMIT GIT_HTTP_LOW_SPEED_TIME "
        drop=()
        for v in $(compgen -e); do
            case "$keep" in *" $v "*) ;; *) export -n "${v?}" 2>/dev/null || drop+=(-u "$v") ;; esac
        done
        while IFS= read -r -d '' e; do
            [[ "${e%%=*}" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || drop+=(-u "${e%%=*}")
        done < "/proc/$BASHPID/environ"
        [ ! -d "$RO_GRADLE/caches/modules-2" ] || export GRADLE_RO_DEP_CACHE="$RO_GRADLE/caches"
        # no passwd entry for BUILD_UID in the job image: the JVMs get the home explicitly
        export PATH HOME="$WORK/.ci-home" LANG=C.UTF-8 GRADLE_USER_HOME="$WORK/.ci-home/gradle" \
            JAVA_TOOL_OPTIONS="-Duser.home=$WORK/.ci-home" \
            JAVA_HOME="${JAVA_HOME:-}" ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
        exec env ${drop[@]+"${drop[@]}"} setpriv --reuid="$BUILD_UID" --regid="$BUILD_UID" --clear-groups \
            bash "$WORK/.forgejo/apk-ci.sh" build-user "$WORK"
    ) || die "build failed"
    kill_builder
    [ -f "$OUT/unsigned.apk" ] && [ ! -L "$OUT/unsigned.apk" ] || die "no unsigned APK"

    # sign as root in a root-only dir: zipalign (build output, run as the build user on stdin/stdout
    # copies), then the pinned apksigner.jar with the passwords as env: references, never argv
    SIGN_DIR="$(mktemp -d)" TOOL_DIR="$(mktemp -d)"; chmod 0755 "$TOOL_DIR"
    trap 'rm -rf "$SIGN_DIR" "$TOOL_DIR"' EXIT
    cp -- "$OUT/unsigned.apk" "$SIGN_DIR/unsigned.apk"
    ALIGN_DIR="$(mktemp -d)"; chown "$BUILD_UID" "$ALIGN_DIR"
    cp -- "$SIGN_DIR/unsigned.apk" "$ALIGN_DIR/in.apk"; chown "$BUILD_UID" "$ALIGN_DIR/in.apk"
    as_builder "$(tool_copy zipalign "$TOOL_DIR/t")" -P 16 -f 4 "$ALIGN_DIR/in.apk" "$ALIGN_DIR/out.apk" >&2 || die "zipalign failed"
    cp -- "$ALIGN_DIR/out.apk" "$SIGN_DIR/aligned.apk"; rm -rf "$ALIGN_DIR"
    # zipalign may have left a process behind: none may outlive this step and touch $OUT
    kill_builder
    [ "$(cmd_state)" = "$cmd_before" ] || die "the build changed a runner file command file (env/PATH of the next steps)"
    ! as_builder /usr/bin/test -w "$STEP_DIR" || die "the build user can write $STEP_DIR, where the release step works"
    pinned_jar "$SIGN_DIR"
    (umask 077; printf '%s' "$SIGN_KEYSTORE_B64" | base64 -d > "$SIGN_DIR/fork.p12") || die "SIGN_KEYSTORE_B64 is not base64"
    (cd "$SIGN_DIR" && SIGN_STORE_PASSWORD="$SIGN_STORE_PASSWORD" SIGN_KEY_PASSWORD="$SIGN_KEY_PASSWORD" \
        "$JAVA" -Djava.io.tmpdir="$SIGN_DIR" -jar "$SIGN_DIR/apksigner.jar" sign \
        --ks "$SIGN_DIR/fork.p12" --ks-type PKCS12 --ks-key-alias "$SIGN_KEY_ALIAS" \
        --ks-pass env:SIGN_STORE_PASSWORD --key-pass env:SIGN_KEY_PASSWORD \
        --out "$SIGN_DIR/signed.apk" "$SIGN_DIR/aligned.apk") >&2 || die "apksigner sign failed"
    rm -f -- "$SIGN_DIR/fork.p12"
    check_signer "$SIGN_DIR/signed.apk" "$SIGN_DIR"
    # $OUT belongs to the build user: never write through a symlink it planted
    [ -d "$OUT" ] && [ ! -L "$OUT" ] || die "$OUT is not a directory"
    rm -f -- "$OUT/app.apk"
    cp -- "$SIGN_DIR/signed.apk" "$OUT/app.apk"
    log "signed $OUT/app.apk, certificate SHA-256 $SIGN_CERT_SHA256, sha256 $(sha "$OUT/app.apk")"
    exit 0
fi

[ "$MODE" = release ] || die "unknown mode $MODE"
: "${RELEASE_TOKEN:?}" "${RUN_NUMBER:?}" "${SERVER_URL:?}" "${REPOSITORY:?}" "${BASE_SHA:?}"
API="$SERVER_URL/api/v1/repos/$REPOSITORY"
# the token never goes into argv: curl reads the header from a 0600 file, git gets it through
# GIT_CONFIG_* environment variables
AUTH_DIR="$(mktemp -d)"
trap 'rm -rf "$AUTH_DIR"' EXIT
AUTH_H="$AUTH_DIR/header"
(umask 077; printf 'Authorization: token %s\n' "$RELEASE_TOKEN" > "$AUTH_H")
# only reads are retried: a retried POST/PATCH/DELETE can repeat a change the forge made
api() {
    local m="$1" p="$2" r=(); shift 2
    case "$m" in GET|HEAD) r=(--retry 3) ;; esac
    curl -sS --connect-timeout 30 --max-time 600 --fail-with-body ${r[@]+"${r[@]}"} -X "$m" -H "@$AUTH_H" "$@" "$API$p"
}
http_code() { curl -sS --connect-timeout 30 --max-time 600 -o /dev/null -w '%{http_code}' -H "@$AUTH_H" "$API$1"; }
git_auth() {
    (n="${GIT_CONFIG_COUNT:-0}"
     export GIT_CONFIG_COUNT=$((n + 1)) "GIT_CONFIG_KEY_$n=http.extraHeader" "GIT_CONFIG_VALUE_$n=Authorization: token $RELEASE_TOKEN"
     git "$@")
}

REL="$(pwd)/rel"
rm -rf "$REL"; mkdir -p "$REL"
git_auth clone -q --no-tags --branch main "$SERVER_URL/$REPOSITORY.git" "$REL/repo"
cd "$REL/repo"
git cat-file -e "$BASE_SHA^{commit}" || die "base $BASE_SHA not in main"
git merge-base --is-ancestor "$BASE_SHA" HEAD || die "base $BASE_SHA not in main"

# build results are data owned by the build user: regular files only, checked before use
regular() { [ -f "$1" ] && [ ! -L "$1" ] || die "$1 is not a regular file"; }
[ -d "$OUT" ] && [ ! -L "$OUT" ] || die "$OUT is not a directory"
regular "$OUT/src"; regular "$OUT/app.apk"
{ read -r SRC_SHA; read -r UP_SHA; } < "$OUT/src"
[[ "$SRC_SHA" =~ ^[0-9a-f]{40}$ ]] || die "bad source sha"
[[ "$UP_SHA" =~ ^[0-9a-f]{40}$ ]] || die "bad upstream sha"
git fetch -q --no-tags "$UPSTREAM_URL" "$UPSTREAM_BRANCH"
git merge-base --is-ancestor "$UP_SHA" FETCH_HEAD || die "$UP_SHA is not on upstream $UPSTREAM_BRANCH"
[ "$UP_SHA" = "$(git show "$BASE_SHA:$UPSTREAM_PIN" | tr -d '[:space:]')" ] || die "built upstream $UP_SHA is not the reviewed sha in $UPSTREAM_PIN"
if [ "$SRC_SHA" != "$BASE_SHA" ]; then
    regular "$OUT/merge.bundle"
    git fetch -q "$OUT/merge.bundle" "main:refs/ci/merge"
    [ "$(git rev-parse refs/ci/merge)" = "$SRC_SHA" ] || die "bundle tip differs from the built sha"
    [ "$(git rev-list --parents -n 1 "$SRC_SHA")" = "$SRC_SHA $BASE_SHA $UP_SHA" ] || die "merge parents differ"
    [ "$(git merge-tree --write-tree "$BASE_SHA" "$UP_SHA")" = "$(git rev-parse "$SRC_SHA^{tree}")" ] || die "merge tree differs"
fi
APK_SRC="$REL/app.apk"
cp "$OUT/app.apk" "$APK_SRC"
chmod 0644 "$APK_SRC"
# the release step does not trust the build output: the copy it publishes must carry the fork certificate
VERIFY_DIR="$AUTH_DIR/verify"
mkdir -m 0700 "$VERIFY_DIR"
pinned_jar "$VERIFY_DIR"
check_signer "$APK_SRC" "$VERIFY_DIR"
log "signer certificate $SIGN_CERT_SHA256"

AAPT2="$(tool_copy aapt2 "$REL/tools")"
BADGING="$(setpriv --reuid="$BUILD_UID" --regid="$BUILD_UID" --clear-groups \
    env -i "$AAPT2" dump badging /dev/stdin < "$APK_SRC" | sed -n 1p)"
VERSION_NAME="$(printf '%s' "$BADGING" | sed -n "s/.* versionName='\([^']*\)'.*/\1/p")"
VC="$(printf '%s' "$BADGING" | sed -n "s/.* versionCode='\([0-9]*\)'.*/\1/p")"
PKG="$(printf '%s' "$BADGING" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
[ -n "$VERSION_NAME" ] && [ -n "$VC" ] && [ -n "$PKG" ] || die "cannot read package/version from the APK"
APK_SHA="$(sha "$APK_SRC")"
TAG="$(printf 'v%s-ci%s' "$VERSION_NAME" "$RUN_NUMBER" | sed -E 's/[^A-Za-z0-9._-]+/-/g')"
APK_NAME="PhoneDrive-$TAG.apk"
mv "$APK_SRC" "$REL/$APK_NAME"; APK="$REL/$APK_NAME"
log "version $VERSION_NAME versionCode $VC package $PKG tag $TAG"

RELEASE_ID="" PUBLISHED=0
cleanup() {
    rc=$?
    if [ "$rc" -ne 0 ] && [ -n "$RELEASE_ID" ] && [ "$PUBLISHED" != 1 ]; then
        draft="$(api GET "/releases/$RELEASE_ID" | jget draft || true)"
        if [ "$draft" = True ]; then
            log "failure before publish: deleting draft release $RELEASE_ID"
            api DELETE "/releases/$RELEASE_ID" >/dev/null || true
        else
            log "failure: release $RELEASE_ID not deleted (draft state '${draft:-unreadable}'): check it by hand"
        fi
    fi
    rm -rf "$AUTH_DIR"
    exit "$rc"
}
trap cleanup EXIT

[ "$(http_code "/releases/tags/$TAG")" = 404 ] || die "release $TAG exists (or the check failed)"
[ "$(http_code "/tags/$TAG")" = 404 ] || die "tag $TAG exists (or the check failed)"
BODY="$(printf 'PhoneDrive %s (versionCode %s, package %s), signed with the fork key: uninstall a build with another signature first\nBuilt by apk-release #%s from %s\nUpstream merged: nikakvo/PhoneDrive@%s %s\n\nAPK sha256: %s  %s\nSigning certificate sha256: %s' \
    "$VERSION_NAME" "$VC" "$PKG" "$RUN_NUMBER" "$SRC_SHA" "$UPSTREAM_BRANCH" "$UP_SHA" \
    "$APK_SHA" "$APK_NAME" "$SIGN_CERT_SHA256")"
REQ="$(python3 -I -c 'import json,sys;print(json.dumps({"tag_name":sys.argv[1],"target_commitish":"main","name":sys.argv[2],"body":sys.argv[3],"draft":True}))' "$TAG" "PhoneDrive $TAG" "$BODY")"
RELEASE_ID="$(api POST /releases -H 'Content-Type: application/json' -d "$REQ" | jget id)"
log "draft release $RELEASE_ID, uploading $APK_NAME"
ASSET_ID="$(api POST "/releases/$RELEASE_ID/assets?name=$APK_NAME" -F "attachment=@$APK" | jget id)"
ASSET_URL="$(api GET "/releases/$RELEASE_ID/assets/$ASSET_ID" | jget browser_download_url)"
case "$ASSET_URL" in "${SERVER_URL%/}"/*) ;; *) die "asset download URL is not on $SERVER_URL" ;; esac
log "downloading back $ASSET_URL"
curl -sSL --connect-timeout 30 --max-time 600 --fail-with-body -H "@$AUTH_H" -o "$REL/back.apk" "$ASSET_URL"
[ "$(sha "$REL/back.apk")" = "$APK_SHA" ] || die "downloaded asset sha256 differs"

if [ "$SRC_SHA" != "$BASE_SHA" ]; then
    log "pushing merge $SRC_SHA"
    git_auth push -q origin "$SRC_SHA:refs/heads/main" || die "push of the merge failed (main moved?)"
fi
REQ="$(python3 -I -c 'import json,sys;print(json.dumps({"draft":False,"target_commitish":sys.argv[1]}))' "$SRC_SHA")"
api PATCH "/releases/$RELEASE_ID" -H 'Content-Type: application/json' -d "$REQ" >/dev/null
PUBLISHED=1
TAG_SHA="$(api GET "/tags/$TAG" | jget commit.sha)"
[ "$TAG_SHA" = "$SRC_SHA" ] || die "published tag $TAG points at $TAG_SHA, expected $SRC_SHA"
log "published $TAG: $APK_NAME sha256 $APK_SHA"
