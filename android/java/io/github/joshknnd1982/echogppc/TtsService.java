package io.github.joshknnd1982.echogppc;

import android.content.Context;
import android.media.AudioFormat;
import android.os.Build;
import android.os.Process;
import android.preference.PreferenceManager;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.SynthesisRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.TextToSpeechService;
import android.speech.tts.Voice;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Echo as an Android text-to-speech service: Android can use it as the phone's
 * voice (TalkBack and every other app then speak with it), and any app can ask
 * for it by name.
 *
 * Low latency: the emulator is booted when the service starts, not at the first
 * request. Android calls onSynthesizeText on one thread of its own, one request
 * at a time; the audio goes to Android in blocks of 20 milliseconds as the
 * emulated chip makes them, so the first sound leaves after the first block and
 * not after the whole sentence. onStop comes from another thread and only raises
 * the emulator's stop flag, which the emulator checks after every emulated
 * instruction.
 *
 * A screen reader must never be left silent by this service: every request ends with
 * sound or with an error the asking app is told about (so that a screen reader can
 * change to another engine), a request in a language the Echo lacks is spoken
 * anyway, an emulator stuck for 10 seconds without sound is stopped, an emulator
 * that still does not give the request back 5 seconds later ends the app (so that
 * Android starts it again), and a fault is written to the debug log instead of
 * ending the app. If the app's native code cannot be loaded, Android is told that no
 * language can be spoken and every request ends with an error.
 */
public class TtsService extends TextToSpeechService {
	/** The setting that turns the debug log on or off (SettingsActivity). */
	public static final String DEBUG_LOG_KEY = "debuglog";
	/** A request that has worked this long without giving any sound is stopped. */
	static final long STUCK_MS = 10000;
	/** An emulator that still has the request this long after that stop is hung: the app ends. */
	static final long HUNG_MS = 5000;

	/**
	 * The parts that need Android's own classes (PhoneInfo.java). The desktop test has
	 * no Android, so it runs without them.
	 */
	public interface Phone {
		File logFolder(Context context);

		String report(Context context, Engine engine);

		/** The sound volumes, when they changed since the last call; else null. */
		String volumesIfChanged(Context context);

		/** Which app asked, and the volume and sound stream it asked for. */
		String caller(Context context, SynthesisRequest request);
	}

	private static Engine shared;
	private static Phone phone;
	private static boolean phoneLooked;

	private Engine engine;
	private volatile Engine.VoiceInfo current;
	private ExecutorService loader;
	private Watchdog watchdog;
	private long raisedThread = -1;
	private int requests;
	/** Why the native code did not load ("" when it did): then the engine cannot speak. */
	private volatile String broken = "";
	private final Object speakingLock = new Object();
	/** The callback of the request the emulator has, until it is answered; emulatorHung takes it. */
	private volatile SynthesisCallback speaking;
	/** The callback emulatorHung answered: nothing more may be sent to it. */
	private volatile SynthesisCallback answered;

	/** The Android part (PhoneInfo), or null in the desktop test. */
	public static synchronized Phone phone() {
		if (!phoneLooked) {
			phoneLooked = true;
			try {
				phone = (Phone) Class.forName("io.github.joshknnd1982.echogppc.PhoneInfo").newInstance();
			} catch (Throwable t) {
				phone = null;
			}
		}
		return phone;
	}

	/** Open the debug log, if it is not open yet. Any part of the app may call this first. */
	public static void openLog(Context context) {
		if (DebugLog.isOpen())
			return;
		Phone p = phone();
		if (p == null)
			return;
		try {
			DebugLog.setEnabled(!"false".equals(prefs(context).get(DEBUG_LOG_KEY, "true")));
			DebugLog.open(p.logFolder(context.getApplicationContext()));
		} catch (Throwable t) {
			// no log: speech goes on
		}
	}

	/** The one engine of this app's process; the settings screen uses it too. */
	public static synchronized Engine engine(Context context) {
		if (shared == null) {
			final Context app = context.getApplicationContext();
			shared = new Engine(new Engine.Files() {
				@Override
				public byte[] read(String name) throws IOException {
					InputStream in = app.getAssets().open(name);
					try {
						ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
						byte[] buffer = new byte[16384];
						int n;
						while ((n = in.read(buffer)) > 0)
							out.write(buffer, 0, n);
						return out.toByteArray();
					} finally {
						in.close();
					}
				}
			});
		}
		return shared;
	}

	/**
	 * Where the settings are kept: in the part of the phone's storage that can be
	 * read before the phone is unlocked for the first time after a restart, so that
	 * the engine can speak on the lock screen with the user's own settings.
	 */
	public static Context storage(Context context) {
		if (Build.VERSION.SDK_INT >= 24) {
			try {
				return context.createDeviceProtectedStorageContext();
			} catch (RuntimeException e) {
				return context;
			}
		}
		return context;
	}

	/** The stored settings as they are now. If they cannot be read, every setting has its first value. */
	@SuppressWarnings("deprecation")
	public static Engine.Prefs prefs(Context context) {
		Map<String, ?> stored = null;
		try {
			stored = PreferenceManager.getDefaultSharedPreferences(storage(context)).getAll();
		} catch (RuntimeException e) {
			stored = null;
		}
		final Map<String, ?> all = stored;
		return new Engine.Prefs() {
			@Override
			public String get(String key, String def) {
				Object value = all == null ? null : all.get(key);
				return value == null ? def : String.valueOf(value);
			}
		};
	}

	/** "" when the app's native code is loaded; else why it is not (the engine then cannot speak). */
	public static String loadError() {
		try {
			return NativeEcho.loadError();
		} catch (Throwable t) {
			return String.valueOf(t);
		}
	}

	/** The service's own view of loadError(); the desktop test replaces it. */
	protected String nativeLoadError() {
		return loadError();
	}

	/** The voice that follows the app's own choice of Textalker version. */
	public static Engine.VoiceInfo defaultVoice(Engine engine) {
		return engine.voices().get(0);
	}

	@Override
	public void onCreate() {
		openLog(this);
		DebugLog.log("service starts");
		// before super.onCreate, which already asks for the default language
		engine = engine(this);
		broken = nativeLoadError();
		if (!broken.isEmpty())
			DebugLog.log("ERROR the engine's native code did not load, so it cannot speak: " + broken);
		loader = Executors.newSingleThreadExecutor();
		current = defaultVoice(engine);
		watchdog = new Watchdog(stuckMs(), new Runnable() {
			@Override
			public void run() {
				DebugLog.log("WATCHDOG: the emulator worked " + stuckMs() / 1000 + " seconds without giving sound; it is stopped");
				engine.stop();
			}
		}, hungMs(), new Runnable() {
			@Override
			public void run() {
				emulatorHung();
			}
		});
		super.onCreate();
		if (broken.isEmpty())
			prepare(current, true);
		final Context context = this;
		later(new Runnable() {
			@Override
			public void run() {
				Phone p = phone();
				if (p != null)
					DebugLog.log(p.report(context, engine));
			}
		});
	}

	@Override
	public void onDestroy() {
		DebugLog.log("service ends");
		engine.stop();
		watchdog.close();
		loader.shutdown();
		super.onDestroy();
	}

	/** Run on the loader thread, never on the speaking thread. */
	private void later(Runnable r) {
		try {
			loader.execute(r);
		} catch (RuntimeException e) {
			// shutting down
		}
	}

	/**
	 * Boot the emulator on another thread, so that the first speech need not wait for
	 * it. The emulator gets its volume (the Echo's own, unless the user chose another)
	 * before the first sound. The first time, a word is spoken into nothing, which
	 * shows in the debug log that the Echo makes sound and how loud it is.
	 */
	private void prepare(final Engine.VoiceInfo voice, final boolean check) {
		final Engine.Prefs prefs = prefs(this);
		later(new Runnable() {
			@Override
			public void run() {
				try {
					long begun = System.nanoTime();
					engine.prepare(voice, prefs);
					if (!engine.bootError().isEmpty())
						DebugLog.log("ERROR the emulator did not start: " + engine.bootError());
					else if (check)
						DebugLog.log("ready in " + (System.nanoTime() - begun) / 1000000 + " ms; " + selfTest(engine, voice, prefs));
				} catch (Throwable t) {
					DebugLog.error("the voice " + voice.name + " did not load", t);
				}
			}
		});
	}

	/** Speak one word into nothing and say how much sound came, and how loud. */
	public static String selfTest(Engine engine, Engine.VoiceInfo voice, Engine.Prefs prefs) {
		final int[] seen = {0, 0}; // samples, peak
		long begun = System.nanoTime();
		int r = engine.speak("Ready.", voice, 100, 100, false, prefs, new Engine.Output() {
			@Override
			public boolean audio(byte[] data, int length) {
				for (int i = 0; i + 1 < length; i += 2)
					seen[1] = Math.max(seen[1], Math.abs((short) ((data[i] & 0xff) | (data[i + 1] << 8))));
				seen[0] += length / 2;
				return false;
			}

			@Override
			public void range(int sample, int start, int end) {
			}
		});
		long ms = (System.nanoTime() - begun) / 1000000;
		String level = seen[1] == 0 ? "SILENT" : String.format(Locale.US, "peak %.1f dB below full scale", -20 * Math.log10(Math.min(seen[1], 32767) / 32767.0));
		return "self-test with " + voice.name + ": result " + r + ", " + seen[0] * 1000L / Engine.sampleRate(prefs) + " ms of sound, " + level
			+ ", made in " + ms + " ms";
	}

	@Override
	protected int onIsLanguageAvailable(String lang, String country, String variant) {
		if (!broken.isEmpty())
			return TextToSpeech.LANG_NOT_SUPPORTED;
		// the same numbers as TextToSpeech.LANG_AVAILABLE and its kin
		return Engine.available(engine.voices(), lang, country, variant);
	}

	@Override
	protected String[] onGetLanguage() {
		Engine.VoiceInfo v = current;
		return new String[] {v.iso3Language, v.iso3Country, v.variant};
	}

	@Override
	protected int onLoadLanguage(String lang, String country, String variant) {
		int result = broken.isEmpty() ? Engine.available(engine.voices(), lang, country, variant) : TextToSpeech.LANG_NOT_SUPPORTED;
		Engine.VoiceInfo v = null;
		if (result >= 0) {
			v = Engine.find(engine.voices(), lang, country, variant);
			if (v != null) {
				current = v;
				prepare(v, false);
			}
		}
		DebugLog.log("load language " + lang + "-" + country + "-" + variant + ": " + result + (v == null ? "" : ", voice " + v.name));
		return result;
	}

	@Override
	public List<Voice> onGetVoices() {
		List<Voice> out = new ArrayList<Voice>();
		if (!broken.isEmpty())
			return out;
		for (Engine.VoiceInfo v : engine.voices())
			out.add(new Voice(v.name, v.locale, Voice.QUALITY_NORMAL, Voice.LATENCY_VERY_LOW, false, new HashSet<String>()));
		return out;
	}

	@Override
	public int onIsValidVoiceName(String name) {
		return broken.isEmpty() && Engine.byName(engine.voices(), name) != null ? TextToSpeech.SUCCESS : TextToSpeech.ERROR;
	}

	@Override
	public int onLoadVoice(String name) {
		Engine.VoiceInfo v = broken.isEmpty() ? Engine.byName(engine.voices(), name) : null;
		DebugLog.log("load voice " + name + ": " + (v == null ? "not found" : "found"));
		if (v == null)
			return TextToSpeech.ERROR;
		current = v;
		prepare(v, false);
		return TextToSpeech.SUCCESS;
	}

	@Override
	public String onGetDefaultVoiceNameFor(String lang, String country, String variant) {
		Engine.VoiceInfo v = broken.isEmpty() ? Engine.find(engine.voices(), lang, country, variant) : null;
		return v == null ? null : v.name;
	}

	@Override
	protected void onStop() {
		engine.stop();
	}

	/** Speech is short bursts of work that someone is waiting for: give the thread that makes it an audio thread's priority. */
	private void raisePriority() {
		long thread = Thread.currentThread().getId();
		if (thread == raisedThread)
			return;
		raisedThread = thread;
		try {
			Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
		} catch (RuntimeException e) {
			// not allowed on this phone: the normal priority does
		}
	}

	@Override
	protected void onSynthesizeText(SynthesisRequest request, final SynthesisCallback callback) {
		final long begun = System.nanoTime();
		final int number = ++requests;
		final long[] first = {0};
		final int[] frames = {0};
		String voiceName = "", outcome;
		int rate = 22050, result = -1;
		CharSequence text = request.getCharSequenceText();
		if (text == null)
			text = "";
		try {
			raisePriority();
			Engine.VoiceInfo voice = Engine.byName(engine.voices(), request.getVoiceName());
			if (voice == null)
				voice = Engine.find(engine.voices(), request.getLanguage(), request.getCountry(), request.getVariant());
			// A request for a language the Echo does not have is still spoken: a voice
			// that reads another language badly helps more than a phone that is silent.
			if (voice == null)
				voice = current;
			voiceName = voice.name;
			Engine.Prefs prefs = prefs(this);
			DebugLog.setEnabled(!"false".equals(prefs.get(DEBUG_LOG_KEY, "true")));
			rate = Engine.sampleRate(prefs);
			if (!broken.isEmpty()) {
				// tell the asking app, so that a screen reader can change to another engine
				if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) == TextToSpeech.SUCCESS)
					callback.error(TextToSpeech.ERROR_SYNTHESIS);
				outcome = "ERROR: the engine's native code did not load";
			} else if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) {
				outcome = "stopped before it began";
			} else {
				final int most = Math.max(callback.getMaxBufferSize(), 2) & ~1;
				final boolean ranges = Build.VERSION.SDK_INT >= 26;
				synchronized (speakingLock) {
					speaking = callback;
				}
				watchdog.begin();
				try {
					result = engine.speak(text, voice, request.getSpeechRate(), request.getPitch(), ranges, prefs, new Engine.Output() {
						@Override
						public boolean audio(byte[] data, int length) {
							if (speaking != callback)
								return true; // answered by emulatorHung
							watchdog.out();
							try {
								if (first[0] == 0)
									first[0] = System.nanoTime();
								for (int at = 0; at < length;) {
									int n = Math.min(most, length - at);
									if (callback.audioAvailable(data, at, n) != TextToSpeech.SUCCESS)
										return true; // stopped
									at += n;
								}
								frames[0] += length / 2;
								return false;
							} finally {
								watchdog.in();
							}
						}

						@Override
						public void range(int sample, int start, int end) {
							if (ranges && speaking == callback)
								callback.rangeStart(sample, start, end);
						}
					});
				} finally {
					if (watchdog.end())
						result = -9;
				}
				boolean mine;
				synchronized (speakingLock) {
					mine = speaking == callback;
					speaking = null;
				}
				if (!mine) {
					outcome = "ERROR: hung, answered by the watchdog";
				} else if (result < 0) {
					callback.error(TextToSpeech.ERROR_SYNTHESIS);
					outcome = result == -9 ? "ERROR: stuck, stopped by the watchdog"
						: "ERROR " + result + " from the emulator" + (engine.bootError().isEmpty() ? "" : ": " + engine.bootError());
				} else {
					callback.done();
					outcome = result == 1 ? "stopped" : "done";
				}
			}
		} catch (Throwable t) {
			DebugLog.error("request " + number + " failed", t);
			outcome = "ERROR: " + t;
			synchronized (speakingLock) {
				if (speaking == callback)
					speaking = null;
			}
			if (answered != callback) {
				try {
					if (!callback.hasStarted())
						callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1);
					callback.error(TextToSpeech.ERROR_SYNTHESIS);
				} catch (Throwable ignored) {
					// Android ends the request itself
				}
			}
		}
		if (DebugLog.enabled())
			logRequest(request, number, text.length(), voiceName, begun, first[0], frames[0], rate, outcome);
	}

	/** How long a request may work without giving sound before the watchdog stops it. The desktop test shortens it. */
	protected long stuckMs() {
		return STUCK_MS;
	}

	/** How long the emulator may keep a request after the watchdog stopped it. The desktop test shortens it. */
	protected long hungMs() {
		return HUNG_MS;
	}

	/**
	 * The watchdog stopped the emulator, and it still has not given the request back:
	 * it is caught in a loop that does not look at its stop flag. Android's speaking
	 * thread stays blocked, and every later request would wait behind it, so the phone
	 * would stay silent until the app ends. So the request is answered with an error
	 * now (a screen reader then knows), the log is written, and the app's process
	 * ends. Android starts the service again for the next request.
	 */
	private void emulatorHung() {
		DebugLog.log("WATCHDOG: the emulator still has the request " + hungMs() / 1000
			+ " seconds after it was stopped; the request ends with an error, and the app ends so that Android starts it again");
		SynthesisCallback c;
		synchronized (speakingLock) {
			c = speaking;
			speaking = null;
			answered = c;
		}
		if (c != null) {
			// Android's own thread would call done() after an error once onSynthesizeText
			// returns; that thread is blocked, so done() is called here.
			try {
				c.error(TextToSpeech.ERROR_SYNTHESIS);
				c.done();
			} catch (Throwable t) {
				DebugLog.error("the hung request could not be answered", t);
			}
		}
		DebugLog.flush(1000);
		endProcess();
	}

	/** Ends the app's process (time for the answer to reach the asking app first). The desktop test replaces it. */
	protected void endProcess() {
		try {
			Thread.sleep(300);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		Process.killProcess(Process.myPid());
	}

	/** One line for a request: never its words, only how many characters it had. */
	private void logRequest(SynthesisRequest request, int number, int chars, String voiceName, long begun, long first, int frames, int rate,
		String outcome) {
		StringBuilder line = new StringBuilder("speak #").append(number).append(": ").append(chars).append(" characters, language ")
			.append(request.getLanguage()).append('-').append(request.getCountry()).append(", voice asked ").append(request.getVoiceName())
			.append(", used ").append(voiceName).append(", rate ").append(request.getSpeechRate()).append(", pitch ").append(request.getPitch());
		final Phone p = phone();
		if (p != null) {
			try {
				String who = p.caller(this, request);
				if (!who.isEmpty())
					line.append(", ").append(who);
			} catch (Throwable t) {
				// not important enough to lose the line for
			}
		}
		long now = System.nanoTime();
		line.append("; ");
		if (first != 0)
			line.append("first sound after ").append((first - begun) / 1000000).append(" ms, ");
		line.append(frames * 1000L / Math.max(rate, 1)).append(" ms of sound, ").append((now - begun) / 1000000).append(" ms in all: ").append(outcome);
		DebugLog.log(line.toString());
		if (p != null) {
			final Context context = this;
			later(new Runnable() {
				@Override
				public void run() {
					String v = p.volumesIfChanged(context);
					if (v != null)
						DebugLog.log(v);
				}
			});
		}
	}
}
