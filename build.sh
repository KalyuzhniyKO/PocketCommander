#!/usr/bin/env bash
# Build using an already installed Android SDK 35 + build-tools 35.0.0 or the
# verified toolchain layout described in BUILD.md. Never publish signing keys.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to Android 35 android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to Android build-tools/35.0.0}"
: "${ECJ_JAR:?Set ECJ_JAR to ECJ 3.40.0 jar}"
: "${DEPENDENCY_DIR:?Set DEPENDENCY_DIR to directory with pinned runtime JARs}"
: "${POCKET_KEYSTORE:?Set POCKET_KEYSTORE to your private signing keystore}"
: "${POCKET_KEY_ALIAS:?Set POCKET_KEY_ALIAS}"
: "${POCKET_KEY_PASSWORD:?Set POCKET_KEY_PASSWORD securely in environment}"
: "${POCKET_STORE_PASSWORD:?Set POCKET_STORE_PASSWORD securely in environment}"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/classes" "$work/jars" "$work/dex" dist
"$BUILD_TOOLS/aapt2" compile --dir android/res -o "$work/res.zip"
"$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest android/AndroidManifest.xml --java "$work/generated" -o "$work/base.apk" "$work/res.zip"
python3 - "$DEPENDENCY_DIR" "$work/jars" <<'PY'
import hashlib,sys,zipfile
from pathlib import Path
lock=Path("android-dependencies.sha256")
for row in lock.read_text().splitlines():
 expected,n=row.split()
 jar=Path(sys.argv[1])/n
 if hashlib.sha256(jar.read_bytes()).hexdigest()!=expected:raise SystemExit("Dependency checksum mismatch: "+n)
 with zipfile.ZipFile(Path(sys.argv[1])/n) as src,zipfile.ZipFile(Path(sys.argv[2])/n,'w',zipfile.ZIP_DEFLATED) as dst:
  for i in src.infolist():
   if i.filename.endswith('.class') and not i.filename.startswith('META-INF/') and i.filename!='module-info.class': dst.writestr(i.filename,src.read(i))
PY
java -jar "$ECJ_JAR" -8 -proc:none -classpath "$ANDROID_JAR:$(printf '%s:' "$work/jars"/*.jar)" -d "$work/classes" android/src/*.java "$work/generated/com/pocketcommander/mobile/R.java"
find "$work/classes" -name '*.class' -print0 | xargs -0 "$BUILD_TOOLS/d8" --min-api 26 --lib "$ANDROID_JAR" --output "$work/dex" "$work/jars/"*.jar
python3 - "$work" <<'PY'
from pathlib import Path
import sys,zipfile
w=Path(sys.argv[1])
with zipfile.ZipFile(w/'base.apk','a',zipfile.ZIP_DEFLATED) as z:
 for p in (w/'dex').glob('*.dex'): z.write(p,p.name)
 for p in Path('THIRD_PARTY').glob('*'): z.write(p,'assets/licenses/'+p.name)
PY
"$BUILD_TOOLS/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
version=$(python3 -c 'import xml.etree.ElementTree as E; print(E.parse("android/AndroidManifest.xml").getroot().attrib["{http://schemas.android.com/apk/res/android}versionName"])')
out="dist/PocketCommander-$version.apk"
test ! -e "$out"
"$BUILD_TOOLS/apksigner" sign --ks "$POCKET_KEYSTORE" --ks-key-alias "$POCKET_KEY_ALIAS" --ks-pass env:POCKET_STORE_PASSWORD --key-pass env:POCKET_KEY_PASSWORD --out "$work/signed.apk" "$work/aligned.apk"
# Fail closed on the stable Android identity before publishing any release artifact.
certs=$("$BUILD_TOOLS/apksigner" verify --print-certs "$work/signed.apk" | grep -E '^Signer #[0-9]+ certificate SHA-256 digest:')
expected='Signer #1 certificate SHA-256 digest: fa4a52e48fdb1d965396c8e49d870ed6cc05ba03bd0b7f05d866685478ef33ec'
[[ "$certs" == "$expected" ]] || { echo 'Wrong stable release certificate' >&2; exit 1; }
package=$("$BUILD_TOOLS/aapt2" dump badging "$work/signed.apk" | grep '^package:')
[[ "$package" == "package: name='com.pocketcommander.mobile' "* && "$package" == *"versionName='$version'"* ]] || { echo 'Wrong stable package or version' >&2; exit 1; }
staged=$(mktemp "dist/.PocketCommander-$version.XXXXXX")
trap 'rm -f -- "$staged"; rm -rf -- "$work"' EXIT
cp "$work/signed.apk" "$staged"
ln "$staged" "$out" # same filesystem; refuses to replace existing published artifact
rm -f "$staged"
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$out"
