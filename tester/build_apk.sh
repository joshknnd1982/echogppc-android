#!/bin/sh
# Builds the tester app, TTS Tester, with the Android SDK's own tools. No Gradle,
# no other libraries. The app is Java only, so the one APK runs on every kind of
# processor: 32-bit ARM (armeabi-v7a), 64-bit ARM (arm64-v8a) and the others.
#
#   ANDROID_HOME=/path/to/android-sdk JAVA_HOME=/path/to/jdk sh tester/build_apk.sh
#
# JAVA_HOME      a JDK, version 17 or later
# MIN_SDK        default 21 (Android 5.0)
# TARGET_SDK     default 35 (Android 15); platforms/android-<this> must be in the SDK
# OUT            default build/tester
# KEYSTORE, KEY_ALIAS, KEYSTORE_PASS
#                the key the APK is signed with, as in android/build_apk.sh
set -e
cd "$(dirname "$0")/.."
. tester/app.conf
: "${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}"
: "${JAVA_HOME:?set JAVA_HOME to a JDK}"
MIN_SDK=${MIN_SDK:-21}
TARGET_SDK=${TARGET_SDK:-35}
OUT=${OUT:-build/tester}
KEYSTORE=${KEYSTORE:-$HOME/.android/debug.keystore}
KEY_ALIAS=${KEY_ALIAS:-androiddebugkey}
KEYSTORE_PASS=${KEYSTORE_PASS:-android}
SRC=tester/java/io/github/joshknnd1982/ttstester

newest() { ls -d "$1"/* 2>/dev/null | sort -V | tail -1; }
PLATFORM=$ANDROID_HOME/platforms/android-$TARGET_SDK
BUILD_TOOLS=${BUILD_TOOLS:-$(newest "$ANDROID_HOME/build-tools")}
[ -f "$PLATFORM/android.jar" ] || { echo "not found: $PLATFORM/android.jar (platform $TARGET_SDK of the Android SDK)"; exit 1; }
[ -n "$BUILD_TOOLS" ] && [ -f "$BUILD_TOOLS/lib/d8.jar" ] || { echo "no build-tools in $ANDROID_HOME"; exit 1; }
echo "$APP_NAME $VERSION: SDK platform $TARGET_SDK, $(basename "$BUILD_TOOLS") build-tools"

rm -rf "$OUT/gen" "$OUT/classes" "$OUT/apk"
mkdir -p "$OUT/gen/res" "$OUT/gen/java" "$OUT/classes" "$OUT/apk"

# ---- manifest and resources; aapt2 writes R.java ---------------------------------------------
sed -e "s/@PACKAGE@/$PACKAGE/" -e "s/@VERSION_CODE@/$VERSION_CODE/" -e "s/@VERSION@/$VERSION/" \
    -e "s/@MIN_SDK@/$MIN_SDK/" -e "s/@TARGET_SDK@/$TARGET_SDK/" tester/AndroidManifest.xml >"$OUT/gen/AndroidManifest.xml"
cp -r tester/res/. "$OUT/gen/res/"
sed -e "s/@APP_NAME@/$APP_NAME/" tester/res/values/strings.xml >"$OUT/gen/res/values/strings.xml"
"$BUILD_TOOLS/aapt2" compile --dir "$OUT/gen/res" -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/unsigned.apk" -I "$PLATFORM/android.jar" --manifest "$OUT/gen/AndroidManifest.xml" \
    --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" --java "$OUT/gen/java" "$OUT/res.zip"

# ---- Java ------------------------------------------------------------------------------------
"$JAVA_HOME/bin/javac" -nowarn --release 8 -encoding UTF-8 -proc:none -classpath "$PLATFORM/android.jar" -d "$OUT/classes" \
    $SRC/*.java $(find "$OUT/gen/java" -name '*.java')
"$JAVA_HOME/bin/java" -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 --release --min-api "$MIN_SDK" \
    --lib "$PLATFORM/android.jar" --output "$OUT/apk" $(find "$OUT/classes" -name '*.class')

# ---- put together, align, sign ---------------------------------------------------------------
"$JAVA_HOME/bin/jar" uf "$OUT/unsigned.apk" -C "$OUT/apk" classes.dex
"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
        -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10950 -dname "CN=Android Debug,O=Android,C=US"
fi
apk=$OUT/$APK_NAME-$VERSION.apk
"$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
    --ks-pass "pass:$KEYSTORE_PASS" --key-pass "pass:$KEYSTORE_PASS" --min-sdk-version "$MIN_SDK" --out "$apk" "$OUT/aligned.apk"
"$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" verify --min-sdk-version "$MIN_SDK" "$apk"
"$BUILD_TOOLS/aapt2" dump badging "$apk" | grep -E "^package|^minSdkVersion|^sdkVersion|^targetSdkVersion|^native-code|^application-label:" || true
echo "built $apk, $(wc -c <"$apk") bytes"
