/* GPL-2.0-or-later. Diagnostic scan only. No output pixels are modified. */
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <setjmp.h>
#include <time.h>
#include <jpeglib.h>

typedef struct {
    struct jpeg_decompress_struct jpeg;
    struct jpeg_error_mgr errors;
    jmp_buf abort_scan;
    FILE *file;
    JSAMPLE rgb[6000 * 3];
    jint reference[6000];
} Scan;

static void fail_scan(j_common_ptr c) {
    longjmp(((Scan *)c)->abort_scan, 1);
}
static void dispose(Scan *s) {
    if (!s) return;
    if (s->jpeg.mem) jpeg_destroy_decompress(&s->jpeg);
    if (s->file) fclose(s->file);
    free(s);
}
static jlong now_ns(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts)) return 0;
    return (jlong)ts.tv_sec * 1000000000 + ts.tv_nsec;
}
JNIEXPORT jlong JNICALL Java_org_darkroom_SequentialScan_open(
        JNIEnv *env, jclass type, jstring path, jint mode) {
    const char *name = (*env)->GetStringUTFChars(env, path, NULL);
    if (!name) return 0;
    Scan *s = calloc(1, sizeof(Scan));
    if (s) s->file = fopen(name, "rb");
    (*env)->ReleaseStringUTFChars(env, path, name);
    if (!s) return 0;
    if (!s->file) { dispose(s); return 0; }
    struct jpeg_decompress_struct *c = &s->jpeg;
    c->err = jpeg_std_error(&s->errors);
    s->errors.error_exit = fail_scan;
    if (setjmp(s->abort_scan)) { dispose(s); return 0; }
    jpeg_create_decompress(c);
    jpeg_stdio_src(c, s->file);
    jpeg_read_header(c, TRUE);
    // Multi-scan input can require a full coefficient buffer on this camera.
    if (c->image_width != 6000 || c->image_height != 4000 ||
        c->num_components != 3 || c->data_precision != 8 || c->progressive_mode ||
        jpeg_has_multiple_scans(c)) { dispose(s); return 0; }
    c->dct_method = (mode & 1) ? JDCT_IFAST : JDCT_ISLOW;
    c->do_fancy_upsampling = (mode & 2) != 0;
    c->out_color_space = JCS_RGB;
    if (!jpeg_start_decompress(c) || c->output_components != 3 ||
        c->output_width != 6000 || c->output_height != 4000) {
        dispose(s); return 0;
    }
    return (jlong)(intptr_t)s;
}
JNIEXPORT jint JNICALL Java_org_darkroom_SequentialScan_compare(
        JNIEnv *env, jclass type, jlong handle, jintArray pixels, jint top, jint rows,
        jlongArray times) {
    Scan *s = (Scan *)(intptr_t)handle;
    if (!s || top < 0 || top >= 4000 || rows < 1 || rows > 4000-top ||
        (*env)->GetArrayLength(env,pixels) < 6000*rows ||
        (*env)->GetArrayLength(env,times) < 2) return -1;
    struct jpeg_decompress_struct *c = &s->jpeg;
    if (c->output_scanline < (unsigned)top || c->output_scanline >= (unsigned)(top+rows)) return -1;
    if (setjmp(s->abort_scan)) return -1;
    jlong stats[2] = {0,0};
    int differences = 0;
    JSAMPROW line = s->rgb;
    // The overlap row between area strips has already been checked.
    while (c->output_scanline < (unsigned)(top+rows)) {
        int offset = (c->output_scanline-top)*6000;
        jlong start = now_ns();
        if (jpeg_read_scanlines(c,&line,1) != 1) return -1;
        stats[0] += now_ns() - start;
        (*env)->GetIntArrayRegion(env,pixels,offset,6000,s->reference);
        if ((*env)->ExceptionCheck(env)) return -1;
        for (int x=0; x<6000; ++x) {
            unsigned rgb = (line[3*x]<<16) | (line[3*x+1]<<8) | line[3*x+2];
            if (rgb != ((unsigned)s->reference[x] & 0xffffffU)) ++differences;
        }
        ++stats[1];
    }
    if (top+rows == 4000 && !jpeg_finish_decompress(c)) return -1;
    if (s->errors.num_warnings) return -1;
    (*env)->SetLongArrayRegion(env,times,0,2,stats);
    return differences;
}
JNIEXPORT void JNICALL Java_org_darkroom_SequentialScan_close(
        JNIEnv *env, jclass type, jlong handle) {
    dispose((Scan *)(intptr_t)handle);
}
