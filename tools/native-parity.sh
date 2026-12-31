#!/usr/bin/env bash
# Run from the repository root on Linux with JAVA_HOME pointing to a JDK.
set -eu
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
jni=app/src/main/jni
src=app/src/main/java/org/darkroom
g++ -O3 -ffp-contract=off -fno-fast-math -fPIC -shared \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    "$jni"/{jpeg_encoder,film_processor,pixel_resampler}.cpp -o "$build/libdarkroom_film.so"
javac -d "$build" "$src"/{RowWindow,JpegWriter,FilmStock,DevelopSettings,FilmLook,PixelResampler}.java tools/NativeParity.java "$src"/FilmBenchmark.java tools/CpuSmoke.java tools/ResizeParity.java tools/StripParity.java
mkdir "$build/empty"
java -Djava.library.path="$build/empty" -cp "$build" org.darkroom.NativeParity java
java -Djava.library.path="$build" -cp "$build" org.darkroom.NativeParity native
java -Djava.library.path="$build" -cp "$build" org.darkroom.CpuSmoke
java -Djava.library.path="$build" -cp "$build" org.darkroom.ResizeParity
java -Djava.library.path="$build" -cp "$build" org.darkroom.StripParity
