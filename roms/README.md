# The Textalker program files

These four files are Textalker, the program of the Echo speech cards by Street
Electronics. The emulator runs them; without them it has nothing to say.

| File | What it is |
| --- | --- |
| `textalker.ram.bin`, `textalker.obj.bin` | Textalker 3.1.3: the loader and the program |
| `textalker_v13.ram.bin`, `textalker_v13.obj.bin` | Textalker 1.3: the loader and the program |

They are byte for byte the files in the `bin` folder of the Windows version,
<https://github.com/joshknnd1982/echogppc-sapi5>. `android/build_apk.sh` copies them
into the engine app, and `test/apk_check.sh` checks that the copies in the APK are
the same.

They are proprietary and not licensed. Read section 3 of [NOTICE.md](../NOTICE.md)
before you pass them on.

SHA-256, to check that a file is whole:

    9bf638e0b2cdabc12cb681d8e4fb15e03fdf85aae494b1d47cd959415ce96579  textalker.obj.bin
    080106d5584138d86357f308e63aa5016adcdfcbf7130d629bb3f50078e8911b  textalker.ram.bin
    b787adef5008dc6a971239bcfcf85fccf4f730da7e59232d3ef5929c7bcbe65a  textalker_v13.obj.bin
    4f0e39718a91105e1acf48054774c47145bc124bac34cc6ae7d3149d5db07e91  textalker_v13.ram.bin
