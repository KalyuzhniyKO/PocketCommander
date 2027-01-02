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
"$BUILD_TOOLS/aapt2" link --rename-manifest-package com.pocketcommander.mobile.preview -I "$ANDROID_JAR" --manifest android/AndroidManifest.xml --java "$work/generated" -o "$work/base.apk" "$work/res.zip"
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
"$BUILD_TOOLS/apksigner" sign --ks "$POCKET_KEYSTORE" --ks-key-alias "$POCKET_KEY_ALIAS" --ks-pass env:POCKET_STORE_PASSWORD --key-pass env:POCKET_KEY_PASSWORD --out "$out" "$work/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$out"
