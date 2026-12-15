# Changelog: what is new, and how to test it

This file lists everything new in each build of Echo GPPC for Android and of TTS Tester, newest first, so that testers know what changed and what to try. The builds are on the [Releases page](https://github.com/joshknnd1982/echogppc-android/releases).

## Before you start

- **You need** an Android phone or tablet with Android 5.0 or later. [TESTING.md](TESTING.md) says how to install the two APK files and how to make Echo the phone's voice.
- **Try it in [TTS Tester](https://github.com/joshknnd1982/tts-tester-android) first**, before you make Echo the voice of the whole phone. In TTS Tester your screen reader keeps the voice it has, so you cannot lose speech.
- **Report a problem** as an [issue on GitHub](https://github.com/joshknnd1982/echogppc-android/issues). Say: the phone's make and model, its Android version, the screen reader and its version, what you did, what you heard, and what you expected. For speed, add the sentence TTS Tester says after speaking ("Finished. The engine made its first sound ...").
- **Your settings** are kept inside each app on the phone. Installing a newer build over an old one keeps them. Uninstalling an app removes them with the app.
- Where a test says "Tell us", that is a question the maker wants answered. He has no Android phone, so every answer helps.

## 1.0.2 (2026-12-15, release)

A second audit checked every Android bug fixed so far (the list is in `ANDROID_FIXED_BUGS.md`) in all four voices of this family: Echo GPPC, Infovox 230 Reborn, Keynote Gold and SBTalker. Two gaps were left in Echo GPPC, and both are fixed here; the first is fixed in the other three voices too. Echo GPPC 1.0.2 also has a higher build number (version code 4), so Android installs it as an update. TTS Tester now has its own repository, and this release holds only Echo GPPC.

What was run on the PC, all of `sh build_all.sh`: the changed emulator against the untouched one, the service's real code with the emulator in a desktop Java (155 checks, 0 failed), the code inside the APK on emulated ARM v8 and ARM v7 processors (all 184 test lines the same as on the PC, to the sample, in all four test programs), and the checks of the finished APK file (the same key as 1.0.1, Android 5.0 and later, both ARM kinds, 16 KB pages, no permissions, version 1.0.2 and version code 4). The emulator's native code is byte for byte that of 1.0.1: only the Java code changed. Every Android call newer than Android 5.0 is still behind a check of the Android version. Nothing ran on a phone or in an Android emulator.

### A hung emulator can no longer keep the phone silent
Since 1.0.1 a watchdog stops a request that has given no sound for 10 seconds. But it could only ask the emulator to stop. Had the emulator been caught in a loop that never looks at its stop flag (or stuck while it starts), the request would never have ended, and every later request would have waited behind it: the screen reader would have stayed silent until the phone restarted. Now, if the emulator still has the request 5 seconds after the stop, the request ends with an error, so the screen reader knows and can go on; the debug log gets a line that starts with WATCHDOG; and the app ends itself. Android starts it again for the next request, so speech comes back by itself after about 15 seconds. No such hang is known; this is a safety net.

**How to test:** nothing to do on purpose. If speech ever stops and comes back after about 15 seconds, send the debug log and look in it for "WATCHDOG: the emulator still has the request".

### If Echo cannot run on a phone, Android is told so
Echo's emulator is native code for the phone's processor. If a phone could not load it, Echo 1.0.1 still told Android that its voices were installed and ready, and only each request then failed. Now Echo tells Android that it has no usable voice, so Android and the screen reader can keep or choose another voice; every request ends with an error; Echo GPPC's screen says "The engine did not load on this phone", with the debug log below it; and the log says why. Infovox 230 Reborn, Keynote Gold and SBTalker already did this.

**How to test:** open Echo GPPC: on a phone where it works, the screen shows the settings as before, and "Speak a test sentence" speaks. **Tell us** if the screen ever says "The engine did not load on this phone", and send the debug log.

### A higher build number, so Android installs it as an update
Echo GPPC 1.0.2 has version code 4 (1.0.1 had 3). Android installs it over 1.0.1 as an update and keeps your settings.

**How to test:** download `echogppc-1.0.2.apk` and open it with 1.0.1 installed. Android offers to update the app, not to install a new one, and says nothing about a different signature. Afterwards your settings are the same, and Settings, Apps, Echo GPPC shows version 1.0.2.

### TTS Tester has its own repository
TTS Tester moved from this repository to [tts-tester-android](https://github.com/joshknnd1982/tts-tester-android), with its
source, the history of its files, its releases and its test steps. The app did not
change: the release there holds the same `tts-tester-1.0.0.apk`, byte for byte. Its
link is now <https://github.com/joshknnd1982/tts-tester-android/releases/latest/download/tts-tester.apk>. The
releases of Echo GPPC up to 1.0.1 still hold the tester too; 1.0.2 and later do not. The
README, TESTING.md and `build_all.sh` changed with it: `build_all.sh` now builds and
checks the Echo GPPC APK only.

**How to test:** on the phone, open the README on GitHub and choose "Download TTS
Tester". The browser downloads `tts-tester.apk` from tts-tester-android. Open it:
with TTS Tester 1.0.0 already installed, Android says it is installed already, with
no message about a different signature. On a PC, `sh build_all.sh quick` ends with
"build_all: everything passed" and names one APK file.

## 1.0.1 (2026-12-14, release)

A friend installed the speech engines of this family on an Android 13 phone and lost all speech with his screen reader. Nothing here can show what happened on that phone: there is no phone to try it on, and 1.0.0 kept no log. At the default settings Echo is loud (checked on a PC), so the volume alone does not explain it. But the audit found faults that could leave a screen reader silent or too quiet to hear, and they are fixed here. Echo GPPC 1.0.1 also keeps a debug log on the phone, so the next report can show what the engine did. TTS Tester did not change: this release holds the same `tts-tester-1.0.0.apk` as 1.0.0.

What was run on the PC, all of `sh build_all.sh`: the changed emulator against the untouched one, the service's real code with the emulator in a desktop Java (141 checks, 0 failed), the code inside the APK on emulated ARM v8 and ARM v7 processors (184 lines each, from the sources and from the APK, the same as on the PC to the sample), and the checks of the finished APK files (the same key as 1.0.0, Android 5.0 and later, both ARM kinds, 16 KB pages, no permissions, version 1.0.1 and version code 3). Nothing ran on a phone or in an Android emulator.

### The volume can no longer be set so low that a screen reader cannot be heard
In 1.0.0 "Textalker volume" went down to 0 and "Loudness, percent" down to 10. At Textalker volume 0 Echo was about 24 dB quieter than normal, and Loudness 10 took away 20 dB more: on a phone's speaker that is next to silence. Now Textalker volume goes from 10 to 15 (12 is the Echo's own, as before) and Loudness from 50 to 300 (100 as before). A lower value saved by 1.0.0 is spoken at the new lowest. To make speech quieter, use the phone's own volume keys. Echo also gets its volume when the emulator starts, before the first sound.

**How to test:** open Echo GPPC, find "Textalker volume" and open it: the lowest choice is 10. Find "Loudness, percent": the lowest is 50. Choose both lowest, then "Speak a test sentence": quieter, but clear. Then "Reset the settings".

**Tell us:** if Echo is too loud or too quiet on your phone at the defaults.

### The screen reader is always told when speech fails
Every request now ends with sound or with an error that the asking app is told about, so that a screen reader can change to another voice. In 1.0.0 a fault in the app's own code during speech ended the app. Such a fault is now written to the debug log instead, and the request ends with an error.

**How to test:** nothing to do on purpose. Use the phone with TalkBack for some minutes. If the voice ever stops, send the debug log (see below): an ERROR line says why.

### A stuck emulator is stopped after 10 seconds
If the emulator works for 10 seconds on one request without giving any sound, it is stopped and the screen reader is told, so that the phone is not left silent. This should never happen; if it does, the debug log has a line that starts with WATCHDOG.

**How to test:** nothing to do on purpose. If speech ever stops, look for WATCHDOG in the debug log.

### A debug log, to find faults on a phone
Echo GPPC now keeps a log of what the engine does. It is on from the start. It holds: the phone's make, model and Android version, its processor, the volume of each sound (accessibility, media, ring and the others), which engine is the phone's voice and which screen reader is on, Echo's settings, why the app ended the last times (Android 11 and later), how loud a test word came out when Echo started, and one line for each thing spoken: how many characters, which app asked, language, voice, rate, pitch, how long until the first sound, how long the sound was, and how it ended. It never holds the words that were spoken. It takes at most about 512 KB (two files of 256 KB) and never leaves the phone by itself. The same lines also go to Android's own log under the tag SpeechEngine.

At the end of Echo GPPC's screen, under "Debug log": "Keep a debug log" turns it on and off; "Send the debug log" shares it, with a report of the phone, to an e-mail or chat app you choose; "Save the debug log to a file" writes it to a text file you choose; "Clear the debug log" empties it.

**How to test:** open Echo GPPC and go to "Debug log" at the end. "Keep a debug log" is checked. Make Echo the phone's voice and use TalkBack for a minute. Back in Echo GPPC, choose "Send the debug log" and send it to yourself by e-mail. It starts with a report of the phone and has a line that starts with "speak #" for each thing said; none of the words that were spoken are in it. Then try "Save the debug log to a file" and "Clear the debug log".

**Tell us:** send the log with every report. It shows what the engine did.

### A silent self-test when Echo starts
When Echo starts, it speaks the word "Ready." into nothing (you do not hear it) and writes into the debug log how long the sound was and how loud. So the log shows whether Echo makes sound at all on that phone.

**How to test:** send the debug log. Near its start is a line "self-test with" that ends with "peak ... dB below full scale" and not with "SILENT".

### Version 1.0.1
Echo GPPC is now version 1.0.1 (Android's version code 3), signed with the same key as 1.0.0, so Android installs it over 1.0.0 as an update and the settings stay.

**How to test:** with 1.0.0 installed, install `echogppc-1.0.1.apk` over it. Android offers an update, with no message about a different signature. Settings, Apps, Echo GPPC: the version is 1.0.1.

## 1.0.0 (2026-12-14, release)

The first full release. The two apps are the same as in test build 0.1.0; only the version number changed. The maker made it a full release so that people can find and download it easily. Nobody has run it on a real phone yet, so what you hear and how fast your phone answers is still what we want to know: please report it as "Before you start" says. For this build every test a PC can run was run again and passed: the changed emulator against the untouched one, the service code in a desktop Java, the code inside the APK on emulated ARM v8 and ARM v7 processors, and the checks of the finished APK files.

### Version 1.0.0 of both apps
Both apps now carry version 1.0.0 (Android's version code 2). They are signed with the same key as 0.1.0, so Android installs them over 0.1.0 as an update, and the settings stay.

**How to test:** with 0.1.0 installed, install `echogppc-1.0.0.apk` and `tts-tester-1.0.0.apk` over it. Android should offer an update, with no message about a different signature. Open Settings, Apps, Echo GPPC: the version is 1.0.0; the same for TTS Tester. The Echo GPPC settings and the text and choices in TTS Tester are as you left them.

**Tell us:** if Android refuses the update, or your settings are gone after it.

### A download link that always gives the newest version
Every release now also holds `echogppc.apk` and `tts-tester.apk`: the same files as the ones with the version number in the name. The README, TESTING.md and the release notes link to them through GitHub's "latest release", so the same link always downloads the newest version.

**How to test:** on the phone, open the README on GitHub and choose "Download Echo GPPC, the speech engine". The browser downloads `echogppc.apk`. Open it: it installs just like `echogppc-1.0.0.apk`. Do the same with "Download TTS Tester".

## 0.1.0 (2026-12-14, test build)

The first build. Nobody has run it on a real phone yet. It was tested on a PC only: the speech code gives the same samples as the original Echo emulator, also when run on emulated ARM v7 and ARM v8 processors, and the app's service code passes its tests in a desktop Java. How it sounds from a phone, and how fast a phone answers, is what this build is for finding out.

### Echo GPPC: the Echo as a voice for Android
A speech engine for Android: the Echo speech synthesizer of the Apple II. An emulated 6502 processor runs the real Textalker program, and an emulated TMS5220 speech chip makes the sound, as in Echo GPPC for Windows. It can be made the voice of the whole phone, so TalkBack and every app that speaks use it. English only; text in another language is still spoken, with English rules. The app asks for no permission and cannot reach the internet.

**How to test:** install `echogppc-0.1.0.apk`. Open Settings, Accessibility, Text-to-speech output (on Samsung phones: Settings, General management, Text-to-speech). Choose "Echo GPPC" as preferred engine. Android warns that an engine can see all spoken text; that is true of every engine, and this one has no way to send anything anywhere. Press "Play" or "Listen to an example": you hear "This is the Echo speech synthesizer, as it sounded on the Apple 2 computer." Then use the phone with TalkBack for a while.

**Tell us:** does it speak at all? Is the voice clear, or are there clicks, gaps or crackling? Does anything stay silent that your usual voice reads? Phone model and Android version, please.

### It answers at once and stops at once
The engine hands sound to Android while the speech chip is making it, 20 milliseconds at a time, and it notices a stop in the middle of a word. On the maker's PC the first sound is ready about one millisecond after a request and a stop takes a thousandth of a millisecond; a phone will be slower, and how much slower is not known yet.

**How to test:** with Echo as TalkBack's voice, swipe quickly through a list, type on the keyboard, and drag a finger over the screen. Each new item should cut off the one before with no delay and no leftover sound. In TTS Tester, choose Echo GPPC, press Play, and listen to the sentence it says at the end: "Finished. The engine made its first sound ... milliseconds after Play was pressed."

**Tell us:** the number of milliseconds TTS Tester reports for Echo GPPC, and for the voice you normally use, on the same phone. Does Echo feel as quick as your usual voice, quicker, or slower?

### Three voices
"Echo" follows the engine's "Textalker version" setting. "Echo, Textalker 3.1.3" and "Echo, Textalker 1.3" are always that version, whatever the setting says. The two versions say some words differently.

**How to test:** in TTS Tester choose Echo GPPC, then open the Voice list: it has "The engine's own choice" and three Echo voices. Speak the same text with the Textalker 3.1.3 voice and the Textalker 1.3 voice.

**Tell us:** do all three voices appear, and can you hear a difference between the two versions?

### Android's speech rate and pitch
Android's speech rate changes the Echo's speed without changing its pitch, from a quarter of normal speed to four times normal. Android's pitch moves the voice up and down over the Echo's 63 pitch steps.

**How to test:** in TTS Tester choose Echo GPPC. Set Speech rate to 50 percent, 200 percent and 400 percent and press Play each time. Then set the rate back to 100 and try Pitch at 50 and 200 percent. Also change TalkBack's own speech rate while Echo is the phone's voice.

**Tell us:** is the fastest rate fast enough for you, and is the speech still understandable there?

### The engine's own settings
Opening the Echo GPPC app shows its settings: Textalker version; Speed; Pitch; Monotone; Textalker volume; Loudness; Punctuation (none, some, all); Spell every word; Compressed speech; Pause between words; Repeated characters; Chip clock; Chip frame rate; Sample rate. Each setting says what it does. "Speak a test sentence" speaks with the settings as they are, and "Reset the settings" puts everything back. Punctuation and spelling work here; in the Windows version those two do nothing.

**How to test:** open Echo GPPC from the list of apps. Press "Speak a test sentence". Turn on Monotone and press it again: the voice keeps one pitch. Set Punctuation to All and listen to a sentence with commas in TTS Tester: the commas are named. Type 900 into Pitch: the app says "Pitch: type a number from 1 to 63." and keeps the old value. Press "Reset the settings": it says "The settings are reset."

**Tell us:** does TalkBack read every setting with its name and its value? Is any setting unclear?

### TTS Tester: try any voice on the phone
A separate app that tests every speech engine installed on the phone, not only Echo. It has an edit box "Text to speak", lists for Speech engine, Voice, Speech rate (25 to 600 percent), Pitch (25 to 400 percent) and Volume (10 to 100 percent), the buttons Play, Stop and "Android's text-to-speech settings", a status line, and a short description of the chosen engine. After speaking, the status says how long the engine took to make its first sound and how many seconds of sound it made. The status is announced by the screen reader on its own, but only when something has ended, so it does not talk over the voice being tested. The app keeps your text and choices for next time.

**How to test:** install `tts-tester-0.1.0.apk` and open TTS Tester with TalkBack on. Swipe through the whole screen: every control should be read with its label, for example "Speech engine, drop-down list, Echo GPPC". Type some text, choose an engine, press Play, then Play again and Stop in the middle. Try every engine on the phone. Turn the phone sideways: nothing should be lost.

**Tell us:** is any control read without a name, or in an order that makes no sense? Does the status line get read on its own after the speech ends? Did any engine fail in the tester that works elsewhere?

### Smaller points
- Echo GPPC can speak before the phone is unlocked after a restart, so TalkBack has a voice on the lock screen. **Tell us** if TalkBack is silent or uses another voice on the first lock screen after a restart.
- The engine tells Android where each word begins, for apps that highlight or track the word being spoken (Android 8 and later).
- A long line of text is cut into pieces only between words, so a number such as 3.14 is never split.
- Line breaks in the text end a phrase, as they should; the original emulator dropped them and ran the two lines together.
- Text cannot change the voice: the control characters that are commands to the Echo are removed from what apps send.

**How to test:** restart the phone with Echo as TalkBack's voice and listen on the lock screen. In TTS Tester, speak a text that is several lines long and has prices and times in it, such as "It costs 3.14 dollars at 10:30", inside a long sentence.
