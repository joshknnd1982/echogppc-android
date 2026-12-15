import android.content.res.AssetManager;
import android.os.Build;
import android.preference.PreferenceManager;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.SynthesisRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import io.github.joshknnd1982.echogppc.DebugLog;
import io.github.joshknnd1982.echogppc.Engine;
import io.github.joshknnd1982.echogppc.TtsService;
import io.github.joshknnd1982.echogppc.Watchdog;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests of the Android code without a phone: the app's real Java classes, the real
 * native layer and the real emulator, in a desktop Java, with stand-ins for
 * Android's own classes (fakeandroid/). Run it with android/test/run_desktop.sh.
 *
 *   DesktopTest <folder with the textalker*.bin files> <test/known_answers.txt>
 *
 * The known answers are what the untouched emulator makes on a PC
 * (test/pc_compare.sh). Where a request through the service must give the same
 * speech, the test asks for the same samples, not for something like them.
 */
public class DesktopTest {
	static int checks, failures;
	static final Map<String, Object> stored = PreferenceManager.stored;
	static final Map<String, String> known = new HashMap<String, String>();
	static Service app;
	/** Where the debug log of the test is written. */
	static File logDir;
	static final String PHRASE = "Settings, button. Double tap to activate.";
	static final String LONG = "The Echo II was a speech synthesizer card for the Apple II computer. It was made by Street "
		+ "Electronics in the early nineteen eighties, and for many blind people it was the first "
		+ "talking computer they ever used. This sentence has numbers: 1, 22, 333, 4.5 and 1,000. "
		+ "Is this a question? Yes! It costs $19.95; call 555-1234 now.";

	static void check(boolean ok, String what) {
		checks++;
		if (!ok) {
			failures++;
			System.out.println("FAIL: " + what);
		}
	}

	/** The checksum of test/engine_check.c, over 16-bit samples with the low byte first. */
	static String sum(byte[] audio) {
		long h = 1469598103934665603L;
		for (byte b : audio)
			h = (h ^ (b & 0xff)) * 1099511628211L;
		return audio.length / 2 + " " + String.format("%016x", h);
	}

	static int peak(byte[] audio) {
		int most = 0;
		for (int i = 0; i + 1 < audio.length; i += 2)
			most = Math.max(most, Math.abs((short) ((audio[i] & 0xff) | (audio[i + 1] << 8))));
		return most;
	}

	/** The service, with access to what the test needs. */
	static class Service extends TtsService {
		int available(String l, String c, String v) {
			return onIsLanguageAvailable(l, c, v);
		}

		int load(String l, String c, String v) {
			return onLoadLanguage(l, c, v);
		}

		String[] language() {
			return onGetLanguage();
		}

		void stopNow() {
			onStop();
		}

		void synthesize(SynthesisRequest request, SynthesisCallback callback) {
			onSynthesizeText(request, callback);
		}
	}

	/** A callback that follows the rules of Android's own. */
	static class Callback implements SynthesisCallback {
		final ByteArrayOutputStream audio = new ByteArrayOutputStream();
		final List<int[]> ranges = new ArrayList<int[]>(); // frame, start, end
		final long begun = System.nanoTime();
		long first, ended;
		int sampleRate, format, channels, starts, dones, errors, errorCode, biggest, afterStop;
		/** Stop, as Android does it, once this many bytes have come (-1: never). */
		int stopAt = -1;
		/** Only raise the service's stop flag at stopAt, and keep taking audio: the flag alone must end the request. */
		boolean flagOnly;
		/** Milliseconds each block takes to be accepted, as when Android's buffer is full. */
		int slow;
		volatile boolean stopped;
		boolean rulesBroken;

		@Override
		public int getMaxBufferSize() {
			return 8192;
		}

		@Override
		public int start(int sampleRateInHz, int audioFormat, int channelCount) {
			starts++;
			sampleRate = sampleRateInHz;
			format = audioFormat;
			channels = channelCount;
			return stopped ? TextToSpeech.ERROR : TextToSpeech.SUCCESS;
		}

		@Override
		public int audioAvailable(byte[] buffer, int offset, int length) {
			if (starts != 1 || dones != 0 || length > getMaxBufferSize() || length <= 0 || (length & 1) != 0)
				rulesBroken = true;
			if (stopped) {
				afterStop++;
				return TextToSpeech.ERROR;
			}
			if (first == 0)
				first = System.nanoTime();
			biggest = Math.max(biggest, length);
			audio.write(buffer, offset, length);
			if (slow > 0)
				try {
					Thread.sleep(slow);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			if (stopAt >= 0 && audio.size() >= stopAt) {
				if (flagOnly) {
					app.stopNow();
					return TextToSpeech.SUCCESS;
				}
				stopped = true;
				app.stopNow();
				return TextToSpeech.ERROR;
			}
			return TextToSpeech.SUCCESS;
		}

		@Override
		public int done() {
			dones++;
			ended = System.nanoTime();
			return TextToSpeech.SUCCESS;
		}

		@Override
		public void error() {
			errors++;
		}

		@Override
		public void error(int errorCode) {
			errors++;
			this.errorCode = errorCode;
		}

		@Override
		public boolean hasStarted() {
			return starts > 0;
		}

		@Override
		public boolean hasFinished() {
			return dones > 0;
		}

		@Override
		public void rangeStart(int markerInFrames, int start, int end) {
			ranges.add(new int[] {markerInFrames, start, end});
		}

		byte[] bytes() {
			return audio.toByteArray();
		}

		int frames() {
			return audio.size() / 2;
		}
	}

	static SynthesisRequest request(String text, String voice, int rate, int pitch) {
		SynthesisRequest r = new SynthesisRequest();
		r.text = text;
		r.voiceName = voice == null ? "" : voice;
		r.language = "eng";
		r.country = "USA";
		r.speechRate = rate;
		r.pitch = pitch;
		return r;
	}

	static Callback speak(String text, String voice, int rate, int pitch) {
		Callback c = new Callback();
		app.synthesize(request(text, voice, rate, pitch), c);
		return c;
	}

	static Callback speak(String text) {
		return speak(text, null, 100, 100);
	}

	static boolean clean(Callback c) {
		return c.starts == 1 && c.dones == 1 && c.errors == 0 && !c.rulesBroken && c.format == 2 && c.channels == 1;
	}

	static String answer(String voice, String setup, String text) {
		String a = known.get(voice + " " + setup + "/" + text);
		return a == null ? "no such answer" : a;
	}

	/** Boot the emulator anew, as on a phone where the service has just started. */
	static void fresh() {
		app.onLoadVoice("en-US-echo-textalker1");
		speak("a", "en-US-echo-textalker1", 100, 100);
		app.onLoadVoice("en-US-echo");
	}

	// ---- the tests --------------------------------------------------------------------------

	static void voices() {
		List<Voice> v = app.onGetVoices();
		check(v.size() == 3, "three voices");
		check(v.get(0).getName().equals("en-US-echo") && v.get(1).getName().equals("en-US-echo-textalker3")
			&& v.get(2).getName().equals("en-US-echo-textalker1"), "voice names");
		check(app.available("eng", "USA", "") == 1 && app.available("en", "US", "") == 1, "English of the United States is there");
		check(app.available("eng", "GBR", "") == 0, "British English: the language is there");
		check(app.available("eng", "USA", "textalker1") == 2, "the variant is there");
		check(app.available("deu", "DEU", "") == -2 && app.available("", "", "") == -2, "German is not there");
		check(app.load("eng", "USA", "textalker1") == 2 && app.language()[2].equals("textalker1"), "loading a variant");
		check(app.load("eng", "", "") == 0 && app.language()[0].equals("eng") && app.language()[2].isEmpty(), "loading English");
		check(app.load("fra", "FRA", "") == -2 && app.language()[0].equals("eng"), "loading French fails and changes nothing");
		check("en-US-echo".equals(app.onGetDefaultVoiceNameFor("eng", "USA", "")), "default voice of English");
		check("en-US-echo-textalker1".equals(app.onGetDefaultVoiceNameFor("eng", "GBR", "textalker1")), "default voice of a variant");
		check(app.onGetDefaultVoiceNameFor("jpn", "JPN", "") == null, "no default voice for Japanese");
		check(app.onIsValidVoiceName("en-US-echo-textalker3") == TextToSpeech.SUCCESS
			&& app.onIsValidVoiceName("nobody") == TextToSpeech.ERROR, "valid voice names");
		check(app.onLoadVoice("en-US-echo-textalker1") == TextToSpeech.SUCCESS && app.onLoadVoice("nobody") == TextToSpeech.ERROR,
			"loading a voice by name");
		app.onLoadVoice("en-US-echo");
	}

	/** Through the whole of the app, a request must give the samples of the untouched emulator on a PC. */
	static void sameSamples() {
		// on a machine just booted, in the order of test/engine_check.c
		fresh();
		Callback c = speak("Hello.");
		check(clean(c) && c.sampleRate == 22050, "a request ends cleanly at 22050 hertz");
		check(sum(c.bytes()).equals(answer("v313", "default22k", "hello")),
			"Hello: the samples of upstream EchoTalk, Textalker 3.1.3 (" + sum(c.bytes()) + ")");
		check(c.biggest <= 882 && c.biggest > 0, "blocks of 20 milliseconds (" + c.biggest + " bytes)");
		check(android.os.Process.priority == android.os.Process.THREAD_PRIORITY_AUDIO, "the speaking thread has an audio thread's priority");
		c = speak(PHRASE);
		check(clean(c) && sum(c.bytes()).equals(answer("v313", "default22k", "phrase")), "a phrase: the samples of upstream");
		check(answer("v313", "default22k", "phrase").equals(answer("v313", "fresh-default22k", "phrase")), "the two kinds of known answers agree");
		c = speak("a");
		check(clean(c) && sum(c.bytes()).equals(answer("v313", "default22k", "letter")), "one letter: the samples of upstream");
		c = speak(",");
		check(clean(c) && sum(c.bytes()).equals(answer("v313", "default22k", "comma")), "one comma: the samples of upstream");

		c = speak("Hello.", "en-US-echo-textalker1", 100, 100);
		check(clean(c) && sum(c.bytes()).equals(answer("v13", "default22k", "hello")),
			"Hello: the samples of upstream, Textalker 1.3 (" + sum(c.bytes()) + ")");
		c = speak("Hello.", "en-US-echo-textalker3", 100, 100);
		check(clean(c) && sum(c.bytes()).equals(answer("v313", "default22k", "hello")), "back to Textalker 3.1.3: the same samples again");

		// the legacy way to ask: language, country, variant
		SynthesisRequest r = request("Hello.", null, 100, 100);
		r.variant = "textalker1";
		c = new Callback();
		app.synthesize(r, c);
		check(clean(c) && sum(c.bytes()).equals(answer("v13", "default22k", "hello")), "the variant chooses the Textalker version");

		// the setting chooses the version of the voice that names none
		stored.put("version", "1");
		speak("Hello.", "en-US-echo-textalker3", 100, 100);
		c = speak("Hello.");
		check(clean(c) && sum(c.bytes()).equals(answer("v13", "default22k", "hello")), "the setting chooses the Textalker version");
		c = speak("Hello.", "en-US-echo-textalker3", 100, 100);
		check(sum(c.bytes()).equals(answer("v313", "default22k", "hello")), "a voice asked for by name wins over the setting");
		stored.clear();
	}

	/**
	 * Boot anew, store these settings, speak "Hello." and then the phrase: what
	 * test/engine_check.c does for each of its setups from a boot. What the phrase
	 * gives can then be held against the known answer of that setup.
	 */
	static Callback fromBoot(int rate, int pitch, Object... settings) {
		fresh();
		stored.clear();
		for (int i = 0; i + 1 < settings.length; i += 2)
			stored.put((String) settings[i], settings[i + 1]);
		speak("Hello.", null, rate, pitch);
		Callback c = speak(PHRASE, null, rate, pitch);
		stored.clear();
		return c;
	}

	static boolean same(Callback c, String setup) {
		return clean(c) && sum(c.bytes()).equals(answer("v313", "fresh-" + setup, "phrase"));
	}

	static void rateAndPitch() {
		Callback normal = fromBoot(100, 100);
		check(same(normal, "default22k"), "rate 100, pitch 100: the samples of upstream");
		Callback fast = fromBoot(200, 100), slow = fromBoot(50, 100), fastest = fromBoot(400, 100);
		check(same(fast, "fast2"), "rate 200: the samples of upstream at speed 2");
		check(same(slow, "slow"), "rate 50: the samples of upstream at speed 0.5");
		check(same(fastest, "fast4"), "rate 400: the samples of upstream at speed 4");
		check(fast.frames() < normal.frames() * 0.6 && slow.frames() > normal.frames() * 1.7,
			"faster is shorter, slower is longer (" + slow.frames() + ", " + normal.frames() + ", " + fast.frames() + ", " + fastest.frames() + ")");
		check(same(fromBoot(1000, 100), "fast4"), "rate 1000 is held at the emulator's fastest, speed 4");
		check(same(fromBoot(10, 100, "speed", "100"), "fresh-none") || fromBoot(10, 100).frames() > slow.frames(),
			"rate 10 is held at the emulator's slowest");
		check(same(fromBoot(100, 1000), "pitchhigh"), "pitch 1000: the samples of upstream at Textalker's highest pitch, 63");
		Callback high = fromBoot(100, 200), low = fromBoot(100, 50);
		check(clean(high) && clean(low) && !sum(high.bytes()).equals(sum(normal.bytes())) && !sum(low.bytes()).equals(sum(normal.bytes())),
			"pitch changes the sound");
		check(Math.abs(high.frames() - normal.frames()) < normal.frames() / 10 && Math.abs(low.frames() - normal.frames()) < normal.frames() / 10,
			"pitch does not change the speed");

		// in the run of things: a changed pitch costs a few commands to Textalker, some milliseconds, and no more
		speak(PHRASE, null, 100, 150);
		Callback back = speak(PHRASE);
		check(clean(back) && Math.abs(back.frames() - normal.frames()) < 400, "pitch back to normal: the same speech again (" + back.frames() + ")");

		Engine.Prefs none = new Engine.Prefs() {
			@Override
			public String get(String key, String def) {
				return def;
			}
		};
		check(Engine.pitch(100, none) == 24 && Engine.pitch(200, none) == 44 && Engine.pitch(50, none) == 5,
			"pitch numbers: " + Engine.pitch(100, none) + " " + Engine.pitch(200, none) + " " + Engine.pitch(50, none));
		int last = 0;
		boolean rising = true;
		for (int p = 25; p <= 400; p += 5) {
			int n = Engine.pitch(p, none);
			rising &= n >= last && n >= 1 && n <= 63;
			last = n;
		}
		check(rising && Engine.pitch(1000, none) == 63 && Engine.pitch(10, none) == 1, "a higher Android pitch never gives a lower voice");
		check(Engine.speed(100, none) == 1000 && Engine.speed(250, none) == 2500 && Engine.speed(600, none) == 4000
			&& Engine.speed(10, none) == 250, "speeds");
	}

	static void settings() {
		Callback c = fromBoot(100, 100, "samplerate", "8000");
		check(c.sampleRate == 8000 && same(c, "native8k"), "sample rate 8000: the samples of upstream");
		c = fromBoot(100, 100, "samplerate", "11025");
		check(c.sampleRate == 11025 && same(c, "rate11k"), "sample rate 11025: the samples of upstream");
		c = fromBoot(100, 100, "samplerate", "16000");
		check(c.sampleRate == 16000 && same(c, "rate16k"), "sample rate 16000: the samples of upstream");
		c = fromBoot(100, 100, "samplerate", "48000");
		check(c.sampleRate == 48000 && same(c, "rate48k"), "sample rate 48000: the samples of upstream");
		check(c.biggest == 1920, "blocks of 20 milliseconds at 48000 hertz (" + c.biggest + " bytes)");
		c = fromBoot(100, 100, "clock", "150");
		check(c.sampleRate == 22050 && same(c, "clock15"), "clock 150: the samples of upstream");
		c = fromBoot(100, 100, "clock", "75", "samplerate", "16000");
		check(c.sampleRate == 16000 && same(c, "clock075"), "clock 75 at 16000 hertz: the samples of upstream");
		c = fromBoot(100, 100, "clock", "200", "samplerate", "8000");
		check(clean(c) && c.sampleRate == 16000, "clock 200 raises 8000 hertz to 16000 (" + c.sampleRate + ")");
		c = fromBoot(100, 100, "clock", "300", "samplerate", "8000");
		check(clean(c) && c.sampleRate == 32000, "clock 300 raises it to 32000 (" + c.sampleRate + ")");
		c = fromBoot(100, 100, "clock", "400", "samplerate", "22050");
		check(clean(c) && c.sampleRate == 32000, "clock 400 raises 22050 hertz to 32000 (" + c.sampleRate + ")");

		check(same(fromBoot(100, 100, "pitch", "63"), "pitchhigh"), "pitch number 63: the samples of upstream");
		check(same(fromBoot(100, 100, "pitch", "30", "monotone", Boolean.TRUE), "monotone"), "monotone at pitch 30: the samples of upstream");
		Callback four = fromBoot(100, 100, "volume", "4"), ten = fromBoot(100, 100, "volume", "10");
		check(clean(four) && !same(four, "quiet") && sum(four.bytes()).equals(sum(ten.bytes())),
			"a stored Textalker volume of 4 is spoken at 10, the lowest the setting allows");
		check(Engine.VOLUME.min == 10 && Engine.LOUDNESS.min == 50, "Textalker volume cannot go below 10, loudness not below 50");
		check(same(fromBoot(100, 100, "volume", "15"), "loud"), "Textalker volume 15: the samples of upstream");
		check(same(fromBoot(100, 100, "worddelay", "5"), "delay"), "pause between words 5: the samples of upstream");
		check(same(fromBoot(100, 100, "framerate", "2"), "frame2"), "chip frame rate 2: the samples of upstream");
		check(same(fromBoot(100, 100, "compressed", Boolean.TRUE, "speed", "150"), "compressed"),
			"compressed at the engine's speed 150: the samples of upstream");
		check(same(fromBoot(100, 100, "speed", "200"), "fast2"), "the engine's own speed 200: the samples of upstream at speed 2");
		check(same(fromBoot(50, 100, "speed", "200"), "default22k"), "speed 200 and Android's rate 50 give the normal speed, to the sample");
		check(same(fromBoot(100, 100, "repeat", "99", "punctuation", "some", "version", "3"), "default22k"),
			"settings stored at their first values change nothing");

		// loudness is applied to the finished sound: every sample, and nothing else
		byte[] normal = fromBoot(100, 100).bytes(), half = fromBoot(100, 100, "loudness", "50").bytes(),
			triple = fromBoot(100, 100, "loudness", "300").bytes();
		boolean halved = half.length == normal.length, tripled = triple.length == normal.length;
		for (int i = 0; i + 1 < normal.length && halved && tripled; i += 2) {
			int s = (short) ((normal[i] & 0xff) | (normal[i + 1] << 8));
			halved = (short) ((half[i] & 0xff) | (half[i + 1] << 8)) == s * 128 / 256;
			tripled = (short) ((triple[i] & 0xff) | (triple[i + 1] << 8)) == Math.max(-32768, Math.min(32767, s * 768 / 256));
		}
		check(halved, "loudness 50: every sample is half of what it was");
		check(tripled && peak(triple) >= 32767, "loudness 300: every sample three times as large, clipped and not wrapped");

		String marks = "Wait, what? No: stop!";
		Callback some = speak(marks);
		stored.put("punctuation", "all");
		c = speak(marks);
		check(clean(c) && clean(some) && c.frames() > 2 * some.frames(),
			"all punctuation is spoken (" + c.frames() + " samples, " + some.frames() + " with some)");
		stored.clear();
		// the first request after "all" is some 30 milliseconds longer: Textalker ends the mode inside that line
		check(Math.abs(speak(marks).frames() - some.frames()) < 1500 && Math.abs(speak(marks).frames() - some.frames()) < 400,
			"and back to some punctuation");
		stored.put("spell", Boolean.TRUE);
		c = speak(marks);
		check(clean(c) && c.frames() > 1.5 * some.frames(), "spelling makes it longer (" + c.frames() + ")");
		stored.clear();
		check(Math.abs(speak(marks).frames() - some.frames()) < 400, "and back to words");

		stored.put("speed", "nonsense");
		stored.put("pitch", "900");
		stored.put("samplerate", "12345");
		stored.put("monotone", "perhaps");
		c = speak(PHRASE);
		check(clean(c) && c.sampleRate == 22050 && c.frames() > 50000, "nonsense in the stored settings does no harm");
		stored.clear();
		speak(PHRASE);
	}

	static void text() {
		Callback c = speak("");
		check(c.starts == 1 && c.dones == 1 && c.errors == 0 && c.frames() == 0, "no text: done, no sound");
		c = speak("  \n\t  ");
		check(c.starts == 1 && c.dones == 1 && c.errors == 0 && c.frames() == 0, "only blanks: done, no sound");

		List<int[]> words = new ArrayList<int[]>();
		byte[] b = Engine.prepare("Hi there,\nyou.", true, words);
		check(new String(b, StandardCharsets.UTF_8).equals("\u00040IHi \u00041Ithere,\r\u00042Iyou."), "marks before words, line break to return");
		check(words.size() == 3 && words.get(1)[0] == 3 && words.get(1)[1] == 8 && words.get(2)[0] == 10 && words.get(2)[1] == 13,
			"the places of the words");
		b = Engine.prepare("a\u0004 9P \u0005 b\u0016c\r\nd\u0000e", false, null);
		check(new String(b, StandardCharsets.UTF_8).equals("a  9P   b c\rd e"), "command characters and other control characters become blanks");
		check(Engine.prepare(" \r\n ", true, words) == null, "nothing to say");
		words = new ArrayList<int[]>();
		b = Engine.prepare("-- ... !", true, words);
		check(b != null && words.isEmpty(), "signs without a letter get no mark");

		// long lines are cut before the emulator sees them, and never inside a number
		String filler = "one two three four five six seven eight nine ten eleven twelve thirteen and it "; // 79 characters
		String[] risky = {filler + "costs 3.14 dollars today", filler + "has 1,000 parts in it", filler + "is 10:30 in the morning",
			filler + "see example.com/page for more", filler.substring(0, 74) + "pi 3.14159 is a number"};
		String[] whole = {"3.14", "1,000", "10:30", "example.com/page", "3.14159"};
		for (int k = 0; k < risky.length; k++) {
			String cut = new String(Engine.prepare(risky[k], false, null), StandardCharsets.UTF_8);
			boolean fits = true;
			for (String piece : cut.split("\r"))
				fits &= piece.length() <= 80;
			check(cut.contains("\r") && fits && cut.contains(whole[k]) && cut.replace('\r', ' ').equals(risky[k]),
				"a long line is cut at a blank, and " + whole[k] + " stays whole");
		}
		String clauses = "When the line is long, and it has a comma early, the cut comes after the last comma that fits, not later in the middle of words";
		String cut = new String(Engine.prepare(clauses, false, null), StandardCharsets.UTF_8);
		check(cut.split("\r")[0].equals("When the line is long, and it has a comma early,"), "a long line is cut after the last clause that fits");
		String eighty = filler + "x";
		check(eighty.length() == 80 && new String(Engine.prepare(eighty, false, null), StandardCharsets.UTF_8).equals(eighty),
			"a line of 80 characters is left alone");
		cut = new String(Engine.prepare(eighty + "y z", false, null), StandardCharsets.UTF_8);
		check(cut.equals(filler.trim() + "\rxy z"), "a line of 81 characters is cut between its last two words");
		cut = new String(Engine.prepare(filler + " \t  next words", false, null), StandardCharsets.UTF_8);
		check(cut.equals(filler + " \r  next words"), "blanks at the end of a full line do not make it longer than 80");
		java.util.Random random = new java.util.Random(1982);
		boolean sound = true;
		for (int round = 0; round < 2000 && sound; round++) {
			StringBuilder made = new StringBuilder();
			int count = 1 + random.nextInt(60);
			for (int w = 0; w < count; w++) {
				int length = random.nextInt(20) == 0 ? 60 + random.nextInt(60) : 1 + random.nextInt(9);
				for (int k = 0; k < length; k++)
					made.append((char) ('a' + random.nextInt(26)));
				made.append(new String[] {"", "", "", ",", ".", "?", ".\"", ":"}[random.nextInt(8)]);
				made.append(new String[] {" ", " ", " ", "  ", "\n", " \t "}[random.nextInt(6)]);
			}
			String given = made.toString();
			List<int[]> places = new ArrayList<int[]>();
			String plain = new String(Engine.prepare(given, false, null), StandardCharsets.UTF_8);
			String marked = new String(Engine.prepare(given, true, places), StandardCharsets.UTF_8);
			sound &= marked.replaceAll("\u0004[0-9]+I", "").equals(plain) && plain.length() == given.length();
			for (int k = 0; k < plain.length() && sound; k++)
				sound = plain.charAt(k) == given.charAt(k) || (plain.charAt(k) == '\r' || plain.charAt(k) == ' ') && Character.isWhitespace(given.charAt(k));
			for (String piece : plain.split("\r"))
				sound &= piece.length() <= 80 || piece.indexOf(' ') < 0;
		}
		check(sound, "2000 made-up texts: cut only at blanks, the same with and without marks, no piece over 80 characters but a single word that long");

		// a line break ends a line for Textalker: two lines are spoken as two, not run together
		Callback one = speak("first linesecond line"), two = speak("first line\nsecond line");
		check(clean(two) && !sum(one.bytes()).equals(sum(two.bytes())), "a line break is not swallowed");
		check(java.util.Arrays.equals(Engine.prepare("first line\r\nsecond line", true, new ArrayList<int[]>()),
			Engine.prepare("first line\nsecond line", true, new ArrayList<int[]>())), "return and line feed together count once");
		check(Math.abs(two.frames() - one.frames()) > 200 || !sum(one.bytes()).equals(sum(two.bytes())), "two lines are two pieces of speech");

		// a command hidden in the text must not change the voice
		fresh();
		speak(" 63P  2S  F  3R Hello.");
		Callback harmless = speak(PHRASE);
		fresh();
		speak("\u000563P \u00042S \u0005F \u00053R Hello.");
		c = speak(PHRASE);
		check(clean(c) && sum(c.bytes()).equals(sum(harmless.bytes())), "commands inside text are read as text and do not change the voice");

		c = speak("Café “quoted” — 5° €10… 😀 中文");
		check(clean(c) && c.frames() > 20000, "letters with accents, signs and other scripts do not break it");

		// a language the Echo does not have is still spoken
		SynthesisRequest r = request("Guten Tag.", null, 100, 100);
		r.language = "deu";
		r.country = "DEU";
		c = new Callback();
		app.synthesize(r, c);
		check(clean(c) && c.frames() > 5000, "a request in German is spoken, not refused");
	}

	static void ranges() {
		fresh();
		Build.VERSION.SDK_INT = 25;
		Callback plain = speak(LONG);
		check(clean(plain) && plain.ranges.isEmpty(), "before Android 8: no word places");
		Build.VERSION.SDK_INT = 35;
		fresh();
		Callback c = speak(LONG);
		check(clean(c) && sum(c.bytes()).equals(sum(plain.bytes())), "word places do not change the sound, not by one sample");
		int words = LONG.trim().split("\\s+").length;
		check(c.ranges.size() == words, "a place for every word (" + c.ranges.size() + " of " + words + ")");
		boolean ordered = true, inside = true, right = true;
		int last = 0, lastStart = -1;
		for (int[] r : c.ranges) {
			ordered &= r[0] >= last && r[1] > lastStart;
			inside &= r[0] >= 0 && r[0] <= c.frames() && r[1] >= 0 && r[2] <= LONG.length() && r[1] < r[2];
			right &= inside && Character.isLetterOrDigit(LONG.charAt(r[1])) && Character.isLetterOrDigit(LONG.charAt(r[2] - 1));
			last = r[0];
			lastStart = r[1];
		}
		check(ordered, "the places come in order");
		check(inside && right, "the places are words of the text, inside the sound");
		check(c.ranges.get(0)[0] <= 100 && LONG.substring(c.ranges.get(0)[1], c.ranges.get(0)[2]).equals("The"),
			"the first word is at the start (sample " + c.ranges.get(0)[0] + ")");
		int[] end = c.ranges.get(c.ranges.size() - 1);
		check(LONG.substring(end[1], end[2]).equals("now") && end[0] > c.frames() * 0.9, "the last word is near the end");

		// Android's longest text, all short words: more marks than upstream could keep
		StringBuilder many = new StringBuilder();
		while (many.length() < 3996)
			many.append("go ");
		Callback m = speak(many.toString(), null, 400, 100);
		check(clean(m) && m.ranges.size() == 1332, "1332 words in one request, each with its place (" + m.ranges.size() + ")");
	}

	static void stopping() throws Exception {
		Callback whole = speak(LONG);
		Callback after = speak(PHRASE);

		// as Android stops: the callback refuses audio, and onStop is called
		int[] cuts = {2, 882, 4410, 40000, 200000, 600000};
		for (int cut : cuts) {
			Callback c = new Callback();
			c.stopAt = cut;
			app.synthesize(request(LONG, null, 100, 100), c);
			check(c.dones == 1 && c.errors == 0 && c.audio.size() < whole.audio.size() && c.audio.size() >= cut && c.audio.size() < cut + 1764,
				"stopped after " + cut + " bytes: no more than one block later (" + c.audio.size() + ")");
			check(c.afterStop <= 1, "after a stop the service offers no more audio (" + c.afterStop + " calls)");
			Callback next = speak(PHRASE);
			check(clean(next) && sum(next.bytes()).equals(sum(after.bytes())), "after a stop at " + cut + " the next request is untouched");
		}

		// the flag alone: Android's callback keeps taking audio, only onStop was called
		for (int cut : new int[] {882, 100000}) {
			Callback c = new Callback();
			c.stopAt = cut;
			c.flagOnly = true;
			app.synthesize(request(LONG, null, 100, 100), c);
			check(c.dones == 1 && c.errors == 0 && c.audio.size() >= cut && c.audio.size() < cut + 1764,
				"the stop flag alone ends a request at once (" + c.audio.size() + " bytes for a stop at " + cut + ")");
			check(sum(speak(PHRASE).bytes()).equals(sum(after.bytes())), "and the next request is untouched");
		}

		// a stop from another thread, while Android's buffer is full and the service waits
		final Callback blocked = new Callback();
		blocked.slow = 5;
		Thread stopper = new Thread(new Runnable() {
			@Override
			public void run() {
				try {
					Thread.sleep(120);
				} catch (InterruptedException e) {
					return;
				}
				blocked.stopped = true;
				app.stopNow();
			}
		});
		long t0 = System.nanoTime();
		stopper.start();
		app.synthesize(request(LONG, null, 100, 100), blocked);
		double ms = (System.nanoTime() - t0) / 1e6;
		stopper.join();
		check(blocked.dones == 1 && blocked.audio.size() < whole.audio.size() && ms < 400,
			"a stop from another thread ends the request (" + Math.round(ms) + " ms, stop asked after 120)");
		check(sum(speak(PHRASE).bytes()).equals(sum(after.bytes())), "and the next request is untouched");

		// a stop while nothing is spoken must not cut the next request
		app.stopNow();
		app.stopNow();
		check(sum(speak(PHRASE).bytes()).equals(sum(after.bytes())), "a stop while silent does not touch the next request");

		// a storm: many short requests while another thread calls stop all the time
		final boolean[] run = {true};
		Thread storm = new Thread(new Runnable() {
			@Override
			public void run() {
				while (run[0]) {
					app.stopNow();
					Thread.yield();
				}
			}
		});
		storm.start();
		int finished = 0, broken = 0;
		for (int i = 0; i < 300; i++) {
			Callback c = speak(i % 3 == 0 ? PHRASE : i % 3 == 1 ? "Hello." : "a", i % 2 == 0 ? null : "en-US-echo-textalker1", 100, 100);
			finished += c.dones;
			broken += c.errors + (c.rulesBroken ? 1 : 0);
		}
		run[0] = false;
		storm.join();
		check(finished == 300 && broken == 0, "300 requests under a storm of stops all end without an error");
		fresh();
		check(sum(speak("Hello.").bytes()).equals(answer("v313", "default22k", "hello")), "and afterwards a booted engine speaks as upstream");
	}

	// ---- never silent: volume, watchdog, debug log ----------------------------------------------

	static void neverSilent() throws Exception {
		Callback normal = speak(PHRASE);
		check(peak(normal.bytes()) >= 16384, "loud by default: peak " + peak(normal.bytes()) + " of 32767");
		stored.put("volume", "0");
		stored.put("loudness", "10");
		Callback low = speak(PHRASE);
		stored.clear();
		check(clean(low) && peak(low.bytes()) >= peak(normal.bytes()) / 4, "the lowest stored volume and loudness still speak loud enough: peak "
			+ peak(low.bytes()));
		String report = TtsService.selfTest(TtsService.engine(app), TtsService.defaultVoice(TtsService.engine(app)), TtsService.prefs(app));
		check(report.contains("result 0") && !report.contains("SILENT"), "the self-test speaks and measures: " + report);
		System.out.println("  " + report);

		final AtomicInteger fired = new AtomicInteger();
		Watchdog w = new Watchdog(100, new Runnable() {
			@Override
			public void run() {
				fired.incrementAndGet();
			}
		});
		w.begin();
		Thread.sleep(400);
		check(w.end() && fired.get() == 1, "an emulator stuck without sound is stopped once: " + fired.get());
		w.begin();
		for (int i = 0; i < 8; i++) {
			Thread.sleep(40);
			w.out();
			w.in();
		}
		check(!w.end() && fired.get() == 1, "an emulator that keeps giving sound is left alone");
		w.begin();
		w.out();
		Thread.sleep(400);
		check(!w.end() && fired.get() == 1, "time while Android holds the sound does not count");
		w.close();

		// the second stage: an emulator that does not obey the stop
		final AtomicInteger stuck = new AtomicInteger(), gone = new AtomicInteger();
		Watchdog w2 = new Watchdog(100, new Runnable() {
			@Override
			public void run() {
				stuck.incrementAndGet();
			}
		}, 150, new Runnable() {
			@Override
			public void run() {
				gone.incrementAndGet();
			}
		});
		long t0 = System.nanoTime();
		w2.begin();
		waitFor(gone, 1, 3000);
		long ms = (System.nanoTime() - t0) / 1000000;
		Thread.sleep(300);
		check(stuck.get() == 1 && gone.get() == 1 && ms >= 250, "an emulator that does not obey the stop is ended once, after the stop and the grace time: "
			+ stuck.get() + " stops, " + gone.get() + " ends, after " + ms + " ms");
		w2.end();
		w2.begin();
		waitFor(stuck, 2, 3000);
		boolean obeyed = w2.end(); // the emulator gave the request back soon after the stop
		Thread.sleep(400);
		check(obeyed && stuck.get() == 2 && gone.get() == 1, "an emulator that obeys the stop is not ended");
		w2.begin();
		waitFor(stuck, 3, 3000);
		w2.out(); // after the stop the sound is with Android, which holds it
		Thread.sleep(400);
		check(w2.end() && stuck.get() == 3 && gone.get() == 1, "time while Android holds the sound after the stop does not count");
		w2.close();

		// a stop that waits for ever (for a lock the hung emulator holds) does not keep the second stage from coming
		final CountDownLatch never = new CountDownLatch(1);
		final AtomicInteger ended = new AtomicInteger();
		Watchdog w3 = new Watchdog(100, new Runnable() {
			@Override
			public void run() {
				try {
					never.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
		}, 150, new Runnable() {
			@Override
			public void run() {
				ended.incrementAndGet();
			}
		});
		w3.begin();
		waitFor(ended, 1, 3000);
		check(ended.get() == 1, "a stop that blocks does not keep the watchdog from ending a hung emulator");
		never.countDown();
		w3.end();
		w3.close();

		hung();
		noNativeCode();
	}

	/** Wait until counter reaches value, at most ms milliseconds. */
	static void waitFor(AtomicInteger counter, int value, long ms) throws InterruptedException {
		long end = System.currentTimeMillis() + ms;
		while (counter.get() < value && System.currentTimeMillis() < end)
			Thread.sleep(10);
	}

	/** A service whose watchdog is quick, and which only counts the ends of its process. */
	static class QuickService extends Service {
		final CountDownLatch ended = new CountDownLatch(1);
		volatile int ends;

		@Override
		protected long stuckMs() {
			return 300;
		}

		@Override
		protected long hungMs() {
			return 300;
		}

		@Override
		protected void endProcess() {
			ends++;
			ended.countDown();
		}
	}

	/** An emulator that does not obey the watchdog's stop: the request is answered and the app ends. */
	static void hung() throws Exception {
		int sdk = Build.VERSION.SDK_INT;
		Build.VERSION.SDK_INT = 35; // word places are reported, so the request can be held inside the emulator
		final QuickService service = new QuickService();
		service.onCreate();
		// The request is held inside the report of a word: time inside the emulator, as in
		// native code caught in a loop that never looks at its stop flag.
		final CountDownLatch release = service.ended;
		Callback held = new Callback() {
			boolean once;

			@Override
			public void rangeStart(int markerInFrames, int start, int end) {
				if (once)
					return;
				once = true;
				try {
					release.await(5, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
		};
		long t0 = System.nanoTime();
		service.synthesize(request(PHRASE + " " + PHRASE, null, 100, 100), held);
		long ms = (System.nanoTime() - t0) / 1000000;
		check(service.ends == 1, "an emulator that does not obey the watchdog's stop ends the app once: " + service.ends);
		check(held.starts == 1 && held.errors == 1 && held.dones == 1 && held.errorCode == TextToSpeech.ERROR_SYNTHESIS && !held.rulesBroken,
			"the hung request is answered with an error, then done");
		check(ms >= 600 && ms < 5000, "the hung request is answered after the stop and the grace time: " + ms + " ms");
		Callback next = new Callback();
		service.synthesize(request(PHRASE, null, 100, 100), next);
		check(clean(next) && next.frames() > 0 && service.ends == 1, "a request after it is spoken as usual (on a phone, by the new process)");
		DebugLog.flush(3000);
		String log = readFile(new File(logDir, DebugLog.FILE));
		check(log.contains("WATCHDOG: the emulator still has the request") && log.contains("ERROR: hung, answered by the watchdog"),
			"the log says that the emulator hung and the app ended");
		service.onDestroy();
		Build.VERSION.SDK_INT = sdk;
	}

	/** A service on a phone where the app's native code could not be loaded. */
	static class NoNativeService extends Service {
		@Override
		protected String nativeLoadError() {
			return "java.lang.UnsatisfiedLinkError: test";
		}
	}

	/** Without its native code the engine tells Android it cannot speak, and every request ends with an error. */
	static void noNativeCode() throws Exception {
		check(TtsService.loadError().isEmpty(), "on this computer the native code is loaded");
		NoNativeService service = new NoNativeService();
		service.onCreate();
		check(service.available("eng", "USA", "") == TextToSpeech.LANG_NOT_SUPPORTED && service.load("eng", "USA", "") == TextToSpeech.LANG_NOT_SUPPORTED,
			"without native code no language is available");
		check(service.onGetVoices().isEmpty() && service.onIsValidVoiceName("en-US-echo") == TextToSpeech.ERROR
			&& service.onLoadVoice("en-US-echo") == TextToSpeech.ERROR && service.onGetDefaultVoiceNameFor("eng", "USA", "") == null,
			"without native code no voice is offered");
		Callback c = new Callback();
		service.synthesize(request(PHRASE, null, 100, 100), c);
		check(c.starts == 1 && c.errors == 1 && c.dones == 0 && c.frames() == 0 && c.errorCode == TextToSpeech.ERROR_SYNTHESIS,
			"without native code a request ends with start and error, so a screen reader can change engines");
		DebugLog.flush(3000);
		String log = readFile(new File(logDir, DebugLog.FILE));
		check(log.contains("native code did not load") && log.contains("ERROR: the engine's native code did not load"),
			"the log says that the native code did not load");
		service.onDestroy();
	}

	static String readFile(File f) throws Exception {
		return f.isFile() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8") : "";
	}

	static void debugLog(File dir) throws Exception {
		DebugLog.flush(3000);
		String log = readFile(new File(dir, DebugLog.FILE));
		check(log.contains("service starts") && log.contains("service ends"), "the log says when the service starts and ends");
		check(log.contains("self-test with") && !log.contains("SILENT"), "the log has the self-test at the start, with sound");
		check(log.contains("speak #") && log.contains("characters") && log.contains("first sound after") && log.contains(": done"),
			"the log has a line for each request");
		check(!log.contains("Hello") && !log.contains("Guten") && !log.contains("Settings"), "the log never holds the words that were spoken");
		check(log.contains("load language fra-FRA-:"), "the log has the languages Android asked for");
		StringBuilder big = new StringBuilder();
		for (int i = 0; i < 190; i++)
			big.append('x');
		for (int i = 0; i < 3000; i++) {
			DebugLog.log(i + " " + big);
			if (i % 500 == 0)
				DebugLog.flush(3000);
		}
		DebugLog.flush(3000);
		File now = new File(dir, DebugLog.FILE), old = new File(dir, DebugLog.OLD_FILE);
		check(old.isFile() && now.length() <= DebugLog.MAX_BYTES + 120000 && old.length() <= DebugLog.MAX_BYTES + 120000,
			"the log is two files of about 256 KB at most: " + now.length() + " and " + old.length() + " bytes");
		String read = DebugLog.read(10000);
		check(read.length() <= 10100 && read.contains("2999 x"), "reading the log gives its newest part");
		DebugLog.clear();
		DebugLog.flush(3000);
		check(!old.isFile() && readFile(now).contains("cleared") && readFile(now).length() < 200, "clear deletes it");
	}

	static void timing() {
		String[] texts = {"a", "Settings", PHRASE, LONG};
		for (String t : texts) {
			double first = 1e9, all = 1e9;
			int frames = 0;
			for (int i = 0; i < 5; i++) {
				Callback c = speak(t);
				first = Math.min(first, (c.first - c.begun) / 1e6);
				all = Math.min(all, (c.ended - c.begun) / 1e6);
				frames = c.frames();
			}
			System.out.printf(java.util.Locale.US, "  %d characters, %.2f s of speech: first block after %.2f ms, all after %.1f ms%n", t.length(),
				frames / 22050.0, first, all);
		}
	}

	public static void main(String[] args) throws Exception {
		AssetManager.folder = new File(args[0]);
		BufferedReader in = new BufferedReader(new FileReader(args[1]));
		for (String line; (line = in.readLine()) != null;) {
			// "read v313 default22k/hello: 14211 fbc4a1aa22fb9f31 [marks ...]"
			String[] part = line.split(": ");
			if (part.length == 2 && part[0].startsWith("read ")) {
				String[] value = part[1].split(" ");
				if (value.length >= 2)
					known.put(part[0].substring(5), value[0] + " " + value[1]);
			}
		}
		in.close();
		File logs = new File(System.getProperty("java.io.tmpdir"), "echo-desktop-test-log-" + System.nanoTime());
		DebugLog.open(logs);
		logDir = logs;
		app = new Service();
		app.onCreate();
		// the service boots the emulator and speaks a word into nothing on a thread of its own: wait for it
		for (int i = 0; i < 100 && !readFile(new File(logs, DebugLog.FILE)).contains("self-test with"); i++) {
			DebugLog.flush(100);
			Thread.sleep(50);
		}
		String[] names = {"voices", "the same samples as upstream", "rate and pitch", "settings", "text", "word places", "stopping", "never silent"};
		for (int i = 0; i < names.length; i++) {
			int before = failures, done = checks;
			switch (i) {
			case 0:
				voices();
				break;
			case 1:
				sameSamples();
				break;
			case 2:
				rateAndPitch();
				break;
			case 3:
				settings();
				break;
			case 4:
				text();
				break;
			case 5:
				ranges();
				break;
			case 6:
				stopping();
				break;
			default:
				neverSilent();
				break;
			}
			System.out.println(names[i] + ": " + (checks - done) + " checks, " + (failures - before) + " failed");
		}
		System.out.println("how fast, through the service, on this computer:");
		timing();
		app.onDestroy();
		int before = failures, done = checks;
		debugLog(logs);
		System.out.println("debug log: " + (checks - done) + " checks, " + (failures - before) + " failed");
		System.out.println(failures == 0 ? "desktop test: passed, " + checks + " checks" : "desktop test: FAILED, " + failures + " of " + checks + " checks");
		System.exit(failures == 0 ? 0 : 1);
	}
}
