/* Darkroom native area resampler.
 * GPL-2.0-or-later; mirrors PixelResampler.resampleRowsJava().
 *
 * Keep double precision and the source-row/source-column accumulation order. Do not enable
 * fast-math or reassociation here: the final 8-bit values must retain Java's Math.round result.
 */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>

static void throw_illegal_argument(JNIEnv *env, const char *message) {
    if (env->ExceptionCheck()) return;
    jclass type = env->FindClass("java/lang/IllegalArgumentException");
    if (type) env->ThrowNew(type, message);
}

static void throw_out_of_memory(JNIEnv *env, const char *message) {
    if (env->ExceptionCheck()) return;
    jclass type = env->FindClass("java/lang/OutOfMemoryError");
    if (type) env->ThrowNew(type, message);
}

static uint64_t resampler_monotonic_ns() {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0;
    return (uint64_t)ts.tv_sec * 1000000000ULL + (uint64_t)ts.tv_nsec;
}

extern "C" JNIEXPORT void JNICALL
Java_org_darkroom_PixelResampler_nativeResampleRows(JNIEnv *env, jclass,
        jintArray sourceArray, jint sourceWidth, jint sourceHeight,
        jint sourceTop, jint sourceRowCount,
        jintArray outputArray, jint outputWidth, jint outputTop,
        jint outputRows, jint outputHeight,
        jintArray xFirstArray, jintArray xLimitArray, jdoubleArray xWeightsArray,
        jint xStride, jintArray yFirstArray, jintArray yLimitArray,
        jdoubleArray yWeightsArray, jint yStride) {

    if (!sourceArray || !outputArray || !xFirstArray || !xLimitArray || !xWeightsArray
            || !yFirstArray || !yLimitArray || !yWeightsArray
            || sourceWidth <= 0 || sourceHeight <= 0 || outputWidth <= 0 || outputHeight <= 0
            || sourceTop < 0 || sourceRowCount <= 0
            || (int64_t)sourceTop + sourceRowCount > sourceHeight
            || outputTop < 0 || outputRows < 0
            || (int64_t)outputTop + outputRows > outputHeight
            || xStride <= 0 || yStride <= 0) {
        throw_illegal_argument(env, "Invalid native resampling arguments");
        return;
    }
    if (outputRows == 0) return;

    const int64_t requiredSource = (int64_t)sourceWidth * sourceRowCount;
    const int64_t requiredOutput = (int64_t)outputWidth * outputRows;
    const int64_t requiredXWeights = (int64_t)outputWidth * xStride;
    const int64_t requiredYWeights = (int64_t)outputHeight * yStride;
    if (requiredSource > env->GetArrayLength(sourceArray)
            || requiredOutput > env->GetArrayLength(outputArray)
            || outputWidth > env->GetArrayLength(xFirstArray)
            || outputWidth > env->GetArrayLength(xLimitArray)
            || requiredXWeights > env->GetArrayLength(xWeightsArray)
            || outputHeight > env->GetArrayLength(yFirstArray)
            || outputHeight > env->GetArrayLength(yLimitArray)
            || requiredYWeights > env->GetArrayLength(yWeightsArray)) {
        throw_illegal_argument(env, "Native resampling arrays are too small");
        return;
    }

    jint *source = env->GetIntArrayElements(sourceArray, 0);
    jint *output = env->GetIntArrayElements(outputArray, 0);
    jint *xFirst = env->GetIntArrayElements(xFirstArray, 0);
    jint *xLimit = env->GetIntArrayElements(xLimitArray, 0);
    jdouble *xWeights = env->GetDoubleArrayElements(xWeightsArray, 0);
    jint *yFirst = env->GetIntArrayElements(yFirstArray, 0);
    jint *yLimit = env->GetIntArrayElements(yLimitArray, 0);
    jdouble *yWeights = env->GetDoubleArrayElements(yWeightsArray, 0);

    if (env->ExceptionCheck() || !source || !output || !xFirst || !xLimit
            || !xWeights || !yFirst || !yLimit || !yWeights) {
        if (source) env->ReleaseIntArrayElements(sourceArray, source, JNI_ABORT);
        if (output) env->ReleaseIntArrayElements(outputArray, output, 0);
        if (xFirst) env->ReleaseIntArrayElements(xFirstArray, xFirst, JNI_ABORT);
        if (xLimit) env->ReleaseIntArrayElements(xLimitArray, xLimit, JNI_ABORT);
        if (xWeights) env->ReleaseDoubleArrayElements(xWeightsArray, xWeights, JNI_ABORT);
        if (yFirst) env->ReleaseIntArrayElements(yFirstArray, yFirst, JNI_ABORT);
        if (yLimit) env->ReleaseIntArrayElements(yLimitArray, yLimit, JNI_ABORT);
        if (yWeights) env->ReleaseDoubleArrayElements(yWeightsArray, yWeights, JNI_ABORT);
        throw_out_of_memory(env, "Could not access native resampling buffers");
        return;
    }

    int invalidWindow = 0;
    for (jint oy = outputTop; oy < outputTop + outputRows && !invalidWindow; ++oy) {
        const jint sy0 = yFirst[oy];
        const jint sy1 = yLimit[oy];
        const jint yWeightBase = oy * yStride;
        const jint outRow = (oy - outputTop) * outputWidth;
        if (sy0 < 0 || sy1 <= sy0 || sy1 > sourceHeight) {
            invalidWindow = 1;
            break;
        }

        for (jint ox = 0; ox < outputWidth && !invalidWindow; ++ox) {
            const jint sx0 = xFirst[ox];
            const jint sx1 = xLimit[ox];
            const jint xWeightBase = ox * xStride;
            if (sx0 < 0 || sx1 <= sx0 || sx1 > sourceWidth) {
                invalidWindow = 1;
                break;
            }

            double red = 0.0, green = 0.0, blue = 0.0, total = 0.0;
            for (jint sy = sy0; sy < sy1; ++sy) {
                const double wy = yWeights[yWeightBase + sy - sy0];
                const jint localY = sy - sourceTop;
                if (localY < 0 || localY >= sourceRowCount) {
                    invalidWindow = 1;
                    break;
                }
                const jint sourceRow = localY * sourceWidth;
                for (jint sx = sx0; sx < sx1; ++sx) {
                    const double wx = xWeights[xWeightBase + sx - sx0];
                    const double weight = wx * wy;
                    const uint32_t pixel = (uint32_t)source[sourceRow + sx];
                    red += ((pixel >> 16) & 255U) * weight;
                    green += ((pixel >> 8) & 255U) * weight;
                    blue += (pixel & 255U) * weight;
                    total += weight;
                }
            }
            if (invalidWindow || !(total > 0.0)) {
                invalidWindow = 1;
                break;
            }

            // For non-negative channels, truncating (value + 0.5) is identical to Java Math.round.
            jint r = (jint)(red / total + 0.5);
            jint g = (jint)(green / total + 0.5);
            jint b = (jint)(blue / total + 0.5);
            if (r < 0) r = 0; else if (r > 255) r = 255;
            if (g < 0) g = 0; else if (g > 255) g = 255;
            if (b < 0) b = 0; else if (b > 255) b = 255;
            output[outRow + ox] = (jint)(0xff000000U
                | ((uint32_t)r << 16) | ((uint32_t)g << 8) | (uint32_t)b);
        }
    }

    env->ReleaseIntArrayElements(sourceArray, source, JNI_ABORT);
    env->ReleaseIntArrayElements(outputArray, output, 0);
    env->ReleaseIntArrayElements(xFirstArray, xFirst, JNI_ABORT);
    env->ReleaseIntArrayElements(xLimitArray, xLimit, JNI_ABORT);
    env->ReleaseDoubleArrayElements(xWeightsArray, xWeights, JNI_ABORT);
    env->ReleaseIntArrayElements(yFirstArray, yFirst, JNI_ABORT);
    env->ReleaseIntArrayElements(yLimitArray, yLimit, JNI_ABORT);
    env->ReleaseDoubleArrayElements(yWeightsArray, yWeights, JNI_ABORT);

    if (invalidWindow) {
        throw_illegal_argument(env, "Resampling plan does not match the requested source row window");
    }
}


/* Streaming separable area resampling.
 * Horizontal weighted sums are retained only for the small sliding vertical support window.
 * The horizontal and vertical accumulation order and double-precision intermediates are
 * unchanged; this removes the full-strip scratch image without quantising any intermediate.
 */
struct ResampleRgb {
    double red;
    double green;
    double blue;
};

// The camera's half-pixel-count mode spans two or three source rows.
// Accumulate and pack in one traversal, with the original operation order.
template<int Rows>
static void combine_rows(const ResampleRgb *a, const ResampleRgb *b, const ResampleRgb *c,
        const double *weights, const double *xTotals, double yTotal, jint *dst, int width) {
    for (int x = 0; x < width; ++x) {
        double red = a[x].red * weights[0] + b[x].red * weights[1];
        double green = a[x].green * weights[0] + b[x].green * weights[1];
        double blue = a[x].blue * weights[0] + b[x].blue * weights[1];
        if (Rows == 3) {
            red += c[x].red * weights[2];
            green += c[x].green * weights[2];
            blue += c[x].blue * weights[2];
        }
        const double total = xTotals[x] * yTotal;
        // Nonnegative area weights make each normalized value a convex
        // combination of 8-bit channels. Keep division for exact tie rounding.
        const uint32_t r = (uint32_t)(red / total + 0.5);
        const uint32_t g = (uint32_t)(green / total + 0.5);
        const uint32_t bl = (uint32_t)(blue / total + 0.5);
        dst[x] = (jint)(0xff000000U | (r << 16) | (g << 8) | bl);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_darkroom_PixelResampler_nativeResampleSeparableRows(JNIEnv *env, jclass,
        jintArray sourceArray, jint sourceWidth, jint sourceHeight,
        jint sourceTop, jint sourceRowCount,
        jintArray outputArray, jint outputWidth, jint outputTop,
        jint outputRows, jint outputHeight,
        jintArray xFirstArray, jintArray xLimitArray, jdoubleArray xWeightsArray,
        jdoubleArray xWeightSumsArray, jint xStride,
        jintArray yFirstArray, jintArray yLimitArray, jdoubleArray yWeightsArray,
        jdoubleArray yWeightSumsArray, jint yStride, jlongArray timingArray) {

    if (!sourceArray || !outputArray || !xFirstArray || !xLimitArray
            || !xWeightsArray || !xWeightSumsArray
            || !yFirstArray || !yLimitArray || !yWeightsArray || !yWeightSumsArray
            || sourceWidth <= 0 || sourceHeight <= 0 || outputWidth <= 0 || outputHeight <= 0
            || sourceTop < 0 || sourceRowCount <= 0
            || (int64_t)sourceTop + sourceRowCount > sourceHeight
            || outputTop < 0 || outputRows < 0
            || (int64_t)outputTop + outputRows > outputHeight
            || xStride <= 0 || yStride <= 0) {
        throw_illegal_argument(env, "Invalid native separable resampling arguments");
        return;
    }
    if (outputRows == 0) return;
    const int collectTimings = timingArray != 0;
    if (collectTimings && env->GetArrayLength(timingArray) < 12) {
        throw_illegal_argument(env, "Native resampler timing array is too small");
        return;
    }
    const uint64_t nativeStarted = collectTimings ? resampler_monotonic_ns() : 0;
    jlong timingValues[12] = { 0 };

    const int64_t requiredSource = (int64_t)sourceWidth * sourceRowCount;
    const int64_t requiredOutput = (int64_t)outputWidth * outputRows;
    const jint ringRows = yStride < sourceRowCount ? yStride : sourceRowCount;
    const int64_t requiredScratch = ((int64_t)ringRows + 1) * outputWidth;
    const int64_t requiredXWeights = (int64_t)outputWidth * xStride;
    const int64_t requiredYWeights = (int64_t)outputHeight * yStride;
    if (ringRows <= 0
            || requiredSource > env->GetArrayLength(sourceArray)
            || requiredOutput > env->GetArrayLength(outputArray)
            || requiredScratch <= 0
            || (uint64_t)requiredScratch > (uint64_t)(~(size_t)0) / sizeof(ResampleRgb)
            || (uint64_t)ringRows > (uint64_t)(~(size_t)0) / sizeof(jint)
            || outputWidth > env->GetArrayLength(xFirstArray)
            || outputWidth > env->GetArrayLength(xLimitArray)
            || requiredXWeights > env->GetArrayLength(xWeightsArray)
            || outputWidth > env->GetArrayLength(xWeightSumsArray)
            || outputHeight > env->GetArrayLength(yFirstArray)
            || outputHeight > env->GetArrayLength(yLimitArray)
            || requiredYWeights > env->GetArrayLength(yWeightsArray)
            || outputHeight > env->GetArrayLength(yWeightSumsArray)) {
        throw_illegal_argument(env, "Native separable resampling arrays are too small");
        return;
    }

    uint64_t accessStarted = collectTimings ? resampler_monotonic_ns() : 0;
    jint *source = env->GetIntArrayElements(sourceArray, 0);
    if (collectTimings) timingValues[0] = (jlong)(resampler_monotonic_ns() - accessStarted);
    accessStarted = collectTimings ? resampler_monotonic_ns() : 0;
    jint *output = env->GetIntArrayElements(outputArray, 0);
    if (collectTimings) timingValues[1] = (jlong)(resampler_monotonic_ns() - accessStarted);
    accessStarted = collectTimings ? resampler_monotonic_ns() : 0;
    jint *xFirst = env->GetIntArrayElements(xFirstArray, 0);
    jint *xLimit = env->GetIntArrayElements(xLimitArray, 0);
    jdouble *xWeights = env->GetDoubleArrayElements(xWeightsArray, 0);
    jdouble *xWeightSums = env->GetDoubleArrayElements(xWeightSumsArray, 0);
    jint *yFirst = env->GetIntArrayElements(yFirstArray, 0);
    jint *yLimit = env->GetIntArrayElements(yLimitArray, 0);
    jdouble *yWeights = env->GetDoubleArrayElements(yWeightsArray, 0);
    jdouble *yWeightSums = env->GetDoubleArrayElements(yWeightSumsArray, 0);
    if (collectTimings) timingValues[2] = (jlong)(resampler_monotonic_ns() - accessStarted);

    if (env->ExceptionCheck() || !source || !output || !xFirst || !xLimit
            || !xWeights || !xWeightSums || !yFirst || !yLimit
            || !yWeights || !yWeightSums) {
        if (source) env->ReleaseIntArrayElements(sourceArray, source, JNI_ABORT);
        if (output) env->ReleaseIntArrayElements(outputArray, output, 0);
        if (xFirst) env->ReleaseIntArrayElements(xFirstArray, xFirst, JNI_ABORT);
        if (xLimit) env->ReleaseIntArrayElements(xLimitArray, xLimit, JNI_ABORT);
        if (xWeights) env->ReleaseDoubleArrayElements(xWeightsArray, xWeights, JNI_ABORT);
        if (xWeightSums) env->ReleaseDoubleArrayElements(xWeightSumsArray, xWeightSums, JNI_ABORT);
        if (yFirst) env->ReleaseIntArrayElements(yFirstArray, yFirst, JNI_ABORT);
        if (yLimit) env->ReleaseIntArrayElements(yLimitArray, yLimit, JNI_ABORT);
        if (yWeights) env->ReleaseDoubleArrayElements(yWeightsArray, yWeights, JNI_ABORT);
        if (yWeightSums) env->ReleaseDoubleArrayElements(yWeightSumsArray, yWeightSums, JNI_ABORT);
        throw_out_of_memory(env, "Could not access native separable resampling buffers");
        return;
    }

    uint64_t allocationStarted = collectTimings ? resampler_monotonic_ns() : 0;
    ResampleRgb *horizontal =
        (ResampleRgb*)malloc((size_t)requiredScratch * sizeof(ResampleRgb));
    ResampleRgb *vertical = horizontal
        ? horizontal + (size_t)ringRows * outputWidth : 0;
    jint *cachedSourceRows = (jint*)malloc((size_t)ringRows * sizeof(jint));
    if (collectTimings) timingValues[3] =
        (jlong)(resampler_monotonic_ns() - allocationStarted);
    if (!horizontal || !cachedSourceRows) {
        free(horizontal);
        free(cachedSourceRows);
        env->ReleaseIntArrayElements(sourceArray, source, JNI_ABORT);
        env->ReleaseIntArrayElements(outputArray, output, 0);
        env->ReleaseIntArrayElements(xFirstArray, xFirst, JNI_ABORT);
        env->ReleaseIntArrayElements(xLimitArray, xLimit, JNI_ABORT);
        env->ReleaseDoubleArrayElements(xWeightsArray, xWeights, JNI_ABORT);
        env->ReleaseDoubleArrayElements(xWeightSumsArray, xWeightSums, JNI_ABORT);
        env->ReleaseIntArrayElements(yFirstArray, yFirst, JNI_ABORT);
        env->ReleaseIntArrayElements(yLimitArray, yLimit, JNI_ABORT);
        env->ReleaseDoubleArrayElements(yWeightsArray, yWeights, JNI_ABORT);
        env->ReleaseDoubleArrayElements(yWeightSumsArray, yWeightSums, JNI_ABORT);
        throw_out_of_memory(env, "Native separable resampler row-cache allocation failed");
        return;
    }

    for (jint i = 0; i < ringRows; ++i) cachedSourceRows[i] = -1;
    int invalidPlan = 0;

    // Check immutable column geometry once per strip.
    for (int x = 0; x < outputWidth; ++x) {
        if (xFirst[x] < 0 || xLimit[x] <= xFirst[x] || xLimit[x] > sourceWidth
            || xLimit[x] - xFirst[x] > xStride || !(xWeightSums[x] > 0.0)) {
            invalidPlan = 1;
            break;
        }
    }

    /* Process output rows in order. A source row's horizontal sum is computed once while
       it remains in the sliding vertical support window, then reused by following rows. */
    for (jint oy = outputTop; oy < outputTop + outputRows && !invalidPlan; ++oy) {
        const jint sy0 = yFirst[oy];
        const jint sy1 = yLimit[oy];
        const jint yWeightBase = oy * yStride;
        const double verticalTotal = yWeightSums[oy];
        const jint outRow = (oy - outputTop) * outputWidth;

        if (sy0 < sourceTop || sy1 <= sy0
                || sy1 > sourceTop + sourceRowCount
                || sy1 > sourceHeight
                || sy1 - sy0 > ringRows
                || !(verticalTotal > 0.0)) {
            invalidPlan = 1;
            break;
        }

        /* The vertical support is contiguous. Advance a ring slot rather than doing
           integer modulo for every row (or, worse, for every output pixel on ARM32). */
        const jint firstSlot = sy0 % ringRows;
        jint cacheSlot = firstSlot;

        /* Fill cache rows that are not already available from the preceding output row. */
        uint64_t horizontalStarted = collectTimings ? resampler_monotonic_ns() : 0;
        for (jint sy = sy0; sy < sy1 && !invalidPlan; ++sy) {
            const jint slot = cacheSlot;
            if (cachedSourceRows[slot] == sy) {
                ++cacheSlot;
                if (cacheSlot == ringRows) cacheSlot = 0;
                continue;
            }

            const jint localY = sy - sourceTop;
            if (localY < 0 || localY >= sourceRowCount) {
                invalidPlan = 1;
                break;
            }
            const jint *sourceRow = source + (size_t)localY * sourceWidth;
            ResampleRgb *horizontalRow = horizontal + (size_t)slot * outputWidth;

            for (jint ox = 0; ox < outputWidth; ++ox) {
                const jint sx0 = xFirst[ox];
                const jint sx1 = xLimit[ox];
                const jint xWeightBase = ox * xStride;
                const uint32_t first = (uint32_t)sourceRow[sx0];
                const double w0 = xWeights[xWeightBase];
                double red = ((first >> 16) & 255U) * w0;
                double green = ((first >> 8) & 255U) * w0;
                double blue = (first & 255U) * w0;
                // Half-pixel-count plans touch two or three columns.
                // Keep the same left-to-right double accumulation order.
                if (sx1 - sx0 == 2 || sx1 - sx0 == 3) {
                    const uint32_t second = (uint32_t)sourceRow[sx0 + 1];
                    const double w1 = xWeights[xWeightBase + 1];
                    red += ((second >> 16) & 255U) * w1;
                    green += ((second >> 8) & 255U) * w1;
                    blue += (second & 255U) * w1;
                    if (sx1 - sx0 == 3) {
                        const uint32_t third = (uint32_t)sourceRow[sx0 + 2];
                        const double w2 = xWeights[xWeightBase + 2];
                        red += ((third >> 16) & 255U) * w2;
                        green += ((third >> 8) & 255U) * w2;
                        blue += (third & 255U) * w2;
                    }
                } else for (jint sx = sx0 + 1; sx < sx1; ++sx) {
                    const double weight = xWeights[xWeightBase + sx - sx0];
                    const uint32_t pixel = (uint32_t)sourceRow[sx];
                    red += ((pixel >> 16) & 255U) * weight;
                    green += ((pixel >> 8) & 255U) * weight;
                    blue += (pixel & 255U) * weight;
                }
                horizontalRow[ox].red = red;
                horizontalRow[ox].green = green;
                horizontalRow[ox].blue = blue;
            }
            if (!invalidPlan) cachedSourceRows[slot] = sy;
            ++cacheSlot;
            if (cacheSlot == ringRows) cacheSlot = 0;
        }
        if (collectTimings) timingValues[4] +=
            (jlong)(resampler_monotonic_ns() - horizontalStarted);
        if (invalidPlan) break;

        /* Validate the completed cache once per output row, not once per pixel.
           The cache is immutable until the next output row starts, so repeating this
           check inside the pixel loop adds no safety and costs O(width * supportRows). */
        uint64_t validationStarted = collectTimings ? resampler_monotonic_ns() : 0;
        jint validationSlot = firstSlot;
        for (jint sy = sy0; sy < sy1; ++sy) {
            if (cachedSourceRows[validationSlot] != sy) {
                invalidPlan = 1;
                break;
            }
            ++validationSlot;
            if (validationSlot == ringRows) validationSlot = 0;
        }
        if (collectTimings) timingValues[5] +=
            (jlong)(resampler_monotonic_ns() - validationStarted);
        if (invalidPlan) break;

        /* Scalar double-precision vertical pass. Walk each horizontal row contiguously
           across output pixels to improve locality while preserving increasing-sy accumulation
           order for every output channel. */
        uint64_t verticalStarted = collectTimings ? resampler_monotonic_ns() : 0;
        const int support = sy1 - sy0;
        if (support == 2 || support == 3) {
            const int second = (firstSlot + 1) % ringRows;
            const int third = (second + 1) % ringRows;
            const ResampleRgb *a = horizontal + (size_t)firstSlot * outputWidth;
            const ResampleRgb *b = horizontal + (size_t)second * outputWidth;
            const ResampleRgb *c = horizontal + (size_t)third * outputWidth;
            if (support == 2)
                combine_rows<2>(a,b,c,yWeights+yWeightBase,xWeightSums,verticalTotal,output+outRow,outputWidth);
            else
                combine_rows<3>(a,b,c,yWeights+yWeightBase,xWeightSums,verticalTotal,output+outRow,outputWidth);
            if (collectTimings) timingValues[6] +=
                (jlong)(resampler_monotonic_ns() - verticalStarted);
            continue;
        }
        for (jint ox = 0; ox < outputWidth; ++ox) {
            vertical[ox].red = 0.0;
            vertical[ox].green = 0.0;
            vertical[ox].blue = 0.0;
        }

        jint slot = firstSlot;
        for (jint sy = sy0; sy < sy1; ++sy) {
            const double weight = yWeights[yWeightBase + sy - sy0];
            const ResampleRgb *horizontalRow =
                horizontal + (size_t)slot * outputWidth;
            for (jint ox = 0; ox < outputWidth; ++ox) {
                vertical[ox].red += horizontalRow[ox].red * weight;
                vertical[ox].green += horizontalRow[ox].green * weight;
                vertical[ox].blue += horizontalRow[ox].blue * weight;
            }
            ++slot;
            if (slot == ringRows) slot = 0;
        }

        for (jint ox = 0; ox < outputWidth; ++ox) {
            const double horizontalTotal = xWeightSums[ox];
            const double total = horizontalTotal * verticalTotal;
            if (!(horizontalTotal > 0.0) || !(total > 0.0)) {
                invalidPlan = 1;
                break;
            }
            const ResampleRgb &sample = vertical[ox];
            jint r = (jint)(sample.red / total + 0.5);
            jint g = (jint)(sample.green / total + 0.5);
            jint b = (jint)(sample.blue / total + 0.5);
            if (r < 0) r = 0; else if (r > 255) r = 255;
            if (g < 0) g = 0; else if (g > 255) g = 255;
            if (b < 0) b = 0; else if (b > 255) b = 255;
            output[outRow + ox] = (jint)(0xff000000U
                | ((uint32_t)r << 16) | ((uint32_t)g << 8) | (uint32_t)b);
        }
        if (collectTimings) timingValues[6] +=
            (jlong)(resampler_monotonic_ns() - verticalStarted);
    }

    uint64_t freeStarted = collectTimings ? resampler_monotonic_ns() : 0;
    free(horizontal);
    free(cachedSourceRows);
    if (collectTimings) timingValues[10] =
        (jlong)(resampler_monotonic_ns() - freeStarted);

    uint64_t releaseStarted = collectTimings ? resampler_monotonic_ns() : 0;
    env->ReleaseIntArrayElements(sourceArray, source, JNI_ABORT);
    if (collectTimings) timingValues[7] =
        (jlong)(resampler_monotonic_ns() - releaseStarted);

    releaseStarted = collectTimings ? resampler_monotonic_ns() : 0;
    env->ReleaseIntArrayElements(outputArray, output, 0);
    if (collectTimings) timingValues[8] =
        (jlong)(resampler_monotonic_ns() - releaseStarted);

    releaseStarted = collectTimings ? resampler_monotonic_ns() : 0;
    env->ReleaseIntArrayElements(xFirstArray, xFirst, JNI_ABORT);
    env->ReleaseIntArrayElements(xLimitArray, xLimit, JNI_ABORT);
    env->ReleaseDoubleArrayElements(xWeightsArray, xWeights, JNI_ABORT);
    env->ReleaseDoubleArrayElements(xWeightSumsArray, xWeightSums, JNI_ABORT);
    env->ReleaseIntArrayElements(yFirstArray, yFirst, JNI_ABORT);
    env->ReleaseIntArrayElements(yLimitArray, yLimit, JNI_ABORT);
    env->ReleaseDoubleArrayElements(yWeightsArray, yWeights, JNI_ABORT);
    env->ReleaseDoubleArrayElements(yWeightSumsArray, yWeightSums, JNI_ABORT);
    if (collectTimings) timingValues[9] =
        (jlong)(resampler_monotonic_ns() - releaseStarted);

    if (invalidPlan) {
        throw_illegal_argument(env,
            "Separable resampling plan does not match the requested source row window");
        return;
    }
    if (collectTimings) {
        timingValues[11] = (jlong)(resampler_monotonic_ns() - nativeStarted);
        env->SetLongArrayRegion(timingArray, 0, 12, timingValues);
    }
}
