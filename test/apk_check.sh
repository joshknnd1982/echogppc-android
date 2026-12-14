#!/bin/sh
# Looks into the two finished APK files and says what is in them, without a phone:
# the signature, the alignment, the manifest (what Android is told about the app),
# the processors the engine's library is for, that the library loads on phones with
# 16 KB memory pages, what it asks of Android, and that the Textalker files in the
# APK are the ones in roms/.
#
#   ANDROID_HOME=/path/to/android-sdk JAVA_HOME=/path/to/jdk sh test/apk_check.sh
#
# Run android/build_apk.sh and tester/build_apk.sh first. Ends with "apk_check:
# passed" or with a list of what is wrong.
set -e
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}"
: "${JAVA_HOME:?set JAVA_HOME to a JDK}"
newest() { ls -d "$1"/* 2>/dev/null | sort -V | tail -1; }
BUILD_TOOLS=${BUILD_TOOLS:-$(newest "$ANDROID_HOME/build-tools")}
NDK=${ANDROID_NDK_HOME:-$(newest "$ANDROID_HOME/ndk")}
case "$(uname -s)" in
MINGW* | MSYS* | CYGWIN*) host=windows-x86_64 ;;
Darwin) host=darwin-x86_64 ;;
*) host=linux-x86_64 ;;
esac
TC=$NDK/toolchains/llvm/prebuilt/$host/bin
OUT=${OUT:-build/apkcheck}
rm -rf "$OUT"
mkdir -p "$OUT"
wrong=0
bad() {
    echo "  WRONG: $1"
    wrong=$((wrong + 1))
}
want() { # <file> <text that must be in it> <what it means>
    if grep -q -- "$2" "$1"; then echo "  ok: $3"; else bad "$3"; fi
}
wantnot() {
    if grep -q -- "$2" "$1"; then bad "$3"; else echo "  ok: $3"; fi
}

common() { # <apk> <name for files>
    apk=$1
    n=$OUT/$2
    echo "$apk, $(wc -c <"$apk") bytes, SHA-256 $(sha256sum "$apk" | cut -c1-64)"
    "$JAVA_HOME/bin/java" -jar "$BUILD_TOOLS/lib/apksigner.jar" verify --verbose --print-certs --min-sdk-version 21 "$apk" >"$n.sign.txt" 2>&1 ||
        bad "the signature does not verify"
    want "$n.sign.txt" "^Verifies" "the signature verifies for Android 5.0 and later"
    want "$n.sign.txt" "v1 scheme (JAR signing): true" "signed the old way (scheme 1, for Android 5 and 6)"
    want "$n.sign.txt" "v2 scheme (APK Signature Scheme v2): true" "signed the newer way (scheme 2, Android 7 and later)"
    echo "  signer: $(grep "certificate DN" "$n.sign.txt" | sed 's/.*DN: //'), SHA-256 $(grep "certificate SHA-256" "$n.sign.txt" | sed 's/.*digest: //' | cut -c1-16)..."
    if "$BUILD_TOOLS/zipalign" -c -P 16 4 "$apk" >"$n.align.txt" 2>&1; then echo "  ok: aligned (4 bytes; 16 KB for libraries stored as they are)"; else bad "not aligned"; fi
    "$BUILD_TOOLS/aapt2" dump badging "$apk" >"$n.badging.txt"
    "$BUILD_TOOLS/aapt2" dump xmltree --file AndroidManifest.xml "$apk" >"$n.manifest.txt"
    want "$n.badging.txt" "^minSdkVersion:'21'" "installs on Android 5.0 and later"
    want "$n.badging.txt" "^targetSdkVersion:'35'" "made for Android 15"
    wantnot "$n.badging.txt" "^uses-permission" "asks for no permission at all"
    wantnot "$n.manifest.txt" "debuggable" "not marked as a debug build"
    mkdir -p "$n"
    full=$(cd "$(dirname "$apk")" && pwd)/$(basename "$apk")
    (cd "$n" && "$JAVA_HOME/bin/jar" xf "$full")
}

echo "== the engine app"
. android/app.conf
common "build/android/$APK_NAME-$VERSION.apk" engine
want "$n.badging.txt" "^package: name='io.github.joshknnd1982.echogppc' versionCode='$VERSION_CODE' versionName='$VERSION'" "name and version $VERSION"
want "$n.badging.txt" "^native-code: 'arm64-v8a' 'armeabi-v7a'$" "has code for ARM v8 (64-bit) and ARM v7 (32-bit), and for no other processor"
want "$n.manifest.txt" "android.intent.action.TTS_SERVICE" "announces itself to Android as a speech engine"
want "$n.manifest.txt" "android.speech.tts\"" "points at the engine's description (android.speech.tts)"
want "$n.manifest.txt" "android.speech.tts.engine.CHECK_TTS_DATA" "answers the question which voices it has"
want "$n.manifest.txt" "android.speech.tts.engine.GET_SAMPLE_TEXT" "gives a sample sentence"
want "$n.manifest.txt" "android.intent.category.LAUNCHER" "has an entry in the list of apps"
want "$n.manifest.txt" "directBootAware.*=true" "the service can speak before the phone is unlocked after a restart"
for f in textalker.obj.bin textalker.ram.bin textalker_v13.obj.bin textalker_v13.ram.bin; do
    if cmp -s "roms/$f" "$n/assets/$f"; then echo "  ok: $f in the APK is the file in roms/"; else bad "$f in the APK differs from roms/"; fi
done
for abi in arm64-v8a armeabi-v7a; do
    so=$n/lib/$abi/libechogppc.so
    [ -f "$so" ] || { bad "no library for $abi"; continue; }
    "$TC/llvm-readelf" -h -l -d "$so" >"$n.$abi.elf.txt"
    "$TC/llvm-nm" -D --defined-only "$so" >"$n.$abi.exports.txt"
    "$TC/llvm-readelf" -A "$so" >"$n.$abi.attr.txt" 2>/dev/null || true
    echo "  $abi: $(wc -c <"$so") bytes"
    if [ "$abi" = arm64-v8a ]; then
        want "$n.$abi.elf.txt" "Machine:.*AArch64" "$abi: 64-bit ARM code"
    else
        want "$n.$abi.elf.txt" "Machine:.*ARM" "$abi: 32-bit ARM code"
        want "$n.$abi.attr.txt" "ARM v7" "$abi: made for ARM v7"
    fi
    if grep "LOAD" "$n.$abi.elf.txt" | grep -v "0x4000$" | grep -q .; then bad "$abi: not laid out for 16 KB memory pages"; else echo "  ok: $abi: laid out for 16 KB memory pages (and so for 4 KB too)"; fi
    wantnot "$n.$abi.elf.txt" "TEXTREL" "$abi: no code that Android would have to patch at load time"
    need=$(grep "NEEDED" "$n.$abi.elf.txt" | sed 's/.*\[\(.*\)\]/\1/' | sort | tr '\n' ' ')
    if [ "$need" = "libc.so libdl.so libm.so " ] || [ "$need" = "libc.so libm.so " ]; then echo "  ok: $abi: needs only Android's C and math libraries ($need)"; else bad "$abi: needs other libraries: $need"; fi
    if [ "$(cut -d' ' -f3 "$n.$abi.exports.txt" | tr '\n' ' ')" = "JNI_OnLoad " ]; then echo "  ok: $abi: shows one name to the outside, JNI_OnLoad"; else bad "$abi: shows other names: $(cut -d' ' -f3 "$n.$abi.exports.txt" | tr '\n' ' ')"; fi
done

echo "== the tester app"
. tester/app.conf
common "build/tester/$APK_NAME-$VERSION.apk" tester
want "$n.badging.txt" "^package: name='io.github.joshknnd1982.ttstester' versionCode='$VERSION_CODE' versionName='$VERSION'" "name and version $VERSION"
wantnot "$n.badging.txt" "^native-code" "no processor code at all, so it runs on ARM v7, ARM v8 and any other processor"
if [ -d "$n/lib" ]; then bad "there is a lib folder in the tester"; fi
want "$n.manifest.txt" "android.intent.action.TTS_SERVICE" "may see the speech engines that are installed (needed from Android 11)"
want "$n.manifest.txt" "android.intent.category.LAUNCHER" "has an entry in the list of apps"

if [ "$wrong" -eq 0 ]; then echo "apk_check: passed"; else echo "apk_check: FAILED, $wrong wrong"; exit 1; fi
