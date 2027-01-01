// GPL-2.0-or-later. Run from repository root with the host native film library.
package org.darkroom;

import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Random;

public final class BloomParity {
    public static void main(String[] args) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        Random rng = new Random(4763);
        int cases = 0;
        for (String id : new String[]{"portra400","trix400","cine800t"}) {
            FilmStock film;
            try (FileInputStream f = new FileInputStream("app/src/main/assets/films/"+id+".film")) {
                film = FilmStock.read(id+".film", f, true);
            }
            for (int w : new int[]{1,17,121,4243,6000}) {
                int h = 97;
                for (int mode = 0; mode < 4; ++mode) {
                    DevelopSettings settings = DevelopSettings.forStock(film);
                    settings.halation = mode == 0 ? 0 : 3;
                    if (mode == 3) settings.shadowTone = 49;
                    FilmLook look = new FilmLook(film, settings, rng.nextInt(), w,h);
                    int[] preview = new int[750*13];
                    for (int i=0; i<preview.length; i++)
                        preview[i] = mode == 1 ? 0xff000000 : rng.nextInt();
                    look.consumeGlowPreview(preview,750,13);
                    int[] in = new int[w*46], out = new int[w*46];
                    for (int y=0;y<h;y+=46) {
                        int n = Math.min(46,h-y);
                        for (int i=0;i<n*w;i++) in[i] = rng.nextInt();
                        look.process(in,w,n,0,n,out,y);
                        for (int i=0;i<n*w;i++) for (int k=0;k<32;k+=8)
                            digest.update((byte)(out[i] >>> k));
                    }
                    cases++;
                }
            }
        }
        if (!"C++".equals(FilmLook.processingBackend())) throw new AssertionError("Native required");
        StringBuilder hash = new StringBuilder();
        for (byte b : digest.digest()) hash.append(String.format("%02x",b & 255));
        System.out.println(cases+" cases "+hash);
        if (!hash.toString().equals("d9b9eefdb68655b38ccf31043b8cff329d61716cbbabb1a0af19b3582523b23a"))
            throw new AssertionError("Output differs from Focus");
    }
}
