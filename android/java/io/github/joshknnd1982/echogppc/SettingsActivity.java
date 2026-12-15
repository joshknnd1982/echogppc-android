package io.github.joshknnd1982.echogppc;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The settings of the engine: a plain list that a screen reader reads top to
 * bottom. Numbers are typed, choices are picked from a list, switches are check
 * boxes; each line says its value and what it does. Built from Engine.settings().
 * The old preference classes of Android are used on purpose: they need no extra
 * library, work from Android 5 on, and TalkBack reads them as it reads Android's
 * own settings. The last part is the debug log: on or off, send it, save it to a
 * file, clear it.
 */
@SuppressWarnings("deprecation")
public class SettingsActivity extends PreferenceActivity {
	private static final int SAVE_LOG = 3;
	/** What fits in a message to an e-mail or chat app (Android refuses much bigger ones). */
	private static final int SEND_CHARS = 180000;
	private Engine engine;
	private TextToSpeech tts;
	private boolean ttsReady;

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		TtsService.openLog(this);
		engine = TtsService.engine(this);
		setTitle(engine.name());
		// where the service reads the settings, also before the phone's first unlock
		if (Build.VERSION.SDK_INT >= 24)
			getPreferenceManager().setStorageDeviceProtected();
		if (!TtsService.loadError().isEmpty()) {
			buildBroken();
			return;
		}
		build();
	}

	/** When the engine's native code did not load: say so, and keep the debug log within reach. */
	private void buildBroken() {
		PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(this);
		setPreferenceScreen(screen);
		Preference what = new Preference(this);
		what.setTitle("The engine did not load on this phone");
		what.setSummary("Please send the debug log to the maker, with the phone's name and Android version.");
		what.setSelectable(false);
		screen.addPreference(what);
		addLog(screen);
	}

	@Override
	protected void onDestroy() {
		if (tts != null)
			tts.shutdown();
		super.onDestroy();
	}

	private void say(String message) {
		Toast.makeText(this, message, Toast.LENGTH_LONG).show();
	}

	private SharedPreferences stored() {
		return PreferenceManager.getDefaultSharedPreferences(TtsService.storage(this));
	}

	private void build() {
		PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(this);
		setPreferenceScreen(screen);

		PreferenceCategory use = new PreferenceCategory(this);
		use.setTitle("Use");
		screen.addPreference(use);
		use.addPreference(action("Speak a test sentence", "Speaks with this engine and these settings.", new Runnable() {
			@Override
			public void run() {
				test();
			}
		}));
		use.addPreference(action("Android's text-to-speech settings",
			"Opens the place where you make " + engine.name() + " the voice of the phone.", new Runnable() {
				@Override
				public void run() {
					try {
						startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
					} catch (RuntimeException e) {
						say("Open Settings, then Accessibility, then Text-to-speech output.");
					}
				}
			}));

		PreferenceCategory voice = new PreferenceCategory(this);
		voice.setTitle("Voice");
		screen.addPreference(voice);
		for (Engine.Setting s : engine.settings())
			voice.addPreference(preference(s));

		PreferenceCategory more = new PreferenceCategory(this);
		more.setTitle("More");
		screen.addPreference(more);
		more.addPreference(action("Reset the settings", "Everything goes back to its first value.", new Runnable() {
			@Override
			public void run() {
				stored().edit().clear().commit();
				build();
				say("The settings are reset.");
			}
		}));
		addLog(screen);
		String version = "";
		try {
			version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
		} catch (Exception e) {
			version = "";
		}
		Preference about = new Preference(this);
		about.setTitle("About " + engine.name());
		about.setSummary("Version " + version + ". The Echo speech synthesizer of the Apple 2, as an Android voice: an emulated 6502 "
			+ "processor runs the Echo's own Textalker program, which drives an emulated TMS5220 speech chip. Emulator: EchoTalk by "
			+ "Jayson Smith. Textalker is the work of Street Electronics. Free software; the source is on GitHub, joshknnd1982, "
			+ "echogppc-android.");
		about.setSelectable(false);
		more.addPreference(about);
	}

	/** The debug log's own part of the screen. */
	private void addLog(PreferenceScreen screen) {
		PreferenceCategory log = new PreferenceCategory(this);
		log.setTitle("Debug log");
		screen.addPreference(log);
		CheckBoxPreference keep = new CheckBoxPreference(this);
		keep.setKey(TtsService.DEBUG_LOG_KEY);
		keep.setTitle("Keep a debug log");
		keep.setSummary("Writes down what the engine does, without the words it speaks, so that a fault can be found. "
			+ "The log stays on this phone unless you send it.");
		keep.setDefaultValue(Boolean.TRUE);
		keep.setPersistent(true);
		keep.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
			@Override
			public boolean onPreferenceChange(Preference preference, Object value) {
				DebugLog.setEnabled(Boolean.TRUE.equals(value));
				return true;
			}
		});
		log.addPreference(keep);
		log.addPreference(action("Send the debug log", "Shares the log, with a report of this phone, to an e-mail or chat app you choose.",
			new Runnable() {
				@Override
				public void run() {
					sendLog();
				}
			}));
		log.addPreference(action("Save the debug log to a file", "Writes the whole log, with a report of this phone, to a text file you choose.",
			new Runnable() {
				@Override
				public void run() {
					try {
						startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
							.putExtra(Intent.EXTRA_TITLE, "echo-gppc-debug-log-" + new SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(new Date())
								+ ".txt"), SAVE_LOG);
					} catch (RuntimeException e) {
						say("This phone has no file picker. Send the log instead.");
					}
				}
			}));
		log.addPreference(action("Clear the debug log", "Deletes what the log holds so far.", new Runnable() {
			@Override
			public void run() {
				DebugLog.clear();
				say("The debug log is cleared.");
			}
		}));
	}

	/** The report of the phone as it is now, then the log. */
	private String logText(int maxChars) {
		StringBuilder out = new StringBuilder();
		TtsService.Phone phone = TtsService.phone();
		if (phone != null) {
			try {
				out.append(phone.report(this, engine)).append("\n\n");
			} catch (Throwable t) {
				out.append("report failed: ").append(t).append("\n\n");
			}
		}
		if (!DebugLog.trouble().isEmpty())
			out.append("The log could not always be written: ").append(DebugLog.trouble()).append("\n\n");
		out.append(DebugLog.read(maxChars - out.length()));
		return out.toString();
	}

	private void sendLog() {
		DebugLog.log("the user sends the debug log");
		Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, engine.name() + " debug log")
			.putExtra(Intent.EXTRA_TEXT, logText(SEND_CHARS));
		try {
			startActivity(Intent.createChooser(send, "Send the debug log"));
		} catch (RuntimeException e) {
			say("No app on this phone can send it. Save it to a file instead.");
		}
	}

	@Override
	protected void onActivityResult(int request, int result, Intent data) {
		super.onActivityResult(request, result, data);
		if (request != SAVE_LOG || result != RESULT_OK || data == null || data.getData() == null)
			return;
		Uri uri = data.getData();
		try {
			DebugLog.log("the user saves the debug log to a file");
			OutputStream out = getContentResolver().openOutputStream(uri);
			try {
				out.write(logText(4 * DebugLog.MAX_BYTES).getBytes(StandardCharsets.UTF_8));
			} finally {
				out.close();
			}
			say("The debug log was saved.");
		} catch (Exception e) {
			say("That did not work: " + e.getMessage());
		}
	}

	private Preference action(String title, String summary, final Runnable run) {
		Preference p = new Preference(this);
		p.setTitle(title);
		p.setSummary(summary);
		p.setPersistent(false);
		p.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
			@Override
			public boolean onPreferenceClick(Preference preference) {
				run.run();
				return true;
			}
		});
		return p;
	}

	private static String label(Engine.Setting s, String value) {
		for (int i = 0; i < s.values.length; i++)
			if (s.values[i].equals(value))
				return s.labels[i];
		return value;
	}

	private static String summary(Engine.Setting s, String value) {
		switch (s.type) {
		case Engine.Setting.NUMBER:
			return value + ". " + s.help + " From " + s.min + " to " + s.max + ".";
		case Engine.Setting.CHOICE:
			return label(s, value) + ". " + s.help;
		default:
			return s.help;
		}
	}

	private Preference preference(final Engine.Setting s) {
		final Preference p;
		String now;
		if (s.type == Engine.Setting.SWITCH) {
			CheckBoxPreference box = new CheckBoxPreference(this);
			box.setDefaultValue(Boolean.valueOf(s.def));
			p = box;
			now = s.def;
		} else if (s.type == Engine.Setting.CHOICE) {
			ListPreference list = new ListPreference(this);
			list.setEntries(s.labels);
			list.setEntryValues(s.values);
			list.setDefaultValue(s.def);
			list.setDialogTitle(s.title);
			p = list;
			now = stored().getString(s.key, s.def);
		} else {
			EditTextPreference edit = new EditTextPreference(this);
			edit.setDefaultValue(s.def);
			edit.setDialogTitle(s.title);
			edit.setDialogMessage(s.help + " Type a number from " + s.min + " to " + s.max + ".");
			edit.getEditText().setInputType(InputType.TYPE_CLASS_NUMBER);
			edit.getEditText().setSelectAllOnFocus(true);
			p = edit;
			now = stored().getString(s.key, s.def);
		}
		p.setKey(s.key);
		p.setTitle(s.title);
		p.setPersistent(true);
		p.setSummary(summary(s, now));
		p.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
			@Override
			public boolean onPreferenceChange(Preference preference, Object value) {
				String text = String.valueOf(value);
				if (s.type == Engine.Setting.NUMBER) {
					int number;
					try {
						number = Integer.parseInt(text.trim());
					} catch (NumberFormatException e) {
						number = s.min - 1;
					}
					if (number < s.min || number > s.max) {
						say(s.title + ": type a number from " + s.min + " to " + s.max + ".");
						return false;
					}
				}
				preference.setSummary(summary(s, text));
				DebugLog.log("setting " + s.key + " = " + text);
				return true;
			}
		});
		return p;
	}

	/** Speak a sentence with this engine, whatever the phone's own voice is. */
	private void test() {
		if (tts != null && ttsReady) {
			speakTest();
			return;
		}
		if (tts != null)
			return; // still starting
		tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
			@Override
			public void onInit(int status) {
				if (status != TextToSpeech.SUCCESS) {
					say("The engine did not start.");
					tts = null;
					return;
				}
				ttsReady = true;
				speakTest();
			}
		}, getPackageName());
	}

	private void speakTest() {
		Engine.VoiceInfo v = TtsService.defaultVoice(engine);
		tts.setLanguage(v.locale);
		tts.speak(engine.sampleText(v), TextToSpeech.QUEUE_FLUSH, null, "test");
	}
}
