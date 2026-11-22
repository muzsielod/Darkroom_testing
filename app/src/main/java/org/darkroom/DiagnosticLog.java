/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Append and sync each milestone so a sudden interruption leaves useful evidence. */
final class DiagnosticLog {
    private final File file;
    private final SimpleDateFormat clock = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);

    DiagnosticLog(File directory) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create diagnostic folder: " + directory);
        }
        File candidate = null;
        for (int i = 1; i <= 9999999; i++) {
            String n = Integer.toString(i);
            while (n.length() < 7) n = "0" + n;
            File next = new File(directory, "L" + n + ".TXT");
            if (next.createNewFile()) { candidate = next; break; }
        }
        if (candidate == null) throw new IOException("No free diagnostic log name in " + directory);
        file = candidate;
    }

    File file() { return file; }

    synchronized void write(String message) throws IOException {
        String safe = message.replace('\r', ' ').replace('\n', ' ');
        FileOutputStream out = new FileOutputStream(file, true);
        try {
            out.write((clock.format(new Date()) + " " + safe + "\n").getBytes("UTF-8"));
            out.flush();
            out.getFD().sync();
        } finally {
            out.close();
        }
    }
}
