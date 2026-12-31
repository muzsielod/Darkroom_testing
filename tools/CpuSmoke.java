package org.darkroom;
import java.io.*;
public class CpuSmoke implements FilmBenchmark.Monitor {
    int runs;
    public long cpuNs() { return java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime(); }
    public String affinity() { return "host"; }
    public void check() {}
    public void record(String s) {
        if (s.startsWith("RUN ")) runs++;
        if (s.startsWith("RESULT")) System.out.println(s);
    }
    public static void main(String[] args) throws Exception {
        CpuSmoke test = new CpuSmoke();
        try (InputStream stream = new FileInputStream("app/src/main/assets/films/portra400.film")) {
            FilmStock film = FilmStock.read("portra400.film", stream, true);
            new FilmBenchmark(film, test).run();
            if (test.runs != 14 || FilmBenchmark.median(new long[]{9,4,5,1}) != 4.5)
                throw new AssertionError();
        }
    }
}
