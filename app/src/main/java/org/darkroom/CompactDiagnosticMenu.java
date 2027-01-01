/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.app.Activity;
import android.content.DialogInterface;

final class CompactDiagnosticMenu {
    static void show(Activity activity, String title, String message, String[] choices,
            final DialogInterface.OnClickListener action) {
        show(activity,title,message,choices,action,null);
    }

    static void show(Activity activity, String title, String message, final String[] choices,
            final DialogInterface.OnClickListener action, final Runnable back) {
        if (choices.length==1) {
            FrameDialog.Builder b = new FrameDialog.Builder(activity).setTitle(title).setMessage(message)
                .setPositiveButton(choices[0],new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog,int which) { action.onClick(dialog,0); }
                });
            if (!"OK".equals(choices[0])) b.setNegativeButton("Cancel",null);
            b.show();
            return;
        }
        String[] items = new String[choices.length+1];
        System.arraycopy(choices,0,items,0,choices.length);
        items[choices.length]="Back";
        FrameDialog dialog = new FrameDialog.Builder(activity).setTitle(title).setMessage(message)
            .choices(items,0,new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int index) {
                    if (index<choices.length) action.onClick(d,index);
                    else if (back!=null) back.run();
                }
            }).create();
        if (back!=null) dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
            public void onCancel(DialogInterface d) { back.run(); }
        });
        dialog.show();
    }

    private CompactDiagnosticMenu() {}
}
