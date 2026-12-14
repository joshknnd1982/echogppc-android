# Where we are, and the next prompt

Updated 2026-12-14, 15:50. Project: Echo GPPC for Android (the engine app and TTS
Tester). Session 1, the first build. The session is finished.

## Where we are

Version 0.1.0, a test build, is built, tested as far as a PC can, and published:

- Repository: <https://github.com/joshknnd1982/echogppc-android>
- Test build: <https://github.com/joshknnd1982/echogppc-android/releases/tag/v0.1.0>
  with `echogppc-0.1.0.apk` (the speech engine), `tts-tester-0.1.0.apk` (the tester),
  `checksums_test_0.1.0.txt` and `CHANGELOG-0.1.0.md`.

Nobody has run either app on a real phone. The owner has no Android device. The next
real step is a friend with an Android phone who follows `TESTING.md` and reports.

## What this session did

1. Audited Echo GPPC for SAPI 5 and the emulator behind it, EchoTalk: `AUDIT.md`.
2. Installed the build tools for the current user, outside the repository: `TOOLS.md`.
3. Made the emulator fit for a phone, in `engine/src/echotalk.c` and `echotalk.h`
   (every change marked "Android port"): sound handed out while it is made, a stop
   inside a word that leaves no trace, the Textalker files read from memory,
   punctuation and spelling modes that work, room for 2,048 word marks.
4. Wrote the engine app (`android/`): the Android speech service, three voices, a
   settings screen with 14 settings, no permissions.
5. Wrote TTS Tester (`tester/`): text box, lists for engine, voice, rate, pitch and
   volume, Play and Stop, a status line that reports the engine's delay.
6. Wrote the tests and the documents, and published the test build.

## What was run, and what was not

Run on the PC, all passed (`sh build_all.sh` runs them all):

- `test/pc_compare.sh`: the changed emulator and the untouched one give the same
  samples in 606 cases; the streamed output equals the queued output in 606 cases; 42
  stopped requests left no trace.
- `android/test/run_desktop.sh`: 126 checks of the service's real code in a desktop
  Java, against stand-ins for Android's classes.
- `test/arm_check.sh`: the emulator built for ARM v8 and ARM v7, and the very object
  files of the APK, run on emulated ARM processors: 184 lines each, all the same as on
  the PC. The libraries in the published APK have the same SHA-256 as the ones tested.
- `test/apk_check.sh`: signature (schemes 1 and 2), alignment, manifest, 16 KB pages,
  no permissions, the Textalker files in the APK equal those in `roms/`.

Not run:

- Nothing on a real phone or tablet.
- Nothing in an Android emulator. It needs the Windows Hypervisor Platform, which is
  off on this PC; turning it on takes administrator rights and a restart.
- The Windows engine was read, not built or run. Its findings in `AUDIT.md` say so.
- The build scripts were only run in Git Bash on Windows.

## Decisions made automatically

All in `DECISIONS.md`, D1 to D36. The ones the owner may want to know first:

- The first build is 0.1.0, a test build; 1.0.0 waits for the owner's word (D6).
- The Textalker files are in the repository and in the APK, with the same notice as in
  the Windows repository (D7).
- Long lines are cut only at blanks, so numbers stay whole (D24).
- The APK files are signed with the owner's test key; the key must be kept (D35).

## Owner-needed items

1. **Find a tester.** Recommended: send a friend with an Android phone the link to
   the test build and to `TESTING.md`. Nothing more can be learned on this PC.
2. **The Android emulator.** Recommended: leave it for now. If you want the apps
   tried in an emulated phone on this PC, the feature "Windows Hypervisor Platform"
   has to be turned on, which needs administrator rights and a restart. Say so and a
   session can do the rest.
3. **The build tools, about 3.5 GB in the `tools` folder of your home folder.**
   Recommended: keep them while testers report. They can be deleted at any time,
   except the `keys` folder, and fetched again with `tools/install_tools.sh`.
4. **The Windows engine has a real bug** (audit, W1): Monotone, Compressed and Raw are
   saved by the settings program but not read back. Recommended: fix it in
   `echogppc-sapi5` in a session of its own.

## What comes next

When a tester reports: read the report (the issues of the repository), find the
cause, fix it, add tests, and publish 0.1.1 as a test build.

- Model: the strongest one on offer (Claude Fable 5.2 or Opus 5.5). Reason: a report
  from a phone nobody here can touch needs careful reasoning about Android's speech
  service and audio.
- Effort: high. Reason: every fix must be proved on the PC, because it cannot be
  tried on a phone here.

For small changes of wording or documents: an everyday model at medium effort.

## The next prompt

```text
Work in the folder %USERPROFILE%\OneDrive\dev\sapivoice\echogppc-android (its own
Git repository, pushed to https://github.com/joshknnd1982/echogppc-android). Read
NEXT_PROMPT.md, CHANGELOG.md, DECISIONS.md and TESTING.md first, and the rules in
%USERPROFILE%\OneDrive\dev\AGENTS.md and its parts.

This is Echo GPPC for Android: the Echo speech synthesizer as an Android system
voice (android/), and TTS Tester, an accessible app that tests any Android voice
(tester/). Version 0.1.0 is published as a test build. Nobody has run it on a
real phone; I have no Android device.

Do this:
1. Read the open issues and their comments: gh issue list -R
   joshknnd1982/echogppc-android, then gh issue view <n> --comments.
2. For every report from a tester: find the cause in the code, fix it, and add a
   test that would have caught it (android/test/DesktopTest.java or
   test/engine_check.c).
3. Run sh build_all.sh (Git Bash; the tools are in ~/tools, the signing key is
   ~/tools/keys/android-test.keystore, never delete or commit it). Everything
   must pass.
4. Add the changes to CHANGELOG.md with "How to test", raise the version in
   android/app.conf and tester/app.conf (VERSION and VERSION_CODE), commit, push,
   and publish the new APK files as a pre-release, as rule 0.37 says.
5. Rewrite NEXT_PROMPT.md whole.

If there are no reports yet, say so and do nothing else.
```
