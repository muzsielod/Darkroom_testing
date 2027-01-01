/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Original small illustrations for the built-in film cards. */
final class FilmCardArtwork {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private static final String[] ARTWORK_NAMES = { "gold200", "tmax400", "portra400", "cine800t",
        "colorplus200", "vista100", "hp5plus400", "ultramax400", "cine400d", "ektar100",
        "pro400h", "provia100f", "superia400", "velvia50", "vision250d", "lomo800",
        "kodachrome64", "vista200", "trix400", "fp4plus125", "apx100", "plusx125",
        "portra160", "portra800", "delta3200", "acros100ii",
        "f3fsday", "f3fsnight", "f3irdeep", "astia", "classicchrome", "classicneg", "eterna", "bleach", "nostalgicneg", "proneg", "realaace", "vision800t" };

    static boolean supports(String art) {
        for (String name : ARTWORK_NAMES) if (name.equals(art)) return true;
        return false;
    }

    boolean draw(Canvas canvas, String art, float left, float top, float right, float bottom) {
        if (!supports(art)) return false;
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        canvas.translate(left, top);
        canvas.scale((right - left) / 100f, (bottom - top) / 60f);
        if ("f3fsday".equals(art) || "f3irdeep".equals(art)) {
            boolean ir = "f3irdeep".equals(art);
            background(canvas, ir ? 0xFF252930 : 0xFF995992);
            circle(canvas, ir ? 0xFFEBECE4 : 0xFFFFCFAB, 69, 17, 10);
            polygon(canvas, ir ? 0xFFB8BBBC : 0xFFEB8BA7, 0,38, 29,10, 52,32, 63,25, 100,43, 0,43);
            polygon(canvas, ir ? 0xFF797F84 : 0xFFAB355A, 0,42, 18,27, 44,39, 82,22, 100,32, 100,45, 0,45);
            rect(canvas, ir ? 0xFF41444B : 0xFF61234B,0,45,100,60);
            int light = ir ? 0xFFFFFDF0 : 0xFFFFA09C;
            for (int x=4;x<104;x+=11) pine(canvas,light,x,47,14+x%12);
            rect(canvas,light,59,50,77,52);
            rect(canvas,light,66,55,73,56);
        } else if ("f3fsnight".equals(art) || "vision800t".equals(art)) {
            boolean night = "f3fsnight".equals(art);
            background(canvas,night ? 0xFF27152F : 0xFF173349);
            if (night) {
                for (int x=4;x<100;x+=15) pine(canvas,0xFF9A487D,x,45,22+x%17);
                pine(canvas,0xFFED91CB,24,49,39);
                pine(canvas,0xFFE082B5,81,48,31);
            } else {
                for (int x=0;x<100;x+=17) {
                    int y=6+x%23;
                    rect(canvas,0xFF081827,x,y,x+15,46);
                    for (int k=y+4;k<40;k+=8) rect(canvas,0xFF69C5D8,x+4,k,x+10,k+3);
                }
            }
            polygon(canvas,0xFFDD8051,45,44,55,44,92,60,8,60);
            rect(canvas,0xFF160F24,48,12,51,48);
            circle(canvas,0xFFFFAA51,50,12,8);
            circle(canvas,0xFFFFF1BC,50,12,4);
        } else if ("astia".equals(art) || "proneg".equals(art)) {
            boolean soft = "astia".equals(art);
            background(canvas,soft ? 0xFFFFCEB4 : 0xFFADABCC);
            circle(canvas,0xFFFFEBD3,soft ? 29 : 71,18,14);
            portrait(canvas,0xFF462E41,soft ? 0xFFBD5063 : 0xFF3B5561,0xFFEAA078);
        } else if ("classicchrome".equals(art) || "classicneg".equals(art) || "realaace".equals(art)) {
            boolean neg = "classicneg".equals(art), ace = "realaace".equals(art);
            background(canvas,ace ? 0xFF84CABA : neg ? 0xFF54A5A6 : 0xFF81A2B0);
            circle(canvas,0xFFFFE7BB,ace ? 28 : 73,16,10);
            rect(canvas,0xFF364756,0,45,100,60);
            rect(canvas,neg ? 0xFFD65339 : ace ? 0xFF31705A : 0xFF965146,12,23,66,50);
            rect(canvas,0xFFFFDDB0,9,21,69,26);
            rect(canvas,0xFF253644,20,30,40,42);
            rect(canvas,0xFF253644,48,30,59,50);
            rect(canvas,0xFFFFDDB0,70,54,93,56);
        } else if ("eterna".equals(art) || "bleach".equals(art) || "nostalgicneg".equals(art)) {
            boolean silver = "bleach".equals(art), warm = "nostalgicneg".equals(art);
            background(canvas,silver ? 0xFFCED3D1 : warm ? 0xFFF4AE61 : 0xFF94B3B5);
            circle(canvas,0xFFFFF1CB,warm ? 68 : 35,23,14);
            polygon(canvas,silver ? 0xFF646C70 : warm ? 0xFFB76844 : 0xFF567678,0,24,42,39,74,26,100,33,100,60,0,60);
            polygon(canvas,0xFF222832,0,39,20,34,73,48,100,39,100,60,0,60);
            polygon(canvas,0xFFE4CFAB,44,40,48,40,70,60,40,60);
        } else if ("gold200".equals(art)) {
            background(canvas, 0xFFE8B95B);
            circle(canvas, 0xFFFFE7AA, 69, 24, 16);
            polygon(canvas, 0xFFC67A35, 0, 49, 31, 31, 58, 60, 0, 60);
            polygon(canvas, 0xFF895136, 35, 60, 76, 35, 100, 48, 100, 60);
        } else if ("tmax400".equals(art)) {
            background(canvas, 0xFFD8D8D5);
            rect(canvas, 0xFFB0B2B0, 0, 45, 100, 60);
            polygon(canvas, 0xFF757978, 12, 49, 12, 13, 36, 6, 36, 49);
            rect(canvas, 0xFF4F5554, 42, 19, 70, 49);
            polygon(canvas, 0xFF282D2D, 76, 49, 76, 12, 92, 18, 92, 49);
            rect(canvas, 0xFFD8D8D5, 19, 19, 24, 26);
            rect(canvas, 0xFFD8D8D5, 19, 31, 24, 38);
            rect(canvas, 0xFFB0B2B0, 49, 25, 55, 32);
            rect(canvas, 0xFFB0B2B0, 60, 25, 66, 32);
        } else if ("portra400".equals(art)) {
            background(canvas, 0xFFF0D6CA);
            circle(canvas, 0xFFF8E9DB, 75, 15, 13);
            portrait(canvas, 0xFF895A55, 0xFFD7978F, 0xFFE9B39C);
        } else if ("portra160".equals(art)) {
            background(canvas, 0xFFF0DED1);
            circle(canvas, 0xFFFFF1D9, 76, 15, 12);
            rect(canvas, 0xFFB9C9AF, 0, 46, 100, 60);
            circle(canvas, 0xFFD4D9BD, 18, 19, 13);
            circle(canvas, 0xFFC1CEB3, 10, 35, 15);
            portrait(canvas, 0xFF805C51, 0xFFC8A89B, 0xFFEBC4AD);
        } else if ("portra800".equals(art)) {
            background(canvas, 0xFF715C6C);
            circle(canvas, 0xFFEBB082, 78, 16, 8);
            rect(canvas, 0xFF4B485B, 0, 44, 100, 60);
            rect(canvas, 0xFFF3CA8F, 12, 22, 16, 28);
            rect(canvas, 0xFFDB9084, 82, 34, 87, 40);
            portrait(canvas, 0xFF4F3E3A, 0xFFB87A77, 0xFFE2AB91);
        } else if ("cine800t".equals(art)) {
            background(canvas, 0xFF193C50);
            circle(canvas, 0xFFE79168, 72, 17, 7);
            rect(canvas, 0xFF28586A, 0, 38, 100, 60);
            rect(canvas, 0xFF102B3B, 7, 24, 23, 60);
            rect(canvas, 0xFF102B3B, 30, 30, 47, 60);
            rect(canvas, 0xFF102B3B, 55, 22, 68, 60);
            rect(canvas, 0xFF102B3B, 79, 32, 96, 60);
            rect(canvas, 0xFFFFC58C, 13, 30, 16, 34);
            rect(canvas, 0xFF7EC5CB, 36, 36, 39, 40);
            rect(canvas, 0xFFFFC58C, 60, 29, 63, 33);
            rect(canvas, 0xFF7EC5CB, 85, 38, 88, 42);
        } else if ("colorplus200".equals(art)) {
            background(canvas, 0xFFE8CE8F);
            circle(canvas, 0xFFF6E7B8, 24, 18, 12);
            polygon(canvas, 0xFFDB8A52, 0, 52, 28, 35, 56, 60, 0, 60);
            polygon(canvas, 0xFF7D9B7E, 31, 60, 70, 29, 100, 49, 100, 60);
            rect(canvas, 0xFFC36548, 75, 12, 88, 20);
        } else if ("hp5plus400".equals(art)) {
            background(canvas, 0xFFE0E2DD);
            circle(canvas, 0xFFF4F4EF, 71, 16, 11);
            polygon(canvas, 0xFF9CA29D, 0, 49, 28, 27, 55, 52, 73, 33, 100, 54, 100, 60, 0, 60);
            polygon(canvas, 0xFF414B46, 0, 60, 30, 42, 59, 60);
        } else if ("ultramax400".equals(art)) {
            background(canvas, 0xFF8CC7D3);
            circle(canvas, 0xFFFFE598, 75, 16, 11);
            polygon(canvas, 0xFFDBA14D, 0, 48, 29, 29, 56, 52, 78, 35, 100, 50, 100, 60, 0, 60);
            polygon(canvas, 0xFF527D62, 0, 60, 29, 43, 58, 60);
        } else if ("cine400d".equals(art)) {
            background(canvas, 0xFF82BBC3);
            circle(canvas, 0xFFFFE0A2, 78, 14, 11);
            polygon(canvas, 0xFFD08E5D, 0, 46, 28, 29, 58, 50, 100, 37, 100, 60, 0, 60);
            rect(canvas, 0xFF477068, 0, 51, 100, 60);
            rect(canvas, 0xFFF1CB91, 13, 30, 36, 51);
            polygon(canvas, 0xFFAA594C, 10, 30, 25, 21, 39, 30);
            rect(canvas, 0xFF477068, 21, 37, 27, 51);
        } else if ("ektar100".equals(art)) {
            background(canvas, 0xFF68AFC2);
            circle(canvas, 0xFFFFE1A5, 76, 15, 10);
            polygon(canvas, 0xFFCF6349, 0, 50, 26, 19, 53, 49, 76, 29, 100, 46, 100, 60, 0, 60);
            polygon(canvas, 0xFF8C3F36, 0, 60, 27, 41, 54, 60);
            polygon(canvas, 0xFFF0AB68, 38, 60, 73, 44, 100, 54, 100, 60);
        } else if ("pro400h".equals(art)) {
            background(canvas, 0xFFC9DFD0);
            circle(canvas, 0xFFF1EADF, 76, 15, 12);
            portrait(canvas, 0xFF626E61, 0xFF8CB2A0, 0xFFE6C2AE);
        } else if ("provia100f".equals(art)) {
            background(canvas, 0xFF8AB8CB);
            circle(canvas, 0xFFE6F0DF, 76, 14, 9);
            polygon(canvas, 0xFF5C7D91, 0, 48, 30, 13, 60, 48, 79, 24, 100, 48, 100, 60, 0, 60);
            polygon(canvas, 0xFFE7E9DE, 18, 27, 30, 13, 42, 27, 33, 23, 29, 26, 26, 22);
            rect(canvas, 0xFF477F91, 0, 49, 100, 60);
        } else if ("superia400".equals(art)) {
            background(canvas, 0xFFB9D2B0);
            circle(canvas, 0xFFFFE3A7, 76, 14, 10);
            rect(canvas, 0xFF66876B, 0, 44, 100, 60);
            rect(canvas, 0xFF5C6E60, 12, 24, 34, 48);
            rect(canvas, 0xFFE3AE83, 39, 19, 61, 48);
            rect(canvas, 0xFF8E7065, 67, 28, 90, 48);
            rect(canvas, 0xFFE9D99B, 45, 25, 50, 31);
            rect(canvas, 0xFFE9D99B, 73, 34, 78, 40);
        } else if ("velvia50".equals(art)) {
            background(canvas, 0xFFAF80AC);
            circle(canvas, 0xFFFFC27D, 74, 16, 11);
            polygon(canvas, 0xFF655E91, 0, 49, 31, 16, 58, 48, 78, 26, 100, 48, 100, 60, 0, 60);
            polygon(canvas, 0xFFE1D6CE, 20, 28, 31, 16, 41, 28, 33, 24, 29, 27, 26, 24);
            polygon(canvas, 0xFF416C60, 0, 60, 24, 43, 52, 60);
            polygon(canvas, 0xFFB55880, 46, 60, 78, 44, 100, 54, 100, 60);
        } else if ("vision250d".equals(art)) {
            background(canvas, 0xFF95B8BA);
            circle(canvas, 0xFFF5DCAB, 78, 13, 10);
            polygon(canvas, 0xFFB88A69, 0, 45, 29, 29, 59, 43, 100, 32, 100, 60, 0, 60);
            polygon(canvas, 0xFF777D6D, 0, 60, 33, 42, 57, 60);
            polygon(canvas, 0xFFDFB78D, 44, 60, 57, 38, 64, 38, 83, 60);
            rect(canvas, 0xFFEEE1BE, 60, 48, 62, 54);
        } else if ("lomo800".equals(art)) {
            background(canvas, 0xFF493A62);
            circle(canvas, 0xFFE87C66, 75, 14, 9);
            rect(canvas, 0xFF272B45, 0, 43, 100, 60);
            rect(canvas, 0xFF344A5C, 8, 24, 26, 49);
            rect(canvas, 0xFF544054, 32, 16, 53, 49);
            rect(canvas, 0xFF324B57, 60, 27, 88, 49);
            rect(canvas, 0xFFF4AE67, 14, 30, 18, 36);
            rect(canvas, 0xFFE57D84, 38, 22, 46, 27);
            rect(canvas, 0xFF8BD2BF, 68, 33, 74, 39);
        } else if ("kodachrome64".equals(art)) {
            background(canvas, 0xFF5B9FB0);
            circle(canvas, 0xFFFFD98A, 76, 14, 10);
            rect(canvas, 0xFFC95F43, 0, 45, 100, 60);
            polygon(canvas, 0xFFF1D2A0, 13, 48, 13, 28, 31, 15, 49, 28, 49, 48);
            polygon(canvas, 0xFF994739, 8, 29, 31, 12, 54, 29, 49, 29, 31, 19, 13, 29);
            rect(canvas, 0xFF526D63, 26, 34, 35, 48);
            rect(canvas, 0xFFEFBD6B, 61, 31, 87, 45);
        } else if ("vista200".equals(art)) {
            background(canvas, 0xFFA8C9B6);
            circle(canvas, 0xFFFFD7A0, 73, 15, 10);
            rect(canvas, 0xFF6D9374, 0, 45, 100, 60);
            rect(canvas, 0xFFDC9672, 16, 25, 48, 47);
            polygon(canvas, 0xFFAB5B4C, 12, 25, 32, 15, 52, 25);
            rect(canvas, 0xFFEEE0B4, 22, 30, 29, 37);
            rect(canvas, 0xFF7E9C75, 61, 25, 66, 49);
            circle(canvas, 0xFF5D8766, 64, 23, 13);
        } else if ("trix400".equals(art)) {
            background(canvas, 0xFFCECECB);
            rect(canvas, 0xFF454744, 0, 45, 100, 60);
            rect(canvas, 0xFF747673, 4, 18, 30, 46);
            rect(canvas, 0xFF969895, 34, 10, 63, 46);
            rect(canvas, 0xFF5B5D5A, 68, 23, 96, 46);
            rect(canvas, 0xFFE0E0DC, 10, 25, 15, 31);
            rect(canvas, 0xFFE0E0DC, 42, 17, 47, 23);
            circle(canvas, 0xFF262825, 77, 41, 4);
            rect(canvas, 0xFF262825, 74, 44, 80, 56);
        } else if ("fp4plus125".equals(art)) {
            background(canvas, 0xFFE2E2DC);
            circle(canvas, 0xFFF7F7F1, 76, 15, 10);
            polygon(canvas, 0xFFB1B4AD, 0, 50, 31, 25, 57, 50, 78, 34, 100, 48, 100, 60, 0, 60);
            polygon(canvas, 0xFF717973, 0, 60, 37, 43, 66, 60);
            rect(canvas, 0xFF545C56, 72, 30, 76, 55);
            circle(canvas, 0xFF788579, 74, 26, 12);
        } else if ("apx100".equals(art)) {
            background(canvas, 0xFFD3D5D0);
            rect(canvas, 0xFF8F9690, 0, 45, 100, 60);
            rect(canvas, 0xFF5C635E, 10, 21, 33, 49);
            rect(canvas, 0xFF7C827C, 39, 13, 65, 49);
            rect(canvas, 0xFF555C57, 72, 26, 91, 49);
            rect(canvas, 0xFFE6E8E2, 16, 27, 22, 34);
            rect(canvas, 0xFFE6E8E2, 47, 20, 53, 27);
            polygon(canvas, 0xFFBABDB8, 0, 60, 40, 48, 53, 48, 23, 60);
        } else if ("plusx125".equals(art)) {
            background(canvas, 0xFFDDDCD5);
            circle(canvas, 0xFFF0EFEA, 78, 14, 10);
            portrait(canvas, 0xFF555450, 0xFF93928D, 0xFFC9C6BD);
        } else if ("delta3200".equals(art)) {
            background(canvas, 0xFF555B5B);
            circle(canvas, 0xFFE2E2D9, 76, 14, 8);
            rect(canvas, 0xFF2D3233, 0, 44, 100, 60);
            rect(canvas, 0xFF3B4142, 8, 21, 29, 48);
            rect(canvas, 0xFF454A49, 35, 15, 59, 48);
            rect(canvas, 0xFF323838, 67, 25, 92, 48);
            rect(canvas, 0xFFC2C4BA, 15, 28, 19, 33);
            rect(canvas, 0xFFE4E3D8, 42, 22, 47, 28);
            circle(canvas, 0xFF171B1C, 57, 41, 4);
            rect(canvas, 0xFF171B1C, 54, 44, 60, 58);
        } else if ("acros100ii".equals(art)) {
            background(canvas, 0xFFDADDD8);
            circle(canvas, 0xFFF2F2EC, 76, 14, 9);
            polygon(canvas, 0xFF959D99, 0, 47, 29, 15, 59, 47, 79, 27, 100, 47, 100, 60, 0, 60);
            polygon(canvas, 0xFFEDEEE9, 18, 27, 29, 15, 40, 27, 33, 24, 29, 27, 26, 23);
            rect(canvas, 0xFF7F908C, 0, 48, 100, 60);
            polygon(canvas, 0xFFADB9B3, 0, 60, 31, 51, 62, 60);
        } else { // vista100
            background(canvas, 0xFFBFD4C2);
            circle(canvas, 0xFFFFE4B0, 75, 18, 10);
            polygon(canvas, 0xFF779D81, 0, 47, 33, 25, 68, 52, 100, 31, 100, 60, 0, 60);
            polygon(canvas, 0xFF4F775D, 0, 60, 26, 42, 53, 60);
            polygon(canvas, 0xFFDA8C64, 54, 60, 84, 43, 100, 50, 100, 60);
        }
        canvas.restore();
        return true;
    }

    private void pine(Canvas c, int color, int x, int y, int h) {
        polygon(c,color,x,y-h,x-h/4,y-h/3,x-h/8,y-h/3,x-h/3,y,x+h/3,y,x+h/8,y-h/3,x+h/4,y-h/3);
    }

    private void portrait(Canvas c, int hair, int clothing, int skin) {
        circle(c, hair, 50, 25, 14);
        rect(c, hair, 36, 23, 64, 45);
        polygon(c, clothing, 18, 60, 25, 49, 40, 43, 60, 43, 75, 49, 82, 60);
        rect(c, skin, 45, 36, 55, 46);
        circle(c, skin, 50, 25, 10);
        polygon(c, hair, 39, 21, 41, 13, 50, 10, 60, 14, 61, 21, 55, 17, 47, 20);
    }

    private void background(Canvas c, int color) { rect(c, color, 0, 0, 100, 60); }
    private void rect(Canvas c, int color, float l, float t, float r, float b) {
        paint.setColor(color);
        c.drawRect(l, t, r, b, paint);
    }
    private void circle(Canvas c, int color, float x, float y, float radius) {
        paint.setColor(color);
        c.drawCircle(x, y, radius, paint);
    }
    private void polygon(Canvas c, int color, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        paint.setColor(color);
        c.drawPath(path, paint);
    }
}
