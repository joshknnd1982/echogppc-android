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
 */
public class TtsService extends TextToSpeechService {
	private static Engine shared;

	private Engine engine;
	private volatile Engine.VoiceInfo current;
	private ExecutorService loader;
	private long raisedThread = -1;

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

	/** The voice that follows the app's own choice of Textalker version. */
	public static Engine.VoiceInfo defaultVoice(Engine engine) {
		return engine.voices().get(0);
	}

	@Override
	public void onCreate() {
		// before super.onCreate, which already asks for the default language
		engine = engine(this);
		loader = Executors.newSingleThreadExecutor();
		current = defaultVoice(engine);
		super.onCreate();
		prepare(current);
	}

	@Override
	public void onDestroy() {
		engine.stop();
		loader.shutdown();
		super.onDestroy();
	}

	/** Boot the emulator on another thread, so that the first speech need not wait for it. */
	private void prepare(final Engine.VoiceInfo voice) {
		final Engine.Prefs prefs = prefs(this);
		try {
			loader.execute(new Runnable() {
				@Override
				public void run() {
					engine.prepare(voice, prefs);
				}
			});
		} catch (RuntimeException e) {
			// shutting down: nothing to boot for
		}
	}

	@Override
	protected int onIsLanguageAvailable(String lang, String country, String variant) {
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
		int result = Engine.available(engine.voices(), lang, country, variant);
		if (result >= 0) {
			Engine.VoiceInfo v = Engine.find(engine.voices(), lang, country, variant);
			if (v != null) {
				current = v;
				prepare(v);
			}
		}
		return result;
	}

	@Override
	public List<Voice> onGetVoices() {
		List<Voice> out = new ArrayList<Voice>();
		for (Engine.VoiceInfo v : engine.voices())
			out.add(new Voice(v.name, v.locale, Voice.QUALITY_NORMAL, Voice.LATENCY_VERY_LOW, false, new HashSet<String>()));
		return out;
	}

	@Override
	public int onIsValidVoiceName(String name) {
		return Engine.byName(engine.voices(), name) != null ? TextToSpeech.SUCCESS : TextToSpeech.ERROR;
	}

	@Override
	public int onLoadVoice(String name) {
		Engine.VoiceInfo v = Engine.byName(engine.voices(), name);
		if (v == null)
			return TextToSpeech.ERROR;
		current = v;
		prepare(v);
		return TextToSpeech.SUCCESS;
	}

	@Override
	public String onGetDefaultVoiceNameFor(String lang, String country, String variant) {
		Engine.VoiceInfo v = Engine.find(engine.voices(), lang, country, variant);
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
		raisePriority();
		Engine.VoiceInfo voice = Engine.byName(engine.voices(), request.getVoiceName());
		if (voice == null)
			voice = Engine.find(engine.voices(), request.getLanguage(), request.getCountry(), request.getVariant());
		// A request for a language the Echo does not have is still spoken: a voice
		// that reads another language badly helps more than a phone that is silent.
		if (voice == null)
			voice = current;
		CharSequence text = request.getCharSequenceText();
		if (text == null)
			text = "";
		Engine.Prefs prefs = prefs(this);
		if (callback.start(Engine.sampleRate(prefs), AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS)
			return;
		final int most = Math.max(callback.getMaxBufferSize(), 2) & ~1;
		final boolean ranges = Build.VERSION.SDK_INT >= 26;
		int result = engine.speak(text, voice, request.getSpeechRate(), request.getPitch(), ranges, prefs, new Engine.Output() {
			@Override
			public boolean audio(byte[] data, int length) {
				for (int at = 0; at < length;) {
					int n = Math.min(most, length - at);
					if (callback.audioAvailable(data, at, n) != TextToSpeech.SUCCESS)
						return true; // stopped
					at += n;
				}
				return false;
			}

			@Override
			public void range(int sample, int start, int end) {
				if (ranges)
					callback.rangeStart(sample, start, end);
			}
		});
		if (result < 0)
			callback.error(TextToSpeech.ERROR_SYNTHESIS);
		else
			callback.done();
	}
}
