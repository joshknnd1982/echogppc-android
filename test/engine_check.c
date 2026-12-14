/*
 * engine_check.c - does the Android port's emulator give the samples of upstream
 * EchoTalk, and does the same code give the same samples on ARM?
 *
 * One source, three uses (test/pc_compare.sh, test/arm_check.sh):
 *
 *   -DREF        built with engine/upstream/echotalk.c, the untouched library:
 *                every case through echotalk_read(), one line each.
 *   (default)    built with engine/src/echotalk.c, the port: the same cases
 *                through echotalk_read() and again through echotalk_stream(),
 *                then the cases only the port has (cancelling, punctuation).
 *   time         the port, timed (PC only; see timing()).
 *   arm          the port's short list for an emulated ARM processor (arm_cases()).
 *
 * A line is "<way> <voice> <case>: <samples> <checksum> [marks]". The scripts
 * compare lines as text, so two builds agree when every sample agrees.
 *
 *   engine_check <folder with the textalker*.bin files> [time | arm]
 */
#include "echotalk.h"
#include "chunker.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#ifndef REF
#ifdef _WIN32
#  include <windows.h>
static double now_ms(void)
{
    LARGE_INTEGER f, c;
    QueryPerformanceFrequency(&f);
    QueryPerformanceCounter(&c);
    return (double)c.QuadPart * 1000.0 / (double)f.QuadPart;
}
#else
#  include <time.h>
static double now_ms(void)
{
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec * 1000.0 + t.tv_nsec / 1e6;
}
#endif
#endif

/* ---- the files, read once ---------------------------------------------------------- */

typedef struct {
    const char *stem, *label;
    unsigned char loader[0x2000], obj[0x10000];
    size_t loader_len, obj_len;
    char loader_path[512], obj_path[512];
} Rom;

static Rom g_roms[2] = {{"textalker", "v313"}, {"textalker_v13", "v13"}};

static int read_file(const char *path, unsigned char *buf, size_t cap, size_t *len)
{
    FILE *f = fopen(path, "rb");
    if (f == NULL)
        return -1;
    *len = fread(buf, 1, cap, f);
    fclose(f);
    return 0;
}

static int load_roms(const char *dir)
{
    int i;
    for (i = 0; i < 2; i++) {
        Rom *r = &g_roms[i];
        snprintf(r->loader_path, sizeof r->loader_path, "%s/%s.ram.bin", dir, r->stem);
        snprintf(r->obj_path, sizeof r->obj_path, "%s/%s.obj.bin", dir, r->stem);
        if (read_file(r->loader_path, r->loader, sizeof r->loader, &r->loader_len) != 0 ||
            read_file(r->obj_path, r->obj, sizeof r->obj, &r->obj_len) != 0) {
            fprintf(stderr, "cannot read %s or %s\n", r->loader_path, r->obj_path);
            return -1;
        }
    }
    return 0;
}

static echotalk *boot(const Rom *r)
{
    char err[256] = "";
    echotalk *et;
#ifdef REF
    et = echotalk_create(r->loader_path, r->obj_path, err, sizeof err);
#else
    et = echotalk_create_mem(r->loader, r->loader_len, r->obj, r->obj_len, err, sizeof err);
#endif
    if (et == NULL) {
        fprintf(stderr, "boot %s: %s\n", r->label, err);
        exit(2);
    }
    return et;
}

/* ---- what one rendering gave ---------------------------------------------------------- */

#define MAX_MARKS 2048

typedef struct {
    unsigned long long hash;
    size_t samples;
    int low, high;                  /* the lowest and the highest sample */
    int n_marks;
    int mark_id[MAX_MARKS];
    size_t mark_at[MAX_MARKS];
    /* stream only */
    size_t blocks, stop_after;      /* stop_after: cancel once this many samples came */
    double t0, first_ms, stop_ms;
    echotalk *et;
    int cancel_by_flag;
} Take;

static void take_init(Take *t)
{
    memset(t, 0, sizeof *t);
    t->hash = 1469598103934665603ULL;
    t->first_ms = -1.0;
}

static void take_add(Take *t, const int16_t *s, size_t n)
{
    size_t i;
    for (i = 0; i < n; i++) {
        if (s[i] < t->low)
            t->low = s[i];
        if (s[i] > t->high)
            t->high = s[i];
        t->hash = (t->hash ^ (unsigned long long)(s[i] & 0xff)) * 1099511628211ULL;
        t->hash = (t->hash ^ (unsigned long long)((s[i] >> 8) & 0xff)) * 1099511628211ULL;
    }
    t->samples += n;
}

static void take_mark(Take *t, int id, size_t at)
{
    if (t->n_marks < MAX_MARKS) {
        t->mark_id[t->n_marks] = id;
        t->mark_at[t->n_marks] = at;
    }
    t->n_marks++;
}

static void take_print(const char *way, const char *voice, const char *name, const Take *t)
{
    int i;
    unsigned long long mh = 1469598103934665603ULL;
    for (i = 0; i < t->n_marks && i < MAX_MARKS; i++) {
        mh = (mh ^ (unsigned long long)t->mark_id[i]) * 1099511628211ULL;
        mh = (mh ^ (unsigned long long)t->mark_at[i]) * 1099511628211ULL;
    }
    printf("%s %s %s: %lu %016llx", way, voice, name, (unsigned long)t->samples, t->hash);
    if (t->n_marks)
        printf(" marks %d %016llx", t->n_marks, mh);
    printf("\n");
}

/* through the queue, as every host of upstream reads */
static void render_read(echotalk *et, const char *text, Take *t, int fine)
{
    int16_t buf[1024];
    size_t n, block = fine ? 1 : 1024;
    int id;

    take_init(t);
    if (echotalk_speak(et, text) != 0) {
        printf("speak failed\n");
        return;
    }
    /* A mark can be collected once the audio before it has been read. To learn its
       exact place, make all the audio first, then read one sample at a time. */
    if (fine)
        echotalk_synthesize(et, (size_t)-1);
    for (;;) {
        while (echotalk_next_index(et, &id))
            take_mark(t, id, t->samples);
        n = echotalk_read(et, buf, block);
        if (n == 0)
            break;
        take_add(t, buf, n);
    }
    while (echotalk_next_index(et, &id))
        take_mark(t, id, t->samples);
}

#ifndef REF
static int sink_audio(void *user, const int16_t *s, size_t n)
{
    Take *t = (Take *)user;
    if (t->first_ms < 0)
        t->first_ms = now_ms() - t->t0;
    take_add(t, s, n);
    t->blocks++;
    if (t->stop_after && t->samples >= t->stop_after) {
        t->stop_ms = now_ms();
        if (t->cancel_by_flag) {
            echotalk_cancel(t->et);     /* as another thread would */
            return 0;
        }
        return 1;
    }
    return 0;
}

static void sink_mark(void *user, int id, size_t at)
{
    take_mark((Take *)user, id, at);
}

static int render_stream(echotalk *et, const char *text, Take *t, size_t block, size_t stop_after, int by_flag)
{
    echotalk_sink sink;

    take_init(t);
    t->stop_after = stop_after;
    t->cancel_by_flag = by_flag;
    t->et = et;
    sink.audio = sink_audio;
    sink.mark = sink_mark;
    sink.user = t;
    sink.block = block;
    if (echotalk_speak(et, text) != 0) {
        printf("speak failed\n");
        return -1;
    }
    t->t0 = now_ms();
    return echotalk_stream(et, &sink);
}
#endif

/* ---- the figures upstream publishes ------------------------------------------------ */

/*
 * HANDOFF.md of EchoTalk gives what its library must make at the chip's own 8000
 * hertz, each on a machine just booted. "HI" must swing from -12127 to +26833
 * under both Textalker versions: "an exact match to a real-hardware capture".
 * A build that does not give these is not the published emulator.
 */
static int published(void)
{
    static const struct {
        const char *name, *text;
        size_t samples;             /* with Textalker 3.1.3; 0: no figure given */
    } P[] = {{"hi", "\x05THI\r", 2297}, {"a", "a", 1329}, {"comma", ",", 3131}, {"question", "?", 8931}};
    int r, i, bad = 0;
    Take t;

    for (r = 0; r < 2; r++)
        for (i = 0; i < 4; i++) {
            echotalk *et = boot(&g_roms[r]);
            int ok;
            echotalk_set_sample_rate(et, 8000);
            render_read(et, P[i].text, &t, 0);
            ok = (r != 0 || t.samples == P[i].samples) && (i != 0 || (t.low == -12127 && t.high == 26833));
            printf("published %s %s: %lu samples, from %d to %d: %s\n", g_roms[r].label, P[i].name, (unsigned long)t.samples,
                t.low, t.high, ok ? "as published" : "FAILED");
            bad += !ok;
            echotalk_destroy(et);
        }
    return bad;
}

/* ---- the cases ---------------------------------------------------------------------------- */

static const char LONG_TEXT[] =
    "The Echo II was a speech synthesizer card for the Apple II computer. It was made by Street "
    "Electronics in the early nineteen eighties, and for many blind people it was the first "
    "talking computer they ever used. This sentence has numbers: 1, 22, 333, 4.5 and 1,000. "
    "Is this a question? Yes! It costs $19.95; call 555-1234 now.";
static const char WRAPPED[] =
    "A line that is wrapped\nover several lines of a screen\r\nis still one sentence,\nand it is read as one.";
static const char NO_SPACES[] =
    "abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyz"
    "abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyz";
static const char FANCY[] =
    "\xE2\x80\x9CQuoted\xE2\x80\x9D text \xE2\x80\x94 with a dash, caf\xC3\xA9, 5\xC2\xB0 and \xE2\x82\xAC" "10\xE2\x80\xA6";
/* a mark before every word, as a host that follows the words sends them */
static const char MARKED[] =
    "\x04" "1IThe \x04" "2Iquick \x04" "3Ibrown \x04" "4Ifox \x04" "5Ijumps \x04" "6Iover \x04" "7Ithe \x04" "8Ilazy "
    "\x04" "9Idog, \x04" "10Iand \x04" "11Ithen \x04" "12Iit \x04" "13Iruns \x04" "14Iall \x04" "15Ithe \x04" "16Iway "
    "\x04" "17Ihome \x04" "18Ibefore \x04" "19Ithe \x04" "20Irain \x04" "21Istarts \x04" "22Ito \x04" "23Ifall.\x04" "24I";

typedef struct {
    const char *name, *text;
} Text;

static const Text TEXTS[] = {
    {"hello", "Hello."},
    {"phrase", "Settings, button. Double tap to activate."},
    {"letter", "a"},
    {"comma", ","},
    {"question", "?"},
    {"digit", "7"},
    {"blank", "   "},
    {"repeat", "EEEEEEEEE *****"},
    {"long", LONG_TEXT},
    {"wrapped", WRAPPED},
    {"nospaces", NO_SPACES},
    {"fancy", FANCY},
    {"marked", MARKED},
};
#define N_TEXTS ((int)(sizeof TEXTS / sizeof TEXTS[0]))

typedef struct {
    const char *name;
    unsigned rate;
    double speed, clock;
    int pitch, flat, volume, delay, compressed, frame, chunk, index_break;
} Setup;

/* name, output rate, speed, clock, pitch, flat, volume, word delay, compressed, frame rate, chunk, index break */
static const Setup SETUPS[] = {
    {"default22k", 22050, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"native8k", 8000, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"rate11k", 11025, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"rate16k", 16000, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"rate48k", 48000, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"slow", 22050, 0.5, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"fast2", 22050, 2.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"fast4", 22050, 4.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"clock15", 22050, 1.0, 1.5, 24, 0, 12, 0, 0, 0, 80, 0},
    {"clock075", 16000, 1.0, 0.75, 24, 0, 12, 0, 0, 0, 80, 0},
    {"clock3", 24000, 1.3, 3.0, 24, 0, 12, 0, 0, 0, 80, 0},
    {"pitchlow", 22050, 1.0, 1.0, 0, 0, 12, 0, 0, 0, 80, 0},
    {"pitchhigh", 22050, 1.0, 1.0, 63, 0, 12, 0, 0, 0, 80, 0},
    {"monotone", 22050, 1.0, 1.0, 30, 1, 12, 0, 0, 0, 80, 0},
    {"quiet", 22050, 1.0, 1.0, 24, 0, 4, 0, 0, 0, 80, 0},
    {"loud", 22050, 1.0, 1.0, 24, 0, 15, 0, 0, 0, 80, 0},
    {"delay", 22050, 1.0, 1.0, 24, 0, 12, 5, 0, 0, 80, 0},
    {"compressed", 22050, 1.5, 1.0, 24, 0, 12, 0, 1, 0, 80, 0},
    {"frame2", 22050, 1.0, 1.0, 24, 0, 12, 0, 0, 2, 80, 0},
    {"chunk40", 22050, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 40, 0},
    {"indexbreak", 22050, 1.0, 1.0, 24, 0, 12, 0, 0, 0, 80, 1},
};
#define N_SETUPS ((int)(sizeof SETUPS / sizeof SETUPS[0]))

static void apply(echotalk *et, const Setup *s)
{
    echotalk_set_sample_rate(et, s->rate);
    echotalk_set_speed(et, s->speed);
    echotalk_set_clock_multiplier(et, s->clock);
    echotalk_set_pitch(et, s->pitch);
    echotalk_set_flat(et, s->flat);
    echotalk_set_volume(et, s->volume);
    echotalk_set_word_delay(et, s->delay);
    echotalk_set_compressed(et, s->compressed);
    echotalk_set_frame_rate(et, s->frame);
    echotalk_set_chunk_size(et, (unsigned)s->chunk);
    echotalk_set_index_break(et, s->index_break);
}

/* Every setup with every text, on one machine for each voice: the machine is NOT
   booted again between the cases, so each case also checks that the one before it
   left Textalker as the other way of reading leaves it. */
static void cases(const char *way, int stream)
{
    int r, s, x;
    char name[96];
    Take t;

    for (r = 0; r < 2; r++) {
        echotalk *et = boot(&g_roms[r]);
        for (s = 0; s < N_SETUPS; s++) {
            apply(et, &SETUPS[s]);
            for (x = 0; x < N_TEXTS; x++) {
                int marked = strchr(TEXTS[x].text, 4) != NULL;
                /* the setups that only change the format are tried with fewer texts */
                if (s >= 1 && s <= 4 && x > 8 && !marked)
                    continue;
                snprintf(name, sizeof name, "%s/%s", SETUPS[s].name, TEXTS[x].name);
#ifndef REF
                if (stream)
                    /* odd block sizes on purpose: nothing may depend on them */
                    render_stream(et, TEXTS[x].text, &t, (size_t)(64 + 37 * ((s + x) % 9)), 0, 0);
                else
#endif
                    render_read(et, TEXTS[x].text, &t, marked);
                (void)stream;
                take_print(way, g_roms[r].label, name, &t);
            }
        }
        printf("%s %s overruns %u errors %u\n", way, g_roms[r].label, echotalk_overruns(et), echotalk_command_errors(et));
        echotalk_destroy(et);
    }
}

/*
 * Each setup once more on a machine just booted, with the first two texts. What a
 * machine makes depends a little on what it spoke before (the same request twice
 * can differ by a few samples), so answers that another program is to meet must
 * start from a boot. android/test/DesktopTest.java meets these through the whole
 * Android service.
 */
static void fresh_cases(const char *way, int stream)
{
    int r, s, x;
    char name[96];
    Take t;

    for (r = 0; r < 2; r++)
        for (s = 0; s < N_SETUPS; s++) {
            echotalk *et = boot(&g_roms[r]);
            apply(et, &SETUPS[s]);
            for (x = 0; x < 2; x++) {
                snprintf(name, sizeof name, "fresh-%s/%s", SETUPS[s].name, TEXTS[x].name);
#ifndef REF
                if (stream)
                    render_stream(et, TEXTS[x].text, &t, 441, 0, 0);
                else
#endif
                    render_read(et, TEXTS[x].text, &t, 0);
                (void)stream;
                take_print(way, g_roms[r].label, name, &t);
            }
            echotalk_destroy(et);
        }
}

#ifndef REF
/* The pieces Textalker is given for a text, as pump_one() in echotalk.c cuts it. */
static int pieces_of(const char *text, size_t at[], size_t len[], int most)
{
    size_t pos = 0, total = strlen(text);
    int n = 0;

    while (pos < total && n < most) {
        size_t rest = total - pos;
        if (rest <= 80) {
            at[n] = pos;
            len[n++] = rest;
            break;
        } else {
            echotalk_chunk ch;
            if (echotalk_chunk_text(text + pos, rest, 80, &ch, 1) == 0)
                break;
            at[n] = pos + ch.offset;
            len[n++] = ch.length;
            pos += ch.offset + ch.length;
        }
    }
    return n;
}

/*
 * A request that is cut short inside a piece of text must leave the machine as it
 * was before that piece: what is spoken next is what would have been spoken had
 * the request ended with the piece before. So for each place to cut, the next
 * request must give, to the sample, what it gives on a machine that spoke only
 * the first u whole pieces of the long text, for some u, and u must not fall as
 * the cut moves later.
 */
static int cancel_cases(void)
{
    static const size_t CUTS[] = {1, 300, 2000, 9000, 30000, 70000, 110000, 150000, 250000, 400000};
    size_t at[16], len[16];
    int n_pieces = pieces_of(LONG_TEXT, at, len, 16);
    int r, c, u, flag, bad = 0;
    Take first, cut, after, want[17];
    char name[64], piece[128];

    for (r = 0; r < 2; r++) {
        echotalk *et;
        for (u = 0; u <= n_pieces; u++) {
            int k;
            et = boot(&g_roms[r]);
            echotalk_set_sample_rate(et, 22050);
            render_stream(et, "Before.", &first, 441, 0, 0);
            echotalk_set_pitch(et, 40);
            for (k = 0; k < u; k++) {
                memcpy(piece, LONG_TEXT + at[k], len[k]);
                piece[len[k]] = 0;
                render_stream(et, piece, &cut, 441, 0, 0);
            }
            echotalk_set_pitch(et, 24);
            render_stream(et, TEXTS[1].text, &want[u], 441, 0, 0);
            echotalk_destroy(et);
        }
        for (flag = 0; flag < 2; flag++) {
            int last_u = 0;
            for (c = 0; c < (int)(sizeof CUTS / sizeof CUTS[0]); c++) {
                int result, found = -1;
                et = boot(&g_roms[r]);
                echotalk_set_sample_rate(et, 22050);
                render_stream(et, "Before.", &first, 441, 0, 0);
                /* a setting changed for the request that is cut: its commands are in
                   flight when the first cuts come */
                echotalk_set_pitch(et, 40);
                result = render_stream(et, LONG_TEXT, &cut, 441, CUTS[c], flag);
                echotalk_set_pitch(et, 24);
                render_stream(et, TEXTS[1].text, &after, 441, 0, 0);
                for (u = n_pieces; u >= 0; u--)
                    if (after.samples == want[u].samples && after.hash == want[u].hash)
                        found = u;      /* the earliest that fits */
                /* a machine that forgets what it spoke fits every u: take the one
                   the order of the cuts allows */
                for (u = last_u; u <= n_pieces; u++)
                    if (after.samples == want[u].samples && after.hash == want[u].hash) {
                        found = u;
                        break;
                    }
                snprintf(name, sizeof name, "cut-at-%lu-%s", (unsigned long)CUTS[c], flag ? "flag" : "sink");
                if (result != 1 || found < last_u || echotalk_faulted(et)) {
                    printf("cancel %s %s: FAILED result %d, %lu samples of the cut request, then %lu %016llx, fits %d whole pieces\n",
                        g_roms[r].label, name, result, (unsigned long)cut.samples, (unsigned long)after.samples, after.hash, found);
                    bad++;
                } else {
                    printf("cancel %s %s: ok, as after %d whole pieces\n", g_roms[r].label, name, found);
                    last_u = found;
                }
                echotalk_destroy(et);
            }
        }
        /* a cancel while nothing is spoken must not touch the next request */
        et = boot(&g_roms[r]);
        echotalk_set_sample_rate(et, 22050);
        render_stream(et, "Before.", &first, 441, 0, 0);
        echotalk_set_pitch(et, 40);
        echotalk_set_pitch(et, 24);
        echotalk_cancel(et);
        if (render_stream(et, TEXTS[1].text, &after, 441, 0, 0) != 0 || after.hash != want[0].hash) {
            printf("cancel %s stale: FAILED\n", g_roms[r].label);
            bad++;
        } else
            printf("cancel %s stale: ok\n", g_roms[r].label);
        echotalk_destroy(et);
        printf("cancel %s: the long text is %d pieces\n", g_roms[r].label, n_pieces);
    }
    return bad;
}

/* The reading modes reach Textalker (upstream stores them and never sends them):
   with all punctuation a sentence must be longer than with none. */
static int mode_cases(void)
{
    int r, bad = 0;
    Take none, some, all, spell, back;

    for (r = 0; r < 2; r++) {
        echotalk *et = boot(&g_roms[r]);
        echotalk_set_sample_rate(et, 22050);
        echotalk_set_punctuation(et, 0);
        render_stream(et, "Wait, what? No: stop!", &none, 441, 0, 0);
        echotalk_set_punctuation(et, 1);
        render_stream(et, "Wait, what? No: stop!", &some, 441, 0, 0);
        echotalk_set_punctuation(et, 2);
        render_stream(et, "Wait, what? No: stop!", &all, 441, 0, 0);
        echotalk_set_punctuation(et, 1);
        echotalk_set_letter_mode(et, 1);
        render_stream(et, "Wait, what? No: stop!", &spell, 441, 0, 0);
        echotalk_set_letter_mode(et, 0);
        render_stream(et, "Wait, what? No: stop!", &back, 441, 0, 0);
        printf("modes %s: none %lu, some %lu, all %lu, spelled %lu, back %lu samples\n", g_roms[r].label,
            (unsigned long)none.samples, (unsigned long)some.samples, (unsigned long)all.samples,
            (unsigned long)spell.samples, (unsigned long)back.samples);
        if (!(all.samples > some.samples && some.samples >= none.samples && spell.samples > some.samples
                && back.samples == some.samples && back.hash == some.hash)) {
            printf("modes %s: FAILED\n", g_roms[r].label);
            bad++;
        }
        echotalk_destroy(et);
    }
    return bad;
}

/*
 * What test/arm_check.sh runs on an emulated ARM processor and holds against this
 * computer's: every setup from a boot, read and streamed, then a request that is
 * stopped and a text with marks after it. An emulated processor is slow, so this
 * is the short list; it has every setup that does arithmetic with fractions (the
 * resampler, the speed, the clock), which is where two processors could differ.
 */
static void arm_cases(void)
{
    int r;
    Take t;

    published();
    fresh_cases("read", 0);
    fresh_cases("stream", 1);
    for (r = 0; r < 2; r++) {
        echotalk *et = boot(&g_roms[r]);
        int result;
        echotalk_set_sample_rate(et, 22050);
        render_stream(et, "Hello.", &t, 441, 0, 0);
        result = render_stream(et, TEXTS[1].text, &t, 441, 3000, 0);
        printf("stopped %s: result %d, ", g_roms[r].label, result);
        take_print("stream", g_roms[r].label, "cut-phrase", &t);
        render_stream(et, MARKED, &t, 441, 0, 0);
        take_print("stream", g_roms[r].label, "after-stop/marked", &t);
        render_read(et, "Hello.", &t, 0);
        take_print("read", g_roms[r].label, "after-stream/hello", &t);
        printf("faulted %s: %d, overruns %u\n", g_roms[r].label, echotalk_faulted(et), echotalk_overruns(et));
        echotalk_destroy(et);
    }
}

/* How long things take on this computer. Not compared with anything. */
static void timing(void)
{
    static const Text T[] = {
        {"one letter", "a"},
        {"one word", "Settings"},
        {"a screen reader phrase", "Settings, button. Double tap to activate."},
        {"80 characters", "This line is as long as one piece of text can be before it is cut in two, ok."},
        {"a paragraph", LONG_TEXT},
    };
    int r, i, k;

    for (r = 0; r < 2; r++) {
        double t0 = now_ms(), boot_ms;
        echotalk *et = boot(&g_roms[r]);
        Take t;
        boot_ms = now_ms() - t0;
        echotalk_set_sample_rate(et, 22050);
        printf("time %s boot: %.2f ms\n", g_roms[r].label, boot_ms);
        for (i = 0; i < (int)(sizeof T / sizeof T[0]); i++) {
            double best_first = 1e9, best_all = 1e9, all, cut = 1e9;
            for (k = 0; k < 5; k++) {
                t0 = now_ms();
                render_stream(et, T[i].text, &t, 441, 0, 0);
                all = now_ms() - t0;
                if (t.first_ms >= 0 && t.first_ms < best_first)
                    best_first = t.first_ms;
                if (all < best_all)
                    best_all = all;
            }
            /* how long a stop takes: from the block that asks for it to the return */
            for (k = 0; k < 5 && t.samples > 4000; k++) {
                Take c;
                render_stream(et, T[i].text, &c, 441, 2000, 1);
                all = now_ms() - c.stop_ms;
                if (all < cut)
                    cut = all;
            }
            /* leave the machine as the timed runs expect it */
            render_stream(et, T[i].text, &t, 441, 0, 0);
            printf("time %s %s: %.2f s of speech, first block after %.3f ms, all after %.2f ms, %.0f times real time",
                g_roms[r].label, T[i].name, t.samples / 22050.0, best_first, best_all, t.samples / 22.05 / best_all);
            if (cut < 1e9)
                printf(", a stop returns after %.3f ms", cut);
            printf("\n");
        }
        echotalk_destroy(et);
    }
}
#endif

int main(int argc, char **argv)
{
    int bad = 0;

    if (argc < 2) {
        fprintf(stderr, "usage: engine_check <folder with the textalker*.bin files> [time]\n");
        return 2;
    }
    if (load_roms(argv[1]) != 0)
        return 2;
#ifdef REF
    bad += published();
    cases("read", 0);
    fresh_cases("read", 0);
#else
    if (argc > 2 && strcmp(argv[2], "time") == 0) {
        timing();
        return 0;
    }
    if (argc > 2 && strcmp(argv[2], "arm") == 0) {
        arm_cases();
        fflush(stdout);
        return 0;
    }
    bad += published();
    cases("read", 0);
    fresh_cases("read", 0);
    cases("stream", 1);
    fresh_cases("stream", 1);
    bad += cancel_cases();
    bad += mode_cases();
#endif
    fflush(stdout);
    return bad ? 1 : 0;
}
