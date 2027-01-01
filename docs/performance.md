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

## CPU benchmark

Stop watching. Hold Delete on Home, choose **Choose test**, **CPU benchmark**, then **Start test**. Keep the camera idle. Delete requests cancellation. A fresh Lxxxxxxx.TXT log is saved in Darkroom/LOGS without enabling general logging or opening any photos.

The isolated worker uses the built-in Portra 400 profile, a deterministic 6000 by 32 strip and a synthetic glow map. Trial 0 warms both paths. Six pairs alternate order, comparing every pixel. The single-thread time divided by the two-thread time uses the median of each series. Efficiency is the ratio divided by two expressed as a percentage. CPU time divided by wall time above one suggests overlap. Read the affinity masks alongside the online CPU list. Feature flags are reported by the OS. Missing information is inconclusive.

The test covers the film kernel and scheduling overhead. JPEG, resampling, glow preparation and logging are outside the timer. Results do not predict whole-photo speedup. Ordinary development stays single-threaded.

## Single-core test build

Darkroom SC uses org.darkroom.singlecore so an earlier debug signature cannot block it. Its settings and watch journal are separate. Logs and photos share the SD card. Stop watching in all other installations first. Use a manual batch on the same JPEG, built-in film, resolution and slider values. Hold Delete on Home to enable logs. Leave row reuse and short pauses off for the first comparison.

The reference is 3f447b6. The native kernel uses integer reciprocals for hue division, unsigned arithmetic for monochrome exposure, a neutral grain path and cached vertical glow samples. Resampling combines two or three cached rows directly into RGB and keeps double precision and the original rounding order. Other support sizes retain the general path. Run bash tools/native-parity.sh on Linux to compare against the original film and resize digests.

The benchmark reported both threads restricted to CPU 3 on one ILCE-7. The test build leaves affinity and the single processing thread unchanged. No assembly or NEON is required. Native streaming JPEG decoding, complete native table caching and dedicated kernels for every film family remain open. Direct writes in the first camera logs did not exercise the staged rename path.

## Darkroom Fine

This test build has its own application ID and preferences. Stop all other watchers first.
The starting point is dae192e. GitHub PR 11's ARMv7 scalar path is in its ancestry.
PR 8's unmerged two-scale experiment inspired removal of the coarse field. This variant
also limits the remaining correlated field to two or three pixels and lowers its coefficient
from 76 to 48. Fine noise keeps its weight of 144. Film assets, sliders, halation, tone
curves, resizing and JPEG encoding are unchanged.

Run bash tools/native-parity.sh with a Linux JDK and g++. The new film digests were
calculated separately using the previous three-field implementation with the coarse weight
set to zero, the smaller cells and the new local weight. Java and native denoising retain
their existing distinct top-edge behaviour.

## Camera-tested colour and monochrome baseline

Chroma (7fd0153) includes the Mono+ (668db43) monochrome path. Standard colour profiles
apply pointwise tone and hue in the output row before spatial glow and grain. Identical
neighbouring colours share only the pointwise calculation. The regular Darkroom package
retains its app ID, icon and opt-in logging. Keep row reuse and shorter pauses disabled
unless testing those settings separately.

Single Sony A7 manual runs on _DSC0306.JPG, excluding the initial capture quiet period:

| Build | Film | FULL | HALF |
|---|---|---:|---:|
| Chroma | Portra 400 | 64.10 s | 64.37 s |
| Chroma | CineStill 800T | 62.66 s | unmeasured |
| Mono+ | Tri-X 400 | 38.88 s | 48.11 s |

These timings are individual observations. Output filenames and grain seeds differed
between camera runs. Use fixed seeds for pixel and JPEG comparisons on the host.

## Area resize baseline

Area (78adaea) uses integer overlap weights for supported HALF geometries. Pixels near a
rounding boundary use the original double calculation. Unsupported geometries keep the
previous kernel. The A7 processed all 62 strips through the optimized path on both runs.

| Film on _DSC0306.JPG | HALF elapsed | Resize | JPEG region decode | Pixel copy |
|---|---:|---:|---:|---:|
| Portra 400 | 55.329 s | 6.137 s | 12.718 s | 1.348 s |
| Tri-X 400 | 38.899 s | 6.208 s | 12.350 s | 1.373 s |

These single runs exclude the initial quiet period. Region decoding and copying are
included in decode_ms. Logs remain opt-in for the standard Darkroom package.

## Stream JPEG regions

On the original A7, Stream (d3220ee) reads 32-row aligned JPEG regions for 6000×4000
HALF at Detail 50 with row reuse off. The first strip is checked against Area. A
mismatch or failed block read disables aligned reads for the rest of that photo.
At most one block is retained between strips. Run tools/AlignedRowParity.java with
AlignedRowReader.java to check row boundaries and fallback signals on a host JVM.

| Film on _DSC0306.JPG | HALF elapsed | Region decode | First strip | Blocks |
|---|---:|---:|---|---:|
| Portra 400 | 51.345 s | 8.174 s | matched | 125 |
| Tri-X 400 | 34.797 s | 8.188 s | matched | 125 |

One run each, excluding the capture quiet period. Both images passed visual review.
The first-strip check does not establish full-image pixel identity.

## Focus colour, glow and JPEG encoding

Focus (3575e9c) on the A7, same _DSC0306.JPG and settings as Stream. Both
outputs passed visual review. Each measurement excludes the initial quiet period.

| Film | HALF elapsed | Film | Halation | JPEG encode |
|---|---:|---:|---:|---:|
| Portra 400 | 50.458 s | 13.820 s | 6.120 s | 5.073 s |
| Tri-X 400 | 34.065 s | 5.110 s | disabled | 3.383 s |

Portra preview took 4.044 s and mask generation 2.049 s. Decoder initialization
took 3.612 s and 3.584 s respectively. Single runs cannot establish small gains.

## Bloom

A7 HALF with Detail 50 on _DSC0306.JPG (logs 29 and 30), excluding the quiet
period. Portra 400 completed in 49.000 s, including 3.081 s for the region
preview and 12.959 s for film. Tri-X 400 completed in 33.502 s, including
4.586 s for film. Both passed visual review. See bloom.md for test details.

## Hybrid

Verified visually on the original A7 using _DSC0306.JPG, Detail 50. Single
runs (logs 33 through 36), in seconds excluding the capture quiet period.

| Film | HALF | FULL | FULL film | FULL JPEG encode |
|---|---:|---:|---:|---:|
| Portra 400 | 47.193 | 60.724 | 24.760 | 10.159 |
| Tri-X 400 | 31.483 | 34.887 | 8.290 | 6.817 |

FULL skips resizing and uses the file preview for halation (4.099 s on
Portra). Both FULL runs used 32-row strips and three cooling pauses.

## Prism baseline and remaining work

Prism e3ed0e8 on the original Sony A7, _DSC0306.JPG, Detail 50, default film
settings, no imprint. Times are individual SUCCESS elapsed_ms values converted
to seconds. They exclude the initial quiet period and include cooling pauses.

| Film | Resolution | Log | Hybrid | Prism | Prism JPEG encode |
|---|---|---|---:|---:|---:|
| Portra 400 | FULL | L0000037.TXT | 60.724 | 59.199 | 9.463 |
| Tri-X 400 | FULL | L0000038.TXT | 34.887 | 35.039 | 6.955 |
| Tri-X 400 | HALF | L0000039.TXT | 31.483 | 31.323 | 3.468 |
| Portra 400 | HALF | L0000040.TXT | 47.193 | 46.134 | 4.744 |

Portra improved at both sizes. Tri-X differences were under 0.2 s in each
direction. Each combination has one run. See [Prism](prism.md) for the kernel
changes. These four single-photo jobs do not establish batch stability.

1. Next run the [manual batch memory test](batch-memory.md). Keep the worker
   lifecycle, memory checks, quiet period and normal cooling delays intact.
2. After stability testing, profile the remaining FULL Portra costs (24.527 s
   film, 13.442 s decoder startup plus reads, 9.463 s JPEG encoding). Verify
   the actual camera ABI and CPU features before attempting ARM tuning.
   Repeat paired runs on varied inputs before choosing a separate mono encoder.
3. Preserve fixed-seed pixel and JPEG checks. Do not enable Scan's sequential
   decoder (497,828 RGB mismatches on the test photo) or Swift's slower direct
   copy based solely on host benchmarks.
