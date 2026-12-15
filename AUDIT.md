# Audit of Echo GPPC for SAPI 5, and of the emulator behind it

Done on 2026-12-14, before and during the making of the Android version.

## What was looked at

- The Windows engine, <https://github.com/joshknnd1982/echogppc-sapi5>, at commit
  `41abd0723209ef017c4f3596ddc6da1f8a076d52` ("Relicense under the MIT License").
  Every source file under `src`, the installer script, the build script, the tools,
  the notices and the read me were read.
- The emulator it gets its sound from, EchoTalk by Jayson Smith,
  <https://github.com/jaybird110127/echotalk>, at commit
  `25ba18f850d9367f6690245b756234fe030c4ace`. Every source file was read, and the
  library was built from that source and run on this PC many times.

What was not done: the Windows engine itself was not built and not run here. Its
findings below come from reading the code, and each one says so. Where a finding was
confirmed by running something, it says what.

## How the Windows engine is made

| Part | What it is |
| --- | --- |
| `src/*.cpp` | The SAPI 5 wrapper, in C++: the engine object that Windows talks to, the list of voices, the settings file, the log, and a settings program. MIT license, Josh Kennedy. |
| `bin/echotalk32.dll`, `bin/echotalk64.dll` | The whole of the sound. Built ahead of time from the EchoTalk project; there is no source for them in the repository. |
| `bin/textalker*.bin` | The Textalker program of the Echo cards, versions 3.1.3 and 1.3. Property of Street Electronics. |

The wrapper holds no sound code. It passes text and settings to the library and
copies the samples that come back to Windows. The engine offers two voices, one for
each Textalker version.

## Where the sound comes from

The library is not a copy of how the Echo sounded. It is the Echo, run again:

1. The text is made plain: letters with accents lose them, curly quotes become
   straight ones, anything the Echo never knew becomes a blank (`text_prep.c`).
2. Long text is cut into pieces of at most 80 characters, which is all Textalker
   takes at a time (`chunker.c`).
3. An emulated 6502 processor (Fake6502, public domain) runs the real Textalker
   program, as an Apple II did. Textalker turns the text into the numbers that drive
   the speech chip.
4. An emulated TMS5220 speech chip (taken from MAME, BSD license) turns those numbers
   into sound at 8000 samples a second.
5. The library cuts the silence before the first sound, and changes the sample rate
   to the one asked for (22050 by default).

Speed without a change of pitch is done by running the chip's frames faster. The
"chip clock" setting changes speed and pitch together, as a different crystal on the
card would.

## What this means for Android

- The DLL files are Windows programs for PC processors. They cannot run on a phone.
- The source of EchoTalk is public, is plain C, and has the BSD 3-Clause license. It
  builds for ARM without any change to the parts that make sound. So the Android
  version is the same emulator compiled from source, not a new synthesizer.
- The Textalker program files are needed on Android too, and are the same four files.

## Findings in the Windows engine

None of these was run. Each was found by reading the file named.

### W1. Three settings are saved but never read back (important)

`src/echo_settings.cpp`. The settings program writes each value with a note after it
on the same line, for example `Monotone=1          ; 0 or 1`. When the file is read,
the note stays part of the value. Numbers still work, because reading a number stops
at the first character that is not a digit. The three yes-or-no settings do not: the
value is compared as a whole with `1`, `true`, `yes`, `on`, and `1          ; 0 or 1`
is none of them. So **Monotone, Compressed and Raw fall back to "off" every time the
file written by the settings program is read**: a user who ticks Monotone and saves
gets no monotone voice. Written by hand without the note, the settings work.

Fix: cut the value at the first `;` when reading, or write the notes on lines of
their own.

### W2. The credit for the emulator points at a page that is gone

`CREDITS.md` names <https://github.com/jayson-smith/echotalk>. GitHub answers "Not
Found" for it (checked 2026-12-14). The project is at
<https://github.com/jaybird110127/echotalk>.

### W3. The sound cannot be rebuilt from the repository

The two DLL files are in `bin` with their licenses, but nothing says which commit of
EchoTalk they were built from, or how. Anyone who wants to fix the sound, or check
that the DLLs are what they say, has to find the source alone.

### W4. A failed save is forgotten

`src/config_ui.cpp`, `save_now`. The "something has changed" mark is cleared before
the file is written. If writing fails, the program says so once, but no longer knows
that there is something to save, and closes without asking.

### W5. The status line of the settings program may not be spoken

`src/config_ui.cpp`, `set_status`. Messages such as "Saved" are put into a plain text
control, and Windows is told that the control's name changed. Screen readers do not
as a rule speak that. This needs a check with NVDA; it was not run here.

### W6. Log files are never removed

`src/echo_log.cpp`. Every program that loads the engine writes its own log file, with
its process number in the name, and no old file is ever deleted. The 4 MB limit is
only looked at when a file is opened, and a new process number means a new file, so
the limit almost never acts. A PC that is used daily collects hundreds of small files.

### W7. Git may change the Textalker files

`.gitattributes` marks `*.bin` and `*.dll` as binary first, and then says
`* text=auto` below. The later line wins for the "text" setting.
`git check-attr text bin/textalker.ram.bin` answers `auto`, not `unset` (this one was
run). So Git still guesses whether these files are text, which is what the file's own
comment wants to rule out. The fix is to put the `* text=auto` line first.

### W8. Two test scripts overwrite the user's real settings

`tools/check_settings.py` and `tools/check_config_ui.py` write
`%APPDATA%\EchoGPPC\settings.ini` and leave it at the defaults. They keep no copy of
what was there.

### W9. Smaller points

- A speed or chip clock of `nan` in the settings file is accepted and passed on
  (`to_double` and `clamp` in `src/echo_settings.cpp`).
- The names of the voice sections in the settings file must have the exact capitals
  of the file names; `[voice.TEXTALKER]` is not found (`Settings::for_voice`).
- The settings program offers 19 speeds. A speed typed into the file by hand, such as
  1.33, becomes the nearest of the 19 the next time the program saves.
- The label of "Repeat-character filter" does not say "Textalker 3 only", though the
  note in the settings file does.
- The installer runs with administrator rights and copies its log to
  `{localappdata}`. When another account gives the rights, the log lands in that
  account's folder, not the user's.
- "Letter mode" and "Punctuation" are in the settings file with the note "no audible
  effect". That is true, and the reason is finding E4 below.

## Findings in the emulator, and what the Android version does

### E1. Nothing is heard until a whole piece is made, and a piece cannot be stopped

The library makes a whole piece of text, up to 80 characters and several seconds of
speech, before it hands out the first sample. It has no way to stop inside a piece.
On this PC a full piece takes about 26 milliseconds to make; a phone is several times
slower, and a screen reader user would feel that at every key press and every swipe.

Android version: a new call hands out the sound in blocks of 20 milliseconds while
the chip makes it; the first block is there after about a millisecond on this PC. A
stop flag is looked at after every emulated instruction, and the machine's state is
saved before each piece and put back after a stop. Measured here: a stop returns in
0.001 milliseconds, and the next request is spoken as if the stopped one had never
been. See `DECISIONS.md` for how this was proved.

### E2. One emulator in a program

The processor emulator keeps its registers in global variables. A second emulator in
the same program would mix with the first. The Android version keeps one emulator and
restarts it when the other Textalker version is asked for (0.1 and 6.5 milliseconds
here).

### E3. The Textalker files must be files on a disk

The library opens them by path. In an Android app they are inside the APK. The
Android version adds a call that takes them from memory.

### E4. Punctuation and spelling modes are stored but never sent

The library has settings for "speak all punctuation" and "spell every word", keeps
what the caller sets, and never tells Textalker. The Android version sends them, so
both settings work. Measured: a test sentence is 47,095 samples with "some"
punctuation, 148,997 with "all", 101,251 spelled.

### E5. A line break alone is thrown away

`text_prep.c`, line 150: a line feed without a carriage return is deleted. "first
line", line feed, "second line" is spoken as "first linesecond line". Android text
uses the line feed alone. The Android version turns every kind of line break into the
Echo's own "speak now" character before the text reaches the emulator.

### E6. A long line can be cut inside a number

`chunker.c` cuts a line of more than 80 characters after the last comma, point,
colon, semicolon, question mark or exclamation mark among the first 80 characters. It
does not look at what follows. When that mark is the point of "3.14", the comma of
"1,000", the colon of "10:30" or a dot in a web address, the number is spoken as two
pieces with a pause between. The Android version cuts long lines itself, only at
blanks, before the emulator sees them (`Engine.prepare`).

### E7. Room for 256 marks

A request can carry marks that say "this word starts here". The library keeps 256.
Android can send 4,000 characters, which can be over a thousand words. The Android
version keeps 2,048, and tells Android the place of every word.

### E8. The same text is not always the same samples

What the machine makes depends a little on what it spoke before. On this PC "Hello."
is 14,211 samples just after a start and 14,154 later; the same two lines spoken
three times gave 43,263, 43,263 and 43,265 samples. This is the real Textalker's
behaviour inside the emulator, not an error, and nobody can hear it. It matters for
tests only: an answer to compare with must start from a freshly started machine.

### E9. Smaller points

- When a setting changes, a few samples of silence go out at the chip's own rate
  without being converted. Left as it is, so that the output stays the same as the
  original's.
- Textalker's volume numbers above 8 clip: the loudest sample is 32,767 from volume 9
  on, and volumes 11 and 12 give exactly the same sound. The default is 12.
- After a sentence mark Textalker adds about 140 milliseconds of silence, after other
  text about 30. Left as it is.
- The library had only ever been built for PC processors. Built for ARM v8 and ARM v7
  and run on emulated processors here, it gives the same samples, one for one.

## Measured on this PC

Zig 0.17.1 as C compiler, `-O2`, Windows 11, one core of an AMD Ryzen 7.

| What | Result |
| --- | --- |
| Speed of the emulator | about 240 times faster than speech |
| First 20 ms block of a request | after 0.25 to 1.8 ms |
| A full 80-character piece | made in about 26 ms |
| A stop | returns after 0.001 ms |
| Start of Textalker 3.1.3 and 1.3 | 0.10 ms and 6.5 ms |

A phone is slower than this PC, perhaps 3 to 10 times. Even at 10 times, the first
block would be there in under 20 milliseconds. That is a sum, not a measurement:
nothing here was run on a phone.

## The legal side

- The wrapper for Windows and everything new in the Android version: MIT license,
  Josh Kennedy.
- EchoTalk: BSD 3-Clause, Jayson Smith. The MAME speech chip code inside it: BSD
  3-Clause. Fake6502: public domain.
- The Textalker program files belong to Street Electronics. No license for them is
  known. The Windows repository says so plainly in its `NOTICE.md`; the Android
  repository carries the same statement in its own `NOTICE.md`.

## Android audit of 2026-12-14 (evening): a friend lost speech

A friend installed the Android engines on a phone with Android 13 and lost all speech
with his screen reader. The four Android engines (Echo GPPC, Infovox 230 Reborn,
Keynote Gold, SBTalker) were audited again for anything that can leave a screen
reader silent. The engines share most of their Android code: Infovox, Keynote and
SBTalker the same Java files (`infovox-230-reborn/android` is the master copy), Echo
its own files built the same way.

Checked on the PC and found sound:

- Loudness at the default settings, measured on a test sentence: Echo peak 0 dB below
  full scale, Keynote 0.8 dB, SBTalker 2.0 dB, Infovox 2.5 dB. None is quiet. So the
  volume alone does not explain the friend's silence, unless a setting was lowered.
- Sample rates (Echo and Infovox 22,050 Hz, Keynote 11,025 Hz, SBTalker 8,475 Hz) are
  all rates Android's audio accepts.
- A stop never sticks: every driver clears its stop flag at the start of a request.
- The largest stack frame of the native code is about 4.4 KB.
- Both ARM kinds, 16 KB pages, Android 5.0 to 15, the same signing key in every
  release, no permissions.

Faults found, all fixed in this version:

1. The volume could be set to 0 (Infovox, Keynote, SBTalker), and 0 is silent. Echo's
   lowest settings were 24 dB (Textalker volume 0) plus 20 dB (Loudness 10) below
   normal, next to silence on a phone's speaker. SBTalker's engine volume steps 0 to 2
   are up to 15 dB below normal. Now: volume at least 50 (Echo: Textalker volume at
   least 10, Loudness at least 50), SBTalker steps 3 to 9; a lower stored value is
   held at the lowest allowed. The volume is set when the engine loads.
2. A request in a language the engine lacks was refused before it started (Infovox,
   Keynote, SBTalker). Android then gets no "done" and no "error" for it. Now it is
   spoken with the voice in use, as Echo already did.
3. A fault in the Java code during a request (any exception) ended the app, and some
   failures ended a request without telling the asking app. Now every request ends
   with sound or with `start` then `error`, which a screen reader needs to change to
   another engine.
4. Nothing stopped an engine that hung. Now a watchdog stops a request that gives no
   sound for 10 seconds (time while Android holds the sound does not count).
5. Infovox, Keynote and SBTalker could not start before the first unlock after a
   restart (their settings were in credential-protected storage, and the service was
   not marked direct-boot aware), so the lock screen had no speech. Now they are, as
   Echo already was; old settings are moved once.
6. If the engine could not load, the settings screen and Android's voice check
   crashed. Now the screen says so and Android is told the voice cannot be used.
7. On Android 15 the settings screen went under the status bar (edge to edge). Now it
   opts out.
8. There was no log. Now there is a debug log on the phone (never the spoken words),
   with a report of the phone and a silent self-test at start; see the Android README.

What could still silence a screen reader and is not in the engine: the accessibility
volume of Android (TalkBack speaks on it) turned down, the phone stopping the app to
save battery, or the screen reader keeping an engine that failed instead of changing
to another. The debug log's report now shows the accessibility volume, the default
engine and the screen reader, and the last reasons the app ended.
