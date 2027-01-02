/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.content.SharedPreferences;

/** Saved choices, shared by the UI and the background service. */
public class Prefs {
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("darkroom", Context.MODE_PRIVATE); }

    public static FilmStock stock(Context c) {
        String id = sp(c).getString("stock", "gold200");
        for (FilmStock s : FilmCatalog.all(c)) if (s.id.equals(id)) return s;
        return FilmCatalog.all(c).get(0);
    }
    public static void setStock(Context c, String id) {
        if (!sp(c).edit().putString("stock", id).commit())
            throw new IllegalStateException("Could not save selected film");
    }

    static void chooseFilm(Context c, FilmStock film) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor change = p.edit().putString("stock", film.id)
                .putString("lastFilm." + FilmGrid.brandName(film), film.id);
        int slot=0;
        change.putString("recent." + slot++, film.id);
        for (String id : recent(c)) {
            if (slot == 5) break;
            if (!film.id.equals(id)) change.putString("recent." + slot++, id);
        }
        while (slot<5) change.remove("recent." + slot++);
        if (!change.commit())
            throw new IllegalStateException("Could not save selected film");
    }

    static java.util.List<String> recent(Context c) {
        java.util.List<String> result = new java.util.ArrayList<String>();
        for (int i=0;i<5;i++) {
            String id = sp(c).getString("recent."+i,null);
            if (id!=null && !result.contains(id)) result.add(id);
        }
        return result;
    }

    static boolean favourite(Context c, FilmStock f) {
        return sp(c).getBoolean("favourite."+f.id,false);
    }

    static boolean favourite(Context c, FilmStock f, boolean enabled) {
        try { saveBoolean(sp(c),"favourite."+f.id,enabled,favourite(c,f),"favourite"); return true; }
        catch (IllegalStateException failure) { return false; }
    }

    static boolean modified(Context c, FilmStock f) {
        SharedPreferences p=sp(c);
        String key="film."+f.id+".";
        if (p.getBoolean(key+"fullres",p.getBoolean("fullres",false))
                || p.getBoolean(key+"dateImprint",dateImprint(p))) return true;
        if (p.getInt(key+"profileRevision",0)!=f.profileRevision) return false;
        return !java.util.Arrays.equals(settings(p,f).values(),DevelopSettings.forStock(f).values());
    }

    static void reset(Context c,FilmStock f) {
        saveValues(sp(c),f,DevelopSettings.forStock(f),true);
    }

    static boolean remembered(Context c, FilmStock film) {
        return film.id.equals(sp(c).getString("lastFilm." + FilmGrid.brandName(film), ""));
    }

    public static DevelopSettings settings(Context c) {
        return settings(c, stock(c));
    }

    public static DevelopSettings settings(Context c, FilmStock stock) {
        return settings(sp(c), stock);
    }

    static synchronized DevelopSettings settings(SharedPreferences p, FilmStock stock) {
        DevelopSettings s = DevelopSettings.forStock(stock);
        String prefix = "film." + stock.id + ".";
        if (p.getInt(prefix + "profileRevision", 0) != stock.profileRevision) {
            save(p, stock, s);
            return s;
        }
        s.highlightTone = p.getInt(prefix + "highlightTone", s.highlightTone);
        s.shadowTone = p.getInt(prefix + "shadowTone", s.shadowTone);
        s.grain = p.getInt(prefix + "grain", s.grain);
        s.detail = p.getInt(prefix + "detail", s.detail);
        s.halation = p.getInt(prefix + "halation", s.halation);
        s.contrast = p.getInt(prefix + "contrast", s.contrast);
        s.saturation = p.getInt(prefix + "saturation", s.saturation);
        s.highlightRolloff = p.getInt(prefix + "highlightRolloff", s.highlightRolloff);
        s.bwFilter = Math.max(0, Math.min(5, p.getInt(prefix + "bwFilter", s.bwFilter)));
        return s;
    }
    public static void save(Context c, DevelopSettings s) {
        save(sp(c), stock(c), s);
    }

    static synchronized void save(SharedPreferences p, FilmStock stock, DevelopSettings s) {
        saveValues(p,stock,s,false);
    }

    private static synchronized void saveValues(SharedPreferences p,FilmStock stock,DevelopSettings s,boolean reset) {
        String prefix = "film." + stock.id + ".";
        java.util.Map<String,?> previous=p.getAll();
        SharedPreferences.Editor editor=p.edit();
        if (reset) editor.putBoolean(prefix+"fullres",false).putBoolean(prefix+"dateImprint",false);
        boolean saved = editor.putInt(prefix + "profileRevision", stock.profileRevision)
            .putInt(prefix + "highlightTone", s.highlightTone)
            .putInt(prefix + "shadowTone", s.shadowTone).putInt(prefix + "grain", s.grain)
            .putInt(prefix + "detail", s.detail).putInt(prefix + "halation", s.halation)
            .putInt(prefix + "contrast", s.contrast).putInt(prefix + "saturation", s.saturation)
            .putInt(prefix + "highlightRolloff", s.highlightRolloff)
            .putInt(prefix + "bwFilter", Math.max(0, Math.min(5, s.bwFilter))).commit();
        if (!saved) {
            SharedPreferences.Editor restore=p.edit();
            for (String name : new String[]{"profileRevision","highlightTone","shadowTone","grain","detail",
                    "halation","contrast","saturation","highlightRolloff","bwFilter","fullres","dateImprint"}) {
                String key=prefix+name;
                Object value=previous.get(key);
                if (value instanceof Integer) restore.putInt(key,(Integer)value);
                else if (value instanceof Boolean) restore.putBoolean(key,(Boolean)value);
                else restore.remove(key);
            }
            restore.commit();
            throw new IllegalStateException("Could not save film settings for " + stock.id);
        }
    }

    // Session only. Restarting the process restores the conservative timing.
    static volatile boolean shortPauses;
    static volatile boolean reuseRows;
    static int batchDelayMs() { return shortPauses ? 5000 : 15000; }

    private static String outputKey(Context c, String key) {
        return "film." + stock(c).id + "." + key;
    }
    public static boolean fullRes(Context c) { return sp(c).getBoolean(outputKey(c,"fullres"), sp(c).getBoolean("fullres",false)); }
    public static void setFullRes(Context c, boolean v) {
        saveBoolean(sp(c),outputKey(c,"fullres"),v,fullRes(c),"resolution");
    }

    private static void saveBoolean(SharedPreferences p,String key,boolean value,boolean previous,String label) {
        if (!p.edit().putBoolean(key,value).commit()) {
            p.edit().putBoolean(key,previous).commit();
            throw new IllegalStateException("Could not save "+label+"; previous setting restored in memory.");
        }
    }
    public static boolean dateImprint(Context c) { return sp(c).getBoolean(outputKey(c,"dateImprint"), dateImprint(sp(c))); }
    static boolean dateImprint(SharedPreferences p) { return p.getBoolean("dateImprint", false); }
    public static boolean diagnosticLogging(Context c) { return sp(c).getBoolean("diagnosticLogging", false); }
    public static void setDiagnosticLogging(Context c, boolean enabled) {
        if (!sp(c).edit().putBoolean("diagnosticLogging", enabled).commit())
            throw new IllegalStateException("Could not save diagnostic logging preference");
    }
    public static void setDateImprint(Context c, boolean v) {
        saveBoolean(sp(c),outputKey(c,"dateImprint"),v,dateImprint(c),"date imprint");
    }
}
