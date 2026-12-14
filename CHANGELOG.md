# Changelog: what is new, and how to test it

This file lists everything new in each build of Echo GPPC for Android and of TTS Tester, newest first, so that testers know what changed and what to try. The builds are on the [Releases page](https://github.com/joshknnd1982/echogppc-android/releases).

## Before you start

- **You need** an Android phone or tablet with Android 5.0 or later. [TESTING.md](TESTING.md) says how to install the two APK files and how to make Echo the phone's voice.
- **Try it in TTS Tester first**, before you make Echo the voice of the whole phone. In TTS Tester your screen reader keeps the voice it has, so you cannot lose speech.
- **Report a problem** as an [issue on GitHub](https://github.com/joshknnd1982/echogppc-android/issues). Say: the phone's make and model, its Android version, the screen reader and its version, what you did, what you heard, and what you expected. For speed, add the sentence TTS Tester says after speaking ("Finished. The engine made its first sound ...").
- **Your settings** are kept inside each app on the phone. Installing a newer build over an old one keeps them. Uninstalling an app removes them with the app.
- Where a test says "Tell us", that is a question the maker wants answered. He has no Android phone, so every answer helps.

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
