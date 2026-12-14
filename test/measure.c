/*
 * measure.c - figures the Android engine's settings are built on. Not a test:
 * it prints what the emulator does, and android/java/.../Engine.java holds what
 * was read off (the pitch table). Run it again if the emulator changes.
 *
 *   ZIG=/path/to/zig sh test/pc_compare.sh measure
 *
 * 1. For each Textalker pitch number, the pitch of the voice in hertz.
 * 2. The silence at the start and at the end of a request.
 * 3. How loud the sound is at each Textalker volume.
 * 4. What the three punctuation modes do with a line of signs.
 */
#include "echotalk.h"

#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static unsigned char g_loader[2][0x2000], g_obj[2][0x10000];
static size_t g_loader_len[2], g_obj_len[2];
static const char *const STEM[2] = {"textalker", "textalker_v13"};
static const char *const LABEL[2] = {"3.1.3", "1.3"};

static int16_t *g_buf;
static size_t g_n, g_cap;

static int keep(void *user, const int16_t *s, size_t n)
{
    (void)user;
    if (g_n + n > g_cap) {
        g_cap = (g_n + n) * 2;
        g_buf = (int16_t *)realloc(g_buf, g_cap * sizeof(int16_t));
    }
    memcpy(g_buf + g_n, s, n * sizeof(int16_t));
    g_n += n;
    return 0;
}

static void render(echotalk *et, const char *text)
{
    echotalk_sink sink = {keep, NULL, NULL, 512};
    g_n = 0;
    echotalk_speak(et, text);
    echotalk_stream(et, &sink);
}

static echotalk *boot(int r, unsigned rate)
{
    char err[200] = "";
    echotalk *et = echotalk_create_mem(g_loader[r], g_loader_len[r], g_obj[r], g_obj_len[r], err, sizeof err);
    if (et == NULL) {
        fprintf(stderr, "boot: %s\n", err);
        exit(2);
    }
    echotalk_set_sample_rate(et, rate);
    return et;
}

/* The period, in samples, that the loudest stretch of the sound repeats with. */
static double period(const int16_t *s, size_t n)
{
    size_t best_at = 0, i, win = 1600;
    double best_e = 0, best = 0, best_r = -1;
    int lag;

    if (n < win + 400)
        return 0;
    for (i = 0; i + win + 400 < n; i += 200) {
        double e = 0;
        size_t k;
        for (k = 0; k < win; k++)
            e += (double)s[i + k] * s[i + k];
        if (e > best_e) {
            best_e = e;
            best_at = i;
        }
    }
    for (lag = 12; lag <= 240; lag++) {
        double r = 0, e0 = 0, e1 = 0;
        size_t k;
        for (k = 0; k < win; k++) {
            r += (double)s[best_at + k] * s[best_at + k + lag];
            e0 += (double)s[best_at + k] * s[best_at + k];
            e1 += (double)s[best_at + k + lag] * s[best_at + k + lag];
        }
        r = e0 > 0 && e1 > 0 ? r / sqrt(e0 * e1) : 0;
        /* the first lag that matches almost as well as the best: not a multiple of the period */
        if (r > best_r + 0.03) {
            best_r = r;
            best = lag;
        }
    }
    return best;
}

int main(int argc, char **argv)
{
    char path[512];
    int r, p, v;
    FILE *f;

    if (argc < 2)
        return 2;
    for (r = 0; r < 2; r++) {
        snprintf(path, sizeof path, "%s/%s.ram.bin", argv[1], STEM[r]);
        f = fopen(path, "rb");
        if (f == NULL)
            return 2;
        g_loader_len[r] = fread(g_loader[r], 1, sizeof g_loader[r], f);
        fclose(f);
        snprintf(path, sizeof path, "%s/%s.obj.bin", argv[1], STEM[r]);
        f = fopen(path, "rb");
        if (f == NULL)
            return 2;
        g_obj_len[r] = fread(g_obj[r], 1, sizeof g_obj[r], f);
        fclose(f);
    }

    printf("1. pitch number: period in samples at 8000 hertz, hertz (monotone, the word \"more\")\n");
    for (r = 0; r < 2; r++) {
        echotalk *et = boot(r, 8000);
        printf("Textalker %s:", LABEL[r]);
        echotalk_set_flat(et, 1);
        for (p = 0; p <= 63; p++) {
            double t;
            echotalk_set_pitch(et, p);
            render(et, "more more more");
            t = period(g_buf, g_n);
            printf("%s%d:%g=%.1f", p % 8 == 0 ? "\n  " : "  ", p, t, t > 0 ? 8000.0 / t : 0.0);
        }
        printf("\n");
        echotalk_destroy(et);
    }

    printf("2. silence (samples no louder than 150) at the start and the end, milliseconds\n");
    for (r = 0; r < 2; r++) {
        static const char *const T[] = {"a", "Settings", "Hello.", "Is this a question?", "Stop!", "One, two, three",
            "Settings, button. Double tap to activate.", "First line.\rSecond line."};
        int i;
        echotalk *et = boot(r, 8000);
        for (i = 0; i < 8; i++) {
            size_t head = 0, tail = 0;
            render(et, T[i]);
            while (head < g_n && abs(g_buf[head]) <= 150)
                head++;
            while (tail < g_n - head && abs(g_buf[g_n - 1 - tail]) <= 150)
                tail++;
            printf("  Textalker %s \"%s\": %lu ms in all, %lu ms silent at the start, %lu ms at the end\n", LABEL[r], T[i],
                (unsigned long)(g_n / 8), (unsigned long)(head / 8), (unsigned long)(tail / 8));
        }
        echotalk_destroy(et);
    }

    printf("3. Textalker volume: the loudest sample of a paragraph, and the root mean square\n");
    for (r = 0; r < 2; r++) {
        echotalk *et = boot(r, 8000);
        printf("  Textalker %s:", LABEL[r]);
        for (v = 0; v <= 15; v++) {
            size_t i;
            int peak = 0;
            double sum = 0;
            echotalk_set_volume(et, v);
            render(et, "The quick brown fox jumps over the lazy dog, and then it runs all the way home. Is this a question? Yes!");
            for (i = 0; i < g_n; i++) {
                if (abs(g_buf[i]) > peak)
                    peak = abs(g_buf[i]);
                sum += (double)g_buf[i] * g_buf[i];
            }
            printf(" %d:%d/%.0f", v, peak, g_n ? sqrt(sum / g_n) : 0.0);
        }
        printf("\n");
        echotalk_destroy(et);
    }

    printf("4. punctuation modes, samples at 8000 hertz\n");
    for (r = 0; r < 2; r++) {
        static const char *const T[] = {"Wait, what? No: stop!", "It costs $5 & 10% #1 @ home + more = (x) * y / z.", "a-b_c \"d\" 'e' <f> [g] {h} ^ ~ | \\"};
        int i, m;
        for (i = 0; i < 3; i++) {
            echotalk *et = boot(r, 8000);
            printf("  Textalker %s \"%s\":", LABEL[r], T[i]);
            render(et, T[i]);
            printf(" left alone %lu", (unsigned long)g_n);
            for (m = 0; m <= 2; m++) {
                echotalk_set_punctuation(et, m);
                render(et, T[i]);
                printf(", %s %lu", m == 0 ? "none" : m == 1 ? "some" : "all", (unsigned long)g_n);
            }
            printf("\n");
            echotalk_destroy(et);
        }
    }
    return 0;
}
