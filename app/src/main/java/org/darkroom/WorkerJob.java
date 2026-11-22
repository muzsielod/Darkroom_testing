/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.os.Bundle;
import java.io.File;

/** Snapshot all processing inputs rather than sharing mutable preferences across processes. */
final class WorkerJob {
    static Bundle encode(File in, File out, File scratch, FilmStock f, DevelopSettings s,
            boolean full, boolean imprint) {
        Bundle b = new Bundle();
        b.putString("input", in.getAbsolutePath());
        b.putString("output", out.getAbsolutePath());
        if (scratch != null) b.putString("scratch", scratch.getAbsolutePath());
        b.putString("id", f.id); b.putString("name", f.name); b.putString("description", f.description);
        b.putDoubleArray("film", filmValues(f));
        b.putDoubleArray("look", lookValues(f));
        b.putDoubleArray("color", colorValues(f));
        if (f.spectral) b.putDoubleArray("spectral", spectralValues(f));
        b.putBoolean("bw", f.bw); b.putInt("grainSize", f.grainSize);
        b.putDoubleArray("bwResponse", bwValues(f));
        b.putInt("revision", f.profileRevision);
        b.putIntArray("settings", settingsValues(s));
        b.putBoolean("full", full); b.putBoolean("imprint", imprint);
        return b;
    }

    static double[] filmValues(FilmStock f) {
        return new double[] { f.contrast, f.black, f.white, f.sat,
            f.gammaR, f.gammaG, f.gammaB, f.shadowR, f.shadowG, f.shadowB,
            f.highR, f.highG, f.highB, f.grain, f.halation };
    }

    static double[] lookValues(FilmStock f) {
        return new double[] { f.mixRG, f.mixRB, f.mixGR, f.mixGB, f.mixBR, f.mixBG,
            f.satShadow, f.satHigh, f.grainFloor, f.grainColor, f.halationRadius,
            f.halationR, f.halationG, f.halationB };
    }

    /** Per-hue colour response: eight hue shifts followed by eight saturation changes. */
    static double[] colorValues(FilmStock f) {
        double[] a = new double[18];
        System.arraycopy(f.hueShift, 0, a, 0, 8);
        System.arraycopy(f.hueSat, 0, a, 8, 8);
        a[16] = f.toneToe;
        a[17] = f.toneShoulder;
        return a;
    }

    static void applyColorValues(FilmStock f, double[] a) {
        if (a == null) return; // legacy worker snapshot: neutral per-hue response
        if (a.length != 16 && a.length != 18)
            throw new IllegalArgumentException("Invalid film colour snapshot");
        System.arraycopy(a, 0, f.hueShift, 0, 8);
        System.arraycopy(a, 8, f.hueSat, 0, 8);
        if (a.length == 18) {
            f.toneToe = a[16];
            f.toneShoulder = a[17];
        }
    }

    static double[] bwValues(FilmStock f) {
        return new double[] { f.bwRedSensitivity, f.bwGreenSensitivity, f.bwBlueSensitivity };
    }

    static void applyBwValues(FilmStock f, double[] a) {
        if (a == null) return; // older worker snapshots used the neutral panchromatic default
        if (a.length != 3) throw new IllegalArgumentException("Invalid monochrome response snapshot");
        double total = 0;
        for (double v : a) {
            if (Double.isNaN(v) || Double.isInfinite(v) || v < 0 || v > 4)
                throw new IllegalArgumentException("Invalid monochrome response value");
            total += v;
        }
        if (total <= 0) throw new IllegalArgumentException("Empty monochrome response");
        f.bwRedSensitivity = a[0]; f.bwGreenSensitivity = a[1]; f.bwBlueSensitivity = a[2];
    }

    /** Infrared stage: foliage, sky/cool and warm-material gains, then the 3x4 output matrix. */
    static double[] spectralValues(FilmStock f) {
        double[] a = new double[15];
        a[0] = f.irGreen; a[1] = f.irBlue; a[2] = f.irRed;
        System.arraycopy(f.irOut, 0, a, 3, 12);
        return a;
    }

    static void applySpectralValues(FilmStock f, double[] a) {
        f.spectral = true;
        f.irGreen = a[0]; f.irBlue = a[1]; f.irRed = a[2];
        System.arraycopy(a, 3, f.irOut, 0, 12);
    }

    static int[] settingsValues(DevelopSettings s) {
        return new int[] { s.highlightTone, s.shadowTone, s.grain,
            s.detail, s.halation, s.contrast, s.saturation, s.highlightRolloff, s.bwFilter };
    }

    static FilmStock film(Bundle b) {
        double[] a = b.getDoubleArray("film");
        if (a == null || a.length != 15 || b.getString("id") == null || b.getString("name") == null)
            throw new IllegalArgumentException("Invalid film snapshot");
        FilmStock f = new FilmStock(b.getString("id"), b.getString("name"), b.getString("description"));
        applyFilmValues(f, a);
        double[] l = b.getDoubleArray("look");
        if (l == null || l.length != 14) throw new IllegalArgumentException("Invalid film look snapshot");
        applyLookValues(f, l);
        applyColorValues(f, b.getDoubleArray("color"));
        f.bw=b.getBoolean("bw"); f.grainSize=b.getInt("grainSize");
        applyBwValues(f, b.getDoubleArray("bwResponse"));
        f.profileRevision=b.getInt("revision");
        double[] sp = b.getDoubleArray("spectral"); // absent for ordinary films
        if (sp != null) {
            if (sp.length != 15) throw new IllegalArgumentException("Invalid film spectral snapshot");
            applySpectralValues(f, sp);
        }
        return f;
    }

    static void applyFilmValues(FilmStock f, double[] a) {
        f.contrast=a[0]; f.black=a[1]; f.white=a[2]; f.sat=a[3];
        f.gammaR=a[4]; f.gammaG=a[5]; f.gammaB=a[6];
        f.shadowR=a[7]; f.shadowG=a[8]; f.shadowB=a[9];
        f.highR=a[10]; f.highG=a[11]; f.highB=a[12]; f.grain=a[13]; f.halation=a[14];
    }

    static void applyLookValues(FilmStock f, double[] l) {
        f.mixRG=l[0]; f.mixRB=l[1]; f.mixGR=l[2]; f.mixGB=l[3]; f.mixBR=l[4]; f.mixBG=l[5];
        f.satShadow=l[6]; f.satHigh=l[7]; f.grainFloor=l[8]; f.grainColor=l[9]; f.halationRadius=l[10];
        f.halationR=l[11]; f.halationG=l[12]; f.halationB=l[13];
    }

    static DevelopSettings settings(Bundle b) {
        int[] a = b.getIntArray("settings");
        if (a == null || (a.length != 8 && a.length != 9)) throw new IllegalArgumentException("Invalid settings snapshot");
        DevelopSettings s = new DevelopSettings();
        applySettingsValues(s, a);
        return s;
    }

    static void applySettingsValues(DevelopSettings s, int[] a) {
        s.highlightTone=a[0]; s.shadowTone=a[1]; s.grain=a[2]; s.detail=a[3];
        s.halation=a[4]; s.contrast=a[5]; s.saturation=a[6]; s.highlightRolloff=a[7];
        s.bwFilter = a.length > 8 ? Math.max(0, Math.min(5, a[8])) : 0;
    }

    private WorkerJob() {}
}
