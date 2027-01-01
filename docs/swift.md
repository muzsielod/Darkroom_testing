# Swift A7 experiment

Based on Bloom. Keep the 32-row decoder, cooling pauses, worker cleanup and
halation preview. HALF at 6000×4000, Detail 50, row reuse off can use a separate
native library to copy opaque bitmap pixels. The first row establishes channel
order against getPixels. The full first strip still passes through the aligned
reader comparison. Unsupported or ambiguous layouts use getPixels.

Check copy_mode (1 direct, 2 red/blue swap, -1 getPixels, 0 inactive), direct_rows,
stream_check and pixel_copy_ms. Compare decoder_init_ms separately. The JPEG
index creation is unchanged. For the area resize, 384-column tiles reduce the
active map and RGB ring to 16.5 KiB. The existing allocation remains available
for the floating-point fallback. Compare resample_ms including tile overhead.

Grain uses a factored integer expression and per-luminance scale. JPEG colour
blocks use float product tables local to a band (9 KiB stack), retaining
operation order. Compare film_ms and jpeg_encode_ms with Bloom on _DSC0306.JPG.
