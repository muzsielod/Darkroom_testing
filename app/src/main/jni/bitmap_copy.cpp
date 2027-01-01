// GPL-2.0-or-later. Optional opaque A7 JPEG strip copy.
#include <jni.h>
#include <android/bitmap.h>
#include <stdint.h>
#include <string.h>

static inline uint32_t swap_rb(uint32_t p) {
    return (p & 0xff00ff00U) | ((p & 255U) << 16) | ((p >> 16) & 255U);
}

// 0 probes the platform layout against getPixels. 1 copies ARGB, 2 swaps R/B.
// An ambiguous or unsupported layout leaves the Java path in charge.
static int transfer(const uint32_t *src, unsigned stride, uint32_t *out,
                    int width, int rows, int mode) {
    if (!mode) {
        bool direct = true, swap = true;
        for (int i = 0; i < width; ++i) {
            direct &= src[i] == out[i];
            swap &= swap_rb(src[i]) == out[i];
        }
        if (direct == swap) return 0;
        mode = direct ? 1 : 2;
    }
    for (int y = 0; y < rows; ++y) {
        if (mode == 1) memcpy(out, src, width * sizeof(uint32_t));
        else for (int x = 0; x < width; ++x) out[x] = swap_rb(src[x]);
        src += stride;
        out += width;
    }
    return mode;
}

extern "C" JNIEXPORT jint JNICALL Java_org_darkroom_Pipeline_copyOpaque(
        JNIEnv *env, jclass, jobject bitmap, jintArray dst, jint offset,
        jint first, jint count, jint mode) {
    AndroidBitmapInfo info;
    if (!bitmap || !dst || AndroidBitmap_getInfo(env, bitmap, &info) != 0 ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width != 6000 ||
        info.height > 32 || info.stride < 24000 || info.stride % 4 ||
        first < 0 || count < 1 || count > 32 || first > (int)info.height-count ||
        offset < 0 || offset > env->GetArrayLength(dst) - 6000*count) return 0;
    void *base = 0;
    if (AndroidBitmap_lockPixels(env, bitmap, &base) != 0) return 0;
    int result = 0;
    if (base) {
        void *array = env->GetPrimitiveArrayCritical(dst, 0);
        if (array) {
            unsigned stride = info.stride / 4;
            result = transfer((const uint32_t*)base + first*stride, stride,
                              (uint32_t*)array + offset, 6000, count, mode);
            env->ReleasePrimitiveArrayCritical(dst, array, 0);
        }
    }
    return AndroidBitmap_unlockPixels(env, bitmap) == 0 ? result : 0;
}
