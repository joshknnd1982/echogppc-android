# Where we are, and the next prompt

Updated 2026-12-14, 17:21. Project: Echo GPPC for Android (the engine app and TTS
Tester). Last prompt: the owner asked that every release be a full release and easy
to find and download ("I want everything to be a full release. ... I'll fix bugs
later."). That prompt is finished.

## Where we are

Version 1.0.0 is the first full release, the one GitHub marks "Latest":

- Repository: <https://github.com/joshknnd1982/echogppc-android>
- Release: <https://github.com/joshknnd1982/echogppc-android/releases/tag/v1.0.0>
  with `echogppc-1.0.0.apk` (the speech engine), `tts-tester-1.0.0.apk` (the tester),
  the same two files as `echogppc.apk` and `tts-tester.apk`, `checksums_1.0.0.txt`
  and `CHANGELOG-1.0.0.md`.
- Links that always give the newest files (the README and TESTING.md use them):
  <https://github.com/joshknnd1982/echogppc-android/releases/latest/download/echogppc.apk>
  and <https://github.com/joshknnd1982/echogppc-android/releases/latest/download/tts-tester.apk>.
- The 0.1.0 test build is still there, now also marked as a full release, with a
  first line that 1.0.0 replaces it.

1.0.0 is the code of 0.1.0 with the version raised (`android/app.conf` and
`tester/app.conf`: VERSION 1.0.0, VERSION_CODE 2). Nobody has run either app on a
real phone. The owner has no Android device.

## What this prompt did

1. Raised both apps to 1.0.0, built them with `sh build_all.sh` and ran every test.
2. `CHANGELOG.md`: the section 1.0.0 (release), with "How to test" for each item.
   The commit 10eeab5 holds the version and the documents; the tag `v1.0.0` is on it.
3. `README.md`: a Download section at the top with direct links, the newest release,
   all releases, the changelog, the test steps, Echo GPPC for Windows and the owner's
   other speech engines. `TESTING.md`: the direct links in step 1.
4. `DECISIONS.md`: D37 (1.0.0 is a full release, and later builds are full releases
   too) and D38 (every release holds the APK files with and without the version).
5. Published 1.0.0 as a full release, marked 0.1.0 as a full release with a line that
   points to 1.0.0, set the repository's website field to the newest release and gave
   it topics.

The same prompt made the Keynote Gold and Infovox 230 Reborn test releases full
releases and gave Echo GPPC for Windows a Download section; their own `NEXT_PROMPT.md`
files say more.

## What was run, and what was not

Run on the PC (`sh build_all.sh`, the whole of it, with the ARM test):

- `test/pc_compare.sh`: the changed emulator and the untouched one give the same
  samples in 606 cases; queue and stream give the same in 606 cases, equal to the kept
  answers in `test/known_answers.txt`; 42 stopped requests left no trace.
- `android/test/run_desktop.sh`: 126 checks of the service's real code in a desktop
  Java, 0 failed.
- `test/apk_check.sh`: passed (signature, alignment, manifest, version 1.0.0 and
  version code 2, 16 KB pages, no permissions, the Textalker files).
- `test/arm_check.sh`: the emulator built for ARM v8 and ARM v7, and the object files
  of the APK, on emulated ARM processors: 184 lines each, all the same as on the PC.
- The two APK files with the SDK's tools: version 1.0.0, Android 5.0 and later, the
  engine with libraries for arm64-v8a and armeabi-v7a, both signed with the owner's
  key (certificate SHA-256 6d85d2cd...a36b07c, the same as 0.1.0).
- SHA-256: `echogppc-1.0.0.apk`
  7324C8B2F2C98ADE10844584B07C08B9DC405B13CEA0302D1937B438EF2B0612,
  `tts-tester-1.0.0.apk`
  5EBE2DEA21D2824DF57A3F1BF4C909BB7A315EB81F3871CE451D44457EF83547.

Then: `release_notes.py --check 1.0.0` and `--verify-release` pass; the four APK files
downloaded from GitHub have the SHA-256 of the files built here; every link of the
README's Download section and of TESTING.md answers with the file or the page.

Not run:

- Nothing on a real phone or tablet, and nothing in an Android emulator (the Windows
  Hypervisor Platform is off on this PC; turning it on needs administrator rights and
  a restart).
- The build scripts were only run in Git Bash on Windows.

## Decisions made automatically

- The full release is version 1.0.0, not 0.1.0 made full: the owner's rules keep
  1.0.0 for the first full release (D6, D37).
- Every later build is published as a full release (D37) with the APK files under
  both names (D38).

## Owner-needed items

1. **Find a tester.** Recommended: send a friend with an Android phone the link
   <https://github.com/joshknnd1982/echogppc-android/releases/latest> and
   `TESTING.md`. Nothing more can be learned on this PC.
2. **The build tools, about 3.5 GB in the `tools` folder of your home folder.**
   Recommended: keep them while testers report. Never delete the `keys` folder.

## What comes next

When a tester reports: read the report (the issues of the repository), find the
cause, fix it, add tests, and publish 1.0.1 as a full release.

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
(tester/). Version 1.0.0 is published as a full release. Nobody has run it on a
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
   and publish the new APK files as a full release (not a pre-release), each
   file twice: with the version in its name and as echogppc.apk and
   tts-tester.apk (DECISIONS.md D37, D38). Check the direct links afterwards.
5. Rewrite NEXT_PROMPT.md whole.

If there are no reports yet, say so and do nothing else.
```
