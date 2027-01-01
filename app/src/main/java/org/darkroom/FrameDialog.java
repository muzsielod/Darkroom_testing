/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One camera-sized panel for prompts, menus and diagnostic progress. */
final class FrameDialog extends Dialog {
    private static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private final TextView message;
    private final ScrollView body;
    private final Button[] buttons;
    private final int initial;
    private final boolean list;

    private FrameDialog(final Builder b) {
        super(b.owner, b.exit ? android.R.style.Theme_Dialog : android.R.style.Theme_Black_NoTitleBar);
        if (b.exit) {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            getWindow().setGravity(Gravity.CENTER);
            android.view.WindowManager.LayoutParams params = getWindow().getAttributes();
            params.flags |= android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.dimAmount = .62f;
            getWindow().setAttributes(params);
        }
        setOwnerActivity(b.owner);
        setCancelable(b.cancelable);
        setOnKeyListener(new DialogKeys(b.owner));
        int gap = Math.max(2, (int)(4 * getContext().getResources().getDisplayMetrics().density));
        int height = getContext().getResources().getDisplayMetrics().heightPixels;
        if (b.exit) gap = Math.max(2,height/60);
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(3*gap,2*gap,3*gap,2*gap);
        if (b.exit) {
            android.graphics.drawable.GradientDrawable panel = new android.graphics.drawable.GradientDrawable();
            panel.setColor(0xff101113);
            panel.setStroke(Math.max(1,gap/4),0xff55575a);
            panel.setCornerRadius(2*gap);
            root.setBackgroundDrawable(panel);
        } else root.setBackgroundColor(0xff101113);

        TextView heading = text(b.title,19,0xffffb547);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0,0,0,2*gap);
        if (b.exit) {
            heading.setGravity(Gravity.CENTER);
            heading.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,height*.086f);
        }
        root.addView(heading,FILL,WRAP);
        list = b.choices != null;
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(list ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.addView(row,new LinearLayout.LayoutParams(FILL,0,1));

        body = new ScrollView(getContext());
        body.setFocusable(false);
        message = text(b.message,14,0xffeeeeef);
        message.setPadding(0,gap,2*gap,gap);
        if (b.exit) {
            body.setFillViewport(true);
            message.setGravity(Gravity.CENTER);
            message.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,height*.056f);
            message.setPadding(0,0,0,0);
        }
        body.addView(message);
        if (!list || b.message.length() > 0) row.addView(body,list
            ? new LinearLayout.LayoutParams(0,FILL,1)
            : new LinearLayout.LayoutParams(FILL,0,1));

        LinearLayout actions = new LinearLayout(getContext());
        actions.setOrientation(list ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        if (list) {
            ScrollView scroller = new ScrollView(getContext());
            scroller.setFocusable(false);
            scroller.setFillViewport(true);
            scroller.addView(actions);
            row.addView(scroller,new LinearLayout.LayoutParams(0,FILL,1));
        } else row.addView(actions,FILL,WRAP);

        buttons = new Button[list ? b.choices.length : b.positive != null && b.negative != null ? 2 : 1];
        initial = list ? b.initial : 0;
        for (int i=0; i<buttons.length; i++) {
            final int which = list ? i : i==0 && b.negative!=null ? BUTTON_NEGATIVE : BUTTON_POSITIVE;
            Button button = new Button(getContext());
            buttons[i] = button;
            button.setTag(Integer.valueOf(which));
            button.setText(list ? b.choices[i] : which==BUTTON_NEGATIVE ? b.negative : b.positive);
            button.setBackgroundResource(R.drawable.frame_button);
            button.setTextColor(getContext().getResources().getColorStateList(R.color.frame_text));
            button.setTextSize(14);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setPadding(2*gap,2*gap,2*gap,2*gap);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            if (b.exit) {
                button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,height*.067f);
                button.setGravity(Gravity.CENTER);
                button.setMinimumHeight(height*17/100);
            }
            button.setFocusableInTouchMode(true);
            button.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    dismiss();
                    DialogInterface.OnClickListener callback = which==BUTTON_NEGATIVE ? b.no : b.yes;
                    if (callback != null) callback.onClick(FrameDialog.this,which);
                }
            });
            LinearLayout.LayoutParams lp = list ? new LinearLayout.LayoutParams(FILL,WRAP)
                : new LinearLayout.LayoutParams(0,WRAP,1);
            lp.setMargins(gap,gap,gap,gap);
            actions.addView(button,lp);
        }
        boolean details = !list || b.message.length()>0;
        TextView hint = text(details ? (list ? "Up / Down   Choose     Left / Right   Read     Delete   Back"
            : "Left / Right   Choose     Up / Down   Read     Delete   Back")
            : "Dial   Choose     OK   Select     Delete   Back",11,0xffbec1c5);
        hint.setPadding(0,gap,0,0);
        if (b.exit) {
            hint.setText("Dial   Choose      OK   Select      Delete   Cancel");
            hint.setGravity(Gravity.CENTER);
            hint.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,height*.045f);
        }
        root.addView(hint,FILL,WRAP);
        setContentView(root);
        if (b.exit) {
            int width = getContext().getResources().getDisplayMetrics().widthPixels;
            getWindow().setLayout(width*82/100, height*74/100);
        } else getWindow().setLayout(FILL,FILL);
    }

    private TextView text(String value, int size, int color) {
        TextView v = new TextView(getContext());
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    @Override public void show() {
        super.show();
        buttons[initial].requestFocus();
    }

    void setMessage(String value) { message.setText(value); }

    Button getButton(int which) {
        for (Button v : buttons) if (Integer.valueOf(which).equals(v.getTag())) return v;
        return null;
    }

    // Route the dial before the framework moves focus or scrolls the wrong panel.
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int key = CameraKeys.effective(code,event.getScanCode());
        if (!CameraKeys.isShutter(code,event.getScanCode())
                && (CameraKeys.direction(key)!=0 || CameraKeys.isSelect(key))) {
            if (event.getAction()==KeyEvent.ACTION_DOWN) navigate(code,event);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void navigate(int code, KeyEvent event) {
        int key = CameraKeys.effective(code,event.getScanCode());
        int step = CameraKeys.direction(key);
        int current = initial;
        for (int i=0;i<buttons.length;i++) if (buttons[i].hasFocus()) current=i;
        boolean horizontal = key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT;
        if (step==0) {
            if (event.getRepeatCount()==0) buttons[current].performClick();
        } else if (code!=KeyEvent.KEYCODE_UNKNOWN && horizontal==list && message.getHeight()>body.getHeight()) {
            body.scrollBy(0,step*Math.max(1,body.getHeight()*3/4));
        } else buttons[(current+buttons.length+step)%buttons.length].requestFocus();
    }

    static final class Builder {
        private final Activity owner;
        private String title="", message="", positive, negative;
        private String[] choices;
        private int initial;
        private boolean cancelable=true, exit;
        Builder exitLayout() { exit=true; return this; }
        private DialogInterface.OnClickListener yes,no;
        Builder(Activity owner) { this.owner=owner; }
        Builder setTitle(String value) { title=value; return this; }
        Builder setMessage(String value) { message=value==null ? "" : value; return this; }
        Builder setCancelable(boolean value) { cancelable=value; return this; }
        Builder setPositiveButton(String label, DialogInterface.OnClickListener fn) {
            positive=label; yes=fn; return this;
        }
        Builder setNegativeButton(String label, DialogInterface.OnClickListener fn) {
            negative=label; no=fn; return this;
        }
        Builder choices(String[] values, int first, DialogInterface.OnClickListener fn) {
            choices=values; initial=first; yes=fn; return this;
        }
        FrameDialog create() { return new FrameDialog(this); }
        FrameDialog show() { FrameDialog d=create(); d.show(); return d; }
    }
}
