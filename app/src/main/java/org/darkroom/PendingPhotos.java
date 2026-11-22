/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Persistent journal of watch jobs, kept in app-private storage rather than on the card. */
final class PendingPhotos extends SQLiteOpenHelper {
    PendingPhotos(Context context) { super(context, "watch-jobs.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE pending (path TEXT PRIMARY KEY NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported watch journal version " + oldVersion);
    }

    void add(String path) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO pending(path) VALUES(?)",
            new Object[] { path });
    }

    void remove(String path) {
        getWritableDatabase().delete("pending", "path = ?", new String[] { path });
    }

    List<String> all() {
        List<String> paths = new ArrayList<String>();
        Cursor c = getReadableDatabase().query("pending", new String[] { "path" },
            null, null, null, null, "rowid ASC");
        try {
            while (c.moveToNext()) paths.add(c.getString(0));
        } finally {
            c.close();
        }
        return paths;
    }
}
