package io.github.joshknnd1982.echogppc;

import android.content.Intent;
import android.content.SharedPreferences;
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

/**
 * The settings of the engine: a plain list that a screen reader reads top to
 * bottom. Numbers are typed, choices are picked from a list, switches are check
 * boxes; each line says its value and what it does. Built from Engine.settings().
 * The old preference classes of Android are used on purpose: they need no extra
 * library, work from Android 5 on, and TalkBack reads them as it reads Android's
 * own settings.
 */
@SuppressWarnings("deprecation")
public class SettingsActivity extends PreferenceActivity {
	private Engine engine;
	private TextToSpeech tts;
	private boolean ttsReady;

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		engine = TtsService.engine(this);
		setTitle(engine.name());
		// where the service reads the settings, also before the phone's first unlock
		if (Build.VERSION.SDK_INT >= 24)
			getPreferenceManager().setStorageDeviceProtected();
		build();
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
