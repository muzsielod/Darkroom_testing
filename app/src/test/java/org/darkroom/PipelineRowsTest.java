package org.darkroom;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class PipelineRowsTest {
    @Test public void stripProcessingMatchesWholeImageEncoding() throws Exception {
        int width = 17, height = 39;
        int[] pixels = new int[width * height];
        Random random = new Random(23);
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt() | 0xff000000;
        FilmStock stock = new FilmStock("test", "Test", "");
        stock.grainColor = 0.6;
        DevelopSettings settings = new DevelopSettings();
        int[] rendered = new int[pixels.length];
        new FilmLook(stock, settings, 17, width, height)
            .process(pixels, width, height, 0, height, rendered, 0);

        ByteArrayOutputStream expected = new ByteArrayOutputStream();
        JpegWriter wholeWriter = new JpegWriter(expected, width, height, 92);
        wholeWriter.writeRows(rendered, 0, width, height);
        wholeWriter.finish();

        ByteArrayOutputStream actual = new ByteArrayOutputStream();
        JpegWriter stripWriter = new JpegWriter(actual, width, height, 92);
        RecordingProgress progress = new RecordingProgress();
        writeRows(source(width, height, pixels), new FilmLook(stock, settings, 17, width, height),
            stripWriter, progress, 3);
        stripWriter.finish();
        assertArrayEquals(expected.toByteArray(), actual.toByteArray());
        assertTrue(progress.stages.contains("Processing pause"));
        assertEquals(Integer.valueOf(95), progress.percentages.get(progress.percentages.size() - 1));
    }

    @Test public void largerStripProcessingMatchesWholeImageEncoding() throws Exception {
        int width = 17, height = 600;
        int[] pixels = new int[width * height];
        Random random = new Random(231);
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt() | 0xff000000;

        FilmStock stock = new FilmStock("test", "Test", "");
        stock.grainColor = 0.6;
        DevelopSettings settings = new DevelopSettings();
        settings.detail = 0; // Exercise chroma denoise and its input-buffer mutation across strips.

        int[] rendered = new int[pixels.length];
        new FilmLook(stock, settings, 231, width, height)
            .process(pixels.clone(), width, height, 0, height, rendered, 0);

        ByteArrayOutputStream expected = new ByteArrayOutputStream();
        JpegWriter wholeWriter = new JpegWriter(expected, width, height, 92);
        wholeWriter.writeRows(rendered, 0, width, height);
        wholeWriter.finish();

        ByteArrayOutputStream actual = new ByteArrayOutputStream();
        JpegWriter stripWriter = new JpegWriter(actual, width, height, 92);
        writeRows(source(width, height, pixels),
            new FilmLook(stock, settings, 231, width, height),
            stripWriter, new RecordingProgress(), 0);
        stripWriter.finish();

        assertArrayEquals("larger strip processing must preserve exact JPEG output",
            expected.toByteArray(), actual.toByteArray());
    }

    @Test public void cancellationStopsBeforeReadingRows() throws Exception {
        int[] pixels = new int[16];
        RecordingProgress progress = new RecordingProgress();
        progress.cancelled = true;
        try {
            writeRows(source(4, 4, pixels),
                new FilmLook(new FilmStock("test", "Test", ""), new DevelopSettings(), 1, 4, 4),
                new JpegWriter(new ByteArrayOutputStream(), 4, 4, 92), progress, 3);
            fail("Expected cancellation");
        } catch (InvocationTargetException e) {
            assertTrue(e.getCause() instanceof InterruptedException);
        }
    }

    @Test public void cancellationDuringProcessingPauseStopsBeforeNextStrip() throws Exception {
        int width = 17, height = 100;
        int[] pixels = new int[width * height];
        final List<String> stages = new ArrayList<String>();
        Pipeline.Progress progress = new Pipeline.Progress() {
            public void onStage(String stage, int percent) { stages.add(stage); }
            public boolean isCancelled() { return stages.contains("Processing pause"); }
        };
        try {
            writeRows(source(width, height, pixels),
                new FilmLook(new FilmStock("test", "Test", ""), new DevelopSettings(), 1, width, height),
                new JpegWriter(new ByteArrayOutputStream(), width, height, 92), progress, 3);
            fail("Expected cancellation during processing pause");
        } catch (InvocationTargetException e) {
            assertTrue(e.getCause() instanceof InterruptedException);
            assertEquals("Processing pause", stages.get(stages.size() - 1));
        }
    }

    @Test public void resolutionControlsNumberAndSpacingOfProcessingPauses() throws Exception {
        int width = 17, height = 192;
        int[] pixels = new int[width * height];
        RecordingProgress full = new RecordingProgress();
        RecordingProgress half = new RecordingProgress();
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        assertEquals(3, Pipeline.processingPauses(true));
        assertEquals(2, Pipeline.processingPauses(false));
        ByteArrayOutputStream fullOutput = new ByteArrayOutputStream();
        ByteArrayOutputStream halfOutput = new ByteArrayOutputStream();
        JpegWriter fullWriter = new JpegWriter(fullOutput, width, height, 92);
        JpegWriter halfWriter = new JpegWriter(halfOutput, width, height, 92);
        writeRows(source(width, height, pixels), new FilmLook(stock, settings, 1, width, height),
            fullWriter, full, Pipeline.processingPauses(true));
        writeRows(source(width, height, pixels), new FilmLook(stock, settings, 1, width, height),
            halfWriter, half, Pipeline.processingPauses(false));
        fullWriter.finish();
        halfWriter.finish();
        assertArrayEquals(fullOutput.toByteArray(), halfOutput.toByteArray());
        assertEquals(java.util.Arrays.asList(31, 52, 73), pausePercentages(full));
        assertEquals(java.util.Arrays.asList(38, 66), pausePercentages(half));
    }

    private static List<Integer> pausePercentages(RecordingProgress progress) {
        List<Integer> result = new ArrayList<Integer>();
        for (int i = 0; i < progress.stages.size(); i++) {
            if ("Processing pause".equals(progress.stages.get(i))) result.add(progress.percentages.get(i));
        }
        return result;
    }

    private static Object source(final int width, final int height, final int[] pixels) throws Exception {
        Class<?> type = Class.forName("org.darkroom.Pipeline$PixelSource");
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
            new InvocationHandler() {
                public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("width".equals(method.getName())) return width;
                    if ("height".equals(method.getName())) return height;
                    if ("readRows".equals(method.getName())) {
                        int top = (Integer) args[0], rows = (Integer) args[1];
                        System.arraycopy(pixels, top * width, (int[]) args[2], 0, rows * width);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
            });
    }

    private static void writeRows(Object source, FilmLook look, JpegWriter writer, Pipeline.Progress progress,
            int pauseCount)
            throws Exception {
        Method method = Pipeline.class.getDeclaredMethod("writeDevelopedRows",
            Class.forName("org.darkroom.Pipeline$PixelSource"), FilmLook.class, DateImprint.class,
            JpegWriter.class, Pipeline.Progress.class, int.class);
        method.setAccessible(true);
        method.invoke(null, source, look, null, writer, progress, pauseCount);
    }

    private static final class RecordingProgress implements Pipeline.Progress {
        final List<String> stages = new ArrayList<String>();
        final List<Integer> percentages = new ArrayList<Integer>();
        boolean cancelled;
        public void onStage(String stage, int percent) {
            stages.add(stage);
            percentages.add(percent);
        }
        public boolean isCancelled() { return cancelled; }
    }

    @Test public void overlappingContextRowsAreReadOnlyOnceAcrossLargeStrips() throws Exception {
        final int width = 17, height = 600;
        final int[] pixels = new int[width * height];
        final int[] rowReads = new int[height];
        Random random = new Random(0x71a5);
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt() | 0xff000000;

        Class<?> pixelSourceType = Class.forName("org.darkroom.Pipeline$PixelSource");
        Object countedSource = Proxy.newProxyInstance(pixelSourceType.getClassLoader(),
            new Class<?>[] { pixelSourceType }, new InvocationHandler() {
                public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("width".equals(method.getName())) return width;
                    if ("height".equals(method.getName())) return height;
                    if ("readRows".equals(method.getName())) {
                        int top = (Integer) args[0], rows = (Integer) args[1];
                        for (int y = top; y < top + rows; y++) rowReads[y]++;
                        System.arraycopy(pixels, top * width, (int[]) args[2], 0, rows * width);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
            });

        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.detail = 0;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        JpegWriter writer = new JpegWriter(output, width, height, 92);
        writeRows(countedSource, new FilmLook(stock, settings, 0x71a5, width, height),
            writer, new RecordingProgress(), 0);
        writer.finish();

        for (int y = 0; y < height; y++) {
            assertEquals("source row " + y + " should be decoded only once", 1, rowReads[y]);
        }
    }
}
