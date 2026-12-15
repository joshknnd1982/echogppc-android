#!/bin/sh
# Builds the engine app, Echo GPPC: one APK for 64-bit ARM (arm64-v8a) and 32-bit
# ARM (armeabi-v7a), with the Android SDK's own tools. No Gradle, no other libraries.
#
#   ANDROID_HOME=/path/to/android-sdk JAVA_HOME=/path/to/jdk sh android/build_apk.sh
#
# In the SDK: platform 35, build-tools 35.0.0, NDK 27.3.13750724 (tools/install_tools.sh
# gets them). Built and tested with these versions and JDK 17. The newest build-tools
# and NDK found in the SDK are used.
#
# JAVA_HOME      a JDK, version 17 or later
# ABIS           default "arm64-v8a armeabi-v7a"; x86_64 and x86 can be added for emulators
# MIN_SDK        default 21 (Android 5.0)
# TARGET_SDK     default 35 (Android 15); platforms/android-<this> must be in the SDK
# OUT            default build/android
# KEYSTORE, KEY_ALIAS, KEYSTORE_PASS
#                the key the APK is signed with. Default: the Android debug key in
#                ~/.android/debug.keystore, made if it is not there. An update of an
#                app must be signed with the same key as the app that is installed,
#                so keep the key file.
set -e
cd "$(dirname "$0")/.."
. android/app.conf
: "${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}"
: "${JAVA_HOME:?set JAVA_HOME to a JDK}"
MIN_SDK=${MIN_SDK:-21}
TARGET_SDK=${TARGET_SDK:-35}
ABIS=${ABIS:-"arm64-v8a armeabi-v7a"}
OUT=${OUT:-build/android}
KEYSTORE=${KEYSTORE:-$HOME/.android/debug.keystore}
KEY_ALIAS=${KEY_ALIAS:-androiddebugkey}
KEYSTORE_PASS=${KEYSTORE_PASS:-android}
SRC=android/java/io/github/joshknnd1982/echogppc

newest() { ls -d "$1"/* 2>/dev/null | sort -V | tail -1; }
PLATFORM=$ANDROID_HOME/platforms/android-$TARGET_SDK
BUILD_TOOLS=${BUILD_TOOLS:-$(newest "$ANDROID_HOME/build-tools")}
NDK=${ANDROID_NDK_HOME:-$(newest "$ANDROID_HOME/ndk")}
case "$(uname -s)" in
MINGW* | MSYS* | CYGWIN*) host=windows-x86_64 ;;
Darwin) host=darwin-x86_64 ;;
*) host=linux-x86_64 ;;
esac
TC=$NDK/toolchains/llvm/prebuilt/$host/bin
[ -f "$PLATFORM/android.jar" ] || { echo "not found: $PLATFORM/android.jar (platform $TARGET_SDK of the Android SDK)"; exit 1; }
[ -n "$BUILD_TOOLS" ] && [ -f "$BUILD_TOOLS/lib/d8.jar" ] || { echo "no build-tools in $ANDROID_HOME"; exit 1; }
[ -n "$NDK" ] && [ -d "$TC" ] || { echo "no NDK in $ANDROID_HOME"; exit 1; }
echo "$APP_NAME $VERSION: SDK platform $TARGET_SDK, $(basename "$BUILD_TOOLS") build-tools, NDK $(basename "$NDK")"

rm -rf "$OUT/gen" "$OUT/classes" "$OUT/apk" "$OUT/assets"
mkdir -p "$OUT/gen/res" "$OUT/classes" "$OUT/apk" "$OUT/assets"

# ---- the native library, for each kind of processor ---------------------------------------
# -fno-strict-aliasing: the emulator is old-style C that was only ever built with GCC's
#   defaults on a PC; this keeps the compiler from reordering reads and writes that go
#   through pointers of different types.
# -fsigned-char: char is unsigned on ARM and signed on the PCs the emulator came from.
# -ffp-contract=off: no fused multiply-add, so that the arithmetic of the resampler and
#   of the chip's clock is the PC's, bit for bit.
# max-page-size 16384: Android 15 phones with 16 KB memory pages load the library.
# test/pc_compare.sh and test/arm_check.sh read the next line, to use the same flags.
NATIVE_COMMON="-O2 -fno-strict-aliasing -fsigned-char -ffp-contract=off"
for abi in $ABIS; do
    case $abi in
    arm64-v8a) target=aarch64-linux-android$MIN_SDK; extra= ;;
    armeabi-v7a) target=armv7a-linux-androideabi$MIN_SDK; extra=-mthumb ;;
    x86_64) target=x86_64-linux-android$MIN_SDK; extra= ;;
    x86) target=i686-linux-android$MIN_SDK; extra="-msse2 -mfpmath=sse" ;;
    *) echo "unknown ABI $abi"; exit 1 ;;
    esac
    obj=$OUT/obj/$abi
    rm -rf "$obj"
    mkdir -p "$obj" "$OUT/apk/lib/$abi"
    flags="--target=$target $extra $NATIVE_COMMON -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections"
    for c in $ENGINE_SOURCES; do
        "$TC/clang" $flags $ENGINE_CFLAGS -w -c "$c" -o "$obj/$(basename "$c" .c).o"
    done
    "$TC/clang" $flags -std=c99 -Wall -Wextra -Iengine/src -c android/jni/echo_jni.c -o "$obj/echo_jni.o"
    "$TC/clang" --target=$target -shared -Wl,-soname,libechogppc.so -Wl,--gc-sections -Wl,--no-undefined \
        -Wl,-z,max-page-size=16384 -o "$OUT/apk/lib/$abi/libechogppc.so" "$obj"/*.o -lm
    # the library with its names, to turn a crash trace from a phone into places in the code
    mkdir -p "$OUT/symbols/$abi"
    cp "$OUT/apk/lib/$abi/libechogppc.so" "$OUT/symbols/$abi/"
    "$TC/llvm-strip" --strip-unneeded "$OUT/apk/lib/$abi/libechogppc.so"
    echo "[$abi] libechogppc.so, $(wc -c <"$OUT/apk/lib/$abi/libechogppc.so") bytes"
done

# ---- the files packed with the app: the Textalker program ---------------------------------
cp roms/textalker.ram.bin roms/textalker.obj.bin roms/textalker_v13.ram.bin roms/textalker_v13.obj.bin "$OUT/assets/"

# ---- manifest and resources -----------------------------------------------------------------
sed -e "s/@PACKAGE@/$PACKAGE/" -e "s/@VERSION_CODE@/$VERSION_CODE/" -e "s/@VERSION@/$VERSION/" \
    -e "s/@MIN_SDK@/$MIN_SDK/" -e "s/@TARGET_SDK@/$TARGET_SDK/" android/AndroidManifest.xml >"$OUT/gen/AndroidManifest.xml"
cp -r android/res/. "$OUT/gen/res/"
sed -e "s/@APP_NAME@/$APP_NAME/" android/res/values/strings.xml >"$OUT/gen/res/values/strings.xml"
"$BUILD_TOOLS/aapt2" compile --dir "$OUT/gen/res" -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/unsigned.apk" -I "$PLATFORM/android.jar" --manifest "$OUT/gen/AndroidManifest.xml" \
    --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" -A "$OUT/assets" "$OUT/res.zip"

# ---- Java ------------------------------------------------------------------------------------
"$JAVA_HOME/bin/javac" -nowarn --release 8 -encoding UTF-8 -proc:none -classpath "$PLATFORM/android.jar" -d "$OUT/classes" $SRC/*.java
"$JAVA_HOME/bin/java" -cp "$BUILD_TOOLS/lib/d8.jar" com.android.tools.r8.D8 --release --min-api "$MIN_SDK" \
    --lib "$PLATFORM/android.jar" --output "$OUT/apk" $(find "$OUT/classes" -name '*.class')

# ---- put together, align, sign ---------------------------------------------------------------
# jar keeps what is in the APK as it is (resources.arsc must stay uncompressed)
"$JAVA_HOME/bin/jar" uf "$OUT/unsigned.apk" -C "$OUT/apk" classes.dex -C "$OUT/apk" lib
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
"$BUILD_TOOLS/aapt2" dump badging "$apk" | grep -E "^package|^minSdkVersion|^sdkVersion|^targetSdkVersion|^native-code|^application-label:"
echo "built $apk, $(wc -c <"$apk") bytes"
