package io.github.joshknnd1982.echogppc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The Echo as the Android side sees it: its voices, its settings and a call that
 * speaks. Under it is the emulator (NativeEcho): a 6502 processor running Street
 * Electronics' Textalker program, which drives an emulated TMS5220 speech chip.
 *
 * No Android classes are used here, so this class runs in a desktop Java with the
 * real emulator (android/test), which is how it is tested without a phone.
 */
public final class Engine {
	/** A voice as Android sees it. */
	public static final class VoiceInfo {
		/** Stable name, such as "en-US-echo-textalker3". */
		public String name;
		/** Shown to people. */
		public String label;
		/** "en-US" */
		public String tag;
		public Locale locale;
		/** Three-letter codes, as the Android speech service uses them. */
		public String iso3Language, iso3Country;
		/** Lower case; "" for the voice that follows the app's own setting. */
		public String variant;
		/** The Textalker version: 3 (3.1.3) or 1 (1.3); 0: the one chosen in the settings. */
		public int version;
	}

	/** One setting of the engine, enough to build a settings screen from. */
	public static final class Setting {
		public static final int NUMBER = 0, CHOICE = 1, SWITCH = 2;
		public int type;
		public String key, title, help, def;
		/** NUMBER: the lowest and highest value. */
		public int min, max;
		/** CHOICE: the stored values and what is shown for them. */
		public String[] values, labels;

		static Setting number(String key, String title, int def, int min, int max, String help) {
			Setting s = new Setting();
			s.type = NUMBER;
			s.key = key;
			s.title = title;
			s.def = String.valueOf(def);
			s.min = min;
			s.max = max;
			s.help = help;
			return s;
		}

		static Setting choice(String key, String title, String def, String[] values, String[] labels, String help) {
			Setting s = new Setting();
			s.type = CHOICE;
			s.key = key;
			s.title = title;
			s.def = def;
			s.values = values;
			s.labels = labels;
			s.help = help;
			return s;
		}

		static Setting toggle(String key, String title, boolean def, String help) {
			Setting s = new Setting();
			s.type = SWITCH;
			s.key = key;
			s.title = title;
			s.def = String.valueOf(def);
			s.help = help;
			return s;
		}
	}

	/** The stored settings: every value as text, or def when it was never set. */
	public interface Prefs {
		String get(String key, String def);
	}

	/** The files packed with the app (the Textalker program). */
	public interface Files {
		byte[] read(String name) throws IOException;
	}

	/** Where speech goes. Both are called on the speaking thread. */
	public interface Output {
		/** 16-bit mono samples, low byte first, in data[0..length). Return true to stop. */
		boolean audio(byte[] data, int length);

		/** The word at text[start..end) begins at this sample of the request's audio. */
		void range(int sample, int start, int end);
	}

	// ---- the settings ---------------------------------------------------------------------

	public static final Setting VERSION = Setting.choice("version", "Textalker version", "3", new String[] {"3", "1"},
		new String[] {"Textalker 3.1.3", "Textalker 1.3"},
		"The Echo program that makes the speech. The two versions say some words differently. An app can also ask for one of them as a voice.");
	public static final Setting SPEED = Setting.number("speed", "Speed, percent", 100, 25, 400,
		"The engine's own speed. Android's speech rate multiplies it. The pitch stays the same. The real Echo could not do this.");
	public static final Setting PITCH = Setting.number("pitch", "Pitch", 24, 1, 63,
		"Textalker's pitch number. 24 is the Echo's own voice, about 118 hertz. A higher number is a higher voice. Android's pitch setting moves the voice from here.");
	public static final Setting MONOTONE = Setting.toggle("monotone", "Monotone", false, "The voice keeps one pitch, like a robot.");
	public static final Setting VOLUME = Setting.number("volume", "Textalker volume", 12, 10, 15,
		"The Echo's own volume command. 12 is the Echo's own. From 9 up the loudest sounds are clipped, as on the real card. "
			+ "It cannot be set below 10, so that a screen reader is never left too quiet to hear; make speech quieter with the phone's own volume keys.");
	public static final Setting LOUDNESS = Setting.number("loudness", "Loudness, percent", 100, 50, 300,
		"Makes the finished sound quieter or louder. Above 100 the loudest sounds are clipped more. It cannot be set below 50.");
	public static final Setting PUNCTUATION = Setting.choice("punctuation", "Punctuation", "some", new String[] {"none", "some", "all"},
		new String[] {"None", "Some", "All"}, "How many punctuation marks and signs Textalker says by name.");
	public static final Setting SPELL = Setting.toggle("spell", "Spell every word", false,
		"Textalker's letter mode: every word is spelled, letter by letter.");
	public static final Setting COMPRESSED = Setting.toggle("compressed", "Compressed speech", false,
		"Textalker's own fast speech. It leaves out part of every sound.");
	public static final Setting WORD_DELAY = Setting.number("worddelay", "Pause between words", 0, 0, 15,
		"A longer pause after every word. Textalker 3.1.3 only.");
	public static final Setting REPEAT = Setting.number("repeat", "Repeated characters", 99, 0, 99,
		"Textalker cuts short a run of the same character, such as a line of stars, when the run is longer than this. 99 turns that off. Textalker 3.1.3 only.");
	public static final Setting CLOCK = Setting.number("clock", "Chip clock, percent", 100, 25, 400,
		"Runs the speech chip slower or faster. Speed and pitch change together, like a tape. 100 is the real Echo.");
	public static final Setting FRAME_RATE = Setting.choice("framerate", "Chip frame rate", "0", new String[] {"0", "1", "2", "3"},
		new String[] {"Normal, as the real Echo", "About 1.3 times faster", "About 1.9 times faster", "About 3.4 times faster"},
		"The speech chip's own way to talk faster. The pitch stays, the sound gets rougher.");
	public static final Setting SAMPLE_RATE = Setting.choice("samplerate", "Sample rate", "22050",
		new String[] {"8000", "11025", "16000", "22050", "32000", "44100", "48000"},
		new String[] {"8000 hertz, the chip's own", "11025 hertz", "16000 hertz", "22050 hertz, as Echo GPPC for Windows", "32000 hertz",
			"44100 hertz", "48000 hertz"},
		"The chip makes 8000 samples a second. A higher rate is made from those without smoothing, which keeps the Echo's rough edge. At 8000 Android does the smoothing and the voice is duller.");

	private static final List<Setting> SETTINGS = Collections.unmodifiableList(java.util.Arrays.asList(VERSION, SPEED, PITCH, MONOTONE,
		VOLUME, LOUDNESS, PUNCTUATION, SPELL, COMPRESSED, WORD_DELAY, REPEAT, CLOCK, FRAME_RATE, SAMPLE_RATE));

	/**
	 * The voice's pitch period, in samples at 8000 hertz, for each Textalker pitch
	 * number: the speech chip's own table, read off the emulator by test/measure.c.
	 * It is the same for both Textalker versions. 8000 divided by it is hertz.
	 */
	static final int[] PERIOD = {159, 159, 153, 148, 142, 137, 132, 127, 122, 118, 114, 109, 105, 101, 98, 94, 91, 86, 84, 80, 78, 76,
		72, 70, 68, 65, 62, 60, 58, 56, 53, 52, 50, 48, 46, 44, 42, 41, 40, 39, 38, 37, 36, 35, 34, 33, 32, 31, 30, 29, 28, 27, 26, 25,
		24, 23, 22, 21, 20, 19, 18, 17, 16, 15};

	private static final int[] RATES = {8000, 11025, 16000, 22050, 32000, 44100, 48000};

	private final Files files;
	private final List<VoiceInfo> voices;

	/** Held for the whole of a speak, and while the emulator is booted or changed. */
	private final Object speakLock = new Object();
	/** Held only while the handle changes and while stop reads it: stop never waits for speech. */
	private final Object handleLock = new Object();
	private long handle;
	private int booted;
	private String bootError = "";
	private final int[] applied = new int[NativeEcho.SETTINGS];
	private final byte[][] images = new byte[4][];

	public Engine(Files files) {
		this.files = files;
		List<VoiceInfo> list = new ArrayList<VoiceInfo>();
		list.add(voice("", "Echo", 0));
		list.add(voice("textalker3", "Echo, Textalker 3.1.3", 3));
		list.add(voice("textalker1", "Echo, Textalker 1.3", 1));
		voices = Collections.unmodifiableList(list);
	}

	private static VoiceInfo voice(String variant, String label, int version) {
		VoiceInfo v = new VoiceInfo();
		v.tag = "en-US";
		v.locale = Locale.US;
		v.iso3Language = v.locale.getISO3Language();
		v.iso3Country = v.locale.getISO3Country();
		v.variant = variant;
		v.name = variant.isEmpty() ? "en-US-echo" : "en-US-echo-" + variant;
		v.label = label;
		v.version = version;
		return v;
	}

	public String name() {
		return "Echo GPPC";
	}

	public List<VoiceInfo> voices() {
		return voices;
	}

	public List<Setting> settings() {
		return SETTINGS;
	}

	/** A sentence for the test button of Android's settings. */
	public String sampleText(VoiceInfo voice) {
		return "This is the Echo speech synthesizer, as it sounded on the Apple 2 computer.";
	}

	/** Why the emulator did not start, or "". */
	public String bootError() {
		return bootError;
	}

	// ---- reading the settings -------------------------------------------------------------

	public static int clamp(int value, int low, int high) {
		return value < low ? low : value > high ? high : value;
	}

	public static int number(Prefs prefs, Setting s) {
		try {
			return clamp(Integer.parseInt(prefs.get(s.key, s.def).trim()), s.min, s.max);
		} catch (RuntimeException e) {
			return Integer.parseInt(s.def);
		}
	}

	public static boolean isOn(Prefs prefs, Setting s) {
		return "true".equals(prefs.get(s.key, s.def));
	}

	public static String choice(Prefs prefs, Setting s) {
		String v = prefs.get(s.key, s.def);
		for (String known : s.values)
			if (known.equals(v))
				return v;
		return s.def;
	}

	/** 3 or 1: the Textalker version a voice speaks with. */
	public static int version(VoiceInfo voice, Prefs prefs) {
		if (voice != null && voice.version != 0)
			return voice.version;
		return "1".equals(choice(prefs, VERSION)) ? 1 : 3;
	}

	/**
	 * The sample rate of the audio with these settings. The chip's own rate is 8000
	 * hertz times the clock; a lower output rate would fold the top of the sound back
	 * into it, so the rate is raised to at least that.
	 */
	public static int sampleRate(Prefs prefs) {
		int chosen = Integer.parseInt(choice(prefs, SAMPLE_RATE));
		int chip = (int) (8000 * (number(prefs, CLOCK) / 100.0) + 0.5);
		if (chosen >= chip)
			return chosen;
		for (int rate : RATES)
			if (rate >= chip)
				return rate;
		return chip;
	}

	/** Android's rate (percent, 100 is normal) and the engine's own speed, as the emulator's speed in thousandths. */
	public static int speed(int rate, Prefs prefs) {
		long speed = Math.round(number(prefs, SPEED) * 10.0 * clamp(rate, 1, 10000) / 100.0);
		return (int) Math.max(250, Math.min(4000, speed));
	}

	/**
	 * The Textalker pitch number for Android's pitch (percent, 100 is normal) on top
	 * of the engine's own pitch number: the one whose pitch in hertz is nearest to
	 * that many percent of the engine's own.
	 */
	public static int pitch(int percent, Prefs prefs) {
		int base = number(prefs, PITCH);
		if (percent == 100 || percent <= 0)
			return base;
		double wanted = Math.log(PERIOD[base] * 100.0 / percent);
		int best = base;
		double bestMiss = Double.MAX_VALUE;
		for (int i = 1; i < PERIOD.length; i++) {
			double miss = Math.abs(Math.log(PERIOD[i]) - wanted);
			if (miss < bestMiss) {
				bestMiss = miss;
				best = i;
			}
		}
		return best;
	}

	// ---- the text -------------------------------------------------------------------------

	/**
	 * The text as the emulator takes it, in UTF-8, or null when there is nothing to
	 * say. A line break becomes the Echo's "speak now" (carriage return). Control
	 * characters become blanks, among them the three that are commands to the
	 * emulator or to Textalker (Control-D, Control-E, Control-V): text from any app
	 * must not be able to change the voice. With ranges, a mark of the emulator
	 * goes before every word, and words gets each word's place in the text.
	 *
	 * Textalker takes 80 characters at a time. The emulator cuts a longer line
	 * itself, after the last of , . : ; ? ! among the first 80 characters, and that
	 * can be the point of "3.14", the comma of "1,000" or the colon of "10:30":
	 * the number is then spoken as two. So a long line is cut here, before the
	 * emulator sees it, and only at blanks: after the last word that ends a clause
	 * if there is one, else between two words. Lines of 80 characters or less are
	 * passed as they are. Only a single word of more than 80 characters is still
	 * left to the emulator.
	 */
	public static byte[] prepare(CharSequence text, boolean ranges, List<int[]> words) {
		int n = text.length();
		StringBuilder out = new StringBuilder(n + (ranges ? n / 2 : 0) + 8);
		boolean any = false, clause = false;
		int i = 0;
		int line = 0; // characters of the line that is being made, as the emulator counts them
		int pause = -1; // where in out the line is best cut: the blank after its last word that ends a clause
		int pauseLine = 0; // the characters of the line up to that blank, and the blank
		while (i < n) {
			char c = text.charAt(i);
			if (Character.isWhitespace(c) || c < 0x20 || c == 0x7f) {
				if (c == '\r' || c == '\n' || c == 0x2028 || c == 0x2029 || c == 0x0b || c == 0x0c || c == 0x85) {
					if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n')
						i++;
					out.append('\r');
					line = 0;
					pause = -1;
				} else {
					// a full line ends here, so that blanks at its end do not make it longer than Textalker takes
					if (line >= LINE && pause >= 0) {
						out.setCharAt(pause, '\r');
						line -= pauseLine;
						pause = -1;
					}
					if (line >= LINE) {
						out.append('\r');
						line = 0;
					} else {
						out.append(' ');
						line++;
						if (clause) {
							pause = out.length() - 1;
							pauseLine = line;
						}
					}
				}
				clause = false;
				i++;
				continue;
			}
			// a run of characters that are not blanks: a word with what clings to it
			int token = i, width = 0;
			while (i < n) {
				c = text.charAt(i);
				if (Character.isWhitespace(c) || c < 0x20 || c == 0x7f)
					break;
				width += c == '\u2026' ? 3 : 1; // the emulator writes three points for the sign of omission
				i++;
			}
			if (line > 0 && line + width > LINE) {
				if (pause >= 0) {
					out.setCharAt(pause, '\r');
					line -= pauseLine;
					pause = -1;
				}
				if (line > 0 && line + width > LINE && out.charAt(out.length() - 1) == ' ') {
					out.setCharAt(out.length() - 1, '\r');
					line = 0;
				}
			}
			any = true;
			if (ranges && words != null && words.size() < MAX_MARKS) {
				int a = token, b = i;
				while (a < i && !Character.isLetterOrDigit(text.charAt(a)))
					a++;
				while (b > a && !Character.isLetterOrDigit(text.charAt(b - 1)))
					b--;
				if (a < b) {
					out.append('\u0004').append(words.size()).append('I');
					words.add(new int[] {a, b});
				}
			}
			out.append(text, token, i);
			line += width;
			clause = endsClause(text, token, i);
		}
		return any ? out.toString().getBytes(StandardCharsets.UTF_8) : null;
	}

	/** Does this word end a clause: a , . : ; ? or ! at its end, or before the quotation marks and brackets that close there. */
	private static boolean endsClause(CharSequence text, int from, int to) {
		while (to > from && "\"')]}\u201d\u2019\u00bb".indexOf(text.charAt(to - 1)) >= 0)
			to--;
		return to > from && ",.:;?!".indexOf(text.charAt(to - 1)) >= 0;
	}

	/** The characters Textalker takes at a time; the emulator's own limit for a line. */
	static final int LINE = 80;

	/** The emulator keeps at most 2048 marks for one request. */
	static final int MAX_MARKS = 2000;

	// ---- the emulator ---------------------------------------------------------------------

	private byte[] image(int index, String name) throws IOException {
		if (images[index] == null)
			images[index] = files.read(name);
		return images[index];
	}

	/** The emulator running this Textalker version, booted if need be. 0 when it cannot be. Call with speakLock held. */
	private long machine(int version) {
		if (handle != 0 && booted == version)
			return handle;
		synchronized (handleLock) {
			if (handle != 0) {
				NativeEcho.close(handle);
				handle = 0;
			}
			try {
				byte[] loader = version == 1 ? image(2, "textalker_v13.ram.bin") : image(0, "textalker.ram.bin");
				byte[] object = version == 1 ? image(3, "textalker_v13.obj.bin") : image(1, "textalker.obj.bin");
				handle = NativeEcho.open(loader, object);
				bootError = handle != 0 ? "" : NativeEcho.error();
			} catch (IOException e) {
				bootError = "The Textalker files are missing from the app: " + e.getMessage();
			} catch (RuntimeException e) {
				bootError = String.valueOf(e);
			}
			booted = version;
			java.util.Arrays.fill(applied, Integer.MIN_VALUE);
			// Textalker's own modes after its start: not sent until the user chooses others
			applied[NativeEcho.PUNCTUATION] = 1;
			applied[NativeEcho.LETTER_MODE] = 0;
			return handle;
		}
	}

	/** Give a setting to the emulator if it is not what the emulator already has. */
	private void set(long h, int what, int value) {
		if (applied[what] != value) {
			NativeEcho.set(h, what, value);
			applied[what] = value;
		}
	}

	/**
	 * Boot the emulator ahead of the first speech, so that the first request need
	 * not wait for it. Any thread. Does nothing when an emulator is running, even
	 * one of the other Textalker version: Android announces voices far more often
	 * than it speaks with them, and a request boots the version it needs anyway.
	 */
	public void prepare(VoiceInfo voice, Prefs prefs) {
		synchronized (speakLock) {
			// the volume is the user's (the Echo's own by default) from the moment the emulator is up
			if (handle == 0 && machine(version(voice, prefs)) != 0) {
				set(handle, NativeEcho.VOLUME, number(prefs, VOLUME));
				set(handle, NativeEcho.GAIN, gain(prefs));
			}
		}
	}

	/** The loudness setting as the emulator's gain, 256 for 100 percent. */
	static int gain(Prefs prefs) {
		return (int) Math.round(number(prefs, LOUDNESS) * 256 / 100.0);
	}

	/**
	 * Speak text. rate and pitch are Android's: percent, 100 is the user's normal.
	 * The audio has the rate of {@link #sampleRate(Prefs)} with the same settings.
	 * Returns 0 when all was spoken, 1 when stopped, a negative number on an error.
	 */
	public int speak(CharSequence text, VoiceInfo voice, int rate, int pitch, boolean ranges, Prefs prefs, final Output out) {
		synchronized (speakLock) {
			long h = machine(version(voice, prefs));
			if (h == 0)
				return -2;
			int sampleRate = sampleRate(prefs);
			set(h, NativeEcho.SAMPLE_RATE, sampleRate);
			set(h, NativeEcho.CLOCK, number(prefs, CLOCK) * 10);
			set(h, NativeEcho.SPEED, speed(rate, prefs));
			set(h, NativeEcho.PITCH, pitch(pitch, prefs));
			set(h, NativeEcho.MONOTONE, isOn(prefs, MONOTONE) ? 1 : 0);
			set(h, NativeEcho.VOLUME, number(prefs, VOLUME));
			set(h, NativeEcho.WORD_DELAY, number(prefs, WORD_DELAY));
			set(h, NativeEcho.COMPRESSED, isOn(prefs, COMPRESSED) ? 1 : 0);
			set(h, NativeEcho.FRAME_RATE, Integer.parseInt(choice(prefs, FRAME_RATE)));
			set(h, NativeEcho.REPEAT_FILTER, number(prefs, REPEAT));
			String punctuation = choice(prefs, PUNCTUATION);
			set(h, NativeEcho.PUNCTUATION, punctuation.equals("all") ? 2 : punctuation.equals("none") ? 0 : 1);
			set(h, NativeEcho.LETTER_MODE, isOn(prefs, SPELL) ? 1 : 0);
			set(h, NativeEcho.GAIN, gain(prefs));

			final List<int[]> words = new ArrayList<int[]>();
			byte[] bytes = prepare(text, ranges, words);
			if (bytes == null)
				return 0;
			// blocks of 20 milliseconds: the first sound leaves as soon as that much is made
			int result = NativeEcho.speak(h, bytes, Math.max(64, sampleRate / 50), new NativeEcho.Sink() {
				@Override
				public boolean audio(byte[] data, int length) {
					return out.audio(data, length);
				}

				@Override
				public void mark(int id, int sample) {
					if (id >= 0 && id < words.size())
						out.range(sample, words.get(id)[0], words.get(id)[1]);
				}
			});
			if (result < 0 || NativeEcho.faulted(h)) {
				// the emulated program ran away: the next request gets a machine that is booted anew
				synchronized (handleLock) {
					NativeEcho.close(handle);
					handle = 0;
				}
				return result < 0 ? result : -4;
			}
			return result;
		}
	}

	/** Stop the speech in progress. Any thread; returns at once. */
	public void stop() {
		synchronized (handleLock) {
			if (handle != 0)
				NativeEcho.cancel(handle);
		}
	}

	public void close() {
		stop();
		synchronized (speakLock) {
			synchronized (handleLock) {
				if (handle != 0)
					NativeEcho.close(handle);
				handle = 0;
			}
		}
	}

	// ---- which voice Android means --------------------------------------------------------

	private static boolean sameLanguage(VoiceInfo v, String language) {
		return language.equalsIgnoreCase(v.iso3Language) || language.equalsIgnoreCase(v.locale.getLanguage());
	}

	private static boolean sameCountry(VoiceInfo v, String country) {
		return country != null && !country.isEmpty()
			&& (country.equalsIgnoreCase(v.iso3Country) || country.equalsIgnoreCase(v.locale.getCountry()));
	}

	/**
	 * The voice for what Android asks for, or null when the language is not English.
	 * Codes are three letters, or two. Any English is spoken by the one English
	 * there is; the variant chooses the Textalker version.
	 */
	public static VoiceInfo find(List<VoiceInfo> voices, String language, String country, String variant) {
		if (language == null || language.isEmpty())
			return null;
		VoiceInfo first = null;
		for (VoiceInfo v : voices) {
			if (!sameLanguage(v, language))
				continue;
			if (first == null)
				first = v;
			if (variant != null && !variant.isEmpty() && variant.equalsIgnoreCase(v.variant))
				return v;
		}
		return first;
	}

	/** How well the engine covers a locale: 0 language, 1 and country, 2 and variant, -2 none (Android's numbers). */
	public static int available(List<VoiceInfo> voices, String language, String country, String variant) {
		int best = -2;
		if (language == null || language.isEmpty())
			return best;
		for (VoiceInfo v : voices) {
			if (!sameLanguage(v, language))
				continue;
			best = Math.max(best, 0);
			if (!sameCountry(v, country))
				continue;
			best = Math.max(best, 1);
			if (variant != null && !variant.isEmpty() && variant.equalsIgnoreCase(v.variant))
				return 2;
		}
		return best;
	}

	public static VoiceInfo byName(List<VoiceInfo> voices, String name) {
		if (name != null)
			for (VoiceInfo v : voices)
				if (v.name.equalsIgnoreCase(name))
					return v;
		return null;
	}
}
