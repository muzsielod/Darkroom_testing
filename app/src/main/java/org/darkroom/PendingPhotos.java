/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** A film owns its pending work. Changing a slider only affects later captures. */
final class PendingPhotos extends SQLiteOpenHelper {
    private final String film;
    private final Context context;
    private final FilmStock stock;

    PendingPhotos(Context context) {
        super(context, "watch-jobs.db", null, 2);
        this.context = context.getApplicationContext();
        stock = Prefs.stock(context);
        film = stock.id;
    }

    // The menu can edit this film while watching. Snapshot on detection, not service start.
    private String recipe() {
        return encode(Prefs.settings(context, stock), Prefs.fullRes(context), Prefs.dateImprint(context));
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE pending (film TEXT NOT NULL, path TEXT NOT NULL, recipe TEXT NOT NULL, PRIMARY KEY(film,path))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion != 1) throw new IllegalStateException("Unsupported journal version");
        db.execSQL("ALTER TABLE pending RENAME TO previous_jobs");
        onCreate(db);
        db.execSQL("INSERT INTO pending SELECT ?,path,? FROM previous_jobs", new Object[]{film,recipe()});
        db.execSQL("DROP TABLE previous_jobs");
    }

    static String encode(DevelopSettings s, boolean full, boolean imprint) {
        StringBuilder b = new StringBuilder();
        for (int n : WorkerJob.settingsValues(s)) b.append(n).append(',');
        return b.append(full ? 1 : 0).append(',').append(imprint ? 1 : 0).toString();
    }

    static DevelopSettings decode(String encoded) {
        String[] parts = encoded.split(",");
        if (parts.length != 11) throw new IllegalStateException("Invalid queued film settings");
        int[] values = new int[9];
        for (int i=0; i<values.length; i++) values[i] = Integer.parseInt(parts[i]);
        DevelopSettings s = new DevelopSettings();
        WorkerJob.applySettingsValues(s, values);
        s.queuedFull = "1".equals(parts[9]);
        s.queuedImprint = "1".equals(parts[10]);
        return s;
    }

    DevelopSettings settings(String path) {
        Cursor c = getReadableDatabase().query("pending", new String[]{"recipe"},
            "film=? AND path=?", new String[]{film,path}, null,null,null);
        try {
            if (!c.moveToFirst()) return null; // manual development finished it
            return decode(c.getString(0));
        } finally { c.close(); }
    }

    void add(String path) {
        getWritableDatabase().execSQL("INSERT OR IGNORE INTO pending(film,path,recipe) VALUES(?,?,?)",
            new Object[]{film,path,recipe()});
    }

    void retain(List<File> files, int from) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i=from; i<files.size(); i++) add(files.get(i).getAbsolutePath());
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void remove(String path) {
        getWritableDatabase().delete("pending","film=? AND path=?",new String[]{film,path});
    }

    List<String> all() {
        List<String> paths = new ArrayList<String>();
        Cursor c = getReadableDatabase().query("pending",new String[]{"path"},
            "film=?",new String[]{film},null,null,"rowid ASC");
        try {
            while (c.moveToNext()) paths.add(c.getString(0));
        } finally { c.close(); }
        return paths;
    }
}
