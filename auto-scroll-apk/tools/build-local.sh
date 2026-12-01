#!/bin/bash
# Build manual APK Auto Scroll TANPA Gradle.
# Dipakai kalau Gradle daemon tidak bisa jalan (mis. loopback TCP Java
# diblokir di sandbox/VM) — pipeline ini hanya memakai alat CLI satu proses:
# aapt2, javac, d8, zipalign, apksigner.
#
# Cara pakai:
#   ANDROID_SDK_ROOT=/path/ke/android-sdk JAVA_HOME=/path/ke/jdk17 \
#     ./tools/build-local.sh [output.apk]
#
# Prasyarat (sekali saja, lihat README.md):
#   - Android SDK: platform android-34, build-tools 34.0.0
#   - JDK 17
#   - OpenCV Android SDK 4.9.0 sudah diunduh & disalin:
#       sdk/native/libs/*        -> app/src/main/jniLibs/
#       sdk/java/src/org/opencv/* -> app/src/main/java/org/opencv/
#     (langkah ini dilakukan workflow GitHub Actions secara otomatis)
#   - Ikon sudah digenerate: python3 tools/gen_icons.py
#
# Hasil: APK debug (ditandatangani kunci debug) di build/auto-scroll-v1.apk
# Catatan: APK ini HANYA berisi ABI ARM (arm64-v8a + armeabi-v7a) —
# cukup untuk semua HP Android asli. x86/x86_64 hanya untuk emulator.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${1:-$ROOT/build/auto-scroll-v1.apk}"
SDK="${ANDROID_SDK_ROOT:?ANDROID_SDK_ROOT belum di-set}"
JAVA_HOME="${JAVA_HOME:?JAVA_HOME belum di-set}"
export PATH="$JAVA_HOME/bin:$PATH"
export JAVA_TOOL_OPTIONS="-Xmx512m"

AAPT2="$SDK/build-tools/34.0.0/aapt2"
D8="$SDK/build-tools/34.0.0/d8"
ZIPALIGN="$SDK/build-tools/34.0.0/zipalign"
APKSIGNER="$SDK/build-tools/34.0.0/apksigner"
KEYTOOL="$JAVA_HOME/bin/keytool"
JAVAC="$JAVA_HOME/bin/javac"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"

cd "$ROOT"
mkdir -p build/gen build/classes build/dex

echo "[1/7] aapt2 compile (resources)"
"$AAPT2" compile --dir app/src/main/res -o build/compiled-res.zip

echo "[2/7] manifest sementara (tambah package, AGP tidak butuh ini)"
sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android"|<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n    package="id.autoscroll.app"|' \
  app/src/main/AndroidManifest.xml > build/AndroidManifest.xml

echo "[3/7] aapt2 link (APK + R.java)"
"$AAPT2" link --manifest build/AndroidManifest.xml \
  -I "$ANDROID_JAR" \
  -R build/compiled-res.zip \
  --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 \
  --auto-add-overlay \
  -o build/app-unsigned.apk

echo "[4/7] javac (aplikasi + OpenCV inti)"
# Sumber OpenCV yang dipakai HANYA OpenCVLoader + StaticHelper; file kamera
# OpenCV (CameraBridgeViewBase dkk.) tidak dipakai — butuh org.opencv.R
# yang hanya dihasilkan modul library, jadi dikeluarkan dari kompilasi.
find build/gen app/src/main/java/id app/src/main/java/org -name "*.java" \
  | grep -v "org/opencv/android/" > build/sources.txt
echo "app/src/main/java/org/opencv/android/OpenCVLoader.java" >> build/sources.txt
echo "app/src/main/java/org/opencv/android/StaticHelper.java" >> build/sources.txt
rm -rf build/classes && mkdir -p build/classes
"$JAVAC" -J-Xmx384m --release 8 -nowarn -encoding UTF-8 \
  -cp "$ANDROID_JAR" -d build/classes @build/sources.txt

echo "[5/7] d8 (dex)"
(cd build/classes && "$JAVA_HOME/bin/jar" --create --file ../classes.jar .)
"$D8" --lib "$ANDROID_JAR" --release --min-api 26 \
  --output build/dex build/classes.jar

echo "[6/7] kemas APK (classes.dex + .so ARM)"
python3 - "$ROOT" << 'EOF'
import sys, zipfile, shutil
root = sys.argv[1]
shutil.copy(f'{root}/build/app-unsigned.apk', f'{root}/build/app-unaligned.apk')
with zipfile.ZipFile(f'{root}/build/app-unaligned.apk', 'a') as z:
    z.write(f'{root}/build/dex/classes.dex', 'classes.dex', zipfile.ZIP_DEFLATED)
    for abi in ['arm64-v8a', 'armeabi-v7a']:
        z.write(f'{root}/app/src/main/jniLibs/{abi}/libopencv_java4.so',
                f'lib/{abi}/libopencv_java4.so', zipfile.ZIP_STORED)
EOF

echo "[7/7] zipalign + sign (kunci debug)"
"$ZIPALIGN" -f -p 4 build/app-unaligned.apk build/app-aligned.apk
if [ ! -f build/debug.keystore ]; then
  "$KEYTOOL" -genkeypair -keystore build/debug.keystore -storepass android \
    -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Android,C=US" -noprompt
fi
"$APKSIGNER" sign --ks build/debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$OUT" build/app-aligned.apk

echo "--- verifikasi ---"
"$APKSIGNER" verify "$OUT"
"$ZIPALIGN" -c 4 "$OUT" && echo "alignment OK"
"$AAPT2" dump badging "$OUT" | grep -E "^package:|sdkVersion|targetSdkVersion"
ls -la "$OUT"
