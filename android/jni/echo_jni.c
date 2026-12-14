/*
 * echo_jni.c - the Java side's door to the emulator (engine/src/echotalk.h).
 *
 * It implements the native methods of io.github.joshknnd1982.echogppc.NativeEcho.
 * A handle is the one emulator of the process. Audio and marks reach Java through
 * the Sink object given to speak(); they arrive on the calling thread, during that
 * call. cancel() may come from any thread.
 *
 * No Android headers: the same file runs in an Android app and in a desktop Java,
 * which is how it is tested without a phone (android/test/run_desktop.sh).
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>

#include "echotalk.h"

#define MAX_BLOCK 4096              /* samples in one block of audio */

typedef struct {
    echotalk *et;
    JNIEnv *env;        /* of the call in progress */
    jobject sink;       /* of the call in progress */
    jbyteArray buf;     /* global reference: carries a block of audio to Java */
    int gain;           /* 256 is as the chip made it */
    short work[MAX_BLOCK];
} Ctx;

static jmethodID g_audio, g_mark;
static char g_error[256];

static Ctx *ctx(jlong h) { return (Ctx *)(size_t)h; }

static int on_audio(void *user, const int16_t *samples, size_t count)
{
    Ctx *c = (Ctx *)user;
    JNIEnv *env = c->env;
    const int16_t *from = samples;
    jboolean stop;
    size_t i;

    if (env == NULL || c->sink == NULL)
        return 1;
    if (count > MAX_BLOCK)
        count = MAX_BLOCK;          /* cannot happen: the block size is ours */
    if (c->gain != 256) {
        for (i = 0; i < count; i++) {
            int v = (samples[i] * c->gain) / 256;
            c->work[i] = (short)(v > 32767 ? 32767 : v < -32768 ? -32768 : v);
        }
        from = c->work;
    }
    /* Android's audio is low byte first, and so is every processor it runs on */
    (*env)->SetByteArrayRegion(env, c->buf, 0, (jsize)(count * 2), (const jbyte *)from);
    stop = (*env)->CallBooleanMethod(env, c->sink, g_audio, c->buf, (jint)(count * 2));
    if ((*env)->ExceptionCheck(env))
        return 1;
    return stop ? 1 : 0;
}

static void on_mark(void *user, int index, size_t offset)
{
    Ctx *c = (Ctx *)user;
    JNIEnv *env = c->env;

    if (env == NULL || c->sink == NULL || (*env)->ExceptionCheck(env))
        return;
    (*env)->CallVoidMethod(env, c->sink, g_mark, (jint)index, (jint)offset);
}

/* Boot an emulator from the two Textalker images. 0 when it cannot: error() says why. */
static jlong JNICALL n_open(JNIEnv *env, jclass cls, jbyteArray loader, jbyteArray object)
{
    Ctx *c;
    jbyte *l, *o;
    jbyteArray local;

    (void)cls;
    g_error[0] = 0;
    if (loader == NULL || object == NULL) {
        strcpy(g_error, "no Textalker files");
        return 0;
    }
    c = (Ctx *)calloc(1, sizeof *c);
    if (c == NULL)
        return 0;
    c->gain = 256;
    l = (*env)->GetByteArrayElements(env, loader, NULL);
    o = (*env)->GetByteArrayElements(env, object, NULL);
    if (l != NULL && o != NULL)
        c->et = echotalk_create_mem((const uint8_t *)l, (size_t)(*env)->GetArrayLength(env, loader),
            (const uint8_t *)o, (size_t)(*env)->GetArrayLength(env, object), g_error, sizeof g_error);
    if (l != NULL)
        (*env)->ReleaseByteArrayElements(env, loader, l, JNI_ABORT);
    if (o != NULL)
        (*env)->ReleaseByteArrayElements(env, object, o, JNI_ABORT);
    local = c->et != NULL ? (*env)->NewByteArray(env, MAX_BLOCK * 2) : NULL;
    if (local != NULL) {
        c->buf = (jbyteArray)(*env)->NewGlobalRef(env, local);
        (*env)->DeleteLocalRef(env, local);
    }
    if (c->buf == NULL) {
        if (c->et != NULL)
            echotalk_destroy(c->et);
        free(c);
        return 0;
    }
    return (jlong)(size_t)c;
}

static jstring JNICALL n_error(JNIEnv *env, jclass cls)
{
    (void)cls;
    return (*env)->NewStringUTF(env, g_error);
}

static void JNICALL n_close(JNIEnv *env, jclass cls, jlong h)
{
    Ctx *c = ctx(h);

    (void)cls;
    if (c == NULL)
        return;
    echotalk_destroy(c->et);
    (*env)->DeleteGlobalRef(env, c->buf);
    free(c);
}

/* The Textalker version the images hold, such as "3.1.3". */
static jstring JNICALL n_version(JNIEnv *env, jclass cls, jlong h)
{
    const char *v = h ? echotalk_version(ctx(h)->et) : NULL;

    (void)cls;
    return (*env)->NewStringUTF(env, v != NULL ? v : "");
}

/* The numbers of NativeEcho's constants. Speed and clock are in thousandths. */
static jint JNICALL n_set(JNIEnv *env, jclass cls, jlong h, jint what, jint value)
{
    echotalk *et;

    (void)env; (void)cls;
    if (!h)
        return -1;
    et = ctx(h)->et;
    switch (what) {
    case 0: return echotalk_set_sample_rate(et, (unsigned)value);
    case 1: return echotalk_set_speed(et, value / 1000.0);
    case 2: return echotalk_set_clock_multiplier(et, value / 1000.0);
    case 3: return echotalk_set_pitch(et, value);
    case 4: return echotalk_set_flat(et, value);
    case 5: return echotalk_set_volume(et, value);
    case 6: return echotalk_set_word_delay(et, value);
    case 7: return echotalk_set_compressed(et, value);
    case 8: return echotalk_set_frame_rate(et, value);
    case 9: return echotalk_set_chunk_size(et, (unsigned)value);
    case 10: return echotalk_set_repeat_filter(et, value);
    case 11: return echotalk_set_punctuation(et, value);
    case 12: return echotalk_set_letter_mode(et, value);
    case 13: ctx(h)->gain = value < 0 ? 0 : value > 256 * 16 ? 256 * 16 : value; return 0;
    }
    return -1;
}

/*
 * Speak text (UTF-8, may hold the driver's own index marks). The audio comes
 * in blocks of `block` samples. 0 when all of it was spoken, 1 when it was
 * stopped, a negative number when the emulator failed.
 */
static jint JNICALL n_speak(JNIEnv *env, jclass cls, jlong h, jbyteArray utf8, jint block, jobject sink)
{
    Ctx *c = ctx(h);
    echotalk_sink out;
    jsize len;
    char *text;
    jint r;

    (void)cls;
    if (c == NULL || utf8 == NULL || sink == NULL)
        return -1;
    len = (*env)->GetArrayLength(env, utf8);
    if (len == 0)
        return 0;
    text = (char *)malloc((size_t)len + 1);
    if (text == NULL)
        return -3;
    (*env)->GetByteArrayRegion(env, utf8, 0, len, (jbyte *)text);
    text[len] = 0;
    out.audio = on_audio;
    out.mark = on_mark;
    out.user = c;
    out.block = (size_t)(block < 16 ? 16 : block > MAX_BLOCK ? MAX_BLOCK : block);
    c->env = env;
    c->sink = sink;
    r = echotalk_speak(c->et, text) == 0 ? echotalk_stream(c->et, &out) : -1;
    c->env = NULL;
    c->sink = NULL;
    free(text);
    return r;
}

static void JNICALL n_cancel(JNIEnv *env, jclass cls, jlong h)
{
    (void)env; (void)cls;
    if (h)
        echotalk_cancel(ctx(h)->et);
}

/* The emulated program ran away or the emulator ran out of memory: boot a new one. */
static jboolean JNICALL n_faulted(JNIEnv *env, jclass cls, jlong h)
{
    (void)env; (void)cls;
    return (jboolean)(h ? echotalk_faulted(ctx(h)->et) != 0 : 1);
}

#define SINK "Lio/github/joshknnd1982/echogppc/NativeEcho$Sink;"

static JNINativeMethod g_methods[] = {
    {"open", "([B[B)J", (void *)n_open},
    {"error", "()Ljava/lang/String;", (void *)n_error},
    {"close", "(J)V", (void *)n_close},
    {"version", "(J)Ljava/lang/String;", (void *)n_version},
    {"set", "(JII)I", (void *)n_set},
    {"speak", "(J[BI" SINK ")I", (void *)n_speak},
    {"cancel", "(J)V", (void *)n_cancel},
    {"faulted", "(J)Z", (void *)n_faulted}
};

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved)
{
    JNIEnv *env = NULL;
    jclass cls, sink;

    (void)reserved;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK)
        return JNI_ERR;
    cls = (*env)->FindClass(env, "io/github/joshknnd1982/echogppc/NativeEcho");
    sink = (*env)->FindClass(env, "io/github/joshknnd1982/echogppc/NativeEcho$Sink");
    if (cls == NULL || sink == NULL)
        return JNI_ERR;
    g_audio = (*env)->GetMethodID(env, sink, "audio", "([BI)Z");
    g_mark = (*env)->GetMethodID(env, sink, "mark", "(II)V");
    if (g_audio == NULL || g_mark == NULL)
        return JNI_ERR;
    if ((*env)->RegisterNatives(env, cls, g_methods, (jint)(sizeof g_methods / sizeof g_methods[0])) != 0)
        return JNI_ERR;
    return JNI_VERSION_1_6;
}
