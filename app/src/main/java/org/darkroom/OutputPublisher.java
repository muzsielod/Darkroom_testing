/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import java.io.File;
import java.io.IOException;

/** Reserve a new output before attempting to rename a closed, staged JPEG. */
final class OutputPublisher {
    private OutputPublisher() {}

    static boolean tryMove(File staged, File output, boolean reserved) throws IOException {
        // DiagnosticQueue already created an empty file with createNewFile().
        if (reserved) {
            if (!output.isFile() || output.length() != 0)
                throw new IOException("Diagnostic output changed: " + output);
        } else {
            boolean created;
            try {
                created = output.createNewFile();
            } catch (IOException unavailable) {
                if (output.exists()) throw unavailable;
                return false; // Preserve the MediaStore fallback on restricted storage.
            }
            if (!created) throw new IOException("Output already exists: " + output);
        }
        // Cross-volume moves and filesystems that reject replacement use the copy path.
        return staged.renameTo(output);
    }
}
