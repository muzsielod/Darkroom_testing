/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** One-byte access to the Sony settings store on supported cameras. */
final class CameraStore implements CameraStyle.Reader {
    static final class Failure extends Exception {
        Failure(String message) { super(message); }
    }
    private static native int nativeSize(int id);
    private static native int nativeRead(int id);

    static CameraStore open() throws Failure {
        try {
            Class<?> properties = Class.forName("com.sony.scalar.sysutil.ScalarProperties");
            Object model = properties.getMethod("getString", String.class).invoke(null, "model.name");
            Object version = properties.getMethod("getFirmwareVersion").invoke(null);
            if (!"ILCE-7".equals(model) || !"3.20".equals(String.valueOf(version))) {
                throw new Failure("Creative Style check supports only ILCE-7 firmware 3.20.");
            }
            System.loadLibrary("darkroom_camera");
            return new CameraStore();
        } catch (ClassNotFoundException e) {
            throw new Failure("Sony camera settings are unavailable.");
        } catch (Exception e) {
            if (e instanceof Failure) throw (Failure) e;
            throw new Failure("Could not identify the camera: " + e.toString());
        } catch (LinkageError e) {
            throw new Failure("Camera settings library is unavailable: " + e.toString());
        }
    }

    public int size(int id) { return nativeSize(id); }
    public int read(int id) { return nativeRead(id); }
}
