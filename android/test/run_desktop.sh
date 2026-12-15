#!/bin/sh
# Tests of the Android code without a phone: the app's Java classes, the native
# layer (android/jni/echo_jni.c) and the emulator, in a desktop Java, with
# stand-ins for Android's own classes (android/test/fakeandroid).
#
#   JAVA_HOME=/path/to/jdk ZIG=/path/to/zig sh android/test/run_desktop.sh
#
# JAVA_HOME  a 64-bit JDK, version 11 or later
# ZIG        the Zig compiler, used as a C compiler for this computer; or set CC
# OUT        default build/desktop
#
# It needs test/known_answers.txt, the samples of the untouched emulator, which
# test/pc_compare.sh checks and can make again.
set -e
cd "$(dirname "$0")/../.."
. android/app.conf
: "${JAVA_HOME:?set JAVA_HOME to a JDK}"
OUT=${OUT:-build/desktop}
if [ -z "$CC" ]; then
    ZIG=${ZIG:-zig}
    command -v "$ZIG" >/dev/null 2>&1 || { echo "no C compiler: set ZIG to the Zig compiler, or CC"; exit 1; }
    CC="$ZIG cc"
fi
eval "$(grep '^NATIVE_COMMON=' android/build_apk.sh)"
SRC=android/java/io/github/joshknnd1982/echogppc

case "$(uname -s)" in
MINGW* | MSYS* | CYGWIN*) os=win32; lib=echogppc.dll ;;
Darwin) os=darwin; lib=libechogppc.dylib ;;
*) os=linux; lib=libechogppc.so ;;
esac
mkdir -p "$OUT/classes"

echo "native layer"
$CC $NATIVE_COMMON -shared -fPIC $ENGINE_CFLAGS -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/$os" \
    android/jni/echo_jni.c $ENGINE_SOURCES -o "$OUT/$lib" -lm 2>"$OUT/warnings.txt" || { cat "$OUT/warnings.txt"; exit 1; }

echo "java"
"$JAVA_HOME/bin/javac" -nowarn --release 8 -encoding UTF-8 -d "$OUT/classes" \
    $(find android/test/fakeandroid -name '*.java') \
    $SRC/NativeEcho.java $SRC/Engine.java $SRC/TtsService.java $SRC/DebugLog.java $SRC/Watchdog.java android/test/DesktopTest.java 2>&1 | grep -v "^Note: \|^warning: \[options\]\|^1 warning" || true
[ -f "$OUT/classes/DesktopTest.class" ] || { echo "the Java code does not compile"; exit 1; }

"$JAVA_HOME/bin/java" -Dfile.encoding=UTF-8 -Djava.library.path="$OUT" -cp "$OUT/classes" DesktopTest roms test/known_answers.txt
