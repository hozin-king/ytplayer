#!/usr/bin/env bash
# Build Kepret TV tanpa Gradle daemon (loopback daemon tidak jalan di VM ini):
# unduh AAR Media3 -> aapt2 compile/link -> javac -> d8 -> zipalign -> apksigner.
set -euo pipefail
APP_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-$HOME/workspace/tools/android-sdk}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
CACHE="$HOME/workspace/tools/gradle-home/caches/modules-2/files-2.1"
DEPS="$APP_DIR/deps"; BUILD="$APP_DIR/build-manual"
mkdir -p "$DEPS"
OUT_APK="${1:-$APP_DIR/PlayerVideo-v1.0.10.apk}"

dl() { # group-path artifact version ext
  local f="$DEPS/$2-$3.$4"
  if [ ! -s "$f" ]; then
    curl -sfL --max-time 120 -o "$f" "https://dl.google.com/dl/android/maven2/$1/$2/$3/$2-$3.$4"
  fi
  echo "$f"
}
AARS=()
for m in media3-common media3-container media3-datasource media3-decoder \
         media3-extractor media3-exoplayer media3-exoplayer-hls \
         media3-exoplayer-dash media3-ui media3-database; do
  AARS+=("$(dl androidx/media3 "$m" 1.4.1 aar)")
done
# Dependensi transitif WAJIB (v1.0.0 crash saat dibuka: PoolingContainer dll hilang)
AARS+=("$(dl androidx/customview customview-poolingcontainer 1.0.0 aar)")
AARS+=("$(dl androidx/versionedparcelable versionedparcelable 1.1.1 aar)")
AARS+=("$(dl androidx/concurrent concurrent-futures 1.1.0 jar)")
AARS+=("$(dl androidx/interpolator interpolator 1.0.0 aar)")
AARS+=("$(dl androidx/exifinterface exifinterface 1.3.7 aar)")
AARS+=("$(dl androidx/media media 1.6.0 aar)")
AARS+=("$(dl androidx/arch/core core-runtime 2.2.0 aar)")
AARS+=("$(dl androidx/core core-ktx 1.13.0 aar)")
dlmc() {
  local f="$DEPS/$2-$3.jar"
  if [ ! -s "$f" ]; then curl -sfL --max-time 120 -o "$f" "https://repo1.maven.org/maven2/$1/$2/$3/$2-$3.jar"; fi
  echo "$f"
}
AARS+=("$(dlmc org/jetbrains/kotlinx kotlinx-coroutines-android 1.7.3)")
AARS+=("$(dlmc org/jetbrains/kotlinx kotlinx-coroutines-core-jvm 1.7.3)")
# AAR/JAR dari cache Gradle lokal
for p in \
  androidx.recyclerview/recyclerview/1.3.2/*/recyclerview-1.3.2.aar \
  androidx.core/core/1.13.0/*/core-1.13.0.aar \
  androidx.customview/customview/1.0.0/*/customview-1.0.0.aar \
  androidx.lifecycle/lifecycle-runtime/2.6.2/*/lifecycle-runtime-2.6.2.aar \
  androidx.savedstate/savedstate/1.2.1/*/savedstate-1.2.1.aar \
  androidx.collection/collection/1.1.0/*/collection-1.1.0.jar \
  androidx.annotation/annotation/1.6.0/*/annotation-1.6.0.jar \
  androidx.lifecycle/lifecycle-common/2.6.2/*/lifecycle-common-2.6.2.jar \
  androidx.arch.core/core-common/2.2.0/*/core-common-2.2.0.jar \
  com.google.guava/guava/32.0.1-jre/*/guava-32.0.1-jre.jar \
  com.google.code.findbugs/jsr305/*/*/jsr305-*.jar \
  org.jetbrains/annotations/*/*/annotations-*.jar \
  org.jetbrains.kotlin/kotlin-stdlib/*/*/kotlin-stdlib-*.jar ; do
  f=$(ls $CACHE/$p 2>/dev/null | head -1 || true)
  [ -n "$f" ] && AARS+=("$f")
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
  --version-code 11 --version-name 1.0.10 \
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
"$BT/zipalign" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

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
