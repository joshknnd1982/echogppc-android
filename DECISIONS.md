# Decisions

What was decided while making Echo GPPC for Android, and why. Newest at the end.
All of these were decided by the agent on 2026-12-14 unless a line says otherwise.

## The project

**D1. The emulator is compiled from source; nothing is rewritten.** The Windows engine
gets its sound from DLL files that cannot run on Android. Their source, EchoTalk, is
public, plain C, and BSD licensed. Compiling it gives the same Echo; a rewrite would
give something that only sounds similar.

**D2. One repository, two apps, no Gradle.** The build is two shell scripts that call
the Android SDK's own tools. Fewer parts that can break, no downloads during a build,
and the same result on any PC. The same way worked for the Infovox port.

**D3. The engine APK holds code for ARM v8 and ARM v7 only.** That is what was asked
for. `ABIS="arm64-v8a armeabi-v7a x86_64"` adds the PC kind for an Android emulator.

**D4. The tester has no processor code at all.** It is pure Java, so one APK runs on
ARM v7, ARM v8 and everything else.

**D5. Android 5.0 and later; built for Android 15.** 5.0 is the oldest version the
current NDK can build for. The libraries are laid out for 16 KB memory pages, which
new Android 15 phones need.

**D6. The first build is version 0.1.0, a test build.** Nobody has heard it on a
phone. The owner's rules keep 1.0.0 and full releases for his word. (Replaced by
D37.)

**D7. The Textalker files are in the repository and the APK, with the same plain
notice as in the Windows repository.** The engine cannot speak without them, and the
owner already publishes them that way. `NOTICE.md` says whose they are and that no
license exists.

## The emulator

**D8. Changes to the emulator are few, marked, and proven.** Only `echotalk.c` and
`echotalk.h` are changed. Each change carries the words "Android port". The untouched
files are kept in `engine/upstream/`. `test/pc_compare.sh` builds both and compares
606 cases to the sample.

**D9. Streaming.** A new call, `echotalk_stream`, gives each block of sound to the
caller while the chip makes it. The cut of the silence at the start and the change of
the sample rate are done on the fly, with the same arithmetic as the original, so the
samples are the same.

**D10. Stop: a flag, looked at after every emulated instruction, and a saved state.**
Before each piece the machine's state is saved (memory, processor, chip). After a
stop it is put back. So a stop costs nothing and leaves no trace: the test stops
requests at 42 places and compares what is said next with a machine that was never
stopped.

**D11. The Textalker files come from memory.** Android apps have them inside the APK.
`echotalk_create_mem` takes them as bytes.

**D12. Punctuation and letter modes are sent to Textalker.** The original stores them
and never sends them. They are only sent once the user changes them, so the default
sound stays the original's.

**D13. 2,048 marks instead of 256**, so that every word of Android's longest text
(4,000 characters) can get its place.

**D14. Textalker's silence after a sentence is kept** (about 140 ms after a point, 30
ms otherwise). Cutting it would make list reading snappier but would change the
Echo's rhythm. It can become a setting if testers ask.

**D15. The default sample rate is 22050 hertz**, as in the Windows engine, made from
the chip's 8000 without smoothing. That keeps the Echo's edge. 8000 is offered too.

## The Android service

**D16. Blocks of 20 milliseconds.** Small enough that a stop is acted on at once and
the first sound leaves early; large enough not to waste time on calls.

**D17. Stop only raises the flag.** Android calls stop from another thread; it must
never wait for the speaking thread. The emulator's flag is the only thing touched.

**D18. The emulator is started when the service starts**, on a helper thread, so the
first request does not wait for it. When Android only announces a voice, a running
emulator is left alone; a request restarts it if it needs the other Textalker
version (6.5 ms at most on this PC).

**D19. The speaking thread gets the priority of an audio thread**, so that a busy
phone does not starve it.

**D20. Three voices.** "Echo" follows the engine's setting; the other two name their
Textalker version. So the user can choose in the engine's settings, and an app can
choose by voice.

**D21. Text in a language the Echo does not have is still spoken.** A screen reader
that sends a German sentence to an English-only engine should get speech, not
silence.

**D22. Control characters in the text become blanks**, among them Control-D,
Control-E and Control-V, which are commands to the emulator and to Textalker. Text
from an app or a web page must not be able to change the user's voice.

**D23. Every kind of line break becomes the Echo's "speak now" character.** The
original drops a lone line feed and runs two lines together (audit, E5).

**D24. Long lines are cut in the Java code, only at blanks.** After the last word
that ends a clause if one fits in 80 characters, else between two words. The
original's cut can fall inside "3.14" (audit, E6). Lines of 80 characters or less are
passed unchanged, so their samples stay the original's.

**D25. Word places.** A mark goes before every word. The place of the first word of a
piece is exact. The places of the other words in the piece are worked out from where
they stand in the text, and are told to Android when the piece has been made; that
is well before it is heard, because the emulator is far faster than speech.

**D26. Android's rate times the engine's own speed, held between 0.25 and 4.** Those
are the limits of the emulator. Android's pitch picks the nearest of Textalker's 63
pitch steps, counted in hertz from the engine's own pitch number.

**D27. The service can run before the phone is unlocked**, and keeps its settings in
storage that is readable then. Without this TalkBack would have no Echo voice on the
lock screen after a restart.

**D28. No permissions.** The engine needs none. In particular it cannot use the
internet, which answers Android's warning about engines that collect text.

## The tester

TTS Tester moved to its own repository on 2026-12-15 (D42). D29 to D32 are kept here
as the record; its `DECISIONS.md` carries them on as D1 to D4.

**D29. Standard Android controls only**: a labelled edit box, drop-down lists,
buttons. Nobody here can try the app with TalkBack, and standard controls are read
correctly by every TalkBack version. Lists instead of sliders: a list says its value
in words and needs no special gesture.

**D30. The status line is announced by itself, but only for results.** "Speaking"
is not announced, because the screen reader would talk over the voice being tested.

**D31. The speed number is the time from pressing Play to the engine's first
sound.** That is the part an engine controls. What the phone's audio output adds
after that is the same for every engine.

**D32. Android 15 draws apps under the system bars. Both apps opt out**, so that no
control hides under a bar. This is a theme setting, not code.

## Testing and publishing

**D33. Tests without a phone.** The owner has none. So: the emulator is compared with
the original on the PC; the service code runs in a desktop Java against stand-ins
for Android's classes; the APK's own ARM code runs on emulated ARM processors; the
finished APK files are inspected. The documents say plainly that no phone has run
them.

**D34. No Android emulator run.** It needs the Windows Hypervisor Platform, which is
turned off on this PC. Turning it on takes administrator rights and a restart, which
the agent does not do without the owner's word.

**D35. The signing key is the owner's test key**, kept outside the repository. Every
build must be signed with the same key, or Android refuses to install a new build
over an old one. If the key is lost, testers must uninstall before they can install
a build signed with a new key.

**D36. The build tools live in the `tools` folder of the user's home folder**
(`%USERPROFILE%\tools`), outside every repository:
a JDK, the Android SDK and NDK, and Zig. About 3.5 GB. `TOOLS.md` lists them.

**D37. Version 1.0.0 is the first full release, at the owner's word.** On 2026-12-14
he said: "I want everything to be a full release. ... I'll fix bugs later." So 1.0.0
is built from the same code as 0.1.0, with only the version raised, and published as
a full release. Every later build is published as a full release too, not as a
pre-release; this replaces the pre-release step of rule 0.37 for this repository. The
0.1.0 test build stays on GitHub, also marked as a full release, with a first line
that says 1.0.0 replaces it.

**D38. Every release holds the APK files twice.** Once with the version in the name
(`echogppc-1.0.0.apk`) and once without (`echogppc.apk`, `tts-tester.apk`), the same
bytes, and the checksums file lists all of them. The links in the README and in
TESTING.md use GitHub's `releases/latest/download/echogppc.apk`, which always gives
the newest release's file; they break if a release lacks the files without the
version.

**D39. The volume has a floor.** A friend lost all speech with a screen reader after
installing the engines (2026-12-14). Echo's lowest settings (Textalker volume 0,
Loudness 10) were about 44 dB below normal, next to silence. Now Textalker volume goes
from 10 to 15 and Loudness from 50 to 300; a lower stored value is held at the lowest.
Quieter speech is for the phone's volume keys, which a screen reader user can always
reach. The volume is set when the emulator boots, before the first sound.

**D40. A request never ends without an answer, and a stuck one is stopped.** Every
request ends with `done`, or with `start` then `error`, so a screen reader can change
to another engine. A fault in the Java code is caught and logged instead of ending
the app. A watchdog stops a request that gives no sound for 10 seconds; time while
Android holds the audio does not count.

**D41. A debug log on the phone, on by default** (the owner's rule 0.15). Two files of
at most 256 KB in the device-protected storage, written by a low-priority thread so
speech never waits for it; it never holds the spoken words, a password, key or account
name, and never leaves the phone by itself ("Send the debug log" and "Save the debug
log to a file" are the user's choice). It starts with a report of the phone and a
silent self-test. The same classes (`DebugLog`, `Watchdog`, `PhoneInfo`) are in the
Infovox, Keynote and SBTalker apps.

**D42. TTS Tester has its own repository** (the owner's request, 2026-12-15: "for the
tts testing apk file, separate that one, plus its source code, out into its own GitHub
repo to keep things better organized"). It is https://github.com/joshknnd1982/tts-tester-android. The
`tester` folder went there with its history (`git subtree split`) and was removed
here; `build_all.sh` and `test/apk_check.sh` build and check the engine only. The
package name and signing key stay the same, so phones take the new repository's
releases as updates. The releases of Echo GPPC up to 1.0.1 keep their tester files;
later releases hold only the engine.

**D43. A hung emulator ends the app; without native code Echo offers no voice**
(1.0.2, from the second audit of the four Android voices on 2026-12-15). If the
emulator still has a request 5 seconds after the watchdog's stop, the watchdog answers
the request with an error and ends the app's process, so Android starts it again: one
request that never comes back would otherwise block every later one, and the phone
would stay silent. The stop runs on a thread of its own, because `Engine.stop()` waits
for the lock that the emulator's start holds. If `libechogppc.so` cannot be loaded,
`NativeEcho` keeps the error instead of failing its class, and the service, the voice
check and the settings screen tell Android and the user that Echo cannot speak, as the
other three apps already did. See `ANDROID_FIXED_BUGS.md`, C10 and D2.
