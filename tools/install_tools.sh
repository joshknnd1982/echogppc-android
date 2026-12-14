#!/bin/sh
# Installs the build tools this project needs, for the current user, with no
# administrator rights: a JDK, the Android SDK parts, and Zig.
#
#   sh tools/install_tools.sh [folder]      default folder: ~/tools
#
# Windows (Git Bash) only as written: the download names are the Windows ones.
# Every download comes from its maker's own server and is checked against the
# checksum that maker publishes. Using the Android SDK means accepting Google's
# license for it, so read it first: https://developer.android.com/studio/terms
#
# What it installs, and where:
#   <folder>/jdk-17            Eclipse Temurin JDK 17 (adoptium.net)
#   <folder>/android-sdk       command-line tools, platform 35, build-tools 35.0.0,
#                              NDK 27.3.13750724 (dl.google.com)
#   <folder>/zig               Zig, the newest stable release (ziglang.org): the C
#                              compiler for the PC tests and the ARM test programs
# It never touches <folder>/keys.
set -e
DEST=${1:-$HOME/tools}
mkdir -p "$DEST/dl"
cd "$DEST"
PY=${PYTHON:-python}

sha256() { "$PY" -c "import hashlib,sys;print(hashlib.sha256(open(sys.argv[1],'rb').read()).hexdigest())" "$1"; }
sha1() { "$PY" -c "import hashlib,sys;print(hashlib.sha1(open(sys.argv[1],'rb').read()).hexdigest())" "$1"; }
unzip_to() { "$PY" -c "import zipfile,sys;zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])" "$1" "$2"; }

# ---- JDK 17 -------------------------------------------------------------------------
if [ ! -x jdk-17/bin/javac.exe ]; then
    echo "JDK 17: asking adoptium.net for the newest build"
    curl -fsSL "https://api.adoptium.net/v3/assets/latest/17/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse" -o dl/jdk.json
    url=$("$PY" -c "import json;print(json.load(open('dl/jdk.json'))[0]['binary']['package']['link'])")
    sum=$("$PY" -c "import json;print(json.load(open('dl/jdk.json'))[0]['binary']['package']['checksum'])")
    echo "JDK 17: $url"
    curl -fL --retry 3 -o dl/jdk.zip "$url"
    [ "$(sha256 dl/jdk.zip)" = "$sum" ] || { echo "JDK: checksum differs"; exit 1; }
    rm -rf dl/jdk && unzip_to dl/jdk.zip dl/jdk
    rm -rf jdk-17 && mv dl/jdk/jdk-17* jdk-17
    echo "JDK 17: $(jdk-17/bin/java -version 2>&1 | head -1)"
fi
export JAVA_HOME="$DEST/jdk-17"

# ---- Android SDK --------------------------------------------------------------------
SDK=$DEST/android-sdk
if [ ! -f "$SDK/cmdline-tools/latest/bin/android.exe" ]; then
    echo "Android command-line tools: reading Google's list"
    curl -fsSL https://dl.google.com/android/repository/repository2-3.xml -o dl/repo.xml
    "$PY" - <<'PYEOF' >dl/cmdline.txt
import re
xml = open('dl/repo.xml', encoding='utf-8').read()
body = re.search(r'<remotePackage path="cmdline-tools;latest">(.*?)</remotePackage>', xml, re.S).group(1)
for a in re.finditer(r'<archive>(.*?)</archive>', body, re.S):
    blk = a.group(1)
    if '<host-os>windows</host-os>' in blk:
        print(re.search(r'<url>(.*?)</url>', blk).group(1), re.search(r'<checksum[^>]*>(.*?)</checksum>', blk).group(1))
        break
PYEOF
    # Python on Windows ends its lines with CR LF
    tr -d '\r' <dl/cmdline.txt >dl/cmdline.lf
    read -r name sum <dl/cmdline.lf
    echo "Android command-line tools: $name"
    curl -fL --retry 3 -o dl/cmdline.zip "https://dl.google.com/android/repository/$name"
    [ "$(sha1 dl/cmdline.zip)" = "$sum" ] || { echo "command-line tools: checksum differs"; exit 1; }
    rm -rf dl/cmdline && unzip_to dl/cmdline.zip dl/cmdline
    mkdir -p "$SDK/cmdline-tools"
    rm -rf "$SDK/cmdline-tools/latest" && mv dl/cmdline/cmdline-tools "$SDK/cmdline-tools/latest"
fi
# Since 2026 the command-line tools hold one program, "android", and sdkmanager is
# only a wrapper around it. Its package names use a slash. --no-metrics turns off
# the usage figures it would otherwise send to Google.
ANDROID="$SDK/cmdline-tools/latest/bin/android.exe"
if [ ! -f "$SDK/platforms/android-35/android.jar" ] || [ ! -d "$SDK/build-tools/35.0.0" ] || [ ! -d "$SDK/ndk/27.3.13750724" ]; then
    echo "Android SDK: installing platform 35, build-tools 35.0.0, NDK 27.3.13750724 (about 1 GB to download)"
    "$ANDROID" --no-metrics --sdk="$SDK" sdk install platforms/android-35 build-tools/35.0.0 ndk/27.3.13750724 >dl/sdk.log 2>&1 || { tail -20 dl/sdk.log; exit 1; }
fi
echo "Android SDK: $(ls "$SDK/platforms") / build-tools $(ls "$SDK/build-tools") / NDK $(ls "$SDK/ndk")"

# ---- Zig ----------------------------------------------------------------------------
if [ ! -x zig/zig.exe ]; then
    echo "Zig: asking ziglang.org for the newest stable release"
    curl -fsSL https://ziglang.org/download/index.json -o dl/zig.json
    "$PY" - <<'PYEOF' >dl/zig.txt
import json
d = json.load(open('dl/zig.json'))
vers = [v for v in d if v != 'master' and 'x86_64-windows' in d[v]]
vers.sort(key=lambda v: tuple(int(x) for x in v.split('.')))
v = vers[-1]
print(v, d[v]['x86_64-windows']['tarball'], d[v]['x86_64-windows']['shasum'])
PYEOF
    tr -d '\r' <dl/zig.txt >dl/zig.lf
    read -r ver url sum <dl/zig.lf
    echo "Zig $ver: $url"
    curl -fL --retry 3 -o dl/zig.zip "$url"
    [ "$(sha256 dl/zig.zip)" = "$sum" ] || { echo "Zig: checksum differs"; exit 1; }
    rm -rf dl/zig && unzip_to dl/zig.zip dl/zig
    rm -rf zig && mv dl/zig/zig-* zig
fi
echo "Zig: $(zig/zig.exe version)"
echo "tools are in $DEST. Set:"
echo "  export JAVA_HOME=\"$DEST/jdk-17\" ANDROID_HOME=\"$SDK\" ZIG=\"$DEST/zig/zig.exe\""
