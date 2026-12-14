#!/bin/sh
# Builds both APK files and runs every test. Made and run in Git Bash on Windows;
# written for Linux and macOS too, but not tried there.
#
#   sh build_all.sh           everything; the ARM test alone takes about 20 minutes
#   sh build_all.sh quick     everything but the ARM test
#
# The tools are looked for in $HOME/tools, where tools/install_tools.sh puts them.
# Set JAVA_HOME, ANDROID_HOME, ZIG, PYTHON or KEYSTORE to use others. Without
# KEYSTORE, and without $HOME/tools/keys/android-test.keystore, the APK files are
# signed with Android's debug key (see android/build_apk.sh).
#
# The APK files come out in build/android and build/tester.
set -e
cd "$(dirname "$0")"
TOOLS=${TOOLS:-$HOME/tools}
export JAVA_HOME=${JAVA_HOME:-$TOOLS/jdk-17}
export ANDROID_HOME=${ANDROID_HOME:-$TOOLS/android-sdk}
if [ -z "$ZIG" ]; then
    if [ -x "$TOOLS/zig/zig.exe" ]; then ZIG=$TOOLS/zig/zig.exe; elif [ -x "$TOOLS/zig/zig" ]; then ZIG=$TOOLS/zig/zig; else ZIG=zig; fi
fi
export ZIG
if [ -z "$KEYSTORE" ] && [ -f "$TOOLS/keys/android-test.keystore" ]; then KEYSTORE=$TOOLS/keys/android-test.keystore; fi
[ -n "$KEYSTORE" ] && export KEYSTORE

step() {
    echo
    echo "==== $1"
}
step "1 of 6: the changed emulator against the untouched one, on this computer"
sh test/pc_compare.sh
step "2 of 6: the engine app"
sh android/build_apk.sh
step "3 of 6: the tester app"
sh tester/build_apk.sh
step "4 of 6: the engine's Android code in a desktop Java"
sh android/test/run_desktop.sh
step "5 of 6: what is in the two APK files"
sh test/apk_check.sh
if [ "$1" = quick ]; then
    step "6 of 6: the ARM test is left out (quick)"
else
    step "6 of 6: the APK's code on emulated ARM v8 and ARM v7 processors"
    sh test/arm_check.sh
fi
echo
echo "build_all: everything passed"
. android/app.conf
echo "  build/android/$APK_NAME-$VERSION.apk"
. tester/app.conf
echo "  build/tester/$APK_NAME-$VERSION.apk"
