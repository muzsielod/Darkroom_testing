// GPL-2.0-or-later. Compare the Fine strip layout with the camera test layout.
package org.darkroom;
import java.io.*;
import java.util.*;

public final class StripParity {
    static int[] render(FilmStock stock, int detail, int w, int h, int step, boolean reuse) {
        DevelopSettings settings = DevelopSettings.forStock(stock);
        settings.detail = detail;
        FilmLook look = new FilmLook(stock, settings, 31, w, h);
        if (look.wantsGlow()) {
            int[] mask = NativeParity.pixels(40*30, 19);
            Arrays.fill(mask, 0, mask.length/2, 0xff000000);
            look.setGlow(mask, 40, 30);
        }
        int m = look.margin();
        int[] source = NativeParity.pixels(w*h, 21), result = new int[w*h];
        int[] in = new int[w*(step+2*m)], out = new int[w*step];
        RowWindow window = new RowWindow();
        for (int y=0; y<h; y+=step) {
            int n = Math.min(step,h-y), top = Math.max(0,y-m);
            int rows = Math.min(h,y+n+m)-top;
            int kept = reuse ? window.take(in,w,top,rows) : 0;
            System.arraycopy(source,(top+kept)*w,in,kept*w,(rows-kept)*w);
            if (reuse) window.remember(in,top,rows);
            look.process(in,w,rows,y-top,n,out,y);
            System.arraycopy(out,0,result,w*y,w*n);
        }
        return result;
    }
    public static void main(String[] args) throws Exception {
        int cases = 0;
        for (String id : new String[]{"portra400","cine800t","trix400"}) {
            FilmStock film;
            try (InputStream input = new FileInputStream("app/src/main/assets/films/"+id+".film")) {
                film = FilmStock.read(id+".film", input, true);
            }
            for (int w : new int[]{6000,4243}) for (int detail : new int[]{0,35,50,80}) {
                int[] before = render(film,detail,w,203,w==6000?32:46,false);
                int[] after = render(film,detail,w,203,w==6000?64:80,true);
                if (!Arrays.equals(before,after)) throw new AssertionError(id+" "+w+" "+detail);
                cases++;
            }
        }
        System.out.println("Identical strip cases: "+cases+" "+FilmLook.processingBackend());
    }
}
