// GPL-2.0-or-later. Keep arithmetic and evaluation order identical to JpegWriter.
#include <jni.h>
#include <stdint.h>

namespace {
const int zigzag[64] = { 0,1,5,6,14,15,27,28, 2,4,7,13,16,26,29,42, 3,8,12,17,25,30,41,43, 9,11,18,24,31,40,44,53,
        10,19,23,32,39,45,52,54, 20,22,33,38,46,51,55,60, 21,34,37,47,50,56,59,61, 35,36,48,49,57,58,62,63 };

void fdct(float *d) {
    for (int pass = 0; pass < 2; pass++) {
        int step = pass == 0 ? 1 : 8, lineStep = pass == 0 ? 8 : 1;
        for (int i = 0; i < 8; i++) {
            int o = i * lineStep;
            float d0 = d[o], d1 = d[o + step], d2 = d[o + 2 * step], d3 = d[o + 3 * step];
            float d4 = d[o + 4 * step], d5 = d[o + 5 * step], d6 = d[o + 6 * step], d7 = d[o + 7 * step];
            float t0 = d0 + d7, t7 = d0 - d7, t1 = d1 + d6, t6 = d1 - d6, t2 = d2 + d5, t5 = d2 - d5, t3 = d3 + d4, t4 = d3 - d4;
            float t10 = t0 + t3, t13 = t0 - t3, t11 = t1 + t2, t12 = t1 - t2;
            d[o] = t10 + t11; d[o + 4 * step] = t10 - t11;
            float z1 = (t12 + t13) * 0.707106781f;
            d[o + 2 * step] = t13 + z1; d[o + 6 * step] = t13 - z1;
            t10 = t4 + t5; t11 = t5 + t6; t12 = t6 + t7;
            float z5 = (t10 - t12) * 0.382683433f;
            float z2 = 0.541196100f * t10 + z5, z4 = 1.306562965f * t12 + z5, z3 = t11 * 0.707106781f;
            float z11 = t7 + z3, z13 = t7 - z3;
            d[o + 5 * step] = z13 + z2; d[o + 3 * step] = z13 - z2;
            d[o + step] = z11 + z4; d[o + 7 * step] = z11 - z4;
        }
    }
}

struct Encoder {
    const jint *tables;
    jbyte *data;
    int capacity, used;
    unsigned buffer;
    int count;

    void put(int b) {
        if (used < capacity) data[used] = (jbyte)b;
        ++used;
    }
    void bits(int code, int len) {
        buffer = (buffer << len) | ((unsigned)code & ((1u << len) - 1));
        count += len;
        while (count >= 8) {
            count -= 8;
            int b = (buffer >> count) & 255;
            put(b);
            if (b == 255) put(0);
        }
        buffer &= (1u << count) - 1;
    }
    void symbol(int table, int index) {
        int entry = tables[table * 256 + index];
        bits(entry >> 8, entry & 255);
    }
    static int category(int v) {
        return v ? 32 - __builtin_clz((unsigned)(v < 0 ? -v : v)) : 0;
    }
    void zeroChroma(int &prev) {
        const int diff = -prev, cat = category(diff);
        symbol(2, cat);
        if (cat) bits(diff < 0 ? diff - 1 : diff, cat);
        symbol(3, 0);
        prev = 0;
    }
    int block(float *d, const float *fq, int prev, int table) {
        fdct(d);
        // A mask per half block marks nonzero AC coefficients in zigzag
        // order. Only visit marked positions, retaining the original rounding.
        const float dcValue = d[0] * fq[0];
        const int dc = (int)(dcValue > 0 ? dcValue + 0.5f : dcValue - 0.5f);
        int zz[64];
        unsigned usedAC[2] = {0, 0};
        for (int i = 1; i < 64; ++i) {
            float v = d[i] * fq[i];
            // Leave all values near the float rounding boundary to the exact path.
            if (__builtin_fabsf(v) < 0.499f) continue;
            int value = (int)(v > 0 ? v + 0.5f : v - 0.5f);
            if (value) {
                int k = zigzag[i];
                zz[k] = value;
                usedAC[k >> 5] |= 0x80000000U >> (k & 31);
            }
        }
        int diff = dc - prev;
        int cat = category(diff);
        symbol(table, cat);
        if (cat) bits(diff < 0 ? diff - 1 : diff, cat);
        int previous = 0;
        for (int half = 0; half < 2; ++half) {
          unsigned pending = usedAC[half];
          while (pending) {
            int bit = __builtin_clz(pending);
            pending ^= 0x80000000U >> bit;
            int k = half * 32 + bit;
            int run = k - previous - 1;
            previous = k;
            int v = zz[k];
            while (run > 15) { symbol(table + 1, 240); run -= 16; }
            int c = category(v);
            const unsigned entry = tables[(table + 1) * 256 + (run << 4) + c];
            const int len = entry & 255;
            const int amplitude = v < 0 ? v - 1 : v;
            // Up to seven pending bits precede this code in the 32-bit buffer.
            if (len + c <= 25) {
                bits(((entry >> 8) << c) | ((unsigned)amplitude & ((1U << c) - 1)), len + c);
            } else {
                bits(entry >> 8, len);
                bits(amplitude, c);
            }
          }
        }
        if (previous != 63) symbol(table + 1, 0);
        return dc;
    }
};

float sample(const float *p) {
    return (p[0] + p[1] + p[16] + p[17]) * 0.25f - 128.f;
}
}

// One 16-row band. Only commit predictors and pending bits if the entire band fits.
extern "C" JNIEXPORT jint JNICALL Java_org_darkroom_JpegWriter_encodeBand(
        JNIEnv *env, jclass, jintArray pixels, jint width, jfloatArray quant,
        jintArray codes, jintArray state, jbyteArray output) {
    if (width <= 0 || width > 65535 || env->GetArrayLength(pixels) < width * 16 ||
        env->GetArrayLength(quant) != 128 || env->GetArrayLength(codes) != 1024 ||
        env->GetArrayLength(state) != 5) return -1;
    jint st[5], tables[1024];
    float q[128];
    env->GetIntArrayRegion(state, 0, 5, st);
    env->GetIntArrayRegion(codes, 0, 1024, tables);
    env->GetFloatArrayRegion(quant, 0, 128, q);
    int size = env->GetArrayLength(output);
    jint *rgb = env->GetIntArrayElements(pixels, 0);
    if (!rgb) return -1;
    jbyte *dst = env->GetByteArrayElements(output, 0);
    if (!dst) {
        env->ReleaseIntArrayElements(pixels, rgb, JNI_ABORT);
        return -1;
    }
    Encoder e = {tables, dst, size, 0, (unsigned)st[0], st[1]};
    // Build lazily for neutral blocks. Preserve the float rounding of RGB conversion.
    float neutralY[256];
    bool neutralReady = false;
    for (int mx = 0; mx < width && e.used <= size; mx += 16) {
        float y[4][64], cb[256], cr[256], chroma[64];
        // Test actual pixels so coloured imprints and transitions keep
        // their chroma. Every neutral byte produces exactly 128 in both
        // chroma formulas under the strict floating point build flags.
        bool gray = true;
        const int cols = width - mx < 16 ? width - mx : 16;
        for (int i = 0; i < 16 && gray; ++i) {
            for (int x = 0; x < cols; ++x) {
                unsigned v = rgb[i * width + mx + x];
                if ((v ^ (v >> 8)) & 65535U) { gray = false; break; }
            }
        }
        if (gray) {
            if (!neutralReady) {
                for (int v = 0; v < 256; ++v)
                    neutralY[v] = (0.299f * v + 0.587f * v + 0.114f * v) - 128.f;
                neutralReady = true;
            }
            for (int i = 0; i < 16; ++i) {
                const jint *row = rgb + i * width + mx;
                for (int x = 0; x < 16; ++x)
                    y[(i / 8) * 2 + x / 8][(i % 8) * 8 + x % 8] =
                        neutralY[row[x < cols ? x : cols - 1] & 255];
            }
        } else for (int i = 0; i < 16; ++i) {
            for (int x = 0; x < 16; ++x) {
                unsigned p = rgb[i * width + (mx + x < width ? mx + x : width - 1)];
                float r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                y[(i / 8) * 2 + x / 8][(i % 8) * 8 + x % 8] =
                    (0.299f * r + 0.587f * g + 0.114f * b) - 128.f;
                cb[i*16+x] = -0.168736f * r - 0.331264f * g + 0.5f * b + 128.f;
                cr[i*16+x] = 0.5f * r - 0.418688f * g - 0.081312f * b + 128.f;
            }
        }
        for (int k = 0; k < 4; ++k) st[2] = e.block(y[k], q, st[2], 0);
        if (gray) {
            e.zeroChroma(st[3]);
            e.zeroChroma(st[4]);
            continue;
        }
        for (int c = 0; c < 2; ++c) {
            for (int i = 0; i < 64; ++i)
                chroma[i] = sample((c ? cr : cb) + (i / 8) * 32 + (i % 8) * 2);
            st[3+c] = e.block(chroma, q + 64, st[3+c], 2);
        }
    }
    env->ReleaseIntArrayElements(pixels, rgb, JNI_ABORT);
    env->ReleaseByteArrayElements(output, dst, e.used > size ? JNI_ABORT : 0);
    if (e.used > size) return -1;
    st[0] = e.buffer;
    st[1] = e.count;
    env->SetIntArrayRegion(state, 0, 5, st);
    return e.used;
}
