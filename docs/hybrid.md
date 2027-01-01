# A7 Hybrid test

Use Bloom's Bitmap.getPixels and JPEG encoder with Swift's 384-column area
resize, factored grain expression and luminance scaling table. No direct pixel
copy library, JPEG colour product tables or Scan diagnostics.

| A7 HALF on _DSC0306.JPG | Bloom | Swift |
|---|---:|---:|
| Portra 400 elapsed | 49.000 s | 47.840 s |
| Tri-X 400 elapsed | 33.502 s | 31.420 s |
| Portra resize | 6.295 s | 4.622 s |
| Tri-X resize | 6.261 s | 4.613 s |
| Portra pixel copy | 1.414 s | 1.642 s |
| Tri-X pixel copy | 1.484 s | 1.648 s |
| Portra JPEG encode | 5.136 s | 5.579 s |

Single runs with different output-name grain seeds. Check variant=hybrid,
stream_check=matched and 62 area strips. Compare pixel_copy_ms, resample_ms,
film_ms and jpeg_encode_ms separately. Keep Detail 50 and both cooling pauses.

Two further changes were evaluated on the host. Reading the symmetric screen
table in reverse order and then also processing colour in 384-pixel spans
matched the fixed-seed tests. Neither showed a consistent gain over Swift.
They are excluded to isolate the camera-tested changes.
