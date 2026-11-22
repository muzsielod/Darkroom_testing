/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** Read-only Creative Style check; it cannot establish the style of an existing JPEG. */
final class CameraStyle {
    static final int STYLE_ID = 0x01070175;
    static final int UNKNOWN = -1, MONO = 6;

    interface Reader {
        int size(int id);
        int read(int id);
    }

    static int read(Reader reader) throws CameraStore.Failure {
        int size = reader.size(STYLE_ID);
        if (size != 1) throw new CameraStore.Failure("Creative Style is unavailable (size " + size + ").");
        int value = reader.read(STYLE_ID);
        if (value < 0) throw new CameraStore.Failure("Creative Style could not be read (" + value + ").");
        return value;
    }

    static String warning(boolean bw, int style) {
        if (bw) return "";
        if (style == MONO) return "Camera Creative Style is B&W. Color film cannot restore missing color in JPEGs.";
        if (style >= 1 && style <= 5) return "";
        return "Cannot check camera Creative Style. Check that it is not B&W.";
    }

    private CameraStyle() {}
}
