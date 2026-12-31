// GPL-2.0-or-later. Standalone host test, no Android or JUnit dependencies.
package org.darkroom;

import java.io.*;
import java.util.*;
import java.security.MessageDigest;

public final class NativeParity {
    static int[] pixels(int count, int seed) {
        Random random = new Random(seed);
        int[] rgb = new int[count];
        for (int i = 0; i < count; i++) rgb[i] = 0xff000000 | random.nextInt();
        return rgb;
    }

    static byte[] encode(int w, int h, int quality, boolean fast, int[] rgb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JpegWriter writer = fast ? new JpegWriter(out, w, h, quality, "test", null)
            : new JpegWriter(out, w, h, quality, "test", null, false);
        for (int y = 0; y < h; y += 13)
            writer.writeRows(rgb, 3 + y * (w + 5), w + 5, Math.min(13, h - y));
        writer.finish();
        if (fast && !writer.nativeEnabled()) throw new AssertionError("Native encoder unavailable "+w+"x"+h+" q="+quality);
        return out.toByteArray();
    }

    static void jpeg() throws Exception {
        int count = 0;
        for (int w : new int[]{1, 2, 7, 8, 15, 16, 17, 31, 32, 63, 139, 4243, 6000})
            for (int h : new int[]{1, 15, 16, 17, 33, 65})
                for (int q : new int[]{1, 50, 92, 100}) {
                    int[] rgb = pixels((w + 5) * h, w * 113 + h);
                    if (!Arrays.equals(encode(w,h,q,false,rgb), encode(w,h,q,true,rgb)))
                        throw new AssertionError(w+"x"+h+" quality "+q);
                    count++;
                }
        System.out.println("Byte-identical JPEGs: " + count);
    }

    public static void main(String[] args) throws Exception {
        boolean fast = args[0].equals("native");
        if (!FilmLook.processingBackend().equals(fast ? "C++" : "Java"))
            throw new AssertionError("Unexpected film backend");
        if (fast) jpeg();
        File[] films = new File("app/src/main/assets/films").listFiles();
        Arrays.sort(films);
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        int count = 0;
        for (File file : films) {
            if (!file.getName().endsWith(".film")) continue;
            FilmStock film;
            try (InputStream input = new FileInputStream(file)) {
                film = FilmStock.read(file.getName(), input, true);
            }
            for (int detail : new int[]{0,35,50,80}) {
                int w = 137, h = 117;
                DevelopSettings settings = new DevelopSettings();
                settings.detail = detail;
                settings.grain = detail == 0 ? 0 : 61;
                settings.halation = detail == 35 ? 27 : 0;
                settings.shadowTone = detail == 50 ? 50 : 63;
                settings.bwFilter = 2;
                FilmLook look = new FilmLook(film, settings, -37231, w, h);
                if (look.wantsGlow()) look.setGlow(pixels(31*29,22),31,29);
                int[] input = pixels(w*h,123);
                for (int y = 0; y < h; y += 32) {
                    int top = Math.max(0,y-look.margin()), rows = Math.min(32,h-y);
                    int end = Math.min(h,y+rows+look.margin());
                    int[] output = new int[w*rows];
                    look.process(Arrays.copyOfRange(input,w*top,w*end),w,end-top,y-top,rows,output,y);
                    for (int p : output)
                        for (int shift = 0; shift < 32; shift += 8) hash.update((byte)(p >> shift));
                }
                count++;
            }
        }
        if (count == 0 || !FilmLook.processingBackend().equals(fast ? "C++" : "Java"))
            throw new AssertionError("Missing profiles or backend fallback");
        StringBuilder digest = new StringBuilder();
        for (byte b : hash.digest()) digest.append(String.format("%02x",b & 255));
        // ce03576: native and Java clamp the top denoise neighbour differently.
        String expected = fast ? "11c627359dd5cf95ad7187da91c0fed065ee0dace79565ae09c254bbd90553d8"
            : "efaefc42a0b8d468d2cee5e66172c04cf721b34db38369cff2b5b9eee3c26d2a";
        System.out.println("Film cases: "+count+" "+digest);
        if (!expected.equals(digest.toString())) throw new AssertionError("Film output changed");
    }
}
