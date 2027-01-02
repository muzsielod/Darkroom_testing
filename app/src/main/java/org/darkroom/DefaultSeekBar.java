package org.darkroom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.SeekBar;

/** Mark the factory setting on the same axis as the thumb. */
public final class DefaultSeekBar extends SeekBar {
    private final Paint marker = new Paint();
    private int original;

    public DefaultSeekBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        marker.setColor(0xffffb547);
        marker.setStrokeWidth(Math.max(2f, getResources().getDisplayMetrics().density * 2));
    }

    void mark(int value) { original=value; invalidate(); }

    @Override protected synchronized void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float x=getPaddingLeft()+(getWidth()-getPaddingLeft()-getPaddingRight())
                * (float)original / Math.max(1,getMax());
        float y=getHeight()/2f;
        canvas.drawLine(x,0,x,y*.70f,marker);
        canvas.drawLine(x,y*1.30f,x,getHeight(),marker);
    }
}
