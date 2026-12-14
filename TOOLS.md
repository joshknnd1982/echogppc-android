# Tools

What builds and tests this project, with the versions used on 2026-12-14. All of it
is free. None of it is in the repository.

## Where the tools are on the maker's PC

The `tools` folder in the user's home folder (`%USERPROFILE%\tools`; in Git Bash
`~/tools`), outside every repository:

| Folder | What | Size |
| --- | --- | --- |
| `jdk-17` | Java, Eclipse Temurin 17.0.21.1 | 0.3 GB |
| `android-sdk` | Android SDK and NDK | 2.7 GB |
| `zig` | Zig 0.17.1, used as a C compiler | 0.3 GB |
| `dl` | the downloaded archives; can be deleted | 0.4 GB |
| `keys` | the key the APK files are signed with | tiny |

**Never delete `keys`.** An update of an app must be signed with the same key as the
app that is installed. The other four folders can be deleted at any time and fetched
again with the script below.

## Getting the tools

```sh
sh tools/install_tools.sh
```

It downloads the JDK, the Android SDK parts and Zig from their makers' own sites into
`$HOME/tools`, checks every download against the checksum the maker publishes, and
prints the versions. It does not touch `keys`. It needs no administrator rights. As
written it is for Windows, run in Git Bash. Read the Android SDK license,
<https://developer.android.com/studio/terms>, first: running the script accepts it.

Python's Unicorn package, for the ARM test, is one more command:

```sh
python -m pip install --user unicorn
```

## Versions

| Tool | Version | From |
| --- | --- | --- |
| Java (JDK) | Temurin 17.0.21.1+2 | adoptium.net |
| Android command-line tools | 24.0 | dl.google.com |
| Android platform | 35 (Android 15) | the SDK's own installer |
| Android build-tools | 35.0.0 | the SDK's own installer |
| Android NDK | 27.3.13750724 | the SDK's own installer |
| Zig | 0.17.1 | ziglang.org |
| Python | 3.15.2 | already on the PC |
| Unicorn (Python package) | 2.1.4 | `pip install unicorn` |
| Git for Windows | 2.56.1 | already on the PC |
| GitHub command line | 2.103.2 | already on the PC |

What each is for:

- **JDK**: compiles the Java code, runs the SDK's Java tools and the desktop test.
- **Android SDK**: `aapt2` packs resources, `d8` turns Java classes into Android's
  format, `zipalign` and `apksigner` finish and sign the APK. The NDK's `clang`
  compiles the emulator for ARM.
- **Zig**: a C compiler for this PC and for ARM Linux, in one download. Used only by
  the tests, never for what goes into the APK.
- **Python with Unicorn**: runs ARM programs on an emulated ARM processor
  (`test/armrun.py`), for `test/arm_check.sh`.
- **Git Bash** (part of Git for Windows): runs the shell scripts on Windows.

## A note on the Android SDK's installer

The SDK's new command-line tools replace `sdkmanager` with a program called
`android`. `tools/install_tools.sh` calls it with `--no-metrics`, which turns off the
usage data it would otherwise send to Google.

## What is not installed

The Android emulator. It needs the "Windows Hypervisor Platform" feature, which is
off on this PC; turning it on takes administrator rights and a restart. With it, the
apps could be tried in an emulated phone on the PC.
