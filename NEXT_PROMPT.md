# NEXT_PROMPT: Echo GPPC for Android

Written 2026-12-15, afternoon. The prompt about Infovox 230 Reborn ("infovox230 is not
speaking on a friend's Samsung Galaxy A15 with Android 16; fix it, make it speak on
many Android versions and on the lock screen, release a new APK") is finished. It
touched this repository only through the files the engines share.

## Where we are

Echo GPPC for Android 1.0.2 (version code 4) is still the latest full release:
https://github.com/joshknnd1982/echogppc-android/releases/tag/v1.0.2
Direct link to this version's APK:
https://github.com/joshknnd1982/echogppc-android/releases/download/v1.0.2/echogppc-1.0.2.apk
Direct link that always gives the newest APK:
https://github.com/joshknnd1982/echogppc-android/releases/latest/download/echogppc.apk

Working copy on this PC: `C:\Users\joshk\OneDrive\dev\sapivoice\echogppc-android`. The four
engine repositories and tts-tester-android are all cloned in
`C:\Users\joshk\OneDrive\dev\sapivoice`. Infovox 230 Reborn 1.0.3 was released on
2026-12-15: https://github.com/joshknnd1982/infovox-230-reborn/releases/tag/v1.0.3

## What this prompt did

- Infovox was silent on every phone: aapt2 on Windows stored its language files in the
  APK as `assets/ivx22\amrules.ivx`, with a backslash, and Android could not find them
  (`ANDROID_FIXED_BUGS.md`, A6). Fixed in Infovox 1.0.3. This engine packs no such
  files, so its released APK was not hit and was not released again.
- Only `ANDROID_FIXED_BUGS.md` changed: the new entry A6 and the notes in D1, E2, E4, E6 and G. Echo's own code and build are unchanged; its APK holds no files in subfolders that the app opens (13 names, none with a backslash, checked in the built 1.0.2 APK).
- Echo has its own build (`build_all.sh`) and its own Java copy, so the shared build
  and test changes of Infovox, Keynote and SBTalker do not apply here. If Echo ever
  packs files in subfolders of its APK, check their names as A6 says.

## What was run, and what was not

- Nothing of Echo's code changed, so no Echo test ran. The names in the built 1.0.2 APK were read with a script: 13 entries, none with a backslash.
- Not run: nothing ran on a phone or in an Android emulator.

## Owner-needed items

None.

## Next step

Nothing is waiting in this repository. If a tester reports a fault, follow the prompt
below. Model: the strongest available for a phone report; effort high.

## Prompt for the next session

```text
Work on the Android speech engines in C:\Users\joshk\OneDrive\dev\sapivoice:
echogppc-android, infovox-230-reborn, keynote-gold-c89 and sbtalker-c89 (GitHub
joshknnd1982/<name>). Read each one's AGENTS.md, ANDROID_FIXED_BUGS.md,
NEXT_PROMPT.md, CHANGELOG.md and Android README first, and the rules in
C:\Users\joshk\OneDrive\dev\AGENTS.md and its parts.
A tester reported this about Echo GPPC for Android (paste the report and the debug log from the
engine's app, "Send the debug log", and say which phone and Android version):

Find the cause and fix it in every engine it touches, without bringing back any bug
in ANDROID_FIXED_BUGS.md. Run the desktop test (also with APK= the built APK), the ARM
check and the APK checks as ANDROID_FIXED_BUGS.md E4 says. Sign every APK with
C:\Users\joshk\tools\keys\android-test.keystore; never delete or commit it. Raise
VERSION and VERSION_CODE in android/app.conf, add the change to CHANGELOG.md with "How
to test", commit and push, and publish a full release (not a pre-release) with
SHA256SUMS.txt and every file twice: with the version in its name and without it.
Check the direct links afterwards. I have no Android phone: do not ask me to try an APK.
```
