package io.github.joshknnd1982.echogppc;

/**
 * The emulator (engine/src/echotalk.h) as Java methods; the native side is
 * android/jni/echo_jni.c. A handle is one emulator, and a process can hold only
 * one at a time. One thread at a time for each handle, except cancel, which any
 * thread may call while the handle is open.
 *
 * No Android classes are used here: the same code runs in a desktop Java for tests.
 */
public final class NativeEcho {
	/** Where the audio and the marks of the call in progress go. */
	public interface Sink {
		/** 16-bit mono samples, low byte first, in data[0..length). Return true to stop. */
		boolean audio(byte[] data, int length);

		/** The mark with this number belongs at this sample of the call's audio. */
		void mark(int id, int sample);
	}

	/** What {@link #set} sets. Speed and clock are in thousandths, gain in 256ths. */
	public static final int SAMPLE_RATE = 0, SPEED = 1, CLOCK = 2, PITCH = 3, MONOTONE = 4, VOLUME = 5, WORD_DELAY = 6,
		COMPRESSED = 7, FRAME_RATE = 8, CHUNK = 9, REPEAT_FILTER = 10, PUNCTUATION = 11, LETTER_MODE = 12, GAIN = 13,
		SETTINGS = 14;

	/** Why the native code could not be loaded; "" when it is loaded. */
	private static final String LOAD_ERROR;

	static {
		String why = "";
		try {
			System.loadLibrary("echogppc");
		} catch (Throwable t) {
			// the app still starts and says so: the settings screen, the voice check and
			// every request then tell Android that this engine cannot speak
			why = String.valueOf(t);
		}
		LOAD_ERROR = why;
	}

	/** "" when the native code is loaded; else why it could not be. Never throws. */
	public static String loadError() {
		return LOAD_ERROR;
	}

	private NativeEcho() {
	}

	/** Boot an emulator from the two Textalker files. 0 when it cannot; {@link #error} says why. */
	public static native long open(byte[] loader, byte[] object);

	public static native String error();

	public static native void close(long handle);

	/** The Textalker version the files hold, such as "3.1.3". */
	public static native String version(long handle);

	public static native int set(long handle, int what, int value);

	/**
	 * Speak UTF-8 text; the audio comes in blocks of this many samples. 0 when all
	 * was spoken, 1 when stopped, a negative number when the emulator failed.
	 */
	public static native int speak(long handle, byte[] utf8, int block, Sink sink);

	/** Stop the speak in progress. Any thread; returns at once. */
	public static native void cancel(long handle);

	/** The emulated program ran away: close this handle and open a new one. */
	public static native boolean faulted(long handle);
}
