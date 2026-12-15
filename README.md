# Echo GPPC for Android

The Echo speech synthesizer of the Apple II, as a voice for Android phones and
tablets. To try it, or any other voice on a phone, use
[TTS Tester](https://github.com/joshknnd1982/tts-tester-android), a small app that now has its own repository.

## Download

- [Download Echo GPPC, the speech engine](https://github.com/joshknnd1982/echogppc-android/releases/latest/download/echogppc.apk) (APK)
- [Download TTS Tester](https://github.com/joshknnd1982/tts-tester-android/releases/latest/download/tts-tester.apk) (APK), from
  [its own repository](https://github.com/joshknnd1982/tts-tester-android)
- [Page of the newest release](https://github.com/joshknnd1982/echogppc-android/releases/latest), with the checksums and what is new.
  Every version: [all releases](https://github.com/joshknnd1982/echogppc-android/releases).
- [What is new, and how to test it](CHANGELOG.md)
- [Test steps for people with an Android phone](TESTING.md)

The links always give the newest version. Both apps install on Android 5.0 and later,
on phones and tablets with ARM v8 (64-bit) or ARM v7 (32-bit) processors. Open each
downloaded file on the phone to install it; "Install" below has the steps.

**Nobody has run these apps on a real phone yet.** The maker has no Android device.
Everything was tested on a PC as far as a PC can go; see "How it was tested" below. If
you try them, please say what happened in an
[issue](https://github.com/joshknnd1982/echogppc-android/issues).

For Windows: [Echo GPPC for Windows](https://github.com/joshknnd1982/echogppc-sapi5/releases/latest),
the same Echo as a SAPI 5 voice. More speech engines by the same maker:

- [Keynote Gold](https://github.com/joshknnd1982/keynote-gold-c89/releases/latest):
  the Keynote GOLD Multimedia synthesizer, 6 languages, for Windows, NVDA and Android.
- [Infovox 230 Reborn](https://github.com/joshknnd1982/infovox-230-reborn/releases/latest):
  the Infovox 230 synthesizer, 12 languages, for Windows, NVDA and Android.

## The two apps

**Echo GPPC** is the speech engine. Once installed, it is in Android's list of
text-to-speech engines, and can be made the voice of the whole phone: TalkBack and
every other app that speaks then speak with the Echo. It has three voices: Echo
(follows the engine's setting), Echo with Textalker 3.1.3, and Echo with Textalker
1.3. English only. It asks for no permission and cannot reach the internet. Its own
screen has a test button and the Echo's settings: speed, pitch, monotone, volume,
punctuation, spelling, and the speech chip's own controls. At its end is a debug log
(on from the start, never with the words that were spoken, never sent by itself) that
can be sent or saved with a report of the phone, for fault reports. A screen reader is
never left silent by Echo: the volume cannot be set too low to hear, a request in
another language is spoken anyway, every failed request ends with an error the screen
reader is told about, and a request that gives no sound for 10 seconds is stopped.

**TTS Tester** tests any speech engine on the phone, not only this one. Since
2026-12-15 it has its own repository, [tts-tester-android](https://github.com/joshknnd1982/tts-tester-android), with its
source, its releases and its test steps; versions 0.1.0 and 1.0.0 were released here. It has an
edit box for the text, lists to choose the engine, the voice, the speech rate, the
pitch and the volume, a Play button and a Stop button. After speaking it says how
many milliseconds the engine took to start. It is made of Android's standard controls
only, each with a label, so that TalkBack reads all of it.

They are separate APK files. Both install on Android 5.0 and later, on phones with
ARM v8 (64-bit) and ARM v7 (32-bit) processors.

## This version of Echo

It is the same Echo as
[Echo GPPC for Windows](https://github.com/joshknnd1982/echogppc-sapi5): not a
recording and not an imitation. An emulated 6502 processor runs the real Textalker
program of the Echo cards, and an emulated TMS5220 speech chip makes the sound. The
emulator is [EchoTalk](https://github.com/jaybird110127/echotalk) by Jayson Smith,
compiled for Android from its source.

What is different on Android:

- **It answers at once.** The original emulator makes a whole phrase before the first
  sound comes out. This one hands the sound to Android while the chip makes it, 20
  milliseconds at a time.
- **It stops at once.** A stop is noticed after every single step of the emulated
  processor, also in the middle of a word, and leaves no trace in what is said next.
- **Punctuation and spelling modes work.** In the Windows version these two settings
  do nothing.
- **Numbers stay whole.** Long lines are cut only between words, never at the point
  of "3.14".
- The samples are the same as the original emulator's, one for one. A test proves
  that for 606 combinations of text and settings.

[AUDIT.md](AUDIT.md) is the full audit of the Windows engine and the emulator.

## Install

On the phone, download the two APK files with the links under "Download" above (Echo
GPPC from the [page of the newest release](https://github.com/joshknnd1982/echogppc-android/releases/latest), TTS Tester from
[its own releases](https://github.com/joshknnd1982/tts-tester-android/releases/latest)), and open them. Android asks once to allow installs from the browser or file
manager. Then open Settings, Accessibility, Text-to-speech output, and choose Echo
GPPC as the preferred engine. [TESTING.md](TESTING.md) has every step.

Uninstalling removes each app completely, with its settings.

## Build

No Gradle and no Android Studio: shell scripts call the Android SDK's own tools.
[TOOLS.md](TOOLS.md) lists the tools and how to get them.

```sh
sh build_all.sh
```

From PowerShell on Windows, in this folder:

```powershell
& "C:\Program Files\Git\bin\sh.exe" build_all.sh
```

Either builds the Echo GPPC APK file into `build/` and runs every test (TTS Tester is
built in its own repository). That takes about 25
minutes; add the word `quick` to leave out the long ARM test. It was made and run in
Git Bash on Windows. The scripts are written for Linux and macOS too, but were not tried
there.

## How it was tested

All of this passes on the maker's PC:

- `test/pc_compare.sh`: the changed emulator against the untouched one, to the sample.
- `android/test/run_desktop.sh`: the app's real service code in a desktop Java, over 120
  checks: voices, the same samples as the original, rate, pitch, every setting, word
  positions, stops.
- `test/arm_check.sh`: the code that is in the APK, run on emulated ARM v8 and ARM v7
  processors, gives the same samples as the PC.
- `test/apk_check.sh`: signature, alignment, manifest, 16 KB memory pages.

Not tested: anything on a real phone or in an Android emulator. How it sounds from a
phone's speaker, and how fast a real phone answers, nobody knows yet.

## Licenses

The apps and scripts: MIT License, Copyright (c) 2026 Josh Kennedy
([LICENSE](LICENSE)). EchoTalk: BSD 3-Clause, Jayson Smith. The speech chip code from
MAME: BSD 3-Clause. Fake6502: public domain.

The Textalker program files in `roms/` and inside the engine's APK belong to Street
Electronics. They are proprietary and not licensed. Read [NOTICE.md](NOTICE.md)
before you pass them on.
