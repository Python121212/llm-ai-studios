#!/usr/bin/env bash
#
# Builds (and optionally release-signs) the app APK.
#
#   scripts/provision-tools.sh         # once, downloads the toolchain into .tools/
#   scripts/build-apk.sh               # -> build/llm-ai-studios-<version>.apk (unsigned)
#   scripts/build-apk.sh --sign        # -> build/llm-ai-studios-<version>-release.apk
#
# Signing inputs (all optional; --sign requires them):
#   KEYSTORE           path to the .keystore / .jks
#   KEY_ALIAS          key alias inside the keystore
#   KEYSTORE_PASSWORD  store password
#   KEY_PASSWORD       key password (defaults to KEYSTORE_PASSWORD)
#
# Version inputs:
#   VERSION_CODE       integer, default 1
#   VERSION_NAME       string,  default 0.1.0
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TOOLS="${ANDROID_TOOLS_DIR:-$ROOT/.tools}"
APP_SRC="$ROOT/android/app/src/main"
BUILD="$ROOT/build"
WORK="$BUILD/work"

MIN_SDK="${MIN_SDK:-21}"
TARGET_SDK="${TARGET_SDK:-34}"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-0.1.0}"
APP_SLUG="llm-ai-studios"

SIGN=0
for arg in "$@"; do
  case "$arg" in
    --sign) SIGN=1 ;;
    --help|-h) sed -n '2,22p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "unknown argument: $arg" >&2; exit 2 ;;
  esac
done

step() { printf '\033[1;32m[%s]\033[0m %s\n' "$1" "$2"; }
# The bundled JDK is newer than apksigner and prints harmless module warnings.
filter_log() { grep -v -e 'WARNING: A restricted method' -e 'WARNING: java.lang.System' -e 'WARNING: Use --enable' -e 'WARNING: Restricted methods' -e 'WARNING: Please consider' -e '^WARNING: ' "$1" || true; }
die()  { printf '\033[1;31mxx\033[0m %s\n' "$*" >&2; exit 1; }

# ---------------------------------------------------------------- toolchain ---
[ -x "$TOOLS/bin/aapt2" ] || die "toolchain missing — run scripts/provision-tools.sh first"
# shellcheck disable=SC1091
. "$TOOLS/toolchain.env"

JAVA="$TOOLCHAIN_JAVA"
run() { :; }

rm -rf "$WORK"
mkdir -p "$WORK"/{res,classes,dex,apk,gen} "$BUILD"
mkdir -p "$BUILD"

# ------------------------------------------------------------- 1. resources ---
run
step 1 "aapt2 compile: resources"
if [ -d "$APP_SRC/res" ]; then
  "$TOOLCHAIN_AAPT2" compile --dir "$APP_SRC/res" -o "$WORK/res/resources.zip"
  RES_ARGS=("$WORK/res/resources.zip")
else
  RES_ARGS=()
fi

# ------------------------------------------------------------- 2. link APK ---
run
step 2 "aapt2 link: AndroidManifest.xml + resources -> base APK"
"$TOOLCHAIN_AAPT2" link \
  -o "$WORK/apk/base.apk" \
  -I "$TOOLCHAIN_ANDROID_JAR" \
  --manifest "$APP_SRC/AndroidManifest.xml" \
  --min-sdk-version "$MIN_SDK" \
  --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --java "$WORK/gen" \
  --auto-add-overlay \
  "${RES_ARGS[@]}"

# --------------------------------------------------------------- 3. compile ---
run
step 3 "ecj: Java sources -> .class"
mapfile -t SOURCES < <(find "$APP_SRC/java" -name '*.java' -print | sort
                        find "$WORK/gen" -name '*.java' -print | sort)
[ "${#SOURCES[@]}" -gt 0 ] || die "no Java sources under $APP_SRC/java"
# android.jar goes on the classpath (not the bootclasspath): the bundled JDK
# runtime supplies java.lang, and lambda/method-reference desugaring happens in
# d8 below. Keep to platform APIs that exist on the minSdk level.
"$JAVA" -jar "$TOOLCHAIN_ECJ_JAR" \
  -source 8 -target 8 \
  -classpath "$TOOLCHAIN_ANDROID_JAR" \
  -proc:none -nowarn -g \
  -d "$WORK/classes" \
  "${SOURCES[@]}"

# ------------------------------------------------------------------ 4. dex ---
run
step 4 "d8: .class -> classes.dex"
mapfile -t CLASSES < <(find "$WORK/classes" -name '*.class' | sort)
"$JAVA" -cp "$TOOLCHAIN_D8_JAR" com.android.tools.r8.D8 \
  --release \
  --min-api "$MIN_SDK" \
  --lib "$TOOLCHAIN_ANDROID_JAR" \
  --output "$WORK/dex" \
  "${CLASSES[@]}"

# ------------------------------------------------------------- 5. package ---
run
step 5 "packaging classes.dex into the APK"
(cd "$WORK/dex" && zip -q -X "$WORK/apk/base.apk" classes.dex)

UNSIGNED="$BUILD/${APP_SLUG}-${VERSION_NAME}-unsigned.apk"
ALIGNED="$WORK/apk/aligned.apk"

# ------------------------------------------------------------- 6. zipalign ---
run
step 6 "zipalign (4-byte alignment of stored entries)"
python3 "$ROOT/scripts/zipalign.py" -a 4 --store "classes.dex,resources.arsc,.so" \
  "$WORK/apk/base.apk" "$ALIGNED"
cp "$ALIGNED" "$UNSIGNED"

if [ "$SIGN" -eq 0 ]; then
  run
  step 7 "skipping signing (pass --sign to produce a release build)"
  printf '\n\033[1mAPK (unsigned):\033[0m %s\n' "$UNSIGNED"
  exit 0
fi

# ----------------------------------------------------------------- 7. sign ---
: "${KEYSTORE:?--sign requires KEYSTORE (path to .keystore/.jks)}"
: "${KEY_ALIAS:?--sign requires KEY_ALIAS}"
: "${KEYSTORE_PASSWORD:?--sign requires KEYSTORE_PASSWORD}"
KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"
[ -f "$KEYSTORE" ] || die "keystore not found: $KEYSTORE"

run
step 7 "apksigner: release signing (v1 + v2 + v3)"
SIGNED="$BUILD/${APP_SLUG}-${VERSION_NAME}-release.apk"
LOG="$WORK/apksigner.log"
"$JAVA" -jar "$TOOLCHAIN_APKSIGNER_JAR" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KEYSTORE_PASSWORD" \
  --key-pass "pass:$KEY_PASSWORD" \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --min-sdk-version "$MIN_SDK" \
  --out "$SIGNED" \
  "$ALIGNED" >"$LOG" 2>&1 || { filter_log "$LOG"; die "apksigner sign failed"; }
filter_log "$LOG"
[ -f "$SIGNED" ] || die "apksigner did not produce $SIGNED"

run
step 8 "apksigner verify"
"$JAVA" -jar "$TOOLCHAIN_APKSIGNER_JAR" verify --verbose --print-certs "$SIGNED" >"$WORK/verify.log" 2>&1 \
  || { filter_log "$WORK/verify.log"; die "APK signature verification failed"; }
filter_log "$WORK/verify.log"

run
step 9 "checking zip alignment"
python3 "$ROOT/scripts/zipalign.py" --check "$SIGNED" | sed 's/^/    /'
[ "${PIPESTATUS[0]}" -eq 0 ] || die "zip alignment check failed"

printf '\n\033[1mAPK (release, signed):\033[0m %s\n' "$SIGNED"
printf 'size: %s\n' "$(du -h "$SIGNED" | cut -f1)"
