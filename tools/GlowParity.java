// GPL-2.0-or-later. Compare native mask and blur with the original Java operations.
package org.darkroom;

import java.io.*;
import java.lang.reflect.Field;
import java.util.*;

public final class GlowParity {
    public static void main(String[] args) throws Exception {
        Field enabled = FilmLook.class.getDeclaredField("nativeAvailable");
        Field glow = FilmLook.class.getDeclaredField("glow");
        enabled.setAccessible(true);
        glow.setAccessible(true);
        if (!enabled.getBoolean(null)) throw new AssertionError("Native library required");
        int cases = 0;
        for (String id : new String[]{"portra400", "cine800t", "trix400"}) {
            FilmStock film;
            try (InputStream input = new FileInputStream("app/src/main/assets/films/"+id+".film")) {
                film = FilmStock.read(id+".film", input, true);
            }
            DevelopSettings settings = DevelopSettings.forStock(film);
            settings.halation = 3;
            for (int[] shape : new int[][]{{750,500},{500,750},{1,1},{799,511},{1,800},{513,1}}) {
                int w = shape[0], h = shape[1];
                int[] rgb = new Random(13).ints(w*h).toArray();
                for (int i = 0; i < Math.min(256, rgb.length); ++i) rgb[i] = i * 0x010101;
                FilmLook a = new FilmLook(film,settings,7,4243,2828);
                FilmLook b = new FilmLook(film,settings,7,4243,2828);
                enabled.setBoolean(null,false);
                try { a.setGlow(rgb,w,h); } finally { enabled.setBoolean(null,true); }
                int[] owned = rgb.clone();
                b.consumeGlowPreview(owned,w,h);
                if (glow.get(b) != owned || !Arrays.equals((int[])glow.get(a),owned))
                    throw new AssertionError(id+" "+w+"x"+h);
                cases++;
            }
        }
        System.out.println("Matching Java/native glow maps: "+cases);
    }
}
