/* Darkroom native area resampler.
 * GPL-2.0-or-later; mirrors PixelResampler.resampleRowsJava().
 *
 * Keep double precision and the source-row/source-column accumulation order. Do not enable
 * fast-math or reassociation here: the final 8-bit values must retain Java's Math.round result.
 */
#include <jni.h>
#include <stdint.h>
#include <math.h>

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
            || sourceTop < 0 || sourceRowCount < 0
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

            // Java Math.round(double) is floor(value + 0.5) for these non-negative channels.
            jint r = (jint)floor(red / total + 0.5);
            jint g = (jint)floor(green / total + 0.5);
            jint b = (jint)floor(blue / total + 0.5);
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
