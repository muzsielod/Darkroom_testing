package org.darkroom;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** A stalled capture stays pending but no longer prevents unrelated photos developing. */
final class CaptureFileState {
    static final long STALL_MS=60000;
    private long size=-1, modified=-1, changedAt;
    private boolean complete, checked, deferred;
    boolean observe(long length,long stamp,long now) {
        if (length==size && stamp==modified) return false;
        size=length; modified=stamp; changedAt=now; checked=complete=deferred=false;
        return true;
    }
    boolean needsCheck() { return !checked; }
    void checked(boolean valid) { checked=valid; complete=valid; }
    boolean ready() { return complete; }
    boolean writing(long now) { return !complete && now-changedAt<STALL_MS; }
    boolean newlyDeferred(long now) {
        if (complete || writing(now) || deferred) return false;
        deferred=true; return true;
    }
    static boolean complete(File file) {
        if (file.length()<4) return false;
        try {
            RandomAccessFile in=new RandomAccessFile(file,"r");
            try {
                if (in.readUnsignedShort()!=0xffd8) return false;
                long end=in.length();
                in.seek(end-2);
                return in.readUnsignedShort()==0xffd9;
            } finally { in.close(); }
        } catch (IOException e) { return false; }
    }
}
