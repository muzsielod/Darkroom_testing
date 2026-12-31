# Performance testing on the Sony A7

The reference is commit `ce03576`. Use the same input JPEG, film, slider values, imprint setting and output dimensions in both builds. A different DRK filename changes the grain seed. The PROFILE line records the seed, so compare matching seeds when checking output. Keep originals and test output backed up. Use a test card.

## What changes by default

* The JPEG writer checks a small deterministic image against its Java encoder when the native library loads. The writer keeps Java headers, EXIF, quantization and Huffman tables. The quality remains 92 with 4:2:0 sampling. A missing library or failed check selects Java. If a band exceeds its output buffer, Java resumes at that band with the previous DC predictors and pending bits.
* The native film path prepares chroma and sharpening in reusable strip memory. It acquires tables according to the active effects. B&W uses a precomputed shared tone curve. Halation reuses the temporary blur plane for the final glow.
* After closing the staged JPEG the worker tries a rename to a reserved output path. Unsupported moves use the copy path. The diagnostics queue already reserves an empty file. Existing nonempty outputs are rejected.
* Manual and watched jobs now include PROFILE lines when diagnostic logging is enabled. Worker isolation, capture quiet period and memory limits remain unchanged.

## Measure on camera

1. Hold Delete on the home screen and enable logs. Leave both experiments off. Run a small manual batch at half resolution and then at full resolution. Include a colour film, B&W and an IR film with Detail below 50. Try one watched photo and check interruption by a new capture.
2. Check the original file, decoded output dimensions, orientation, metadata, colour and strip edges. Confirm completed photos can be reopened and existing DRK files survive a repeat. Inspect `Darkroom/LOGS` for `jpeg_backend`, `film_backend`, `publish`, `decode_ms`, `resample_ms`, `film_ms`, `jpeg_encode_ms`, `output_copy_ms`, `active_ms` and `processing_pause_ms`. Active time excludes scheduled processing pauses. Queue waits and process startup are outside the pipeline timer.
3. Enable **Test row reuse** separately. This reuses the overlap in the same source buffer and requests only missing rows from Android's region decoder. Check `reused_rows`. Full-resolution Detail 50 normally has no overlap. Inspect edges closely because the device decoder may handle different region boundaries differently. The Android decoder remains in use. A replacement scanline decoder needs a camera RGB comparison before adoption.
4. Disable row reuse before testing **Test shorter pauses**. This changes normal batch gaps from 15 to 5 seconds and processing pauses from 1 second to 0.5 seconds. The 15-second capture quiet period and diagnostic wake-lock comparison gap stay unchanged. Monitor heat and stability and stop on unexpected behaviour. Both switches reset when the main process exits. Minimizing the app keeps them active.

## Host regression checks

On Linux with a JDK, JAVA_HOME and g++, run `bash tools/native-parity.sh` from the repository root. The test compares complete JPEG bytes for 312 combinations of geometry and quality. Fixed-seed pixel hashes cover all 30 built-in profiles at four Detail settings. The original C++ and Java denoise paths clamp the top row differently. Separate reference digests preserve each backend's output. Recheck the references if changing film assets intentionally.

A synthetic 6000 × 4000 encoder-only check on x86-64 used a repeating 32-row random RGB strip, quality 92 and a buffered digest stream. After one warmup, five alternating runs had medians of 1223 ms for Java and 850 ms for C++. The full JPEG digests matched. Camera throughput and thermal behaviour require physical testing.
