package org.darkroom;

/** Track successful attempts only. All times are elapsed milliseconds. */
final class BatchEstimate {
    private long sum, nextStart;
    private int samples;
    private boolean waiting=true;

    synchronized void reset() { sum=nextStart=samples=0; waiting=true; }
    synchronized void waitingForCamera() { waiting=true; nextStart=0; }
    synchronized void delayUntil(long when) { nextStart=when; waiting=false; }
    synchronized void started() { nextStart=0; waiting=false; }
    synchronized void completed(long ms) { if (ms>0) { sum+=ms; samples++; } }

    synchronized String title(long now) {
        if (waiting) return "Waiting for camera...";
        return nextStart>now ? "Next photo in " + ((nextStart-now+999)/1000) + "s" : "Developing...";
    }

    synchronized String remaining(long now,int index,int total,int percent,long gap) {
        if (samples==0 || waiting || total<2 || index<1 || index>total) return "";
        long average=sum/samples;
        long ms=(total-index)*(average+gap)+Math.max(0,nextStart-now)
            + average*(100-Math.max(0,Math.min(100,percent)))/100;
        long seconds=(ms+999)/1000;
        if (seconds==0) return "";
        return "   /   ~"+(seconds>=60 ? seconds/60+"m " : "")+seconds%60+"s left";
    }
}
