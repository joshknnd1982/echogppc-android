package io.github.joshknnd1982.ttstester;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * TTS Tester: type text, pick any speech engine that is installed, a voice, a
 * speech rate, a pitch and a volume, and press Play. The status line then says
 * what happened and how long the engine took to make its first sound.
 *
 * Accessibility: only Android's own controls, each with a visible label that
 * TalkBack reads with it; one column in reading order; nothing depends on colour,
 * on time or on a gesture; the status line is a polite live region.
 */
public class MainActivity extends Activity {
	private static final int[] RATES = {25, 50, 75, 100, 125, 150, 175, 200, 250, 300, 350, 400, 500, 600};
	private static final int[] PITCHES = {25, 50, 75, 100, 125, 150, 175, 200, 300, 400};
	private static final int[] VOLUMES = {10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
	private static final String STATE_ENGINE = "engine", STATE_VOICE = "voice", STATE_RATE = "rate", STATE_PITCH = "pitch",
		STATE_VOLUME = "volume", STATE_TEXT = "text";

	private EditText text;
	private Spinner engineBox, voiceBox, rateBox, pitchBox, volumeBox;
	private Button speak, stop;
	private TextView status, details;

	private final List<TextToSpeech.EngineInfo> engines = new ArrayList<TextToSpeech.EngineInfo>();
	private final List<Voice> voices = new ArrayList<Voice>();
	private String defaultEngine = "";

	private TextToSpeech tts;
	/** Counts the engines started, so that the answer of one that was replaced is ignored. */
	private int generation;
	private boolean ready;
	private String wantedEngine, wantedVoice;
	private boolean restoring;

	/** Of the request in progress. Written on the main thread and on the engine's threads. */
	private volatile String lastId = "";
	private volatile long askedAt, startedAt, firstAudioAt;
	private volatile int sampleRate, frameBytes, audioBytes, pieces, piecesDone;
	private int requests;

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		setContentView(R.layout.main);
		text = (EditText) findViewById(R.id.text);
		engineBox = (Spinner) findViewById(R.id.engine);
		voiceBox = (Spinner) findViewById(R.id.voice);
		rateBox = (Spinner) findViewById(R.id.rate);
		pitchBox = (Spinner) findViewById(R.id.pitch);
		volumeBox = (Spinner) findViewById(R.id.volume);
		speak = (Button) findViewById(R.id.speak);
		stop = (Button) findViewById(R.id.stop);
		status = (TextView) findViewById(R.id.status);
		details = (TextView) findViewById(R.id.details);

		SharedPreferences kept = getPreferences(MODE_PRIVATE);
		fill(rateBox, percents(RATES, "normal speed"), indexOf(RATES, kept.getInt(STATE_RATE, 100)));
		fill(pitchBox, percents(PITCHES, "normal pitch"), indexOf(PITCHES, kept.getInt(STATE_PITCH, 100)));
		fill(volumeBox, percents(VOLUMES, "full volume"), indexOf(VOLUMES, kept.getInt(STATE_VOLUME, 100)));
		if (state == null)
			text.setText(kept.getString(STATE_TEXT, getString(R.string.sample_text)));
		wantedEngine = state != null ? state.getString(STATE_ENGINE) : kept.getString(STATE_ENGINE, null);
		wantedVoice = state != null ? state.getString(STATE_VOICE) : kept.getString(STATE_VOICE, null);

		speak.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				speak();
			}
		});
		stop.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				if (tts != null)
					tts.stop();
				lastId = "";
				say("Stopped.", true);
			}
		});
		findViewById(R.id.settings).setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				try {
					startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
				} catch (RuntimeException e) {
					say("Open Settings, then Accessibility, then Text-to-speech output.", true);
				}
			}
		});
		engineBox.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
			@Override
			public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
				if (restoring || position < 0 || position >= engines.size())
					return;
				String name = engines.get(position).name;
				if (!name.equals(wantedEngine)) {
					wantedEngine = name;
					wantedVoice = null;
					start(name);
				}
			}

			@Override
			public void onNothingSelected(AdapterView<?> parent) {
			}
		});
		voiceBox.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
			@Override
			public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
				if (!restoring)
					wantedVoice = position >= 1 && position <= voices.size() ? voices.get(position - 1).getName() : null;
			}

			@Override
			public void onNothingSelected(AdapterView<?> parent) {
			}
		});

		speak.setEnabled(false);
		say("Looking for speech engines.", false);
		findEngines();
	}

	@Override
	protected void onSaveInstanceState(Bundle state) {
		super.onSaveInstanceState(state);
		state.putString(STATE_ENGINE, wantedEngine);
		state.putString(STATE_VOICE, wantedVoice);
	}

	@Override
	protected void onPause() {
		super.onPause();
		String typed = text.getText().toString();
		getPreferences(MODE_PRIVATE).edit().putString(STATE_ENGINE, wantedEngine).putString(STATE_VOICE, wantedVoice)
			.putInt(STATE_RATE, RATES[pick(rateBox, RATES.length)]).putInt(STATE_PITCH, PITCHES[pick(pitchBox, PITCHES.length)])
			.putInt(STATE_VOLUME, VOLUMES[pick(volumeBox, VOLUMES.length)])
			.putString(STATE_TEXT, typed.length() <= 20000 ? typed : typed.substring(0, 20000)).apply();
	}

	@Override
	protected void onDestroy() {
		generation++;
		if (tts != null) {
			tts.stop();
			tts.shutdown();
			tts = null;
		}
		super.onDestroy();
	}

	// ---- small helpers -------------------------------------------------------------------

	private static String[] percents(int[] values, String normal) {
		String[] out = new String[values.length];
		for (int i = 0; i < values.length; i++)
			out[i] = values[i] == 100 ? "100 percent, " + normal : values[i] + " percent";
		return out;
	}

	private static int indexOf(int[] values, int value) {
		for (int i = 0; i < values.length; i++)
			if (values[i] == value)
				return i;
		return indexOf(values, 100);
	}

	private static int pick(Spinner box, int count) {
		int i = box.getSelectedItemPosition();
		return i < 0 || i >= count ? 0 : i;
	}

	private void fill(Spinner box, String[] items, int selected) {
		ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items);
		adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
		restoring = true;
		box.setAdapter(adapter);
		if (selected >= 0 && selected < items.length)
			box.setSelection(selected, false);
		restoring = false;
	}

	/**
	 * Show a message. Announced by TalkBack only when it is a result: the words
	 * "Speaking" must not be read over the speech that is being tested.
	 */
	private void say(String message, boolean announce) {
		status.setAccessibilityLiveRegion(announce ? View.ACCESSIBILITY_LIVE_REGION_POLITE : View.ACCESSIBILITY_LIVE_REGION_NONE);
		status.setText(message);
	}

	private String label(String engine) {
		for (TextToSpeech.EngineInfo e : engines)
			if (e.name.equals(engine))
				return e.label == null || e.label.isEmpty() ? e.name : e.label;
		return engine;
	}

	// ---- the engines ---------------------------------------------------------------------

	/** Ask Android which engines there are. Android answers through a TextToSpeech object of its default engine. */
	private void findEngines() {
		final int mine = ++generation;
		final TextToSpeech[] probe = new TextToSpeech[1];
		probe[0] = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
			@Override
			public void onInit(final int result) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (mine != generation || isFinishing()) {
							if (probe[0] != null)
								probe[0].shutdown();
							return;
						}
						enginesFound(probe[0], result);
					}
				});
			}
		});
	}

	private void enginesFound(TextToSpeech probe, int result) {
		engines.clear();
		try {
			engines.addAll(probe.getEngines());
			defaultEngine = probe.getDefaultEngine();
		} catch (RuntimeException e) {
			defaultEngine = "";
		}
		if (defaultEngine == null)
			defaultEngine = "";
		Collections.sort(engines, new Comparator<TextToSpeech.EngineInfo>() {
			@Override
			public int compare(TextToSpeech.EngineInfo a, TextToSpeech.EngineInfo b) {
				return String.valueOf(a.label).compareToIgnoreCase(String.valueOf(b.label));
			}
		});
		if (engines.isEmpty()) {
			probe.shutdown();
			fill(engineBox, new String[] {"No speech engine is installed"}, 0);
			fill(voiceBox, new String[] {"No voice"}, 0);
			details.setText("");
			say("No speech engine is installed on this phone. Install one, then open this app again.", true);
			return;
		}
		String[] labels = new String[engines.size()];
		int selected = -1, system = 0;
		for (int i = 0; i < labels.length; i++) {
			TextToSpeech.EngineInfo e = engines.get(i);
			boolean isDefault = e.name.equals(defaultEngine);
			labels[i] = label(e.name) + (isDefault ? ", the phone's own engine" : "");
			if (isDefault)
				system = i;
			if (e.name.equals(wantedEngine))
				selected = i;
		}
		if (selected < 0) {
			selected = system;
			wantedVoice = null;
		}
		wantedEngine = engines.get(selected).name;
		fill(engineBox, labels, selected);
		// the probe already is the default engine: keep it when that is the one wanted
		if (result == TextToSpeech.SUCCESS && wantedEngine.equals(defaultEngine)) {
			tts = probe;
			engineReady(wantedEngine);
		} else {
			probe.shutdown();
			start(wantedEngine);
		}
	}

	/** Connect to an engine. Its voices are listed when it answers. */
	private void start(final String engine) {
		final int mine = ++generation;
		ready = false;
		speak.setEnabled(false);
		if (tts != null) {
			tts.stop();
			tts.shutdown();
			tts = null;
		}
		fill(voiceBox, new String[] {"The engine's own choice"}, 0);
		voices.clear();
		details.setText("");
		say("Starting " + label(engine) + ".", false);
		final TextToSpeech[] made = new TextToSpeech[1];
		made[0] = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
			@Override
			public void onInit(final int result) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (mine != generation || isFinishing()) {
							if (made[0] != null && made[0] != tts)
								made[0].shutdown();
							return;
						}
						if (result != TextToSpeech.SUCCESS) {
							say(label(engine) + " did not start. Choose another engine.", true);
							return;
						}
						engineReady(engine);
					}
				});
			}
		}, engine);
		tts = made[0];
	}

	private void engineReady(String engine) {
		ready = true;
		tts.setOnUtteranceProgressListener(new Progress(generation));
		voices.clear();
		Voice own = null;
		try {
			Set<Voice> all = tts.getVoices();
			if (all != null)
				voices.addAll(all);
			own = tts.getDefaultVoice();
		} catch (RuntimeException e) {
			// some engines fail here; they still speak with their own choice of voice
		}
		Collections.sort(voices, new Comparator<Voice>() {
			@Override
			public int compare(Voice a, Voice b) {
				int c = display(a.getLocale()).compareToIgnoreCase(display(b.getLocale()));
				return c != 0 ? c : a.getName().compareToIgnoreCase(b.getName());
			}
		});
		String[] labels = new String[voices.size() + 1];
		labels[0] = "The engine's own choice";
		int selected = 0, offline = 0;
		for (int i = 0; i < voices.size(); i++) {
			Voice v = voices.get(i);
			Set<String> features = v.getFeatures();
			boolean missing = features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
			labels[i + 1] = display(v.getLocale()) + ", " + v.getName() + (v.isNetworkConnectionRequired() ? ", needs the internet" : "")
				+ (missing ? ", not installed" : "");
			if (!v.isNetworkConnectionRequired())
				offline++;
			if (v.getName().equals(wantedVoice))
				selected = i + 1;
		}
		if (selected == 0)
			wantedVoice = null;
		fill(voiceBox, labels, selected);
		StringBuilder about = new StringBuilder();
		about.append(label(engine)).append(". Package ").append(engine).append(". ");
		about.append(voices.size() == 1 ? "1 voice" : voices.size() + " voices");
		if (!voices.isEmpty() && offline != voices.size())
			about.append(", ").append(offline).append(" of them without the internet");
		about.append(". ");
		if (own != null)
			about.append("Its own choice of voice: ").append(display(own.getLocale())).append(", ").append(own.getName()).append(". ");
		about.append(engine.equals(defaultEngine) ? "This is the phone's own engine, the one TalkBack and other apps use."
			: "This is not the phone's own engine. Change that in Android's text-to-speech settings.");
		details.setText(about);
		speak.setEnabled(true);
		say(label(engine) + " is ready.", true);
	}

	private static String display(Locale locale) {
		if (locale == null)
			return "Unknown language";
		String name = locale.getDisplayName();
		return name == null || name.isEmpty() ? locale.toString() : name;
	}

	// ---- speaking ------------------------------------------------------------------------

	private void speak() {
		if (tts == null || !ready) {
			say("The engine is not ready yet.", true);
			return;
		}
		String all = text.getText().toString();
		if (all.trim().isEmpty()) {
			say("There is no text. Type some text first.", true);
			return;
		}
		int rate = RATES[pick(rateBox, RATES.length)], pitch = PITCHES[pick(pitchBox, PITCHES.length)],
			volume = VOLUMES[pick(volumeBox, VOLUMES.length)];
		int position = voiceBox.getSelectedItemPosition();
		try {
			Voice voice = position >= 1 && position <= voices.size() ? voices.get(position - 1) : tts.getDefaultVoice();
			if (voice != null)
				tts.setVoice(voice);
		} catch (RuntimeException e) {
			// the engine keeps the voice it has
		}
		tts.setSpeechRate(rate / 100f);
		tts.setPitch(pitch / 100f);
		Bundle params = new Bundle();
		params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume / 100f);

		// Android takes a limited length in one request: long text goes in pieces, cut at a blank
		int most = Math.max(200, TextToSpeech.getMaxSpeechInputLength() - 100);
		List<String> parts = new ArrayList<String>();
		for (int at = 0; at < all.length();) {
			int end = Math.min(all.length(), at + most);
			if (end < all.length()) {
				int blank = end;
				while (blank > at + most / 2 && !Character.isWhitespace(all.charAt(blank - 1)))
					blank--;
				if (blank > at + most / 2)
					end = blank;
			}
			parts.add(all.substring(at, end));
			at = end;
		}
		String id = "request" + (++requests);
		lastId = id;
		pieces = parts.size();
		piecesDone = 0;
		startedAt = firstAudioAt = 0;
		sampleRate = frameBytes = audioBytes = 0;
		askedAt = SystemClock.elapsedRealtime();
		int result = TextToSpeech.SUCCESS;
		for (int i = 0; i < parts.size() && result == TextToSpeech.SUCCESS; i++)
			result = tts.speak(parts.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, params, id + "/" + i);
		if (result != TextToSpeech.SUCCESS) {
			lastId = "";
			say("The engine did not take the text.", true);
			return;
		}
		say("Speaking with " + label(wantedEngine) + ".", false);
	}

	private static String reason(int code) {
		switch (code) {
		case TextToSpeech.ERROR_SYNTHESIS:
			return "it could not make the speech";
		case TextToSpeech.ERROR_SERVICE:
			return "the engine's service failed";
		case TextToSpeech.ERROR_OUTPUT:
			return "the sound output failed";
		case TextToSpeech.ERROR_NETWORK:
			return "it needs the internet and could not reach it";
		case TextToSpeech.ERROR_NETWORK_TIMEOUT:
			return "the internet answer took too long";
		case TextToSpeech.ERROR_INVALID_REQUEST:
			return "it does not accept this request: the voice, the language or the text";
		case TextToSpeech.ERROR_NOT_INSTALLED_YET:
			return "the voice is not installed yet";
		default:
			return "error number " + code;
		}
	}

	/** What the engine reports about a request. Called on threads of Android's, not on the main thread. */
	private final class Progress extends UtteranceProgressListener {
		private final int mine;

		Progress(int mine) {
			this.mine = mine;
		}

		private boolean current(String id) {
			String last = lastId;
			return mine == generation && id != null && !last.isEmpty() && id.startsWith(last + "/");
		}

		private void result(final String id, final String message) {
			runOnUiThread(new Runnable() {
				@Override
				public void run() {
					if (current(id) && !isFinishing())
						say(message, true);
				}
			});
		}

		@Override
		public void onStart(String id) {
			if (current(id) && startedAt == 0)
				startedAt = SystemClock.elapsedRealtime();
		}

		@Override
		public void onBeginSynthesis(String id, int sampleRateInHz, int audioFormat, int channelCount) {
			if (current(id) && sampleRate == 0) {
				sampleRate = sampleRateInHz;
				// bytes of one moment of sound: 1 for 8-bit, 4 for floating point, else 2; times the channels
				int sample = audioFormat == AudioFormat.ENCODING_PCM_8BIT ? 1 : audioFormat == AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2;
				frameBytes = sample * Math.max(1, channelCount);
			}
		}

		@Override
		public void onAudioAvailable(String id, byte[] audio) {
			if (!current(id))
				return;
			if (firstAudioAt == 0)
				firstAudioAt = SystemClock.elapsedRealtime();
			audioBytes += audio == null ? 0 : audio.length;
		}

		@Override
		public void onDone(String id) {
			if (!current(id) || ++piecesDone < pieces)
				return;
			StringBuilder message = new StringBuilder("Finished.");
			long first = firstAudioAt != 0 ? firstAudioAt : startedAt;
			if (first != 0)
				message.append(firstAudioAt != 0 ? " The engine made its first sound " : " Speech started ").append(first - askedAt)
					.append(" milliseconds after Play was pressed.");
			if (sampleRate > 0 && audioBytes > 0)
				message.append(" It made ").append(String.format(Locale.US, "%.1f", audioBytes / (double) Math.max(1, frameBytes) / sampleRate))
					.append(" seconds of sound at ").append(sampleRate).append(" hertz.");
			result(id, message.toString());
		}

		@Override
		public void onStop(String id, boolean interrupted) {
			// the Stop button already said so; a new Play has its own message
		}

		@Override
		@SuppressWarnings("deprecation")
		public void onError(String id) {
			result(id, "The engine reported an error.");
		}

		@Override
		public void onError(String id, int code) {
			result(id, "The engine reported an error: " + reason(code) + ".");
		}
	}
}
