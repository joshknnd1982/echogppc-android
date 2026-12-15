# Notices

The code written for this project is under the MIT License (see [LICENSE](LICENSE)),
Copyright (c) 2026 Josh Kennedy. That is the Android apps (`android/`; TTS Tester, which was in `tester/` until 2026-12-15, is now in its own
repository, tts-tester-android),
the build and test scripts (`tools/`, `test/`), and the documents.

The material below is not covered by that license. It stays under its own terms. Read
this before you pass on anything from this repository or the APK files.

## 1. The emulator, EchoTalk: BSD 3-Clause

`engine/src/` is EchoTalk by Jayson Smith, <https://github.com/jaybird110127/echotalk>,
commit `25ba18f850d9367f6690245b756234fe030c4ace`. Its license is in
[engine/LICENSE](engine/LICENSE): Copyright (c) 2026, Jayson Smith.

Two files are changed for Android: `engine/src/echotalk.c` and `engine/src/echotalk.h`.
Every change is marked with the words "Android port" in the source. The unchanged
originals of those two files are in `engine/upstream/`, and `test/pc_compare.sh` shows
that the changed emulator makes the same samples as the original. The changes are
under the same BSD 3-Clause license.

## 2. Code inside the emulator

[engine/THIRD_PARTY_LICENSES.md](engine/THIRD_PARTY_LICENSES.md) is EchoTalk's own
file of notices, unchanged. It covers:

- `engine/third_party/tms5220_core/`: the TMS5220 speech chip, taken from MAME. BSD
  3-Clause. Copyright Frank Palazzolo, Aaron Giles, Jonathan Gevaryahu, Raphael Nabet,
  Couriersud, Michael Zapf.
- `engine/third_party/fake6502/fake6502.c`: the 6502 processor emulator by Mike
  Chambers. Public domain; its author asks to be named.

The engine app's library, `libechogppc.so`, is built from this code. So these notices
go with the APK: they are in this repository, which every release links to.

## 3. The Textalker program files: PROPRIETARY, NOT LICENSED

    roms/textalker.ram.bin
    roms/textalker.obj.bin
    roms/textalker_v13.ram.bin
    roms/textalker_v13.obj.bin

These are Textalker, the program that ran the Echo speech cards, published by Street
Electronics Corporation. The version 3.1.3 release also carries a 1986 copyright of
the American Printing House for the Blind. The same four files are inside the engine
app's APK, in its `assets` folder. They are run by the emulator, not rewritten.

They are NOT covered by the MIT License, by the BSD license, or by any other license.
No permission to pass them on has been given by their owners, and none is claimed or
implied here. The EchoTalk project itself does not ship these files and asks users to
supply their own. They are included here, as in the Windows version of this engine
(<https://github.com/joshknnd1982/echogppc-sapi5>), for people who already own
Textalker; that they are here gives nobody a right to copy or pass them on.

If you own rights in these files and want them removed, please open an issue.
