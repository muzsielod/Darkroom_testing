/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Returns the camera photo root followed by its immediate folders. */
final class PhotoFolders {
    static List<File> immediate(File root) {
        List<File> folders = new ArrayList<File>();
        folders.add(root);
        File[] entries = root.listFiles();
        if (entries != null) {
            for (File entry : entries) if (entry.isDirectory()) folders.add(entry);
        }
        return folders;
    }

    private PhotoFolders() {}
}
