#!/bin/sh
# Does the Android port's emulator give the samples of upstream EchoTalk?
#
# Builds test/engine_check.c twice for this computer: with engine/upstream/echotalk.c
# (the untouched library) and with engine/src/echotalk.c (the port). Then compares,
# line by line, for both Textalker versions, 21 settings and 13 texts, and each
# setting once more on a machine just booted:
#
#   1. upstream read through its queue  =  the port read through its queue
#   2. the port read through its queue  =  the port streamed block by block
#
# checks the figures EchoTalk publishes for its library, and runs the port's own
# checks: a request stopped at ten places leaves no trace, and the punctuation and
# spelling modes reach Textalker. A line holds the number
# of samples and a checksum of them, so "the same" means every sample.
#
#   ZIG=/path/to/zig sh test/pc_compare.sh           the comparison
#   ZIG=/path/to/zig sh test/pc_compare.sh answers   the same, and write test/known_answers.txt
#                                                    anew from the untouched library
#   ZIG=/path/to/zig sh test/pc_compare.sh time      how fast the port is here
#   ZIG=/path/to/zig sh test/pc_compare.sh measure   the figures of test/measure.c
#
# ZIG   the Zig compiler (ziglang.org), used as a C compiler; like the Android
#       NDK's compiler it is clang. Or set CC to any C compiler ("gcc").
# OUT   default build/pc
set -e
cd "$(dirname "$0")/.."
OUT=${OUT:-build/pc}
if [ -z "$CC" ]; then
    ZIG=${ZIG:-zig}
    command -v "$ZIG" >/dev/null 2>&1 || { echo "no C compiler: set ZIG to the Zig compiler, or CC"; exit 1; }
    CC="$ZIG cc"
fi
eval "$(grep '^NATIVE_COMMON=' android/build_apk.sh)"
: "${NATIVE_COMMON:?NATIVE_COMMON not found in android/build_apk.sh}"
eval "$(grep '^ENGINE_SOURCES=' android/app.conf)"
INC="-Iengine/src -Iengine/third_party/tms5220_core"
REST=$(echo "$ENGINE_SOURCES" | tr ' ' '\n' | grep -v 'engine/src/echotalk\.c$' | tr '\n' ' ')
mkdir -p "$OUT"

echo "compiling"
$CC $NATIVE_COMMON $INC -DREF test/engine_check.c engine/upstream/echotalk.c $REST -o "$OUT/check_upstream.exe" -lm 2>"$OUT/warnings.txt"
$CC $NATIVE_COMMON $INC test/engine_check.c $ENGINE_SOURCES -o "$OUT/check_port.exe" -lm 2>>"$OUT/warnings.txt"

if [ "$1" = time ]; then
    "$OUT/check_port.exe" roms time | tr -d '\r'
    exit 0
fi
if [ "$1" = measure ]; then
    $CC $NATIVE_COMMON $INC test/measure.c $ENGINE_SOURCES -o "$OUT/measure.exe" -lm 2>/dev/null
    "$OUT/measure.exe" roms | tr -d '\r'
    exit 0
fi

echo "running"
status=0
"$OUT/check_upstream.exe" roms | tr -d '\r' | grep -v '^published' >"$OUT/upstream.txt" || status=$?
"$OUT/check_port.exe" roms | tr -d '\r' >"$OUT/port.txt" || status=$?
grep '^read ' "$OUT/port.txt" >"$OUT/port_read.txt"
grep '^stream ' "$OUT/port.txt" | sed 's/^stream /read /' >"$OUT/port_stream.txt"
cases=$(grep -c ': ' "$OUT/upstream.txt")
failed=0

if cmp -s "$OUT/upstream.txt" "$OUT/port_read.txt"; then
    echo "1. upstream and the port, read through the queue: all $cases cases the same, to the sample"
else
    echo "1. FAILED: the port's queue differs from upstream"
    diff "$OUT/upstream.txt" "$OUT/port_read.txt" | head -8
    failed=1
fi
if cmp -s "$OUT/port_read.txt" "$OUT/port_stream.txt"; then
    echo "2. the port, queue and stream: all $cases cases the same, to the sample"
else
    echo "2. FAILED: the stream differs from the queue"
    diff "$OUT/port_read.txt" "$OUT/port_stream.txt" | head -8
    failed=1
fi
pub=$(grep -c '^published .*as published' "$OUT/port.txt" || true)
echo "3. the figures EchoTalk publishes for its library (and the real card's swing of \"HI\"): $pub of 8 met"
[ "$pub" -eq 8 ] || failed=1
[ "$1" = answers ] && cp "$OUT/upstream.txt" test/known_answers.txt && echo "   test/known_answers.txt written anew"
if cmp -s "$OUT/upstream.txt" test/known_answers.txt; then
    echo "   and all $cases cases are the same as the answers kept in test/known_answers.txt"
else
    echo "   FAILED: differs from test/known_answers.txt (another compiler or processor gives other samples?)"
    diff test/known_answers.txt "$OUT/upstream.txt" | head -8
    failed=1
fi
stops=$(grep -c '^cancel .*: ok' "$OUT/port.txt" || true)
bad=$(grep -c 'FAILED' "$OUT/port.txt" || true)
echo "4. stopped requests that left no trace: $stops; failures: $bad"
grep '^modes ' "$OUT/port.txt" | sed 's/^/5. /'
grep 'overruns' "$OUT/port.txt" | sed 's/^/   /'
grep 'FAILED' "$OUT/port.txt" | head -8 || true
[ "$status" -eq 0 ] && [ "$bad" -eq 0 ] && [ "$failed" -eq 0 ] && [ "$stops" -gt 0 ] || { echo "pc_compare: FAILED"; exit 1; }
echo "pc_compare: passed"
