/* Optional ARMv7 NEON vertical resampler.
 * GPL-2.0-or-later. Built only for armeabi-v7a; runtime dispatch checks CPU features.
 * Float32 SIMD is used only as a fast estimate. Values near an 8-bit rounding boundary
 * are recomputed with the original double-precision accumulation in the scalar fallback.
 */
#include <arm_neon.h>
#include <stdint.h>
#include <stddef.h>
#include <math.h>

struct ResampleRgbNeonFallback {
    double red;
    double green;
    double blue;
};

static inline int clamp_round(double value) {
    int v = (int)(value + 0.5);
    return v < 0 ? 0 : (v > 255 ? 255 : v);
}

static inline int needs_exact(float value) {
    if (!(value >= 0.0f && value <= 255.0f)) return 1;
    const float fraction = value - (float)((int)value);
    const float distance = fabsf(fraction - 0.5f);
    return distance <= 0.02f;
}

extern "C" int darkroom_vertical_neon(
        const double *horizontalDouble, const float *horizontalFloat,
        int width, int ringRows, int firstSlot, int supportRows,
        const double *weights, double verticalTotal,
        const double *horizontalTotals, int32_t *output) {
    if (!horizontalDouble || !horizontalFloat || !weights || !horizontalTotals
            || !output || width <= 0 || ringRows <= 0 || supportRows <= 0) return -1;

    const ResampleRgbNeonFallback *precise =
        reinterpret_cast<const ResampleRgbNeonFallback *>(horizontalDouble);
    int fallbackPixels = 0;
    int x = 0;
    for (; x + 4 <= width; x += 4) {
        float denominators[4];
        for (int lane = 0; lane < 4; ++lane) {
            const double total = horizontalTotals[x + lane] * verticalTotal;
            if (!(total > 0.0)) return -1;
            denominators[lane] = (float)total;
        }
        const float32x4_t denominator = vld1q_f32(denominators);
        float32x4_t red = vdupq_n_f32(0.0f);
        float32x4_t green = vdupq_n_f32(0.0f);
        float32x4_t blue = vdupq_n_f32(0.0f);

        int slot = firstSlot;
        for (int k = 0; k < supportRows; ++k) {
            const float *row = horizontalFloat + ((size_t)slot * width + x) * 3U;
            const float32x4x3_t rgb = vld3q_f32(row);
            const float weight = (float)weights[k];
            red = vmlaq_n_f32(red, rgb.val[0], weight);
            green = vmlaq_n_f32(green, rgb.val[1], weight);
            blue = vmlaq_n_f32(blue, rgb.val[2], weight);
            ++slot;
            if (slot == ringRows) slot = 0;
        }

        float32x4_t reciprocal = vrecpeq_f32(denominator);
        reciprocal = vmulq_f32(reciprocal, vrecpsq_f32(denominator, reciprocal));
        reciprocal = vmulq_f32(reciprocal, vrecpsq_f32(denominator, reciprocal));
        float r[4], g[4], b[4];
        vst1q_f32(r, vmulq_f32(red, reciprocal));
        vst1q_f32(g, vmulq_f32(green, reciprocal));
        vst1q_f32(b, vmulq_f32(blue, reciprocal));

        for (int lane = 0; lane < 4; ++lane) {
            const int ox = x + lane;
            int ri, gi, bi;
            if (needs_exact(r[lane]) || needs_exact(g[lane]) || needs_exact(b[lane])) {
                ++fallbackPixels;
                double dr = 0.0, dg = 0.0, db = 0.0;
                int exactSlot = firstSlot;
                for (int k = 0; k < supportRows; ++k) {
                    const ResampleRgbNeonFallback &sample =
                        precise[(size_t)exactSlot * width + ox];
                    dr += sample.red * weights[k];
                    dg += sample.green * weights[k];
                    db += sample.blue * weights[k];
                    ++exactSlot;
                    if (exactSlot == ringRows) exactSlot = 0;
                }
                const double total = horizontalTotals[ox] * verticalTotal;
                ri = clamp_round(dr / total);
                gi = clamp_round(dg / total);
                bi = clamp_round(db / total);
            } else {
                ri = clamp_round((double)r[lane]);
                gi = clamp_round((double)g[lane]);
                bi = clamp_round((double)b[lane]);
            }
            output[ox] = (int32_t)(0xff000000U
                | ((uint32_t)ri << 16) | ((uint32_t)gi << 8) | (uint32_t)bi);
        }
    }

    /* Preserve exact double arithmetic for the tail. */
    for (; x < width; ++x) {
        double red = 0.0, green = 0.0, blue = 0.0;
        int slot = firstSlot;
        for (int k = 0; k < supportRows; ++k) {
            const ResampleRgbNeonFallback &sample = precise[(size_t)slot * width + x];
            red += sample.red * weights[k];
            green += sample.green * weights[k];
            blue += sample.blue * weights[k];
            ++slot;
            if (slot == ringRows) slot = 0;
        }
        const double total = horizontalTotals[x] * verticalTotal;
        const int ri = clamp_round(red / total);
        const int gi = clamp_round(green / total);
        const int bi = clamp_round(blue / total);
        output[x] = (int32_t)(0xff000000U
            | ((uint32_t)ri << 16) | ((uint32_t)gi << 8) | (uint32_t)bi);
    }
    return fallbackPixels;
}
