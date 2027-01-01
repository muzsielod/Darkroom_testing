/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.net.Uri;
import android.media.ExifInterface;
import android.graphics.Rect;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class Pipeline {
    public static final class MemoryException extends IOException {
        MemoryException(OutOfMemoryError cause) {
            super("Not enough memory to develop this photo", cause);
        }
    }

    public interface Progress {
        void onStage(String stage, int percent);
        boolean isCancelled();
    }

    /** Optional diagnostic channel; ordinary UI progress remains unchanged. */
    public interface ProfileProgress extends Progress {
        void onProfile(String summary);
    }

    /** Cumulative wall-clock timings, in milliseconds, for one development operation. */
    private static final class ProfileTimings {
        Progress startup;
        long totalMs, decoderInitMs, decodeMs, resampleMs, halationMs;
        long setupMs, filmMs, jpegEncodeMs, copyMs, pauseMs, resamplePlanMs;
        long previewMs, maskMs, previewExtraMs;
        int previewDiff = -1;
        String previewCheck = "off";
        SequentialScan scan;
        long[] colourNs = new long[4];
        long nativeValidationMs, regionMs, pixelCopyMs;
        String streamCheck = "off";
        int streamBlocks;
        int areaStrips, resizeStrips, decodedRows;
        String resamplerBackend = "not_initialized";
        final long[] nativeResampleNs = new long[PixelResampler.NATIVE_TIMING_COUNT];
        int stripRows, reusedRows, seed;
        boolean shortPauses, reuseRows, reserved;
        String jpegBackend, publishMethod = "direct";

        String summary() {
            return "total_ms=" + totalMs
                + " decoder_init_ms=" + decoderInitMs
                + " decode_ms=" + decodeMs
                + " region_ms=" + regionMs + " pixel_copy_ms=" + pixelCopyMs
                + " decoded_rows=" + decodedRows + " area_strips=" + areaStrips
                + " stream_check=" + streamCheck + " stream_blocks=" + streamBlocks
                + " resize_strips=" + resizeStrips
                + " native_validation_ms=" + nativeValidationMs
                + " resample_plan_ms=" + resamplePlanMs
                + " resample_ms=" + resampleMs
                + " jni_source_get_us=" + (nativeResampleNs[0] / 1000L)
                + " jni_output_get_us=" + (nativeResampleNs[1] / 1000L)
                + " jni_plan_get_us=" + (nativeResampleNs[2] / 1000L)
                + " native_scratch_alloc_us=" + (nativeResampleNs[3] / 1000L)
                + " native_horizontal_us=" + (nativeResampleNs[4] / 1000L)
                + " native_cache_validate_us=" + (nativeResampleNs[5] / 1000L)
                + " native_vertical_us=" + (nativeResampleNs[6] / 1000L)
                + " jni_source_release_us=" + (nativeResampleNs[7] / 1000L)
                + " jni_output_release_us=" + (nativeResampleNs[8] / 1000L)
                + " jni_plan_release_us=" + (nativeResampleNs[9] / 1000L)
                + " native_scratch_free_us=" + (nativeResampleNs[10] / 1000L)
                + " native_total_us=" + (nativeResampleNs[11] / 1000L)
                + " preview_ms=" + previewMs + " mask_ms=" + maskMs
                + " preview_check=" + previewCheck + " preview_diff=" + previewDiff
                + " preview_extra_ms=" + previewExtraMs
                + " colour_us=" + colourNs[0]/1000 + " glow_blend_us=" + colourNs[1]/1000
                + " grain_pack_us=" + colourNs[2]/1000 + " colour_rows=" + colourNs[3]
                + (scan == null ? " scan=off" : scan.summary())
                + " halation_ms=" + halationMs
                + " setup_ms=" + setupMs
                + " film_ms=" + filmMs
                + " jpeg_encode_ms=" + jpegEncodeMs
                + " output_copy_ms=" + copyMs
                + " processing_pause_ms=" + pauseMs
                + " strip_rows=" + stripRows
                + " resampler_backend=" + resamplerBackend
                + " film_backend=" + FilmLook.processingBackend() + " jpeg_backend=" + jpegBackend
                + " seed=" + seed + " publish=" + publishMethod
                + " variant=scan short_pauses=" + shortPauses + " reuse_rows=" + reuseRows
                + " reused_rows=" + reusedRows + " active_ms=" + (totalMs - pauseMs);
        }
    }
    public static final String PREFIX = "DRK";
    private static final long PROCESSING_PAUSE_MS = 1000;
    private static final int FULL_RES_PAUSES = 3;
    private static final int HALF_RES_PAUSES = 2;

    // The camera card rejects long filenames, so outputs use 8.3 names such as DRK00123.JPG.
    public static File outputFor(File in) {
        String n = in.getName();
        int d = n.lastIndexOf('.');
        String stem = (d > 0 ? n.substring(0, d) : n).replaceAll("[^A-Za-z0-9_]", "");
        if (stem.length() > 5) stem = stem.substring(stem.length() - 5);
        while (stem.length() < 5) stem = "0" + stem;
        return new File(in.getParentFile(), PREFIX + stem.toUpperCase() + ".JPG");
    }

    public static boolean isOutputName(String name) {
        String n = name.toLowerCase();
        return n.startsWith("dark_") || n.startsWith(PREFIX.toLowerCase());
    }

    static boolean hasJpegExtension(String lowercaseName) {
        return lowercaseName.endsWith(".jpg") || lowercaseName.endsWith(".jpeg");
    }

    /** Pick a fresh 8.3 name, preserving any earlier complete or interrupted output. */
    public static File unusedOutputFor(File in) throws IOException {
        File parent = in.getParentFile();
        String[] files = parent == null ? null : parent.list();
        if (files == null) {
            throw new IOException("Cannot read photo folder: " + parent);
        }
        Set<String> names = new HashSet<String>();
        for (String file : files) names.add(file.toUpperCase(Locale.US));
        File preferred = outputFor(in);
        if (!names.contains(preferred.getName().toUpperCase(Locale.US))) return preferred;
        for (int i = 1; i <= 99999; i++) {
            String n = Integer.toString(i);
            while (n.length() < 5) n = "0" + n;
            File candidate = new File(parent, PREFIX + n + ".JPG");
            if (!names.contains(candidate.getName())) return candidate;
        }
        throw new IOException("No free DRK output name in " + parent);
    }

    /** Develops a JPEG into the film look. Half mode outputs 50% of source pixels, not 50% per side. */
    public static synchronized void process(Context context, File in, File out, File scratchDir, FilmStock stock,
            DevelopSettings s, Progress p)
            throws InterruptedException, IOException {
        process(context, in, out, scratchDir, stock, s, p,
            context == null || Prefs.fullRes(context), context != null && Prefs.dateImprint(context));
    }

    static synchronized void process(Context context, File in, File out, File scratchDir, FilmStock stock,
            DevelopSettings s, Progress p, boolean fullRes, boolean dateImprint)
            throws InterruptedException, IOException {
        process(context, in, out, scratchDir, stock, s, p, fullRes, dateImprint, false, false, false);
    }

    static synchronized void process(Context context, File in, File out, File scratchDir, FilmStock stock,
            DevelopSettings s, Progress p, boolean fullRes, boolean dateImprint, boolean shortPauses,
            boolean reuseRows, boolean reserved) throws InterruptedException, IOException {
        if (scratchDir != null) ensureScratchDirectory(scratchDir);
        checkCancelled(p);
        ProfileTimings timings = new ProfileTimings();
        timings.startup = p;
        timings.seed = out.getName().hashCode();
        timings.shortPauses = shortPauses;
        timings.reuseRows = reuseRows;
        timings.reserved = reserved;
        long totalStarted = SystemClock.elapsedRealtime();
        p.onStage("Reading JPEG", 2);
        try {
            develop(context, in, out, scratchDir, stock, s, p, timings.seed,
                fullRes, dateImprint, timings);
            timings.totalMs = SystemClock.elapsedRealtime() - totalStarted;
            if (p instanceof ProfileProgress) {
                ((ProfileProgress) p).onProfile(timings.summary());
            }
        } catch (OutOfMemoryError e) {
            throw new MemoryException(e);
        }
    }

    private static void develop(Context context, final File src, File out, File scratchDir, FilmStock st,
            DevelopSettings s, Progress p, int seed, final boolean fullRes, boolean dateImprint,
            ProfileTimings timings)
            throws IOException, InterruptedException {
        long decoderStarted = SystemClock.elapsedRealtime();
        final BitmapRegionDecoder dec = BitmapRegionDecoder.newInstance(src.getAbsolutePath(), false);
        timings.decoderInitMs += SystemClock.elapsedRealtime() - decoderStarted;
        final int sourceWidth = dec.getWidth(), sourceHeight = dec.getHeight();
        final BitmapFactory.Options opts = new BitmapFactory.Options();
        // Decode source rows at native resolution. The half-resolution output is exactly
        // half the source pixel count, not half of each dimension (which would be 25%).
        opts.inSampleSize = 1;
        AlignedRowReader reader = null;
        try {
            PixelSource decoded = new PixelSource() {
                private final RowWindow window = new RowWindow();
                public int width() { return sourceWidth; }
                public int height() { return sourceHeight; }
                public void readRows(int top, int rows, int[] pixels) throws IOException {
                    int reuse = timings.reuseRows ? window.take(pixels, sourceWidth, top, rows) : 0;
                    timings.reusedRows += reuse;
                    if (reuse == rows) {
                        window.remember(pixels, top, rows);
                        return;
                    }
                    Rect rect = new Rect(0, top + reuse, sourceWidth, top + rows);
                    long decodeStarted = SystemClock.elapsedRealtime();
                    Bitmap strip = null;
                    try {
                        strip = dec.decodeRegion(rect, opts);
                        timings.regionMs += SystemClock.elapsedRealtime() - decodeStarted;
                        if (strip == null || strip.getWidth() != sourceWidth || strip.getHeight() != rows - reuse) {
                            throw new IOException("Decode failed");
                        }
                        long copyStarted = SystemClock.elapsedRealtime();
                        strip.getPixels(pixels, reuse * sourceWidth, sourceWidth, 0, 0, sourceWidth, rows - reuse);
                        timings.pixelCopyMs += SystemClock.elapsedRealtime() - copyStarted;
                        timings.decodedRows += rows - reuse;
                        if (timings.reuseRows) window.remember(pixels, top, rows);
                    } finally {
                        if (strip != null) strip.recycle();
                        timings.decodeMs += SystemClock.elapsedRealtime() - decodeStarted;
                    }
                }
            };
            PixelSource output;
            if (fullRes) {
                output = decoded;
            } else {
                // Class initialization includes the native compatibility self-test. Keep that
                // one-time worker cost out of the geometry-plan timing and report it separately.
                p.onStage("Resize setup", 3);
                PixelResampler.initialize();
                timings.nativeValidationMs = PixelResampler.validationTimeMs();
                timings.resamplerBackend = PixelResampler.backendName();
                long planStarted = SystemClock.elapsedRealtime();
                ResampledPixelSource resized = new ResampledPixelSource(decoded,
                    PixelResampler.halfDimension(sourceWidth),
                    PixelResampler.halfDimension(sourceHeight), timings);
                timings.resamplePlanMs += SystemClock.elapsedRealtime() - planStarted;
                if (!timings.reuseRows && s.detail == 50 && sourceWidth == 6000 && sourceHeight == 4000) {
                    reader = new AlignedRowReader(sourceWidth, sourceHeight) {
                        private Bitmap block;
                        void open(int top, int rows) throws IOException {
                            long start = SystemClock.elapsedRealtime();
                            block = dec.decodeRegion(new Rect(0, top, sourceWidth, top + rows), opts);
                            timings.regionMs += SystemClock.elapsedRealtime() - start;
                            if (block == null || block.getWidth() != sourceWidth || block.getHeight() != rows) {
                                throw new IOException("Invalid aligned JPEG block");
                            }
                            timings.decodedRows += rows;
                        }
                        void copy(int[] dst, int offset, int first, int count) {
                            long start = SystemClock.elapsedRealtime();
                            block.getPixels(dst, offset, sourceWidth, 0, first, sourceWidth, count);
                            timings.pixelCopyMs += SystemClock.elapsedRealtime() - start;
                        }
                        void release() {
                            if (block != null) block.recycle();
                            block = null;
                        }
                    };
                    resized.reader = reader;
                    timings.scan = new SequentialScan(src.getAbsolutePath());
                }
                output = resized;
            }
            developRows(context, src, out, scratchDir, st, s, p, seed, dateImprint,
                processingPauses(fullRes), output, timings, sourceWidth, sourceHeight, dec);
        } finally {
            if (timings.scan != null) timings.scan.release();
            if (reader != null) reader.close();
            dec.recycle();
        }
    }

    private interface PixelSource {
        int width();
        int height();
        void readRows(int top, int rows, int[] pixels) throws IOException;
    }

    static int processingPauses(boolean fullRes) {
        return fullRes ? FULL_RES_PAUSES : HALF_RES_PAUSES;
    }

    /** Converts native decoded rows into a lower pixel-count output without throwing away
     * half of each dimension. It holds only the source rows needed by the current strip. */
    private static final class ResampledPixelSource implements PixelSource {
        private final PixelSource source;
        private final int width, height;
        private final PixelResampler.Plan plan;
        private final ProfileTimings timings;
        private final long[] nativeTimings;
        private AlignedRowReader reader;
        private int[] sourceRows = new int[0];

        ResampledPixelSource(PixelSource source, int width, int height) {
            this(source, width, height, null);
        }

        ResampledPixelSource(PixelSource source, int width, int height, ProfileTimings timings) {
            if (source == null || width <= 0 || height <= 0
                    || width > source.width() || height > source.height()) {
                throw new IllegalArgumentException("Invalid resampled image dimensions");
            }
            this.source = source;
            this.width = width;
            this.height = height;
            this.plan = new PixelResampler.Plan(source.width(), source.height(), width, height);
            this.timings = timings;
            this.nativeTimings = timings == null
                ? null : new long[PixelResampler.NATIVE_TIMING_COUNT + 1];
        }
        public int width() { return width; }
        public int height() { return height; }
        public void readRows(int top, int rows, int[] pixels) throws IOException {
            if (top < 0 || rows < 0 || top + rows > height || pixels == null
                    || pixels.length < width * rows) {
                throw new IllegalArgumentException("Invalid output row range");
            }
            if (rows == 0) return;
            double yScale = source.height() / (double) height;
            int sourceTop = (int) Math.floor(top * yScale);
            int sourceBottom = (int) Math.ceil((top + rows) * yScale);
            sourceBottom = Math.min(source.height(), sourceBottom);
            int neededRows = sourceBottom - sourceTop;
            int neededPixels = source.width() * neededRows;
            Progress startup = top == 0 && timings != null ? timings.startup : null;
            if (startup != null) startup.onStage("Source buffer " + neededRows + " rows", 8);
            if (sourceRows.length < neededPixels) sourceRows = new int[neededPixels];
            if (startup != null) startup.onStage("JPEG region decode", 8);
            boolean verify = reader != null && reader.blocks == 0;
            if (reader == null || verify) source.readRows(sourceTop, neededRows, sourceRows);
            if (reader != null) {
                long start = SystemClock.elapsedRealtime();
                boolean ok = reader.read(sourceTop, neededRows, sourceRows, verify ? pixels : null);
                timings.decodeMs += SystemClock.elapsedRealtime() - start;
                timings.streamCheck = reader.status;
                timings.streamBlocks = reader.blocks;
                if (!ok) {
                    reader = null;
                    if (!verify) source.readRows(sourceTop, neededRows, sourceRows);
                }
            }
            if (timings != null && timings.scan != null) {
                if (startup != null) startup.onStage("Comparing JPEG scan", 8);
                timings.scan.check(sourceRows, sourceTop, neededRows);
            }
            if (startup != null) startup.onStage("First resize", 8);
            long resampleStarted = timings == null ? 0 : SystemClock.elapsedRealtime();
            PixelResampler.resampleRows(sourceRows, source.width(), source.height(), sourceTop,
                neededRows, pixels, width, top, rows, height, plan, nativeTimings);
            if (timings != null) {
                timings.resampleMs += SystemClock.elapsedRealtime() - resampleStarted;
                timings.resizeStrips++;
                timings.areaStrips += (int) nativeTimings[PixelResampler.NATIVE_TIMING_COUNT];
                for (int i = 0; i < timings.nativeResampleNs.length; i++) {
                    timings.nativeResampleNs[i] += nativeTimings[i];
                }
            }
        }
    }

    private static void developRows(Context context, File glowFile, File out,
            File scratchDir, FilmStock st, DevelopSettings s, Progress p, int seed, boolean dateImprint,
            int pauseCount, PixelSource source, ProfileTimings timings, int sourceWidth, int sourceHeight,
            BitmapRegionDecoder decoder)
            throws IOException, InterruptedException {
        boolean directOutput = scratchDir == null;
        File tmp = out;
        if (!directOutput) {
            try {
                tmp = File.createTempFile("darkroom-output-", ".jpg", scratchDir);
            } catch (IOException e) {
                throw scratchSpaceError(scratchDir, e);
            }
        }
        OutputStream fo = null;
        OutputTarget target = null;
        try {
            int W = source.width(), H = source.height();
            if (W <= 0 || H <= 0) throw new IOException("Invalid image dimensions");
            long setupStarted = SystemClock.elapsedRealtime();
            DateImprint imprint = prepareDateImprint(context, glowFile, dateImprint, W, H);
            p.onStage("Film setup", 4);
            FilmLook look = new FilmLook(st, s, seed, W, H);
            timings.setupMs += SystemClock.elapsedRealtime() - setupStarted;
            if (look.wantsGlow()) {
                long halationStarted = SystemClock.elapsedRealtime();
                prepareHalation(glowFile, look, p, sourceWidth, sourceHeight, timings, decoder);
                timings.halationMs += SystemClock.elapsedRealtime() - halationStarted;
            }
            checkCancelled(p);
            long writerSetupStarted = SystemClock.elapsedRealtime();
            p.onStage("JPEG writer setup", 7);
            String comment = filmComment(st, s, W, H);
            byte[] exif = JpegExif.create(glowFile, comment, W, H);
            target = openOutput(context, tmp);
            fo = new BufferedOutputStream(target.stream, 1 << 16);
            JpegWriter jw = new JpegWriter(fo, W, H, 92, comment, exif);
            timings.setupMs += SystemClock.elapsedRealtime() - writerSetupStarted;
            writeDevelopedRows(source, look, imprint, jw, p, pauseCount, timings);

            timings.colourNs = look.colourNs;
            p.onStage("Saving", 97);
            checkCancelled(p);
            long jpegFinishStarted = SystemClock.elapsedRealtime();
            jw.finish();
            timings.jpegBackend = jw.nativeEnabled() ? "C++" : "Java";
            fo.close();
            fo = null;
            timings.jpegEncodeMs += SystemClock.elapsedRealtime() - jpegFinishStarted;
            if (!directOutput) {
                long copyStarted = SystemClock.elapsedRealtime();
                checkCancelled(p);
                boolean moved = OutputPublisher.tryMove(tmp, out, timings.reserved);
                if (!moved) copyOutput(context, tmp, out, p);
                timings.publishMethod = moved ? "rename" : "copy";
                timings.copyMs += SystemClock.elapsedRealtime() - copyStarted;
            }
            target.complete = true;
            p.onStage("Saving", 100);
        } finally {
            if (fo != null) { try { fo.close(); } catch (IOException e) { /* ignore */ } }
            if (!directOutput) tmp.delete();
            if (target != null) target.cleanup();
        }
    }

    private static DateImprint prepareDateImprint(Context context, File source, boolean enabled,
            int width, int height) throws IOException {
        if (context == null || !enabled) return null;
        ExifInterface exif = new ExifInterface(source.getAbsolutePath());
        String date = DateImprint.format(exif.getAttribute("DateTimeOriginal"),
            exif.getAttribute(ExifInterface.TAG_DATETIME));
        return new DateImprint(date, width, height);
    }

    private static void prepareHalation(File source, FilmLook look, Progress progress,
            int sourceWidth, int sourceHeight, ProfileTimings timings, BitmapRegionDecoder decoder)
            throws IOException, InterruptedException {
        checkCancelled(progress);
        progress.onStage("Halation", 6);
        // The open region decoder already supplied the original JPEG dimensions.
        long started = SystemClock.elapsedRealtime();
        BitmapFactory.Options options = new BitmapFactory.Options();
        // Bound the longest edge, not only the width: portrait photos can have a much
        // taller preview, and the halo radius is defined relative to the preview long edge.
        options.inSampleSize = FilmLook.halationPreviewSampleSize(sourceWidth, sourceHeight);
        progress.onStage("Halation preview", 6);
        Bitmap preview = BitmapFactory.decodeFile(source.getAbsolutePath(), options);
        if (preview == null) throw new IOException("Could not decode halation preview");
        int width = preview.getWidth(), height = preview.getHeight();
        int[] pixels;
        try {
            checkCancelled(progress);
            pixels = new int[width * height];
            preview.getPixels(pixels, 0, width, 0, 0, width, height);
        } finally {
            preview.recycle();
        }
        checkCancelled(progress);
        timings.previewMs = SystemClock.elapsedRealtime() - started;
        if (timings.scan != null && width == 750 && height == 500 && options.inSampleSize == 8) {
            progress.onStage("Comparing sampled JPEG regions", 6);
            long compareStart = SystemClock.elapsedRealtime();
            comparePreview(decoder, pixels, timings, progress);
            timings.previewExtraMs = SystemClock.elapsedRealtime() - compareStart;
        }
        progress.onStage("Scan halation mask", 6);
        started = SystemClock.elapsedRealtime();
        look.consumeGlowPreview(pixels, width, height);
        timings.maskMs = SystemClock.elapsedRealtime() - started;
    }

    // Compare every preview pixel while retaining only one sampled band.
    // Always use the original preview for the actual glow calculation.
    private static void comparePreview(BitmapRegionDecoder decoder, int[] reference,
            ProfileTimings timings, Progress progress) throws InterruptedException {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 8;
            int[] band = new int[750 * 8];
            int diff = 0;
            for (int y = 0; y < 500; y += 8) {
                checkCancelled(progress);
                int rows = Math.min(8, 500 - y);
                Bitmap block = decoder.decodeRegion(new Rect(0, y * 8, 6000, (y + rows) * 8), opts);
                if (block == null) { timings.previewCheck = "empty"; return; }
                try {
                    if (block.getWidth() != 750 || block.getHeight() != rows) {
                        timings.previewCheck = "size";
                        return;
                    }
                    block.getPixels(band, 0, 750, 0, 0, 750, rows);
                } finally {
                    block.recycle();
                }
                for (int i = 0; i < rows * 750; ++i)
                    if (band[i] != reference[y * 750 + i]) ++diff;
            }
            timings.previewDiff = diff;
            timings.previewCheck = diff == 0 ? "matched" : "different";
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            timings.previewCheck = "failed";
        }
    }

    private static void writeDevelopedRows(PixelSource source, FilmLook look, DateImprint imprint,
            JpegWriter writer, Progress progress, int pauseCount) throws IOException, InterruptedException {
        writeDevelopedRows(source, look, imprint, writer, progress, pauseCount, null);
    }

    private static void writeDevelopedRows(PixelSource source, FilmLook look, DateImprint imprint,
            JpegWriter writer, Progress progress, int pauseCount, ProfileTimings timings)
            throws IOException, InterruptedException {
        int width = source.width(), height = source.height(), margin = look.margin();
        int stripRows = Math.max(8, Math.min(64, 200000 / width)) & ~1; // target ~200k pixels per strip, keep even
        // Short images keep the previous granularity so scheduled cooling pauses are not skipped.
        if (height < 512) stripRows = Math.min(stripRows, 32);
        int[] input = null, output = null;
        int row = 0;
        int nextPause = 1;
        while (row < height) {
            checkCancelled(progress);
            int rows = Math.min(stripRows, height - row);
            int top = Math.max(0, row - margin), bottom = Math.min(height, row + rows + margin);
            int inputRows = bottom - top;
            try {
                if (row == 0 && timings != null) progress.onStage("First strip buffers", 8);
                if (input == null || input.length < width * inputRows) {
                    input = new int[width * Math.min(height, stripRows + 2 * margin)];
                    output = new int[width * rows];
                }
                if (row == 0 && timings != null) progress.onStage("First strip read", 8);
                source.readRows(top, inputRows, input);
            } catch (OutOfMemoryError e) {
                if (stripRows <= 8) throw new MemoryException(e);
                stripRows = Math.max(8, stripRows / 2) & ~1;
                input = null;
                output = null;
                continue;
            }
            long filmStarted = timings == null ? 0 : SystemClock.elapsedRealtime();
            if (row == 0 && timings != null) progress.onStage("First film pass", 9);
            look.process(input, width, inputRows, row - top, rows, output, row);
            if (timings != null) timings.filmMs += SystemClock.elapsedRealtime() - filmStarted;
            if (imprint != null) imprint.draw(output, width, row, rows);
            checkCancelled(progress);
            long jpegStarted = timings == null ? 0 : SystemClock.elapsedRealtime();
            if (row == 0 && timings != null) progress.onStage("First JPEG band", 9);
            writer.writeRows(output, 0, width, rows);
            if (timings != null) timings.jpegEncodeMs += SystemClock.elapsedRealtime() - jpegStarted;
            row += rows;
            progress.onStage("Film look " + width + "x" + height + " (" + FilmLook.processingBackend() + ")",
                10 + (int) ((long) row * 85 / height));
            if (row < height && nextPause <= pauseCount
                    && (long) row * (pauseCount + 1) >= (long) height * nextPause) {
                nextPause++;
                progress.onStage("Processing pause", 10 + (int) ((long) row * 85 / height));
                long pauseStarted = timings == null ? 0 : SystemClock.elapsedRealtime();
                pauseProcessing(progress, timings != null && timings.shortPauses);
                if (timings != null) timings.pauseMs += SystemClock.elapsedRealtime() - pauseStarted;
            }
        }
        if (timings != null) timings.stripRows = stripRows;
    }

    private static void pauseProcessing(Progress progress, boolean shorter) throws InterruptedException {
        long duration = shorter ? 500 : PROCESSING_PAUSE_MS;
        for (int elapsed = 0; elapsed < duration; elapsed += 100) {
            if (progress.isCancelled()) throw new InterruptedException("Development cancelled");
            Thread.sleep(100);
        }
    }

    private static void ensureScratchDirectory(File dir) throws IOException {
        if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
            throw new IOException("External storage is not mounted; insert or mount the SD card");
        }
        if (dir == null) throw new IOException("External-storage cache is unavailable");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Could not create external-storage cache: " + dir.getAbsolutePath());
        }
        if (!dir.canWrite()) {
            throw new IOException("External-storage cache is not writable: " + dir.getAbsolutePath());
        }
    }

    private static IOException scratchSpaceError(File dir, IOException cause) {
        long free = dir == null ? 0 : dir.getUsableSpace();
        return new IOException("SD-card scratch storage (" + (dir == null ? "unavailable" : dir.getAbsolutePath())
                + ", " + free / (1024 * 1024) + " MiB free): " + cause.getMessage(), cause);
    }

    private static void checkCancelled(Progress progress) throws InterruptedException {
        if (progress.isCancelled()) throw new InterruptedException("Development paused or cancelled");
    }

    static String filmComment(FilmStock stock, DevelopSettings s, int width, int height) {
        return "Darkroom film=" + stock.id.replaceAll("[^A-Za-z0-9_.-]", "_")
                + "; name=" + stock.name.replaceAll("[\\p{Cntrl};]", " ")
                + "; revision=" + stock.profileRevision
                + "; highlightTone=" + s.highlightTone + "; shadowTone=" + s.shadowTone
                + "; grain=" + s.grain + "; detail=" + s.detail + "; halation=" + s.halation
                + "; contrast=" + s.contrast + "; saturation=" + s.saturation
                + "; highlightRolloff=" + s.highlightRolloff + "; size=" + width + "x" + height;
    }

    private static void copyOutput(Context context, File staged, File out, Progress progress)
            throws IOException, InterruptedException {
        File parent = out.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            throw new IOException("Output folder is unavailable: " + parent);
        }
        InputStream in = new BufferedInputStream(new FileInputStream(staged), 1 << 16);
        OutputTarget target = null;
        OutputStream output = null;
        try {
            target = openOutput(context, out);
            output = new BufferedOutputStream(target.stream, 1 << 16);
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) != -1) {
                checkCancelled(progress);
                output.write(buf, 0, n);
            }
            checkCancelled(progress);
            output.flush();
            output.close();
            output = null;
            target.complete = true;
        } catch (IOException e) {
            throw new IOException("Could not write output " + out.getAbsolutePath()
                    + ": " + e.getMessage(), e);
        } finally {
            try {
                in.close();
            } finally {
                try {
                    if (output != null) output.close();
                } finally {
                    if (target != null) target.cleanup();
                }
            }
        }
    }

    private static final class OutputTarget {
        final OutputStream stream;
        final ContentResolver resolver;
        final Uri uri;
        final File file;
        boolean complete;

        OutputTarget(OutputStream stream, ContentResolver resolver, Uri uri, File file) {
            this.stream = stream;
            this.resolver = resolver;
            this.uri = uri;
            this.file = file;
        }

        void cleanup() {
            if (!complete) {
                if (uri != null) resolver.delete(uri, null, null);
                if (file.exists()) file.delete();
            }
        }
    }

    private static OutputTarget openOutput(Context context, File file) throws IOException {
        try {
            return new OutputTarget(new FileOutputStream(file), null, null, file);
        } catch (IOException fileError) {
            if (context == null) throw fileError;
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DATA, file.getAbsolutePath());
            values.put(MediaStore.Images.Media.TITLE, file.getName());
            values.put(MediaStore.Images.Media.DISPLAY_NAME, file.getName());
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("File output failed (" + fileError.getMessage()
                        + ") and MediaStore could not create " + file.getAbsolutePath(), fileError);
            }
            try {
                OutputStream stream = resolver.openOutputStream(uri);
                if (stream == null) throw new IOException("MediaStore returned no output stream");
                return new OutputTarget(stream, resolver, uri, file);
            } catch (IOException e) {
                resolver.delete(uri, null, null);
                throw new IOException("File output failed (" + fileError.getMessage()
                        + ") and MediaStore could not write " + file.getAbsolutePath()
                        + ": " + e.getMessage(), e);
            } catch (RuntimeException e) {
                resolver.delete(uri, null, null);
                throw new IOException("File output failed (" + fileError.getMessage()
                        + ") and MediaStore could not write " + file.getAbsolutePath()
                        + ": " + e.getMessage(), e);
            }
        } catch (RuntimeException e) {
            throw new IOException("Could not open output " + file.getAbsolutePath()
                    + " through File or MediaStore: " + e.getMessage(), e);
        }
    }
}
