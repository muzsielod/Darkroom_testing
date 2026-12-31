// GPL-2.0-or-later. Compare native strip output to the pre-optimization digest.
package org.darkroom;

import java.util.Random;
import java.security.MessageDigest;

public final class ResizeParity {
    public static void main(String[] args) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        Random rng = new Random(1905);
        long count = 0;
        for (int[] shape : new int[][]{{6000,4000},{4000,6000},{4000,3000},{301,199},
                {1,1},{17,15},{16,16},{13,71},{85,31}}) {
            int w = shape[0], h = shape[1];
            int ow = PixelResampler.halfDimension(w), oh = PixelResampler.halfDimension(h);
            if (w == 16) { ow = 8; oh = 8; }
            if (w == 85) { ow = 19; oh = 7; }
            PixelResampler.Plan plan = new PixelResampler.Plan(w,h,ow,oh);
            int step = Math.min(64, 200000 / ow) & ~1;
            double scale = h / (double)oh;
            for (int y = 0; y < oh; y += step) {
                int rows = Math.min(step, oh-y);
                int top = (int)Math.floor(y*scale);
                int bottom = Math.min(h,(int)Math.ceil((y+rows)*scale));
                int[] input = new int[w*(bottom-top)], output = new int[ow*rows];
                for (int i = 0; i < input.length; i++)
                    input[i] = w == 16 ? (i%2 == 0 ? 0xff000000 : 0xffffffff) : rng.nextInt();
                long[] timings = new long[PixelResampler.NATIVE_TIMING_COUNT + 1];
                PixelResampler.resampleRows(input,w,h,top,bottom-top,output,ow,y,rows,oh,plan,timings);
                boolean area = timings[PixelResampler.NATIVE_TIMING_COUNT] == 1;
                if ((w == 6000 || h == 6000) && !area) throw new AssertionError("A7 area path skipped");
                if ((w == 16 || w == 85) && area) throw new AssertionError("Expected general path");
                if (!"native_cpp_separable".equals(PixelResampler.backendName()))
                    throw new AssertionError(PixelResampler.backendName());
                byte[] bytes = new byte[4*output.length];
                int k = 0;
                for (int p : output)
                    for (int shift = 0; shift < 32; shift += 8) bytes[k++] = (byte)(p >> shift);
                hash.update(bytes);
                count += output.length;
            }
        }
        StringBuilder result = new StringBuilder();
        for (byte b : hash.digest()) result.append(String.format("%02x", b & 255));
        System.out.println("Resampled pixels: "+count+" "+result);
        if (!result.toString().equals("9a62ced9e07a2b4acb0c1ba051f615208f2ebb30a1be0b9959bf8c0b1d851cc0")) throw new AssertionError("Resampling changed");
    }
}
