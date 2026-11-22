/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Home screen drawn like the back of an old film camera: a film-box card in a silver memo holder
 * (logo in the middle), the stock name on an embossed label strip below.
 * Left/right = next/previous film (endless loop), up = options, down = pick files, tap/OK = load film.
 * Works by touch and by D-pad / dial keys.
 */
public class CameraBackView extends View {
    public interface Listener {
        boolean onIndexChanged(int index);
        void onSelect(int index);
        void onOptions(int index);
        void onFiles(int index);
    }

    private List<FilmStock> stocks = new ArrayList<FilmStock>();
    private int index;
    private Listener listener;

    private final Paint p = new Paint();
    private final RectF r = new RectF();
    private final FilmCardArtwork artwork = new FilmCardArtwork();
    private final float density, slop;
    private Bitmap leather;

    // layout (computed in onSizeChanged)
    private float cx, cardW, cardH, cardTop, holderPad, labelH, labelTop, descY, loadY, dotsY, hintTopY, hintBotY;
    private Shader holderShader;

    // interaction state
    private float offX, offY, downX, downY, fromX, fromY, toX, toY;
    private long downT, animStart;
    private int axis; // 0 undecided, 1 horizontal, 2 vertical
    private boolean animating;
    private Runnable animEnd;
    private VelocityTracker vt;

    public CameraBackView(Context ctx) {
        super(ctx);
        density = ctx.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        p.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void setStocks(List<FilmStock> list, int startIndex) {
        stocks = list;
        index = list.isEmpty() ? 0 : Math.max(0, Math.min(list.size() - 1, startIndex));
        invalidate();
    }

    public void setListener(Listener l) { listener = l; }
    public int getIndex() { return index; }

    // ------------------------------------------------------------------ layout
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        cardH = Math.min(h * 0.40f, w * 0.60f / 1.4f);
        cardW = cardH * 1.4f;
        holderPad = cardH * 0.075f;
        float hv = cardH / 0.40f, oy = (h - hv) / 2f;       // content block, centred when the screen is tall
        float holderH = cardH + holderPad * 2;
        labelH = hv * 0.095f;
        cx = w / 2f;
        cardTop = oy + hv * 0.12f + holderPad;
        labelTop = oy + hv * 0.12f + holderH + hv * 0.025f;
        descY = oy + hv * 0.745f;
        loadY = oy + hv * 0.805f;
        dotsY = oy + hv * 0.865f;
        float top = cardTop - holderPad;
        hintTopY = Math.max(12 * density, h * 0.04f);
        hintBotY = h - Math.max(10 * density, h * 0.035f);
        holderShader = new LinearGradient(0, top, 0, top + holderH,
            new int[] { 0xFFE6E6E6, 0xFF8C8C8C, 0xFFD2D2D2 }, new float[] { 0f, 0.55f, 1f }, Shader.TileMode.CLAMP);
        leather = null;
        try {
            leather = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(leather);
            c.drawColor(0xFF1C1C1C);
            Paint d = new Paint();
            Random rnd = new Random(7);
            int n = Math.min(40000, w * h / 35);
            float rad = Math.max(0.8f, density * 0.7f);
            for (int i = 0; i < n; i++) {
                d.setColor(rnd.nextBoolean() ? 0xFF2B2B2B : 0xFF111111);
                c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, rad, d);
            }
        } catch (OutOfMemoryError e) { leather = null; }
    }

    // ------------------------------------------------------------------ drawing
    private static int mix(int a, int b, float t) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    private void fill(int color) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(color); }
    private void stroke(int color, float w) { p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setColor(color); p.setStrokeWidth(w); }

    private void text(Canvas c, String s, float x, float y, float size, int color, Typeface tf) {
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(color);
        p.setTextSize(size); p.setTypeface(tf); p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, x, y, p);
    }

    /** Draws text with its vertical middle at cy. */
    private void textMid(Canvas c, String s, float x, float cy, float size, int color, Typeface tf) {
        p.setTextSize(size); p.setTypeface(tf);
        text(c, s, x, cy - (p.ascent() + p.descent()) / 2f, size, color, tf);
    }

    private void chevron(Canvas c, float x, float y, float s, int dx, int dy, int color) {
        stroke(color, Math.max(2f, 2f * density));
        float tx = x + dx * s / 2, ty = y + dy * s / 2, bx = x - dx * s / 2, by = y - dy * s / 2;
        c.drawLine(bx - dy * s, by + dx * s, tx, ty, p);
        c.drawLine(bx + dy * s, by - dx * s, tx, ty, p);
    }

    private void drawSlide(Canvas c, FilmStock st, float dx, float dy) {
        c.save();
        c.translate(dx, dy);
        float holderL = cx - cardW / 2 - holderPad, holderR = cx + cardW / 2 + holderPad;
        float holderT = cardTop - holderPad, holderB = cardTop + cardH + holderPad;
        float rad = holderPad * 1.1f;
        // silver memo holder
        p.setStyle(Paint.Style.FILL); p.setShader(holderShader);
        r.set(holderL, holderT, holderR, holderB); c.drawRoundRect(r, rad, rad, p);
        fill(0xFF0A0A0A);
        r.set(holderL + holderPad * 0.5f, holderT + holderPad * 0.5f, holderR - holderPad * 0.5f, holderB - holderPad * 0.5f);
        c.drawRoundRect(r, rad * 0.6f, rad * 0.6f, p);
        // screws
        float sr = holderPad * 0.2f, so = holderPad * 0.5f;
        float[] sx = { holderL + so, holderR - so, holderL + so, holderR - so };
        float[] sy = { holderT + so, holderT + so, holderB - so, holderB - so };
        for (int i = 0; i < 4; i++) {
            fill(0xFF6E6E6E); c.drawCircle(sx[i], sy[i], sr, p);
            stroke(0xFF383838, Math.max(1f, density * 0.8f));
            c.drawLine(sx[i] - sr * 0.7f, sy[i] - sr * 0.3f * (i + 1) / 2f, sx[i] + sr * 0.7f, sy[i] + sr * 0.3f * (i + 1) / 2f, p);
        }
        // film box card
        float cl = cx - cardW / 2, cr = cx + cardW / 2, ct = cardTop, cb = cardTop + cardH;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, ct, 0, cb, mix(st.accent, 0xFFFFFFFF, 0.22f), mix(st.accent, 0xFF000000, 0.28f), Shader.TileMode.CLAMP));
        r.set(cl, ct, cr, cb); c.drawRoundRect(r, 3 * density, 3 * density, p);
        // film strip bands with perforations
        float bh = cardH * 0.13f;
        fill(0xFF0E0E0E);
        c.drawRect(cl + 1, ct + 1, cr - 1, ct + bh, p);
        c.drawRect(cl + 1, cb - bh, cr - 1, cb - 1, p);
        float pw = bh * 0.40f, ph = bh * 0.50f, step = bh * 0.95f;
        fill(0xFFEFE6CF);
        for (float x = cl + step * 0.6f; x + pw < cr - 2; x += step) {
            r.set(x, ct + (bh - ph) / 2, x + pw, ct + (bh + ph) / 2); c.drawRoundRect(r, pw * 0.25f, pw * 0.25f, p);
            r.set(x, cb - bh + (bh - ph) / 2, x + pw, cb - bh + (bh + ph) / 2); c.drawRoundRect(r, pw * 0.25f, pw * 0.25f, p);
        }
        if (!artwork.draw(c, st.artwork, cl + 1, ct + bh, cr - 1, cb - bh)) {
            float ccy = (ct + cb) / 2, R = cardH * 0.27f;
            fill(0xFF101010); c.drawCircle(cx, ccy, R, p);
            stroke(0xFFEFE6CF, Math.max(2f, R * 0.07f)); c.drawCircle(cx, ccy, R * 0.86f, p);
            String logo = st.logo == null ? "" : st.logo;
            float ls = logo.length() <= 1 ? R * 1.25f : (logo.length() == 2 ? R * 0.95f : R * 0.72f);
            textMid(c, logo, cx, ccy, ls, mix(st.accent, 0xFFFFFFFF, 0.25f), Typeface.DEFAULT_BOLD);
        }
        // embossed label strip with the name
        String name = st.name;
        float ts = labelH * 0.56f;
        p.setTextSize(ts); p.setTypeface(Typeface.MONOSPACE);
        float maxLabelWidth = getWidth() - labelH * 1.2f - 8 * density;
        if (p.measureText(name) > maxLabelWidth) {
            ts *= maxLabelWidth / p.measureText(name);
            p.setTextSize(ts);
        }
        float lw = Math.max(cardW * 0.5f, p.measureText(name) + labelH * 1.2f);
        fill(0xFF141414); r.set(cx - lw / 2, labelTop, cx + lw / 2, labelTop + labelH); c.drawRoundRect(r, 2 * density, 2 * density, p);
        stroke(0xFF3C3C3C, Math.max(1f, density * 0.8f)); c.drawRoundRect(r, 2 * density, 2 * density, p);
        float ly = labelTop + labelH / 2;
        textMid(c, name, cx + 1, ly + 1, ts, 0xFF000000, Typeface.MONOSPACE);
        textMid(c, name, cx, ly, ts, 0xFFF2F2F2, Typeface.MONOSPACE);
        // description
        float ds = Math.max(10 * density, labelH * 0.42f);
        p.setTextSize(ds); p.setTypeface(Typeface.SANS_SERIF);
        float maxDescriptionWidth = getWidth() - 8 * density;
        if (p.measureText(st.description) > maxDescriptionWidth)
            ds *= maxDescriptionWidth / p.measureText(st.description);
        textMid(c, st.description, cx, descY, ds, 0xFF9A9A9A, Typeface.SANS_SERIF);
        c.restore();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (animating) {
            float t = (SystemClock.uptimeMillis() - animStart) / 230f;
            if (t >= 1f) { t = 1f; animating = false; }
            float e = 1f - (1f - t) * (1f - t) * (1f - t);
            offX = fromX + (toX - fromX) * e;
            offY = fromY + (toY - fromY) * e;
        }
        if (leather != null) c.drawBitmap(leather, 0, 0, null); else c.drawColor(0xFF1C1C1C);
        int n = stocks.size();
        if (n == 0) return;
        float hintSize = Math.max(11 * density, h * 0.032f);
        drawNavigationHints(c, w, h, n, hintSize);
        drawCarousel(c, w, n);
        drawFilmPosition(c, w, n, hintSize);

        if (animating) postInvalidateDelayed(16);
    }

    private void drawNavigationHints(Canvas c, int w, int h, int n, float hs) {
        float pullY = Math.min(1f, Math.abs(offY) / (h * 0.12f));
        int base = 0x70, topA = offY < 0 ? (int) (base + (255 - base) * pullY) : base, botA = offY > 0 ? (int) (base + (255 - base) * pullY) : base;
        textMid(c, "OPTIONS", cx, hintTopY, hs, topA << 24 | 0xC8C8C8, Typeface.SANS_SERIF);
        chevron(c, cx, hintTopY + hs * 1.15f, hs * 0.45f, 0, -1, topA << 24 | 0xC8C8C8);
        chevron(c, cx, hintBotY - hs * 1.45f, hs * 0.45f, 0, 1, botA << 24 | 0xC8C8C8);
        textMid(c, "FILES", cx, hintBotY, hs, botA << 24 | 0xC8C8C8, Typeface.SANS_SERIF);
        if (n > 1) {
            chevron(c, w * 0.035f, h / 2f, hs * 0.5f, -1, 0, 0x70C8C8C8);
            chevron(c, w * 0.965f, h / 2f, hs * 0.5f, 1, 0, 0x70C8C8C8);
        }
    }

    private void drawCarousel(Canvas c, int w, int n) {
        float vy = offY * 0.5f;
        drawSlide(c, stocks.get(index), offX, vy);
        if (n > 1) {
            if (offX > 0) drawSlide(c, stocks.get((index - 1 + n) % n), offX - w, vy);
            else if (offX < 0) drawSlide(c, stocks.get((index + 1) % n), offX + w, vy);
        }
        textMid(c, "TAP / OK = LOAD FILM", cx + offX, loadY + vy, Math.max(10 * density, labelH * 0.36f), 0xFFE0A030, Typeface.SANS_SERIF);
    }

    private void drawFilmPosition(Canvas c, int w, int n, float hs) {
        if (n <= 9) {
            float gap = Math.max(14 * density, w * 0.03f), x0 = cx - gap * (n - 1) / 2f, dr = Math.max(3f, 3.2f * density);
            for (int i = 0; i < n; i++) { fill(i == index ? 0xFFE0A030 : 0xFF555555); c.drawCircle(x0 + i * gap, dotsY, i == index ? dr * 1.3f : dr, p); }
        } else textMid(c, (index + 1) + " / " + n, cx, dotsY, hs, 0xFFAAAAAA, Typeface.MONOSPACE);

    }

    // ------------------------------------------------------------------ motion
    private void animateTo(float tx, float ty, Runnable end) {
        fromX = offX; fromY = offY; toX = tx; toY = ty;
        animStart = SystemClock.uptimeMillis();
        animEnd = end;
        animating = true;
        invalidate();
        postDelayed(new Runnable() { public void run() { finishAnim(); } }, 260);
    }

    private void finishAnim() {
        if (animEnd == null) return;
        Runnable e = animEnd; animEnd = null;
        animating = false; offX = toX; offY = toY;
        e.run();
    }

    private void step(final int dir) {
        final int n = stocks.size();
        if (n < 2) { animateTo(0, 0, null); return; }
        animateTo(dir > 0 ? -getWidth() : getWidth(), 0, new Runnable() { public void run() {
            int next = (index + dir + n) % n;
            if (listener == null || listener.onIndexChanged(next)) index = next;
            offX = 0; offY = 0;
            invalidate();
        } });
    }

    private void vertical(final boolean down) {
        animateTo(0, (down ? 1 : -1) * getHeight() * 0.25f, new Runnable() { public void run() {
            offX = 0; offY = 0;
            if (listener != null) { if (down) listener.onFiles(index); else listener.onOptions(index); }
        } });
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (animating) return true;
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(e);
        int w = getWidth(), h = getHeight();
        switch (e.getAction() & 0xFF) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); downT = SystemClock.uptimeMillis(); axis = 0;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (axis == 0 && (Math.abs(dx) > slop || Math.abs(dy) > slop)) axis = Math.abs(dx) >= Math.abs(dy) ? 1 : 2;
                if (axis == 1) offX = stocks.size() > 1 ? dx : dx * 0.3f;
                else if (axis == 2) offY = dy;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                vt.computeCurrentVelocity(1000);
                float vx = vt.getXVelocity();
                vt.recycle(); vt = null;
                if (axis == 0) {
                    if (e.getAction() == MotionEvent.ACTION_UP && SystemClock.uptimeMillis() - downT < 500
                            && downY > h * 0.15f && downY < h * 0.85f && listener != null) listener.onSelect(index);
                } else if (axis == 1) {
                    if (offX < -w * 0.25f || vx < -700 * density) step(1);
                    else if (offX > w * 0.25f || vx > 700 * density) step(-1);
                    else animateTo(0, 0, null);
                } else {
                    if (offY > h * 0.15f) vertical(true);
                    else if (offY < -h * 0.15f) vertical(false);
                    else animateTo(0, 0, null);
                }
                return true;
            }
        }
        return true;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (animating) return true;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT: step(1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: step(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: vertical(true); return true;
            case KeyEvent.KEYCODE_DPAD_UP: vertical(false); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (listener != null) listener.onSelect(index);
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
                return super.onKeyDown(keyCode, e);
        }
        return super.onKeyDown(keyCode, e);
    }
}
