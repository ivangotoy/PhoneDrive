#!/usr/bin/env bash
# Checks a published PhoneDrive fork release from outside the release job, with anonymous API calls only:
#
#   bash .forgejo/check-release.sh <tag> [local.apk]
#
# - the release has one asset, PhoneDrive-<tag>.apk, on the forge itself, and its sha256 is the one in the
#   release text;
# - the APK verifies with exactly one signer, the fork certificate (SIGN_CERT_SHA256 below), checked by the
#   apksigner.jar that apk-ci.sh pins;
# - package, versionName and versionCode read by aapt2 match the release text and the tag;
# - the tag points at the commit the release text names;
# - with local.apk (for example your own build of that commit): every entry outside META-INF/ is the same.
#
# Needs curl, python3, java and the Android SDK build-tools 37.0.0 at $ANDROID_HOME. Writes only to a temporary
# directory. Environment: SERVER_URL and REPOSITORY select another forge or fork; SIGN_CERT_SHA256 another key.
set -euo pipefail
TAG="${1:?usage: check-release.sh <tag> [local.apk]}"
LOCAL="${2:-}"
SERVER_URL="${SERVER_URL:-https://git.digtvbg.com}"; SERVER_URL="${SERVER_URL%/}"
REPOSITORY="${REPOSITORY:-ivangotoy/PhoneDrive}"
CI="$(cd "$(dirname "$0")" && pwd)/apk-ci.sh"
SIGN_CERT_SHA256="${SIGN_CERT_SHA256:-$(sed -n 's/^SIGN_CERT_SHA256="\${SIGN_CERT_SHA256:-\([0-9a-f]*\)}"$/\1/p' "$CI")}"
JAR_SHA="$(sed -n 's/^APKSIGNER_JAR_SHA256=\([0-9a-f]*\)$/\1/p' "$CI")"
BT="${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}/build-tools/37.0.0"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
API="$SERVER_URL/api/v1/repos/$REPOSITORY"

die() { printf 'FAIL: %s\n' "$*" >&2; exit 1; }
ok() { printf 'ok: %s\n' "$*"; }
sha() { sha256sum "$1" | cut -d' ' -f1; }
get() { curl -sS --fail --connect-timeout 30 --max-time 600 --retry 3 "$@"; }
[[ "$SIGN_CERT_SHA256" =~ ^[0-9a-f]{64}$ ]] || die "SIGN_CERT_SHA256 is not a SHA-256 digest"
[[ "$JAR_SHA" =~ ^[0-9a-f]{64}$ ]] || die "no APKSIGNER_JAR_SHA256 in $CI"
[ -z "$LOCAL" ] || [ -f "$LOCAL" ] || die "$LOCAL is not a file"
D="$(mktemp -d)"
trap 'rm -rf "$D"' EXIT

get -o "$D/release.json" "$API/releases/tags/$TAG" || die "no release $TAG at $API"
APK_NAME="PhoneDrive-$TAG.apk"
# prints the release text, then the asset URL; fails unless it is published with exactly that one asset
python3 -I - "$D/release.json" "$APK_NAME" > "$D/fields" <<'EOF' || die "release $TAG: not published with exactly one asset $APK_NAME"
import json, sys
r = json.load(open(sys.argv[1]))
a = r.get("assets") or []
if r.get("draft") or r.get("prerelease") or len(a) != 1 or a[0].get("name") != sys.argv[2]:
    sys.exit(1)
print(json.dumps(r.get("body") or ""))
print(a[0]["browser_download_url"])
EOF
BODY="$(sed -n 1p "$D/fields" | python3 -I -c 'import json,sys;print(json.load(sys.stdin).replace("\r",""))')"
URL="$(sed -n 2p "$D/fields")"
case "$URL" in "$SERVER_URL"/*) ;; *) die "asset URL $URL is not on $SERVER_URL" ;; esac
get -L -o "$D/app.apk" "$URL" || die "cannot download $URL"
APK_SHA="$(sha "$D/app.apk")"
line() { printf '%s\n' "$BODY" | grep -Fx -- "$1" >/dev/null; }
line "APK sha256: $APK_SHA  $APK_NAME" || die "asset sha256 $APK_SHA is not the one in the release text"
line "Signing certificate sha256: $SIGN_CERT_SHA256" || die "the release text names another signing certificate"
ok "asset $APK_NAME sha256 $APK_SHA matches the release text"

cp -- "$BT/lib/apksigner.jar" "$D/apksigner.jar"
[ "$(sha "$D/apksigner.jar")" = "$JAR_SHA" ] || die "$BT/lib/apksigner.jar is not the apksigner.jar pinned in apk-ci.sh"
"$JAVA" -Djava.io.tmpdir="$D" -jar "$D/apksigner.jar" verify --print-certs --verbose "$D/app.apk" > "$D/verify" 2>&1 \
    || { cat "$D/verify" >&2; die "the APK does not verify"; }
grep -qx 'Verifies' "$D/verify" && grep -qx 'Number of signers: 1' "$D/verify" \
    || { cat "$D/verify" >&2; die "the APK does not have exactly one signer"; }
CERT="$(sed -n 's/^.*[Ss]igner.*: certificate SHA-256 digest: \([0-9a-f]\{64\}\)$/\1/p' "$D/verify" | sort -u)"
[ "$CERT" = "$SIGN_CERT_SHA256" ] || die "signer certificate ${CERT:-(none)} is not $SIGN_CERT_SHA256"
ok "one signer, certificate $CERT"

BADGING="$("$BT/aapt2" dump badging "$D/app.apk" | sed -n 1p)"
VN="$(printf '%s' "$BADGING" | sed -n "s/.* versionName='\([^']*\)'.*/\1/p")"
VC="$(printf '%s' "$BADGING" | sed -n "s/.* versionCode='\([0-9]*\)'.*/\1/p")"
PKG="$(printf '%s' "$BADGING" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")"
[ -n "$VN" ] && [ -n "$VC" ] && [ -n "$PKG" ] || die "cannot read package/version from the APK"
[[ "$TAG" =~ ^v(.*)-ci[0-9]+$ ]] && [ "${BASH_REMATCH[1]}" = "$VN" ] || die "tag $TAG does not carry versionName $VN"
printf '%s\n' "$BODY" | sed -n 1p | grep -F -- "PhoneDrive $VN (versionCode $VC, package $PKG)," >/dev/null \
    || die "the release text names another package or version than the APK ($PKG $VN versionCode $VC)"
ok "package $PKG versionName $VN versionCode $VC"

SRC_SHA="$(printf '%s\n' "$BODY" | sed -n 's/^Built by apk-release #[0-9]* from \([0-9a-f]\{40\}\)$/\1/p')"
[[ "$SRC_SHA" =~ ^[0-9a-f]{40}$ ]] || die "the release text names no built commit"
TAG_SHA="$(get "$API/tags/$TAG" | python3 -I -c 'import json,sys;print(json.load(sys.stdin)["commit"]["sha"])')" \
    || die "cannot read tag $TAG"
[ "$TAG_SHA" = "$SRC_SHA" ] || die "tag $TAG points at $TAG_SHA, the release text names $SRC_SHA"
ok "tag $TAG points at the built commit $SRC_SHA"

if [ -n "$LOCAL" ]; then
    python3 -I - "$D/app.apk" "$LOCAL" <<'EOF' || die "entries outside META-INF/ differ from $LOCAL"
import sys, zipfile
def entries(p):
    with zipfile.ZipFile(p) as z:
        return {i.filename: z.read(i) for i in z.infolist() if not i.filename.startswith("META-INF/")}
a, b = entries(sys.argv[1]), entries(sys.argv[2])
diff = sorted(n for n in a.keys() | b.keys() if a.get(n) != b.get(n))
for n in diff:
    print("differs: " + n, file=sys.stderr)
sys.exit(1 if diff else 0)
EOF
    ok "entries outside META-INF/ are the same as in $LOCAL"
fi
echo "release $TAG checked"
