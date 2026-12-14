# Stand-ins for Android

Just enough of Android's classes to run `TtsService` in a desktop Java, with the real
emulator behind it. Only what the service uses is here. The real signatures are checked
another way: `android/build_apk.sh` compiles the whole app against Android's own classes.

`SynthesisCallback` is an interface in Android too; the test supplies one that follows
the rules of Android's own (`PlaybackSynthesisCallback`): `start` once, blocks no
larger than `getMaxBufferSize`, an error from every call after a stop.
