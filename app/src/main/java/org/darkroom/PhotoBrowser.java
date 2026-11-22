/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Lists navigable folders and undeveloped JPEGs for manual selection. */
final class PhotoBrowser {
    static List<File> entries(File directory) {
        List<File> result = new ArrayList<File>();
        File[] entries = directory.listFiles();
        if (entries == null) entries = new File[0];
        Arrays.sort(entries, new Comparator<File>() {
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File entry : entries) {
            String name = entry.getName().toLowerCase();
            if (entry.isDirectory() || (!Pipeline.isOutputName(name) && Pipeline.hasJpegExtension(name))) {
                result.add(entry);
            }
        }
        return result;
    }

    private PhotoBrowser() {}
}
