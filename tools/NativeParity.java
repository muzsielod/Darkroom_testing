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
        // Neutral blocks with all possible grays, odd edges and colour
        // on either side exercise both chroma DC predictor transitions.
        for (int q : new int[]{1,50,92,100}) {
            int w = 67, h = 33;
            int[] rgb = pixels((w+5)*h, 42);
            for (int y=0; y<h; y++) for (int x=0; x<w; x++)
                if ((x>=16 && x<48) || x>=64)
                    rgb[3+y*(w+5)+x] = 0xff000000 | (((y%16)*16+x%16)*0x10101);
            if (!Arrays.equals(encode(w,h,q,false,rgb), encode(w,h,q,true,rgb)))
                throw new AssertionError("Gray MCU mismatch q="+q);
            count++;
        }
        // Exercise empty AC masks, long zero runs and high-frequency terms
        // in both halves of the zigzag, including the last coefficient.
        for (int q : new int[]{1,50,92,100}) {
            int w = 6000, h = 17;
            int[] rgb = new int[(w+5)*h];
            for (int y=0; y<h; y++) for (int x=0; x<w; x++) {
                int v;
                switch ((x/16)%5) {
                    case 0: v = 128; break;
                    case 1: v = (x&7)*30; break;
                    case 2: v = (y&7)*30; break;
                    case 3: v = ((x^y)&1)*255; break;
                    default: v = (x+y)&255;
                }
                rgb[3+y*(w+5)+x] = 0xff000000 | (v<<16) | (v<<8) | (x<3000?v:255-v);
            }
            if (!Arrays.equals(encode(w,h,q,false,rgb), encode(w,h,q,true,rgb)))
                throw new AssertionError("Sparse AC mismatch q="+q);
            count++;
        }
        System.out.println("Byte-identical JPEGs: " + count);
    }

    // Stock colour settings exercise the specialized loop. Include flat,
    // mixed and nonuniform preview cells, and a return to the general loop.
    static void stockColour() throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        for (String id : new String[]{"portra400", "cine800t"}) {
            FilmStock film;
            try (InputStream input = new FileInputStream("app/src/main/assets/films/"+id+".film")) {
                film = FilmStock.read(id+".film", input, true);
            }
            for (int mode = 0; mode < 5; ++mode) {
                int w = 701, h = 183;
                DevelopSettings settings = DevelopSettings.forStock(film);
                if (mode == 3) settings.shadowTone = 49;
                FilmLook look = new FilmLook(film, settings, -37231, w, h);
                int[] preview = pixels(89*23, 12);
                if (mode == 0) Arrays.fill(preview, 0xff000000);
                if (mode == 1) Arrays.fill(preview, 0xffffffff);
                if (mode == 2) Arrays.fill(preview, 0, preview.length/2, 0xff000000);
                look.consumeGlowPreview(preview, 89, 23);
                int[] in = pixels(w*h, 41);
                if (mode == 4) {
                    // Equal RGB values may share tone work, never glow or grain.
                    for (int i = 0; i < in.length; i++) {
                        int x = i % w;
                        int rgb = x < 97 ? 0xffffff : (x < 490 ? 0x827412 : 0x111111);
                        in[i] = (i << 24) | rgb;
                    }
                }
                for (int y = 0; y < h; y += 46) {
                    int n = Math.min(46, h-y);
                    int[] out = new int[w*n];
                    look.process(Arrays.copyOfRange(in,w*y,w*(y+n)),w,n,0,n,out,y);
                    for (int pixel : out) for (int b = 0; b < 32; b += 8)
                        hash.update((byte)(pixel >> b));
                }
            }
        }
        StringBuilder result = new StringBuilder();
        for (byte b : hash.digest()) result.append(String.format("%02x", b & 255));
        System.out.println("Stock colour: " + result);
        if (!result.toString().equals("2464cc98a4bb3235915038e622ae8db3796e8677f8841eeb1275951c4532e53d")) throw new AssertionError("Stock colour changed");
    }

    // Compare both monochrome specializations and the custom tone fallback
    // with the pre-specialization renderer at a fixed seed.
    static void stockMono() throws Exception {
        FilmStock film;
        try (InputStream input = new FileInputStream("app/src/main/assets/films/trix400.film")) {
            film = FilmStock.read("trix400.film", input, true);
        }
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        for (int filter = 0; filter < 6; filter++) {
            for (int amount : new int[]{0, 34, 100}) {
                int w = 701, h = 183;
                DevelopSettings settings = DevelopSettings.forStock(film);
                settings.bwFilter = filter;
                settings.grain = amount;
                if (amount == 100) settings.highlightTone = 61;
                FilmLook look = new FilmLook(film, settings, -719901269, w, h);
                int[] in = pixels(w*h, 41);
                for (int y = 0; y < h; y += 46) {
                    int n = Math.min(46, h-y);
                    int[] out = new int[w*n];
                    look.process(Arrays.copyOfRange(in,w*y,w*(y+n)),w,n,0,n,out,y);
                    for (int pixel : out) for (int b = 0; b < 32; b += 8)
                        hash.update((byte)(pixel >> b));
                }
            }
        }
        StringBuilder result = new StringBuilder();
        for (byte b : hash.digest()) result.append(String.format("%02x", b & 255));
        System.out.println("Stock mono: " + result);
        if (!result.toString().equals("ba3508e540e0cb5d96671cc57f91d0bd4808768b597585b47fd0699c79464176")) throw new AssertionError("Mono changed");
    }

    public static void main(String[] args) throws Exception {
        boolean fast = args[0].equals("native");
        if (!FilmLook.processingBackend().equals(fast ? "C++" : "Java"))
            throw new AssertionError("Unexpected film backend");
        stockMono();
        stockColour();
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
                if (look.wantsGlow()) look.consumeGlowPreview(pixels(31*29,22),31,29);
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
        // Fine grain reference based on dae192e: native and Java clamp the top denoise neighbour differently.
        String expected = fast ? "45610e6b57dc04ebe6bead60d7d35e5f1adaaa906067bdd4d58612265cb496c6"
            : "61b5df41775d992d1e4f632231c26c75aea47efa2da1cbe0a5cebaeaf0707848";
        System.out.println("Film cases: "+count+" "+digest);
        if (!expected.equals(digest.toString())) throw new AssertionError("Film output changed");
    }
}
