# Test steps for people with an Android phone

Thank you for trying this. The maker of these apps is blind and has no Android phone,
so nobody has run them on a real device yet. Whatever you find, good or bad, is new
and useful. It takes about fifteen minutes.

You need a phone or tablet with Android 5.0 or later. The steps are written for
TalkBack; they work the same with another screen reader or with none.

## 1. Install the two apps

1. On the phone, open this link in the browser. It downloads Echo GPPC, the newest
   version: <https://github.com/joshknnd1982/echogppc-android/releases/latest/download/echogppc.apk>
2. Then open this one. It downloads TTS Tester, which has its own repository:
   <https://github.com/joshknnd1982/tts-tester-android/releases/latest/download/tts-tester.apk>
   Or open the page of the newest release of each,
   <https://github.com/joshknnd1982/echogppc-android/releases/latest> and
   <https://github.com/joshknnd1982/tts-tester-android/releases/latest>, and under "Assets" download the file whose
   name starts with `echogppc` and the one whose name starts with `tts-tester`.
   Each is there twice, with and without the version number in its name; the two
   are the same file.
3. Open each downloaded file, from the browser's download message or from the Files
   app, in the Downloads folder.
4. The first time, Android says that the browser, or the Files app, is not allowed to
   install apps. Choose Settings in that message, turn on "Allow from this source",
   and go back.
5. Choose Install. If Google Play Protect says it does not know the app, choose
   "More details" and then "Install anyway". The apps are new and are not in the Play
   Store, which is all that message means.

Two new apps are now in the list of apps: Echo GPPC and TTS Tester.

## 2. First try Echo in TTS Tester

Do this before you make Echo the voice of the phone. In TTS Tester your screen
reader keeps its usual voice, so you cannot end up with a silent phone.

1. Open TTS Tester.
2. Find "Speech engine" and choose "Echo GPPC" from the list.
3. Find the Play button and press it. You should hear the Echo read the text in the
   edit box.
4. When it ends, the status line says something like "Finished. The engine made its first sound
   35 milliseconds after Play was pressed. It made 5.2 seconds of sound at 22050
   hertz." Please note the number of milliseconds.
5. Choose the engine you normally use, press Play, and note its number too.
6. Go back to Echo GPPC. Press Play, and press Stop while it talks. It should stop
   at once.
7. Try the Voice list, and Speech rate at 200 and 400 percent.

If Echo stays silent here, stop, and report that. Do not go on to step 3.

## 3. Make Echo the voice of the phone

1. Open Settings, then Accessibility, then "Text-to-speech output". On Samsung phones
   it is Settings, General management, "Text-to-speech". The Echo GPPC app also has an
   item "Android's text-to-speech settings" that opens this place.
2. Choose "Preferred engine", then "Echo GPPC".
3. Android warns that a speech engine may collect all the text it speaks. Every
   engine gets this warning. Echo GPPC has no permission to use the internet, so it
   has no way to send anything anywhere. Choose OK.
4. TalkBack now speaks with the Echo. If it does not change, turn TalkBack off and on
   again, or look in TalkBack's own settings under "Text-to-speech settings".

To go back: the same place, choose your old engine again.

If the phone goes silent and you cannot get back: restart the phone. If that does not
help, ask someone to uninstall Echo GPPC (Settings, Apps, Echo GPPC, Uninstall).
Android then returns to its own voice.

## 4. Use it for a few minutes

- Swipe through a long list quickly. Does each item cut off the one before?
- Drag one finger around the home screen.
- Type a message on the keyboard. Are the letters spoken without delay?
- Let it read a long text: a web page, an e-mail.
- Change TalkBack's speech rate up and down.
- Restart the phone. Is there speech on the lock screen, and is it the Echo?

## 5. Look at the engine's own settings

Open the Echo GPPC app. Press "Speak a test sentence". Swipe through the settings;
each one says what it does. Try Monotone, and Punctuation set to All. "Reset the
settings" puts everything back.

## 6. What to report

Write an issue at <https://github.com/joshknnd1982/echogppc-android/issues> (for TTS
Tester itself: <https://github.com/joshknnd1982/tts-tester-android/issues>), or tell Josh directly. Please include:

1. The phone's make and model, and the Android version (Settings, About phone).
2. The screen reader and its version.
3. Did both apps install? If not, the exact message.
4. Did Echo speak in TTS Tester? As the voice of the phone?
5. The milliseconds TTS Tester reported for Echo GPPC, and for your usual engine.
6. Does Echo feel quicker than your usual voice, the same, or slower? Does it stop
   at once?
7. Any clicks, crackling, gaps, or words cut off at the start or the end?
8. In TTS Tester: was every control read with a name? Was anything confusing?
9. After a restart: speech on the lock screen?
10. Anything else you noticed.
11. The debug log: open Echo GPPC, go to "Debug log" at the end, choose "Send the
    debug log", and send it with your report. It holds no words that were spoken.
    Send it every time speech stopped or something sounded wrong.

## To remove the apps

Settings, Apps, then Echo GPPC or TTS Tester, then Uninstall. Each app goes away
completely, with its settings. If Echo was the phone's voice, Android goes back to
its own.
