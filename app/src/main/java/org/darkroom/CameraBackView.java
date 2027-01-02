/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.List;

/** Film selector and its three actions share one lightweight view. */
public class CameraBackView extends View {
    interface Listener {
        boolean choose(int index);
        void action(int item);
    }
    private static final int PAPER = 0xfff6f1e8, AMBER = 0xffffb547, MUTED = 0xffbec1c5,
        INK = 0xff101113, PANEL = 0xff292b30;
    private static final String[] ACTIONS = {"Develop", "View Photos", "Settings"};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final FilmCardArtwork artwork = new FilmCardArtwork();
    private final List<FilmStock> stocks;
    private final FilmGrid grid;
    private final Listener listener;
    private final int slop;
    private float startX, startY, w, h, unit;
    private boolean menu;
    private String watchStatus = "";
    void setWatchStatus(String value) {
        if (value.equals(watchStatus)) return;
        watchStatus = value;
        invalidate();
    }
    private int focus;

    CameraBackView(Context context, List<FilmStock> stocks, int selected, Listener listener) {
        super(context);
        this.stocks = stocks;
        this.listener = listener;
        grid = new FilmGrid(stocks, selected);
        for (int i=0; i<stocks.size(); i++) {
            FilmStock film = stocks.get(i);
            if (Prefs.remembered(context, film)) grid.remember(film, i);
        }
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    private String badges = "";

    private void updateBadges() {
        FilmStock film=stocks.get(grid.at(0,0));
        badges=(film.builtIn ? "Built-in" : "SD card")
            + (Prefs.favourite(getContext(),film) ? "   /   Favourite" : "")
            + (Prefs.modified(getContext(),film) ? "   /   Edited" : "");
    }

    void mode(boolean actions) {
        java.util.List<Integer> favourites=new java.util.ArrayList<Integer>();
        java.util.List<Integer> recent=new java.util.ArrayList<Integer>();
        for (int i=0;i<stocks.size();i++)
            if (Prefs.favourite(getContext(),stocks.get(i))) favourites.add(i);
        for (String id:Prefs.recent(getContext()))
            for (int i=0;i<stocks.size();i++)
                if (id.equals(stocks.get(i).id)) { recent.add(i); break; }
        grid.shortcuts(favourites,recent);
        updateBadges();
        menu = actions;
        focus = 0;
        invalidate();
    }

    private void label(Canvas c, String text, float x, float y, float size, float width, int color, boolean bold) {
        p.setColor(color);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size * unit);
        float length = p.measureText(text);
        if (length > width * w) p.setTextSize(p.getTextSize() * width * w / length);
        c.drawText(text, x*w, y*h - (p.ascent()+p.descent())/2, p);
    }

    private void panel(Canvas c, float x, float y, float width, float height, int color) {
        rect.set(x-width/2, y-height/2, x+width/2, y+height/2);
        p.setColor(color);
        c.drawRoundRect(rect, unit*0.022f, unit*0.022f, p);
    }

    private void card(Canvas c, FilmStock film, float x, float y, float size, boolean active) {
        float a = size*unit, b = a*.82f, cx = x*w, cy = y*h;
        panel(c, cx, cy, a+unit*.016f, b+unit*.016f, active ? AMBER : PANEL);
        panel(c, cx, cy, a, b, 0xff090909);
        float left = cx-a/2, top = cy-b/2;
        for (int i=0; i<10; i++) {
            float px = left + a*(.05f+i*.1f);
            p.setColor(PAPER);
            for (int sign=-1; sign<=1; sign+=2) {
                float py = cy + sign*a*.355f;
                c.drawRect(px-a*.024f, py-a*.021f, px+a*.024f, py+a*.021f, p);
            }
        }
        if (!artwork.draw(c, film.artwork, left, top+a*.11f, left+a, top+a*.71f)) {
            p.setColor(film.accent);
            c.drawRect(left, cy-a*.30f, left+a, cy+a*.30f, p);
            p.setColor(INK);
            c.drawCircle(cx, cy, a*.22f, p);
            label(c, film.logo == null ? "DR" : film.logo, x, y, size*.16f, a*.38f/w, PAPER, true);
        }
        if (!active) panel(c, cx, cy, a, b, 0x72000000);
    }

    @Override protected void onDraw(Canvas c) {
        w = getWidth(); h = getHeight(); unit = Math.min(h, w*.64f);
        c.drawColor(INK);
        FilmStock film = stocks.get(grid.at(0,0));
        if (menu) {
            card(c, film, .5f, .22f, .37f, true);
            label(c, film.name, .5f,.465f,.083f,.94f,PAPER,true);
            for (int i=0; i<3; i++) {
                float x = .18f+.32f*i;
                panel(c, x*w, .70f*h, .30f*w, .24f*h, i==focus ? AMBER : PANEL);
                label(c,ACTIONS[i],x,.70f,.067f,.265f,i==focus ? INK : PAPER,true);
            }
            label(c,watchStatus,.5f,.875f,.047f,.94f,AMBER,true);
            label(c,"DELETE   Change film",.5f,.955f,.042f,.9f,MUTED,false);
            return;
        }
        label(c,grid.brand(0)+"    "+(grid.row()+1)+" / "+grid.count(),.25f,.044f,.054f,.46f,AMBER,true);
        label(c,badges,.74f,.044f,.043f,.48f,PAPER,true);
        if (grid.count()>1) {
            label(c,"▲  "+stocks.get(grid.at(0,-1)).name,.5f,.112f,.043f,.60f,MUTED,false);
            label(c,"▼  "+stocks.get(grid.at(0,1)).name,.5f,.84f,.045f,.65f,MUTED,false);
        }
        for (int d=-1; d<=1; d+=2) {
            int side = grid.at(d,0);
            if (grid.brand(d).equals(grid.brand(0))) continue;
            float x = .50f+d*.345f;
            card(c,stocks.get(side),x,.38f,.215f,false);
            label(c,grid.brand(d),x,.525f,.049f,.265f,MUTED,true);
        }
        card(c,film,.5f,.385f,.57f,true);
        label(c,film.name,.5f,.676f,.077f,.95f,PAPER,true);
        label(c,film.description,.5f,.755f,.048f,.95f,MUTED,false);
        panel(c,w/2,h*.95f,w,h*.11f,PANEL);
        label(c,"◀ ▶  Brand      ▲ ▼  Film      OK  Select",.5f,.947f,.049f,.94f,PAPER,true);
    }

    private void move(int dx, int dy) {
        if (menu) focus = (focus+dx+dy+3)%3;
        else { grid.move(dx,dy); updateBadges(); }
        invalidate();
    }

    private void choose() {
        if (menu) listener.action(focus);
        else if (listener.choose(grid.at(0,0))) mode(true);
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if (CameraKeys.isSelect(key)) {
            if (event.getRepeatCount()==0) choose();
            return true;
        }
        int d = CameraKeys.direction(key);
        if (d==0) return super.onKeyDown(key,event);
        if (key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT) move(d,0);
        else move(0,d);
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction()==MotionEvent.ACTION_DOWN) { startX=e.getX(); startY=e.getY(); }
        if (e.getAction()!=MotionEvent.ACTION_UP) return true;
        float dx=e.getX()-startX, dy=e.getY()-startY;
        if (Math.max(Math.abs(dx),Math.abs(dy))>slop) {
            if (Math.abs(dx)>Math.abs(dy)) move(dx<0?1:-1,0);
            else move(0,dy<0?1:-1);
        } else if (menu) {
            if (startY>.915f*h) ((MainActivity)getContext()).onBackPressed();
            else for (int i=0;i<3;i++) {
                if (Math.abs(startX-(.18f+.32f*i)*w)<.15f*w && Math.abs(startY-.70f*h)<.12f*h) {
                    focus=i; choose(); break;
                }
            }
        } else if (startY<h*.20f) move(0,-1);
        else if (startY>h*.79f) move(0,1);
        else if (startX<w*.30f) move(-1,0);
        else if (startX>w*.70f) move(1,0);
        else choose();
        return true;
    }
}
