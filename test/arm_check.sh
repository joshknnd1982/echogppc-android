#!/bin/sh
# Does the emulator compute the same on ARM as on this computer? Without a phone.
#
# Builds test/engine_check.c for this computer, and as programs for 64-bit ARM
# (ARM v8) and for 32-bit ARM (ARM v7). Runs the ARM programs on an emulated
# processor (test/armrun.py) and compares every line with this computer's: for
# both Textalker versions and every setup, the number of samples and a checksum
# of them, read through the queue and streamed, and a request that is stopped.
# The ARM programs are made in two ways, each of which is optional:
#
# 1. With Zig, from the emulator's sources, with the flags of android/build_apk.sh,
#    as Linux programs. Needs nothing of Android.
#      ZIG=/path/to/zig sh test/arm_check.sh
# 2. From the object files that android/build_apk.sh left when it made the APK: the
#    very code that is in the APK's library, linked with Android's own C library by
#    the Android NDK. Run android/build_apk.sh first.
#      ZIG=/path/to/zig ANDROID_HOME=/path/to/android-sdk sh test/arm_check.sh
#
# ZIG     the Zig compiler (ziglang.org), used as a C compiler for this computer
#         and for ARM Linux. Like the Android NDK's compiler it is clang.
# ANDROID_HOME or ANDROID_NDK_HOME
#         the Android SDK with an NDK in it, or the NDK
# APK_OUT the OUT folder of the android/build_apk.sh run (default build/android)
# PYTHON  a Python 3 with the "unicorn" package (pip install unicorn); default python
# KINDS   which to run, default all that can be: "arm64 arm32 apk-arm64 apk-arm32"
# OUT     default build/armcheck
#
# This is not a phone: it tests the emulator, compiled for Android, on the two
# kinds of ARM processor. It does not test the app or Android itself.
set -e
cd "$(dirname "$0")/.."
. android/app.conf
ZIG=${ZIG:-zig}
PYTHON=${PYTHON:-python}
OUT=${OUT:-build/armcheck}
APK_OUT=${APK_OUT:-build/android}
eval "$(grep '^NATIVE_COMMON=' android/build_apk.sh)"
: "${NATIVE_COMMON:?NATIVE_COMMON not found in android/build_apk.sh}"
command -v "$ZIG" >/dev/null 2>&1 || { echo "set ZIG to the Zig compiler"; exit 1; }
mkdir -p "$OUT"

can="arm64 arm32"
NDK=${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -1)}
case "$(uname -s)" in
MINGW* | MSYS* | CYGWIN*) host=windows-x86_64 ;;
Darwin) host=darwin-x86_64 ;;
*) host=linux-x86_64 ;;
esac
TC=$NDK/toolchains/llvm/prebuilt/$host/bin
if [ -n "$NDK" ] && [ -d "$TC" ]; then
    [ -d "$APK_OUT/obj/arm64-v8a" ] && can="$can apk-arm64"
    [ -d "$APK_OUT/obj/armeabi-v7a" ] && can="$can apk-arm32"
    [ -d "$APK_OUT/obj" ] || echo "no object files in $APK_OUT/obj (run android/build_apk.sh first): not testing the APK's code"
else
    echo "no Android NDK (ANDROID_HOME): not testing the APK's code"
fi
KINDS=${KINDS:-$can}

echo "this computer"
"$ZIG" cc $NATIVE_COMMON $ENGINE_CFLAGS test/engine_check.c $ENGINE_SOURCES -o "$OUT/check_pc.exe" -lm 2>/dev/null
"$OUT/check_pc.exe" roms arm | tr -d '\r' >"$OUT/pc.txt"
lines=$(wc -l <"$OUT/pc.txt")
bad=$(grep -c "FAILED" "$OUT/pc.txt" || true)
echo "  $lines lines, $bad failed"
[ "$lines" -gt 100 ] && [ "$bad" -eq 0 ] || { echo "FAILED on this computer"; exit 1; }

# The APK's object files stay as they are. Only the test program and the start code are
# new; the start code is Android 10's (29), the oldest whose layout of thread storage
# the static C library of the NDK accepts.
apk_program() { # <clang target> <more flags> <folder of object files> <result>
    "$TC/clang" --target="$1" $2 -static $NATIVE_COMMON $ENGINE_CFLAGS \
        test/engine_check.c $(ls "$3"/*.o | grep -v '/echo_jni\.o$') -o "$4" -lm
}

failed=0
for kind in $KINDS; do
    echo "$kind: compiling"
    case $kind in
    arm64) "$ZIG" cc -target aarch64-linux-musl -static $NATIVE_COMMON $ENGINE_CFLAGS \
        test/engine_check.c $ENGINE_SOURCES -o "$OUT/check_$kind" -lm 2>/dev/null ;;
    arm32) "$ZIG" cc -target arm-linux-musleabihf -mcpu=cortex_a9 -mthumb -static $NATIVE_COMMON $ENGINE_CFLAGS \
        test/engine_check.c $ENGINE_SOURCES -o "$OUT/check_$kind" -lm 2>/dev/null ;;
    apk-arm64) apk_program aarch64-linux-android29 "" "$APK_OUT/obj/arm64-v8a" "$OUT/check_$kind" ;;
    apk-arm32) apk_program armv7a-linux-androideabi29 -mthumb "$APK_OUT/obj/armeabi-v7a" "$OUT/check_$kind" ;;
    *) echo "unknown kind $kind"; exit 1 ;;
    esac
    echo "$kind: running on the emulated processor (this takes some minutes)"
    status=0
    "$PYTHON" test/armrun.py "$OUT/check_$kind" roms arm >"$OUT/$kind.raw" || status=$?
    tr -d '\r' <"$OUT/$kind.raw" >"$OUT/$kind.txt"
    differ=$(diff "$OUT/pc.txt" "$OUT/$kind.txt" | grep -c '^<' || true)
    if [ "$status" -ne 0 ] || [ "$differ" -ne 0 ] || [ "$(wc -l <"$OUT/$kind.txt")" -ne "$lines" ]; then
        echo "$kind: FAILED: exit status $status, $(wc -l <"$OUT/$kind.txt") of $lines lines, $differ differ from this computer"
        diff "$OUT/pc.txt" "$OUT/$kind.txt" | head -6
        failed=1
    else
        echo "$kind: all $lines lines are the same as on this computer, to the sample"
    fi
done
[ "$failed" -eq 0 ] && echo "arm_check: passed:" $KINDS || { echo "arm_check: FAILED"; exit 1; }
