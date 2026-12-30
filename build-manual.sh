#!/usr/bin/env bash
# Build Player Video tanpa Gradle: unduh AAR/JAR Media3 dan AndroidX
# (versi dipin, tersimpan di deps/ dan dipakai ulang; unduh lagi hanya
# bila versi berubah) -> aapt2 compile/link -> javac -> d8 -> zipalign
# -> apksigner. Jalan di mesin lokal dan di GitHub Actions dengan alat
# yang sama: JDK 17 + Android SDK yang sudah terpasang, tanpa unduh SDK.
set -euo pipefail
APP_DIR="$(cd "$(dirname "$0")" && pwd)"

VERSION_NAME="${VERSION_NAME:-1.0.12}"
VERSION_CODE="${VERSION_CODE:-13}"

# JDK 17: hormati JAVA_HOME bila valid, lalu JDK bawaan runner GitHub
# (JAVA_HOME_17_X64), lalu JDK lokal, terakhir javac di PATH.
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  for c in "${JAVA_HOME_17_X64:-}" "$HOME"/workspace/tools/jdk-17*/; do
    [ -n "$c" ] && [ -x "${c%/}/bin/javac" ] && JAVA_HOME="${c%/}" && break
  done
fi
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(command -v javac)")")}"
export PATH="$JAVA_HOME/bin:$PATH"

# Android SDK yang sudah ada: ANDROID_SDK / ANDROID_HOME (runner GitHub
# sudah menyediakannya) atau SDK lokal. Build-tools dan platform dipilih
# yang terpasang, tidak dihardcode versinya.
SDK="${ANDROID_SDK:-${ANDROID_HOME:-$HOME/workspace/tools/android-sdk}}"
BT="$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)"
BT="${BT%/}"
if [ -f "$SDK/platforms/android-34/android.jar" ]; then
  ANDROID_JAR="$SDK/platforms/android-34/android.jar"
else
  ANDROID_JAR="$(ls "$SDK"/platforms/*/android.jar 2>/dev/null | sort -V | tail -1)"
fi
[ -n "$BT" ] && [ -x "$BT/aapt2" ] || { echo "build-tools tidak ditemukan di $SDK" >&2; exit 1; }
[ -n "$ANDROID_JAR" ] && [ -f "$ANDROID_JAR" ] || { echo "android.jar tidak ditemukan di $SDK" >&2; exit 1; }
echo "JDK: $JAVA_HOME"
echo "SDK: $SDK (build-tools $(basename "$BT"), platform $(basename "$(dirname "$ANDROID_JAR")"))"

DEPS="$APP_DIR/deps"; BUILD="$APP_DIR/build-manual"
mkdir -p "$DEPS"
OUT_APK="${1:-$APP_DIR/PlayerVideo-v$VERSION_NAME.apk}"

dl() { # group-path artifact version ext  (Google Maven)
  local f="$DEPS/$2-$3.$4"
  if [ ! -s "$f" ]; then
    echo "unduh $2-$3.$4" >&2
    curl -sfL --max-time 120 -o "$f.tmp" "https://dl.google.com/dl/android/maven2/$1/$2/$3/$2-$3.$4"
    mv "$f.tmp" "$f"
  fi
  echo "$f"
}
dlmc() { # group-path artifact version  (Maven Central, jar)
  local f="$DEPS/$2-$3.jar"
  if [ ! -s "$f" ]; then
    echo "unduh $2-$3.jar" >&2
    curl -sfL --max-time 120 -o "$f.tmp" "https://repo1.maven.org/maven2/$1/$2/$3/$2-$3.jar"
    mv "$f.tmp" "$f"
  fi
  echo "$f"
}

AARS=()
for m in media3-common media3-container media3-datasource media3-decoder \
         media3-extractor media3-exoplayer media3-exoplayer-hls \
         media3-exoplayer-dash media3-ui media3-database; do
  AARS+=("$(dl androidx/media3 "$m" 1.4.1 aar)")
done
# Dependensi transitif WAJIB (v1.0.0 crash saat dibuka: PoolingContainer dll hilang).
# Semua versi dipin dan diunduh dari Maven; tidak lagi mengandalkan cache
# Gradle lokal yang tidak ada di mesin lain / runner CI.
AARS+=("$(dl androidx/customview customview-poolingcontainer 1.0.0 aar)")
AARS+=("$(dl androidx/versionedparcelable versionedparcelable 1.1.1 aar)")
AARS+=("$(dl androidx/concurrent concurrent-futures 1.1.0 jar)")
AARS+=("$(dl androidx/interpolator interpolator 1.0.0 aar)")
AARS+=("$(dl androidx/exifinterface exifinterface 1.3.7 aar)")
AARS+=("$(dl androidx/media media 1.6.0 aar)")
AARS+=("$(dl androidx/arch/core core-runtime 2.2.0 aar)")
AARS+=("$(dl androidx/core core-ktx 1.13.0 aar)")
AARS+=("$(dl androidx/recyclerview recyclerview 1.3.2 aar)")
AARS+=("$(dl androidx/core core 1.13.0 aar)")
AARS+=("$(dl androidx/customview customview 1.0.0 aar)")
AARS+=("$(dl androidx/lifecycle lifecycle-runtime 2.6.2 aar)")
AARS+=("$(dl androidx/savedstate savedstate 1.2.1 aar)")
AARS+=("$(dl androidx/collection collection 1.1.0 jar)")
AARS+=("$(dl androidx/annotation annotation 1.6.0 jar)")
AARS+=("$(dl androidx/lifecycle lifecycle-common 2.6.2 jar)")
AARS+=("$(dl androidx/arch/core core-common 2.2.0 jar)")
AARS+=("$(dlmc org/jetbrains/kotlinx kotlinx-coroutines-android 1.7.3)")
AARS+=("$(dlmc org/jetbrains/kotlinx kotlinx-coroutines-core-jvm 1.7.3)")
AARS+=("$(dlmc com/google/guava guava 32.0.1-jre)")
AARS+=("$(dlmc com/google/code/findbugs jsr305 3.0.2)")
AARS+=("$(dlmc org/jetbrains annotations 24.0.1)")
AARS+=("$(dlmc org/jetbrains/kotlin kotlin-stdlib 1.9.22)")
for f in "${AARS[@]}"; do
  [ -s "$f" ] || { echo "dependensi hilang/kosong: $f" >&2; exit 1; }
done
echo "dependensi: ${#AARS[@]} berkas"

rm -rf "$BUILD"; mkdir -p "$BUILD/res" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/libs"
JARS=(); RES_FLATS=(); EXTRA_PKGS=""
i=0
for aar in "${AARS[@]}"; do
  i=$((i+1))
  if [[ "$aar" == *.jar ]]; then JARS+=("$aar"); continue; fi
  d="$BUILD/libs/$i"; mkdir -p "$d"
  (cd "$d" && jar xf "$aar")
  [ -f "$d/classes.jar" ] && JARS+=("$d/classes.jar")
  if [ -d "$d/res" ]; then
    "$BT/aapt2" compile --dir "$d/res" -o "$BUILD/res/lib$i.zip"
    RES_FLATS+=("$BUILD/res/lib$i.zip")
  fi
  if [ -f "$d/AndroidManifest.xml" ]; then
    pkg=$(sed -n 's/.*package="\([^"]*\)".*/\1/p' "$d/AndroidManifest.xml" | head -1)
    [ -n "$pkg" ] && EXTRA_PKGS="${EXTRA_PKGS:+$EXTRA_PKGS:}$pkg"
  fi
done

sed 's/<manifest /<manifest package="id.hozinking.ytplayer" /' "$APP_DIR/app/src/main/AndroidManifest.xml" > "$BUILD/AndroidManifest.xml"
"$BT/aapt2" compile --dir "$APP_DIR/app/src/main/res" -o "$BUILD/res/app.zip"
"$BT/aapt2" link -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$BUILD/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --extra-packages "$EXTRA_PKGS" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --auto-add-overlay \
  "$BUILD/res/app.zip" "${RES_FLATS[@]}"

CP="$ANDROID_JAR"; for j in "${JARS[@]}"; do CP="$CP:$j"; done
find "$APP_DIR/app/src/main/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -cp "$CP" -d "$BUILD/classes" @"$BUILD/sources.txt"
jar cf "$BUILD/app.jar" -C "$BUILD/classes" .
"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" --output "$BUILD/dex" \
  "$BUILD/app.jar" "${JARS[@]}"

cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
(cd "$BUILD/dex" && zip -q "$BUILD/unsigned.apk" classes*.dex)
"$BT/zipalign" -p -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

# Kunci tanda tangan: pakai debug.keystore yang ada (di CI dipulihkan dari
# secret DEBUG_KEYSTORE_B64 supaya tanda tangannya selalu sama dan APK bisa
# meng-update instalasi sebelumnya). Baru dibuat bila benar-benar belum ada.
KEYSTORE="$APP_DIR/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_APK" "$BUILD/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT_APK" | head -5
ls -la "$OUT_APK"; sha256sum "$OUT_APK"
