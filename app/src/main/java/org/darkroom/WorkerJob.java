/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.os.Bundle;
import java.io.File;

/** Snapshot all processing inputs rather than sharing mutable preferences across processes. */
final class WorkerJob {
    /**
     * Plain-Java representation of the worker request. Keeping this separate from Android's
     * Bundle lets the serialization contract be tested by local JVM unit tests (where Android
     * framework methods are stubs), while encode/readSnapshot remain the process boundary.
     */
    static final class Snapshot {
        final String input, output, scratch, id, name, description;
        final double[] film, look, color, spectral, bwResponse;
        final int[] settings;
        final boolean hasSpectral, bw, full, imprint;
        final int grainSize, revision;

        Snapshot(String input, String output, String scratch, String id, String name,
                String description, double[] film, double[] look, double[] color,
                double[] spectral, double[] bwResponse, int[] settings,
                boolean hasSpectral, boolean bw, boolean full, boolean imprint,
                int grainSize, int revision) {
            this.input = input; this.output = output; this.scratch = scratch;
            this.id = id; this.name = name; this.description = description;
            this.film = film; this.look = look; this.color = color;
            this.spectral = spectral; this.bwResponse = bwResponse; this.settings = settings;
            this.hasSpectral = hasSpectral; this.bw = bw; this.full = full; this.imprint = imprint;
            this.grainSize = grainSize; this.revision = revision;
        }
    }

    /** Build a testable snapshot without invoking Android framework APIs. */
    static Snapshot snapshot(File in, File out, File scratch, FilmStock f, DevelopSettings s,
            boolean full, boolean imprint) {
        return new Snapshot(in.getAbsolutePath(), out.getAbsolutePath(),
            scratch == null ? null : scratch.getAbsolutePath(), f.id, f.name, f.description,
            filmValues(f), lookValues(f), colorValues(f),
            f.spectral ? spectralValues(f) : null, bwValues(f), settingsValues(s),
            f.spectral, f.bw, full, imprint, f.grainSize, f.profileRevision);
    }

    static Bundle encode(File in, File out, File scratch, FilmStock f, DevelopSettings s,
            boolean full, boolean imprint) {
        return writeSnapshot(snapshot(in, out, scratch, f, s, full, imprint));
    }

    private static Bundle writeSnapshot(Snapshot s) {
        Bundle b = new Bundle();
        b.putString("input", s.input); b.putString("output", s.output);
        if (s.scratch != null) b.putString("scratch", s.scratch);
        b.putString("id", s.id); b.putString("name", s.name); b.putString("description", s.description);
        b.putDoubleArray("film", s.film); b.putDoubleArray("look", s.look);
        b.putDoubleArray("color", s.color);
        if (s.hasSpectral && s.spectral != null) b.putDoubleArray("spectral", s.spectral);
        b.putBoolean("bw", s.bw); b.putInt("grainSize", s.grainSize);
        b.putDoubleArray("bwResponse", s.bwResponse); b.putInt("revision", s.revision);
        b.putIntArray("settings", s.settings);
        b.putBoolean("full", s.full); b.putBoolean("imprint", s.imprint);
        return b;
    }

    private static Snapshot readSnapshot(Bundle b) {
        double[] spectral = b.getDoubleArray("spectral");
        return new Snapshot(b.getString("input"), b.getString("output"), b.getString("scratch"),
            b.getString("id"), b.getString("name"), b.getString("description"),
            b.getDoubleArray("film"), b.getDoubleArray("look"), b.getDoubleArray("color"),
            spectral, b.getDoubleArray("bwResponse"), b.getIntArray("settings"),
            spectral != null, b.getBoolean("bw"), b.getBoolean("full"),
            b.getBoolean("imprint"), b.getInt("grainSize"), b.getInt("revision"));
    }

    static double[] filmValues(FilmStock f) {
        return new double[] { f.contrast, f.black, f.white, f.sat,
            f.gammaR, f.gammaG, f.gammaB, f.shadowR, f.shadowG, f.shadowB,
            f.highR, f.highG, f.highB, f.grain, f.halation };
    }

    static double[] lookValues(FilmStock f) {
        return new double[] { f.mixRG, f.mixRB, f.mixGR, f.mixGB, f.mixBR, f.mixBG,
            f.satShadow, f.satHigh, f.grainFloor, f.grainColor, f.halationRadius,
            f.halationR, f.halationG, f.halationB,
            f.halationThreshold, f.halationSoftness, f.halationBloom };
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
        return film(readSnapshot(b));
    }

    static FilmStock film(Snapshot snapshot) {
        if (snapshot.film == null || snapshot.film.length != 15
                || snapshot.id == null || snapshot.name == null)
            throw new IllegalArgumentException("Invalid film snapshot");
        FilmStock f = new FilmStock(snapshot.id, snapshot.name, snapshot.description);
        applyFilmValues(f, snapshot.film);
        if (snapshot.look == null || (snapshot.look.length != 14 && snapshot.look.length != 17))
            throw new IllegalArgumentException("Invalid film look snapshot");
        applyLookValues(f, snapshot.look);
        applyColorValues(f, snapshot.color);
        f.bw = snapshot.bw; f.grainSize = snapshot.grainSize;
        applyBwValues(f, snapshot.bwResponse);
        f.profileRevision = snapshot.revision;
        if (snapshot.spectral != null) {
            if (snapshot.spectral.length != 15)
                throw new IllegalArgumentException("Invalid film spectral snapshot");
            applySpectralValues(f, snapshot.spectral);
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
        if (l == null || (l.length != 14 && l.length != 17))
            throw new IllegalArgumentException("Invalid film look snapshot");
        f.mixRG=l[0]; f.mixRB=l[1]; f.mixGR=l[2]; f.mixGB=l[3]; f.mixBR=l[4]; f.mixBG=l[5];
        f.satShadow=l[6]; f.satHigh=l[7]; f.grainFloor=l[8]; f.grainColor=l[9]; f.halationRadius=l[10];
        f.halationR=l[11]; f.halationG=l[12]; f.halationB=l[13];
        if (l.length == 17) {
            f.halationThreshold=l[14]; f.halationSoftness=l[15]; f.halationBloom=l[16];
        }
    }

    static DevelopSettings settings(Bundle b) {
        return settings(readSnapshot(b));
    }

    static DevelopSettings settings(Snapshot snapshot) {
        int[] a = snapshot.settings;
        if (a == null || (a.length != 8 && a.length != 9))
            throw new IllegalArgumentException("Invalid settings snapshot");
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
