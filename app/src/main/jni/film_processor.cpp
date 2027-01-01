/* Darkroom native film pixel kernel.
 * GPL-2.0-or-later; same fixed-point stages and ordering as FilmLook.process().
 */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <limits.h>
#include <time.h>

static jlong film_ns() {
    struct timespec t;
    if (clock_gettime(CLOCK_MONOTONIC, &t)) return 0;
    return (jlong)t.tv_sec * 1000000000 + t.tv_nsec;
}

static inline int clamp8(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }
static void throw_oom(JNIEnv *env, const char *message) {
    if (env->ExceptionCheck()) return;
    jclass c = env->FindClass("java/lang/OutOfMemoryError");
    if (c) env->ThrowNew(c, message);
}
static inline int smooth_weight(int value) {
    int t = value < 0 ? 0 : (value > 256 ? 256 : value);
    return (t * t * (768 - 2 * t)) >> 16;
}
static inline int tone_weight(int value) {
    int raw = (value * 256) / 128;
    int t = raw < 0 ? 0 : (raw > 256 ? 256 : raw);
    return (t * t * (768 - 2 * t)) >> 16;
}
static inline int lerp4(int a, int b, int c, int d, int wx, int wy) {
    // Keep both axes unrounded until the final shift, including signed grain.
    const int top = a * 256 + (b - a) * wx;
    const int bottom = c * 256 + (d - c) * wx;
    return (top * 256 + (bottom - top) * wy) >> 16;
}
// Coordinate multipliers and offsets used by the deterministic grain hash.
// Keeping the y/seed terms outside the pixel loop preserves the exact 32-bit hash
// while avoiding repeated coordinate multiplications for each grain channel.
static const uint32_t NOISE_X_STEP = 0x27d4eb2dU;
static const uint32_t NOISE_Y_STEP = 0x165667b1U;
static const uint32_t NOISE_X_OFFSET = 977U * NOISE_X_STEP;
static const uint32_t NOISE_Y_OFFSET = 313U * NOISE_Y_STEP;

static inline int hash_noise_from_base(uint32_t h) {
    h = (h ^ (h >> 15)) * 0x85ebca6bU;
    h ^= h >> 13;
    h *= 0xc2b2ae35U;
    return (int)(h ^ (h >> 16));
}

// ySeedBase = (y * NOISE_Y_STEP) ^ seed; the offset base uses y + 313.
// xTerm is advanced by NOISE_X_STEP for each pixel, so this is bit-identical
// to the original hash_noise(x, y, seed) + hash_noise(x + 977, y + 313, seed).
static inline int noise_value_from_bases(uint32_t xTerm,
        uint32_t ySeedBase, uint32_t ySeedOffsetBase) {
    return (hash_noise_from_base(xTerm ^ ySeedBase) & 255)
        + (hash_noise_from_base((xTerm + NOISE_X_OFFSET) ^ ySeedOffsetBase) & 255) - 255;
}
static inline int monochrome_luma(int r, int g, int b, int wr, int wg, int wb,
        const jint *srgbToLinear, const jint *linearToSrgb) {
    // Nonnegative weights sum to 65536. The largest rounded sum is
    // 65535 * 65536 + 32768, which fits in an unsigned 32-bit register.
    const uint32_t linear = ((uint32_t)srgbToLinear[r] * wr
        + (uint32_t)srgbToLinear[g] * wg
        + (uint32_t)srgbToLinear[b] * wb + 32768U) >> 16;
    // For linear = 16*q + r, q <= 4095. The residual numerator
    // q + 4096*r + 32767 reaches 65535 exactly when r >= 8.
    const uint32_t index = (linear + 8U) >> 4;
    return linearToSrgb[index];
}
static inline int spectral_pixel(int r, int g, int b,
        int irG, int irR, int irB, const jint *irScale, const jint *irM) {
    int lum = (77 * r + 151 * g + 28 * b) >> 8;
    int scale = irScale[lum];

    int greenSep = (g - r) < (g - b) ? (g - r) : (g - b);
    int greenGate = smooth_weight(((greenSep - 3) * 256) / 34);
    int greenSignal = greenSep - 3; if (greenSignal < 0) greenSignal = 0;
    int green = ((greenSignal * scale) >> 16) * greenGate >> 8;

    int yellowSepA = r - b, yellowSepB = g - b;
    int yellowSep = yellowSepA < yellowSepB ? yellowSepA : yellowSepB;
    int yellowGate = smooth_weight(((g - r + 28) * 256) / 40);
    int yellowSignal = yellowSep - 16; if (yellowSignal < 0) yellowSignal = 0;
    int yellow = (((yellowSignal * scale) >> 16) * yellowGate >> 8) * 112 >> 8;
    int foliage = green > yellow ? green : yellow;

    int warmSepA = r - g, warmSepB = g - b + 8;
    int warmSep = warmSepA < warmSepB ? warmSepA : warmSepB;
    int warmGate = smooth_weight(((warmSep - 4) * 256) / 34);
    int warmSignal = warmSep - 4; if (warmSignal < 0) warmSignal = 0;
    int warm = (((warmSignal * scale) >> 16) * warmGate) >> 8;

    int skySepA = b - g, skySepB = g - r;
    int skySep = skySepA < skySepB ? skySepA : skySepB;
    int skyGate = smooth_weight(((skySep - 5) * 256) / 42);
    int skySignal = skySep - 5; if (skySignal < 0) skySignal = 0;
    int sky = (((skySignal * scale) >> 16) * skyGate) >> 8;
    int skyBrightness = smooth_weight(((lum - 55) * 256) / 130);
    sky = sky * skyBrightness >> 8;

    int coolSepA = g - r, coolSepB = b - r;
    int coolSep = coolSepA < coolSepB ? coolSepA : coolSepB;
    int coolGate = smooth_weight(((coolSep - 6) * 256) / 40);
    int coolSignal = coolSep - 6; if (coolSignal < 0) coolSignal = 0;
    int cool = (((coolSignal * scale) >> 16) * coolGate) >> 8;
    cool = cool * (256 - skyGate) >> 8;
    int coolPenalty = (cool < 80 ? cool : 80) * 38 >> 8;

    int nir = clamp8(lum + ((irG * foliage + irR * warm - irB * (sky + coolPenalty)) >> 8));
    int nr = (irM[0] * r + irM[1] * g + irM[2] * b + irM[3] * nir) >> 8;
    int ng = (irM[4] * r + irM[5] * g + irM[6] * b + irM[7] * nir) >> 8;
    int nb = (irM[8] * r + irM[9] * g + irM[10] * b + irM[11] * nir) >> 8;
    return (clamp8(nr) << 16) | (clamp8(ng) << 8) | clamp8(nb);
}
// ceil(2^24 / delta). For |difference| <= delta <= 255 the excess
// is < 255/65536, smaller than the minimum nonzero gap 1/255 to
// the next integer. Apply the sign after truncating, as in Java.
static inline int hue_fraction(int difference, uint32_t reciprocal) {
    const int magnitude = (abs(difference) * reciprocal) >> 16;
    return difference < 0 ? -magnitude : magnitude;
}

static inline int hue_response(int r, int g, int b,
        const jint *shiftTable, const jint *satTable, const uint32_t *recip) {
    int max = r > g ? (r > b ? r : b) : (g > b ? g : b);
    int min = r < g ? (r < b ? r : b) : (g < b ? g : b);
    int delta = max - min;
    if (delta < 3) return (r << 16) | (g << 8) | b;
    int hue;
    if (max == r) {
        hue = hue_fraction(g - b, recip[delta]);
        if (hue < 0) hue += 1536;
    } else if (max == g) {
        hue = 512 + hue_fraction(b - r, recip[delta]);
    } else {
        hue = 1024 + hue_fraction(r - g, recip[delta]);
    }
    // The three sectors above already return a hue in [0,1535].
    // FilmLook wraps the displacement once when preparing the profile.
    const int adjustedHue = hue + shiftTable[hue];
    int adjustedDelta = (delta * satTable[hue] + 128) >> 8;
    if (adjustedDelta < 0) adjustedDelta = 0;
    if (adjustedDelta > max) adjustedDelta = max;
    int low = max - adjustedDelta;
    int sector = adjustedHue >> 8;
    int part = adjustedHue & 255;
    int rising = (adjustedDelta * ((sector & 1) == 0 ? part : 256 - part) + 128) >> 8;
    // In each sector one channel is max, one is low+rising, one is low.
    // The additions cannot carry across bytes because rising <= adjustedDelta
    // and low + adjustedDelta == max <= 255.
    static const int peak[6] = {65536, 256, 256, 1, 1, 65536};
    static const int ramp[6] = {256, 65536, 1, 256, 65536, 1};
    return low * 0x010101 + adjustedDelta * peak[sector] + rising * ramp[sector];
}
static inline int composite_noise(int fine, int medium) {
    return ((fine * 144 + medium * 48) * 300) >> 16;
}
static inline int grain_sample(int x, int verticalWeight,
        const jint *cellX, const jint *weightX, int *row0, int *row1) {
    const int cx = cellX[x];
    return lerp4(row0[cx], row0[cx + 1], row1[cx], row1[cx + 1],
        weightX[x], verticalWeight);
}
static inline void fill_lattice(int *row, int width, int y, int seed) {
    const uint32_t yTerm = (uint32_t)y * NOISE_Y_STEP;
    const uint32_t yOffsetTerm = yTerm + NOISE_Y_OFFSET;
    const uint32_t seedTerm = (uint32_t)seed;
    const uint32_t ySeedBase = yTerm ^ seedTerm;
    const uint32_t ySeedOffsetBase = yOffsetTerm ^ seedTerm;
    uint32_t xTerm = 0U;
    for (int x = 0; x < width; ++x) {
        row[x] = noise_value_from_bases(xTerm, ySeedBase, ySeedOffsetBase);
        xTerm += NOISE_X_STEP;
    }
}

// Same 2x2 chroma sampling and separable joint bilateral filter as FilmLook.
static void denoise(const jint *in, int w, int h, int radius, const jint *weights,
                    jshort *cb, jshort *cr) {
    const int hw = (w + 1) / 2, hh = (h + 1) / 2, n = hw * hh;
    jshort *lum = cr + n, *b = lum + n, *r = b + n, *bt = r + n, *rt = bt + n;
    for (int y = 0; y < hh; ++y) {
        for (int x = 0; x < hw; ++x) {
            int sl = 0, sb = 0, sr = 0;
            for (int q = 0; q < 4; ++q) {
                int xx = 2*x + (q & 1), yy = 2*y + (q >> 1);
                unsigned p = in[(yy < h ? yy : h-1)*w + (xx < w ? xx : w-1)];
                int red = (p >> 16) & 255, green = (p >> 8) & 255, blue = p & 255;
                sl += (77*red + 151*green + 28*blue) >> 8;
                sb += ((-43*red - 85*green + 128*blue) >> 8) + 128;
                sr += ((128*red - 107*green - 21*blue) >> 8) + 128;
            }
            int i = y*hw + x;
            lum[i] = sl >> 2; b[i] = sb >> 2; r[i] = sr >> 2;
        }
    }
    for (int pass = 0; pass < 2; ++pass) {
        jshort *srcB = pass ? bt : b, *srcR = pass ? rt : r;
        jshort *dstB = pass ? cb : bt, *dstR = pass ? cr : rt;
        for (int y = 0; y < hh; ++y) {
            for (int x = 0; x < hw; ++x) {
                int i = y*hw + x, sw = 0, sb = 0, sr = 0;
                for (int k = -radius; k <= radius; ++k) {
                    int pos = (pass ? y : x) + k;
                    if (pos < 0 || pos >= (pass ? hh : hw)) continue;
                    int j = i + k*(pass ? hw : 1);
                    int diff = abs(srcB[i]-srcB[j]) + abs(srcR[i]-srcR[j]);
                    int wt = ((weights[abs(k)] * weights[5+abs(lum[i]-lum[j])]) >> 8)
                        * weights[261+diff] >> 8;
                    sw += wt; sb += wt*srcB[j]; sr += wt*srcR[j];
                }
                dstB[i] = (sb + sw/2)/sw;
                dstR[i] = (sr + sw/2)/sw;
            }
        }
    }
}

// Borrow existing strip storage. The template removes inactive stages from
// the common colour loop without duplicating film, glow or grain formulas.
struct FilmStrip {
    int width, inRows, topRows, rows, y0, mediumGrid;
    const jint *p, *in;
    jint *out;
    const jint *lr, *lg, *lb, *sat, *grainTone, *hueShift, *hueSat, *s2l, *l2s;
    const jbyte *screenLinear, *densityGrain;
    const jshort *cbF, *crF;
    const jint *cx0, *cx1, *cxw, *lumIn, *glow, *gx0, *gx1, *gxw;
    const jint *mCellX, *mWeightX, *mWeights, *irScale, *irMatrix;
    int *firstGrid, *secondGrid;

    inline void tone(int &r, int &g, int &b) const {
        const int rr = lr[r], gg = lg[g], bb = lb[b];
        const int luma = (77 * rr + 151 * gg + 28 * bb) >> 8;
        const int sv = sat[luma];
        r = clamp8(luma + (((rr - luma) * sv) >> 8));
        g = clamp8(luma + (((gg - luma) * sv) >> 8));
        b = clamp8(luma + (((bb - luma) * sv) >> 8));
    }

    // Only the stock colour path has no neighbourhood or extra tone stages.
    // Store its pointwise result in the destination row before applying
    // spatial glow and coordinate-dependent grain to every pixel.
    template<bool Cache> int colour_row(const jint *src, jint *dst, const uint32_t *recip, int *keys, int *values) const {
        const int mrg = p[18], mgr = p[20], mbg = p[24];
        int previous = -1, rgb = 0, hits = 0;
        for (int x = 0; x < width; ++x) {
            const int pixel = src[x] & 0xffffff;
            if (pixel != previous) {
                previous = pixel;
                // Repeated colours in adjacent scanlines share only the point transform.
                // Always compare all 24 bits before using a cached result.
                const unsigned slot = (uint32_t(pixel) * 2654435761U) >> 24;
                if (Cache && keys[slot] == pixel) {
                    ++hits;
                    dst[x] = rgb = values[slot];
                    continue;
                }
                int r = pixel >> 16, g = (pixel >> 8) & 255, b = pixel & 255;
                const int rg = r - g;
                b = (256 * b + (g - b) * mbg) >> 8;
                r = (256 * r - rg * mrg) >> 8;
                g = (256 * g + rg * mgr) >> 8;
                tone(r, g, b);
                rgb = hue_response(r, g, b, hueShift, hueSat, recip);
                if (Cache) {
                    keys[slot] = pixel;
                    values[slot] = rgb;
                }
            }
            dst[x] = rgb;
        }
        return hits;
    }

    template<bool Colour> inline void apply_glow(int &r, int &g, int &b, int x,
            int y1, int y2, int wy, int &lastLeft, int &lastRight, int &uniform,
            int *left, int *right, bool blackIdentity) const {
        const int glowWidth = p[34];
        const int x0 = gx0[x], x1 = gx1[x], wx = gxw[x];
        // Consecutive output pixels usually share a preview cell.
        // Cache both vertical edges in Q8, without rounding between axes.
        if (x0 != lastLeft || x1 != lastRight) {
            lastLeft = x0; lastRight = x1;
            const int a = glow[y1 * glowWidth + x0], b0 = glow[y1 * glowWidth + x1];
            const int c = glow[y2 * glowWidth + x0], d = glow[y2 * glowWidth + x1];
            // Equal corners interpolate to the same byte at any weight.
            // Retain the screen lookup even when the glow is black.
            if (Colour) uniform = (a == b0 && a == c && a == d) ? (a & 0xffffff) : -1;
            if (!Colour || uniform < 0) for (int k = 0; k < 3; ++k) {
                int shift = k * 8;
                left[k] = ((a >> shift) & 255) * (256 - wy) + ((c >> shift) & 255) * wy;
                right[k] = ((b0 >> shift) & 255) * (256 - wy) + ((d >> shift) & 255) * wy;
            }
        }
        if (Colour && uniform == 0 && blackIdentity) {
            // The actual profile table proves zero light is an identity.
        } else if (Colour && uniform >= 0) {
            r = (uint8_t)screenLinear[(r << 8) | (uniform >> 16)];
            g = (uint8_t)screenLinear[(g << 8) | ((uniform >> 8) & 255)];
            b = (uint8_t)screenLinear[(b << 8) | (uniform & 255)];
        } else {
            const int hr0 = (left[2] * (256 - wx) + right[2] * wx) >> 16;
            const int hg0 = (left[1] * (256 - wx) + right[1] * wx) >> 16;
            const int hb0 = (left[0] * (256 - wx) + right[0] * wx) >> 16;
            r = ((uint8_t)screenLinear[(clamp8(r) << 8) | clamp8(hr0)]);
            g = ((uint8_t)screenLinear[(clamp8(g) << 8) | clamp8(hg0)]);
            b = ((uint8_t)screenLinear[(clamp8(b) << 8) | clamp8(hb0)]);
        }
    }

    enum Mode { General, StockColour, StockMono, StockMonoClean };

    template<Mode mode> void render(jlong *profile = 0) const {
        const bool Colour = mode == StockColour;
        const bool Mono = mode == StockMono || mode == StockMonoClean;
        const bool standard = Mono || Colour;
        const bool withGrain = mode == StockMono || Colour || (mode == General && p[1] > 0);
        int *medium0 = firstGrid, *medium1 = secondGrid;
        int mediumLatticeY = INT_MIN;
        const int rh = standard ? 0 : p[0], grainAmt = p[1], seed = p[2], imgH = p[4];
        const int grainColour = p[5];
        const int highlightTone = standard ? 50 : p[10], shadowTone = standard ? 50 : p[11], sharpAmt = standard ? 0 : p[12];
        const bool bw = Mono || (!Colour && p[13]);
        const bool spectral = !standard && p[15];
        const bool hueResponse = Colour || (!Mono && p[16]);
        const int mrr = p[17], mrg = p[18], mrb = p[19], mgr = p[20], mgg = p[21], mgb = p[22];
        const int mbr = p[23], mbg = p[24], mbb = p[25];
        const int bwWeightR = p[26], bwWeightG = p[27], bwWeightB = p[28];
        const int irG = p[29], irR = p[30], irB = p[31];
        const int mediumCell = p[32], mediumSeed = p[33];
        const int glowWidth = p[34], glowHeight = p[35];

        int keys[256], values[256];
        bool blackIdentity = true, cacheColour = true;
        if (Colour) {
            for (int i = 0; i < 256; ++i) {
                keys[i] = -1;
                if ((uint8_t)screenLinear[i << 8] != i) blackIdentity = false;
            }
        }
        uint32_t recip[256];
        if (hueResponse) {
            for (unsigned d = 3; d <= 255; ++d)
                recip[d] = ((1U << 24) + d - 1) / d;
        }
        for (int j = 0; j < rows; ++j) {
            const int ri = j + topRows, gy = y0 + j;
            int mediumYWeight = 0;
            if (withGrain) {
                int mediumRow = gy / mediumCell;
                if (mediumRow != mediumLatticeY) {
                    if (mediumRow == mediumLatticeY + 1) {
                        int *previous = medium0; medium0 = medium1; medium1 = previous;
                        fill_lattice(medium1, mediumGrid, mediumRow + 1, mediumSeed);
                    } else {
                        fill_lattice(medium0, mediumGrid, mediumRow, mediumSeed);
                        fill_lattice(medium1, mediumGrid, mediumRow + 1, mediumSeed);
                    }
                    mediumLatticeY = mediumRow;
                }
                // These values depend only on the current row; don't calculate y % cell
                // for every pixel in the grain sampling path.
                mediumYWeight = mWeights[gy % mediumCell];
            }
            const uint32_t noiseYTerm = (uint32_t)gy * NOISE_Y_STEP;
            const uint32_t noiseYOffsetTerm = noiseYTerm + NOISE_Y_OFFSET;
            const uint32_t fineNoiseSeed = (uint32_t)seed;
            const uint32_t fineNoiseBase = noiseYTerm ^ fineNoiseSeed;
            const uint32_t fineNoiseOffsetBase = noiseYOffsetTerm ^ fineNoiseSeed;
            const uint32_t redNoiseSeed = fineNoiseSeed ^ 0x5bd1e995U;
            const uint32_t redNoiseBase = noiseYTerm ^ redNoiseSeed;
            const uint32_t redNoiseOffsetBase = noiseYOffsetTerm ^ redNoiseSeed;
            const uint32_t blueNoiseSeed = fineNoiseSeed ^ 0x1b873593U;
            const uint32_t blueNoiseBase = noiseYTerm ^ blueNoiseSeed;
            const uint32_t blueNoiseOffsetBase = noiseYOffsetTerm ^ blueNoiseSeed;
            uint32_t noiseXTerm = 0U;
            const int hwC = (width + 1) >> 1;
            const int hrC = (inRows + 1) >> 1;
            int ca = (ri - 1) >> 1;
            if (ca < 0) ca = 0;
            if (ca >= hrC) ca = hrC - 1;
            int cb2 = ca + 1 < hrC ? ca + 1 : hrC - 1;
            const int cwy = (ri & 1) == 0 ? 192 : 64;
            int y1 = 0, y2 = 0, wy = 0;
            if (!Mono && glow && glowWidth > 0 && glowHeight > 0) {
                int f = imgH > 1 ? gy * (glowHeight - 1) * 256 / (imgH - 1) : 0;
                y1 = f >> 8; y2 = (y1 + 1 < glowHeight) ? y1 + 1 : glowHeight - 1; wy = f & 255;
            }

            const jint *sourceRow = in + ri * width;
            jlong start = Colour ? film_ns() : 0;
            if (Colour) {
                // Sample two rows per strip. Avoid probing for the rest of a
                // high-entropy strip if fewer than one in eight pixels hit.
                if (cacheColour) {
                    int hits = colour_row<true>(sourceRow, out + j * width, recip, keys, values);
                    if (j == 1 && hits * 8 < width) cacheColour = false;
                } else {
                    colour_row<false>(sourceRow, out + j * width, recip, keys, values);
                }
                sourceRow = out + j * width;
                jlong now = film_ns();
                profile[0] += now - start;
                start = now;
            }
            int lastLeft = -1, lastRight = -1, uniform = -1;
            int left[3] = {0}, right[3] = {0};
            // Time the stock glow pass independently, in the existing output row.
            if (Colour) {
                for (int x = 0; x < width; ++x) {
                    const int rgb = sourceRow[x];
                    int r = rgb >> 16, g = (rgb >> 8) & 255, b = rgb & 255;
                    apply_glow<true>(r,g,b,x,y1,y2,wy,lastLeft,lastRight,uniform,left,right,blackIdentity);
                    out[j * width + x] = (r << 16) | (g << 8) | b;
                }
                jlong now = film_ns();
                profile[1] += now - start;
                start = now;
            }
            for (int x = 0; x < width; ++x) {
                const int pixel = sourceRow[x];
                int r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;

                if (rh > 0) {
                    const int cb0 = ((-43 * r - 85 * g + 128 * b) >> 8) + 128;
                    const int cr0 = ((128 * r - 107 * g - 21 * b) >> 8) + 128;
                    const int x0 = cx0[x], x1 = cx1[x], wx = cxw[x];
                    const int t = ((cbF[ca * hwC + x0] * (256 - wx)
                            + cbF[ca * hwC + x1] * wx) >> 8) * (256 - cwy)
                        + ((cbF[cb2 * hwC + x0] * (256 - wx)
                            + cbF[cb2 * hwC + x1] * wx) >> 8) * cwy;
                    const int u = ((crF[ca * hwC + x0] * (256 - wx)
                            + crF[ca * hwC + x1] * wx) >> 8) * (256 - cwy)
                        + ((crF[cb2 * hwC + x0] * (256 - wx)
                            + crF[cb2 * hwC + x1] * wx) >> 8) * cwy;
                    const int dcb = (t >> 8) - cb0, dcr = (u >> 8) - cr0;
                    r = clamp8(r + ((359 * dcr) >> 8));
                    g = clamp8(g - ((88 * dcb + 183 * dcr) >> 8));
                    b = clamp8(b + ((454 * dcb) >> 8));
                }

                if (spectral) {
                    const int q = spectral_pixel(r, g, b, irG, irR, irB, irScale, irMatrix);
                    r = (q >> 16) & 255; g = (q >> 8) & 255; b = q & 255;
                }
                if (!standard && p[14]) {
                    const int mr = (r * mrr + g * mrg + b * mrb) >> 8;
                    const int mg = (r * mgr + g * mgg + b * mgb) >> 8;
                    const int mb = (r * mbr + g * mbg + b * mbb) >> 8;
                    r = clamp8(mr); g = clamp8(mg); b = clamp8(mb);
                }

                if (bw) {
                    const int luma = monochrome_luma(r, g, b, bwWeightR, bwWeightG, bwWeightB, s2l, l2s);
                    r = g = b = lr[luma];
                } else if (!Colour) {
                    tone(r, g, b);
                }
                if (!Colour && hueResponse) {
                    const int rgb = hue_response(r, g, b, hueShift, hueSat, recip);
                    r = rgb >> 16; g = (rgb >> 8) & 255; b = rgb & 255;
                }

                int lum = (77 * r + 151 * g + 28 * b) >> 8;
                if (sharpAmt > 0) {
                    const int yA = ri > 0 ? ri - 1 : 0;
                    const int yB = ri + 1 < inRows ? ri + 1 : inRows - 1;
                    const int xA = x > 0 ? x - 1 : 0;
                    const int xB = x + 1 < width ? x + 1 : width - 1;
                    const int blurValue = (lumIn[yA * width + x] + lumIn[yB * width + x]
                        + lumIn[ri * width + xA] + lumIn[ri * width + xB]) >> 2;
                    const int delta = (lum - blurValue) * sharpAmt / 100;
                    r = clamp8(r + delta); g = clamp8(g + delta); b = clamp8(b + delta);
                }

                if (shadowTone != 50 || highlightTone != 50) {
                    lum = (77 * r + 151 * g + 28 * b) >> 8;
                    const int shadow = shadowTone == 50 ? 0 : tone_weight(160 - lum);
                    const int highlight = highlightTone == 50 ? 0 : tone_weight(lum - 64);
                    const int delta = ((shadowTone - 50) * 160 * shadow
                        + (highlightTone - 50) * 160 * highlight) >> 16;
                    r = clamp8(r + delta); g = clamp8(g + delta); b = clamp8(b + delta);
                }

                if (!Colour && !Mono && glow)
                    apply_glow<false>(r,g,b,x,y1,y2,wy,lastLeft,lastRight,uniform,left,right,false);

                const bool neutral = Mono || (bw && !glow && !hueResponse);
                if (withGrain) {
                    const int luma = neutral ? r : (77 * r + 151 * g + 28 * b) >> 8;
                    const int medium = grain_sample(x, mediumYWeight,
                        mCellX, mWeightX, medium0, medium1);
                    const int fine = noise_value_from_bases(noiseXTerm,
                        fineNoiseBase, fineNoiseOffsetBase);
                    const int baseNoise = composite_noise(fine, medium);
                    const int scale = grainAmt * grainTone[luma];
                    const int delta = (baseNoise * scale) >> 16;
                    const int gainIndex = clamp8(delta + 80);
                    if (neutral) {
                        r = (uint8_t)densityGrain[(gainIndex << 8) | r];
                    } else if (Colour || (grainColour > 0 && !bw)) {
                        const int redNoise = composite_noise(noise_value_from_bases(noiseXTerm,
                            redNoiseBase, redNoiseOffsetBase), medium);
                        const int blueNoise = composite_noise(noise_value_from_bases(noiseXTerm,
                            blueNoiseBase, blueNoiseOffsetBase), medium);
                        const int redDelta = (redNoise * scale) >> 16;
                        const int blueDelta = (blueNoise * scale) >> 16;
                        const int redBlend = (delta * (256 - grainColour) + redDelta * grainColour) >> 8;
                        const int blueBlend = (delta * (256 - grainColour) + blueDelta * grainColour) >> 8;
                        const int redIndex = clamp8(redBlend + 80);
                        const int blueIndex = clamp8(blueBlend + 80);
                        r = (uint8_t)densityGrain[(redIndex << 8) | r];
                        g = (uint8_t)densityGrain[(gainIndex << 8) | g];
                        b = (uint8_t)densityGrain[(blueIndex << 8) | b];
                    } else {
                        r = (uint8_t)densityGrain[(gainIndex << 8) | r];
                        g = (uint8_t)densityGrain[(gainIndex << 8) | g];
                        b = (uint8_t)densityGrain[(gainIndex << 8) | b];
                    }
                }
                out[j * width + x] = neutral
                    ? (jint)(0xff000000U | (uint32_t)r * 0x010101U)
                    : (jint)(0xFF000000U
                    | ((uint32_t)clamp8(r) << 16)
                    | ((uint32_t)clamp8(g) << 8)
                    | (uint32_t)clamp8(b));
                if (withGrain) noiseXTerm += NOISE_X_STEP;
            }
            if (Colour) {
                profile[2] += film_ns() - start;
                ++profile[3];
            }
        }
    }
};

extern "C" JNIEXPORT void JNICALL
Java_org_darkroom_FilmLook_nativeProcessFineStrip(JNIEnv *env, jclass,
        jintArray inputArray, jint width, jint inRows, jint topRows, jint rows,
        jintArray outputArray, jint y0,
        jintArray lutRArray, jintArray lutGArray, jintArray lutBArray,
        jintArray saturationArray, jintArray grainToneArray,
        jintArray hueShiftArray, jintArray hueSatArray,
        jintArray srgbToLinearArray, jintArray linearToSrgbArray,
        jbyteArray screenLinearArray, jbyteArray densityGrainArray,
        jobject workspace, jintArray filterArray,
        jintArray chromaX0Array, jintArray chromaX1Array, jintArray chromaXWeightArray,
        jintArray glowPixelsArray,
        jintArray glowX0Array, jintArray glowX1Array, jintArray glowXWeightArray,
        jintArray mediumCellXArray, jintArray mediumWeightXArray, jintArray mediumWeightsArray,
        jintArray infraredScaleArray, jintArray infraredMatrixArray, jintArray parametersArray, jlongArray profileArray) {
#define GET_INT(name, array) name = (array) ? env->GetIntArrayElements((array), 0) : 0
    jint *in = 0, *out = 0, *lr = 0, *lg = 0, *lb = 0, *sat = 0, *grainTone = 0;
    jint *hueShift = 0, *hueSat = 0, *s2l = 0, *l2s = 0;
    jbyte *screenLinear = 0, *densityGrain = 0;
    jint filter[772];
    jshort *cbF = 0, *crF = 0;
    jint *cx0 = 0, *cx1 = 0, *cxw = 0, *lumIn = 0, *glow = 0;
    jint *gx0 = 0, *gx1 = 0, *gxw = 0;
    jint *mCellX = 0, *mWeightX = 0, *mWeights = 0;
    jint *irScale = 0, *irMatrix = 0, *p = 0;
    int *medium0 = 0, *medium1 = 0;
    int resultOk = 1;

    if (!inputArray || !outputArray || !parametersArray || width <= 0 || inRows <= 0
            || rows <= 0 || topRows < 0 || topRows + rows > inRows) {
        jclass exceptionClass = env->FindClass("java/lang/IllegalArgumentException");
        if (exceptionClass) env->ThrowNew(exceptionClass, "Invalid native film-processing strip");
        return;
    }

    GET_INT(p, parametersArray);
    if (!p || env->ExceptionCheck()) {
        throw_oom(env, "Could not access native film parameters");
        resultOk = 0;
        goto cleanup;
    }
    {
        const int rh = p[0], grainAmt = p[1], grainColour = p[5], glowAmt = p[6];
        const int highlightTone = p[10], shadowTone = p[11], sharpAmt = p[12];
        const int bw = p[13], mixing = p[14], spectral = p[15], hueResponse = p[16];
        const int mrg = p[18], mrb = p[19], mgr = p[20], mgb = p[22], mbr = p[23], mbg = p[24];
        const int bwWeightR = p[26], bwWeightG = p[27], bwWeightB = p[28];
        const int irG = p[29], irR = p[30], irB = p[31], mediumCell = p[32];

        GET_INT(in, inputArray); GET_INT(out, outputArray);
        GET_INT(lr, lutRArray);
        if (!bw) { GET_INT(lg, lutGArray); GET_INT(lb, lutBArray); }
        if (!bw) GET_INT(sat, saturationArray);
        if (grainAmt > 0) GET_INT(grainTone, grainToneArray);
        if (hueResponse) { GET_INT(hueShift, hueShiftArray); GET_INT(hueSat, hueSatArray); }
        if (bw) { GET_INT(s2l, srgbToLinearArray); GET_INT(l2s, linearToSrgbArray); }
        if (glowAmt > 0 && glowPixelsArray) screenLinear = screenLinearArray ? env->GetByteArrayElements(screenLinearArray, 0) : 0;
        if (grainAmt > 0) densityGrain = densityGrainArray
            ? env->GetByteArrayElements(densityGrainArray, 0) : 0;
        if (rh > 0) {
            env->GetIntArrayRegion(filterArray, 0, 772, filter);
            GET_INT(cx0, chromaX0Array); GET_INT(cx1, chromaX1Array); GET_INT(cxw, chromaXWeightArray);
        }

        if (glowAmt > 0 && glowPixelsArray) {
            GET_INT(glow, glowPixelsArray); GET_INT(gx0, glowX0Array);
            GET_INT(gx1, glowX1Array); GET_INT(gxw, glowXWeightArray);
        }
        if (grainAmt > 0) {
            GET_INT(mCellX, mediumCellXArray); GET_INT(mWeightX, mediumWeightXArray); GET_INT(mWeights, mediumWeightsArray);
        }
        if (spectral) { GET_INT(irScale, infraredScaleArray); GET_INT(irMatrix, infraredMatrixArray); }

        if (env->ExceptionCheck() || !in || !out || !lr || (!bw && (!lg || !lb || !sat))
                || (bw && (!s2l || !l2s)) || (grainAmt > 0 && !grainTone)
                || (glowAmt > 0 && glowPixelsArray && !screenLinear)
                || (grainAmt > 0 && !densityGrain)
                || (hueResponse && (!hueShift || !hueSat))
                || (rh > 0 && (!cx0 || !cx1 || !cxw))
                || (glowAmt > 0 && glowPixelsArray && (!glow || !gx0 || !gx1 || !gxw))
                || (grainAmt > 0 && (!mCellX || !mWeightX || !mWeights))
                || (spectral && (!irScale || !irMatrix))) {
            throw_oom(env, "Could not access native film pixel buffers");
            resultOk = 0;
        } else {
            const int mediumGrid = grainAmt > 0 ? (width + mediumCell - 1) / mediumCell + 1 : 0;
            const int chroma = rh > 0 ? ((width+1)/2) * ((inRows+1)/2) : 0;
            const int grids = 2 * mediumGrid;
            const jlong bytes = 4LL*grids + 14LL*chroma + (sharpAmt > 0 ? 4LL*width*inRows : 0);
            int *buf = workspace ? (int*)env->GetDirectBufferAddress(workspace) : 0;
            if (bytes && (!buf || env->GetDirectBufferCapacity(workspace) < bytes)) {
                throw_oom(env, "Native film workspace unavailable");
                resultOk = 0;
            }
            if (resultOk) {
                if (grainAmt > 0) {
                    medium0 = buf; medium1 = medium0 + mediumGrid;
                }
                if (rh > 0) {
                    cbF = (jshort*)(buf + grids);
                    crF = cbF + chroma;
                    denoise(in, width, inRows, rh, filter, cbF, crF);
                }
                if (sharpAmt > 0) {
                    lumIn = buf + grids;
                    for (int i = 0; i < width*inRows; ++i) {
                        unsigned v = in[i];
                        if (spectral) v = spectral_pixel((v>>16)&255, (v>>8)&255, v&255,
                            irG, irR, irB, irScale, irMatrix);
                        int r = (v>>16)&255, g = (v>>8)&255, b = v&255;
                        lumIn[i] = bw ? monochrome_luma(r,g,b,bwWeightR,bwWeightG,bwWeightB,s2l,l2s)
                            : (77*r + 151*g + 28*b) >> 8;
                    }
                }
                const FilmStrip strip = {
                    width, inRows, topRows, rows, y0, mediumGrid,
                    p, in, out, lr, lg, lb, sat, grainTone, hueShift, hueSat, s2l, l2s,
                    screenLinear, densityGrain, cbF, crF, cx0, cx1, cxw, lumIn,
                    glow, gx0, gx1, gxw, mCellX, mWeightX, mWeights, irScale, irMatrix,
                    medium0, medium1
                };
                // Dispatch only after all JNI and workspace checks. Use the same
                // arithmetic for every profile, including custom slider settings.
                if (!bw && !spectral && mixing && hueResponse && glow
                        && rh == 0 && sharpAmt == 0 && shadowTone == 50 && highlightTone == 50
                        && grainAmt > 0 && grainColour > 0
                        && mrb == 0 && mgb == 0 && mbr == 0
                        && (unsigned)mrg <= 256 && (unsigned)mgr <= 256 && (unsigned)mbg <= 256)
                {
                    jlong times[4] = {0,0,0,0};
                    env->GetLongArrayRegion(profileArray, 0, 4, times);
                    if (!env->ExceptionCheck()) {
                        strip.render<FilmStrip::StockColour>(times);
                        env->SetLongArrayRegion(profileArray, 0, 4, times);
                    }
                }
                else if (bw && !spectral && !mixing && !hueResponse && !glow
                        && rh == 0 && sharpAmt == 0 && shadowTone == 50 && highlightTone == 50) {
                    // Preserve custom B&W weights, tone curves and the exact noise seed.
                    if (grainAmt > 0) strip.render<FilmStrip::StockMono>();
                    else strip.render<FilmStrip::StockMonoClean>();
                } else
                    strip.render<FilmStrip::General>();
            }
        }
    }

cleanup:
#define RELEASE_INT(name, array, mode) if (name) env->ReleaseIntArrayElements((array), name, mode)
    RELEASE_INT(in, inputArray, JNI_ABORT); RELEASE_INT(out, outputArray, 0);
    RELEASE_INT(lr, lutRArray, JNI_ABORT); RELEASE_INT(lg, lutGArray, JNI_ABORT); RELEASE_INT(lb, lutBArray, JNI_ABORT);
    RELEASE_INT(sat, saturationArray, JNI_ABORT); RELEASE_INT(grainTone, grainToneArray, JNI_ABORT);
    RELEASE_INT(hueShift, hueShiftArray, JNI_ABORT); RELEASE_INT(hueSat, hueSatArray, JNI_ABORT);
    RELEASE_INT(s2l, srgbToLinearArray, JNI_ABORT); RELEASE_INT(l2s, linearToSrgbArray, JNI_ABORT);
    if (screenLinear) env->ReleaseByteArrayElements(screenLinearArray, screenLinear, JNI_ABORT);
    if (densityGrain) env->ReleaseByteArrayElements(densityGrainArray, densityGrain, JNI_ABORT);
    RELEASE_INT(cx0, chromaX0Array, JNI_ABORT); RELEASE_INT(cx1, chromaX1Array, JNI_ABORT); RELEASE_INT(cxw, chromaXWeightArray, JNI_ABORT);

    RELEASE_INT(glow, glowPixelsArray, JNI_ABORT); RELEASE_INT(gx0, glowX0Array, JNI_ABORT);
    RELEASE_INT(gx1, glowX1Array, JNI_ABORT); RELEASE_INT(gxw, glowXWeightArray, JNI_ABORT);
    RELEASE_INT(mCellX, mediumCellXArray, JNI_ABORT); RELEASE_INT(mWeightX, mediumWeightXArray, JNI_ABORT);
    RELEASE_INT(mWeights, mediumWeightsArray, JNI_ABORT);
    RELEASE_INT(irScale, infraredScaleArray, JNI_ABORT); RELEASE_INT(irMatrix, infraredMatrixArray, JNI_ABORT);
    RELEASE_INT(p, parametersArray, JNI_ABORT);
#undef RELEASE_INT
#undef GET_INT
}

// Blur the preview in two integer passes. The two fixed rows on the stack
// avoid pinning the Java heap or requesting a copy of either image plane.
// Callers supply Q8 mask values in [0,65280], so 800 terms fit in jint.
extern "C" JNIEXPORT jboolean JNICALL
Java_org_darkroom_FilmLook_nativeBlurPreview(JNIEnv *env, jclass,
        jintArray pixels, jintArray scratch, jint w, jint h, jint radius, jint passes) {
    if (w <= 0 || h <= 0 || w > 800 || h > 800 || radius < 1 || radius > 800
            || passes < 1 || passes > 3 || !pixels || !scratch
            || env->IsSameObject(pixels, scratch)
            || env->GetArrayLength(pixels) < w*h || env->GetArrayLength(scratch) < w*h)
        return JNI_FALSE;
    jint row[800], sums[800];
    for (int pass = 0; pass < passes; ++pass) {
        for (int y = 0; y < h; ++y) {
            env->GetIntArrayRegion(pixels, y*w, w, row);
            if (env->ExceptionCheck()) return JNI_FALSE;
            int sum = 0, count = 0;
            for (int k = 0; k <= radius && k < w; ++k) { sum += row[k]; ++count; }
            for (int x = 0; x < w; ++x) {
                sums[x] = sum / count;
                if (x + radius + 1 < w) { sum += row[x + radius + 1]; ++count; }
                if (x >= radius) { sum -= row[x - radius]; --count; }
            }
            env->SetIntArrayRegion(scratch, y*w, w, sums);
            if (env->ExceptionCheck()) return JNI_FALSE;
        }
        // Walk vertically by adding and retiring entire contiguous rows.
        for (int x = 0; x < w; ++x) sums[x] = 0;
        int count = 0, next = 0;
        for (int y = 0; y < h; ++y) {
            while (next < h && next <= y + radius) {
                env->GetIntArrayRegion(scratch, next*w, w, row);
                if (env->ExceptionCheck()) return JNI_FALSE;
                for (int x = 0; x < w; ++x) sums[x] += row[x];
                ++next; ++count;
            }
            if (y > radius) {
                env->GetIntArrayRegion(scratch, (y-radius-1)*w, w, row);
                if (env->ExceptionCheck()) return JNI_FALSE;
                for (int x = 0; x < w; ++x) sums[x] -= row[x];
                --count;
            }
            // Q32 rounded down underestimates by at most one for our bounded sums.
            const uint32_t inverse = 0xffffffffU / (unsigned)count;
            for (int x = 0; x < w; ++x) {
                int q = (int)(((uint64_t)sums[x] * inverse) >> 32);
                row[x] = q + (sums[x] - q * count >= count);
            }
            env->SetIntArrayRegion(pixels, y*w, w, row);
            if (env->ExceptionCheck()) return JNI_FALSE;
        }
    }
    return JNI_TRUE;
}

// Keep JNI transfers bounded even on VMs that copy primitive arrays.
extern "C" JNIEXPORT jboolean JNICALL
Java_org_darkroom_FilmLook_nativeGlowMask(JNIEnv *env, jclass, jintArray pixels,
        jintArray mask, jintArray linear, jint count, jint low, jint span) {
    if (!pixels || !mask || !linear || count <= 0 || count > 800 * 800 ||
        span < 1 || low < 0 || low > 65535 || env->GetArrayLength(linear) < 256 ||
        env->GetArrayLength(pixels) < count || env->GetArrayLength(mask) < count)
        return JNI_FALSE;
    jint lut[256], block[512];
    env->GetIntArrayRegion(linear, 0, 256, lut);
    if (env->ExceptionCheck()) return JNI_FALSE;
    for (int base = 0; base < count; base += 512) {
        const int n = count - base < 512 ? count - base : 512;
        env->GetIntArrayRegion(pixels, base, n, block);
        if (env->ExceptionCheck()) return JNI_FALSE;
        for (int i = 0; i < n; ++i) {
            unsigned pixel = block[i];
            unsigned r = lut[(pixel >> 16) & 255], g = lut[(pixel >> 8) & 255], b = lut[pixel & 255];
            unsigned peak = r > g ? r : g;
            if (b > peak) peak = b;
            unsigned lum = (13933U * r + 46871U * g + 4732U * b + 32768U) >> 16;
            unsigned signal = (lum * 112 + peak * 144 + 128) >> 8;
            // Preserve Java int wrap before signed division, including dark inputs.
            int32_t numerator = (int32_t)((signal - (unsigned)low) * 65535U);
            int t = numerator > 0 ? numerator / span : 0;
            if (t > 65535) t = 65535;
            block[i] = 0;
            if (!t) continue;
            uint64_t smooth = ((uint64_t)t * t * (196605 - 2*t) + 2147418112U) / 4294836225U;
            uint64_t energy = (smooth * signal + 32767) / 65535;
            block[i] = (jint)((energy * 65280 + 32767) / 65535);
        }
        env->SetIntArrayRegion(mask, base, n, block);
        if (env->ExceptionCheck()) return JNI_FALSE;
    }
    return JNI_TRUE;
}
