# A7 decoder comparison

This software is based in part on the work of the Independent JPEG Group.
The test workflow builds libjpeg-turbo 3.1.3 without SIMD for both legacy ABIs.
Its source is pinned in the workflow. The optional darkroom_scan library has
private JPEG symbols and is loaded only during a qualifying comparison.

Use a 6000×4000 baseline JPEG, HALF, Detail 50, row reuse off. The Focus decoder
supplies all output pixels. Scan adds time for diagnostics. Do not compare the
total time directly with Focus. Check scan_rows=4000 and scan_diff=0 before
considering a replacement. scan_sample lists RGB mismatch counts over the first
32 rows for slow and fast integer IDCT without fancy upsampling, then the same
two with fancy upsampling. scan_mode is the zero-based best candidate.
scan_decode_ms times scanline reads only. scan_extra_ms includes calibration,
comparison and setup. Progressive and multi-scan JPEGs are skipped.

With halation enabled, preview_check compares the original 750×500 preview
against sampled bands from the open region decoder. preview_extra_ms includes
the comparison and is part of halation_ms. The two previews are never combined.
The colour pass reports colour_us (matrix, tone and hue), glow_blend_us, and
grain_pack_us (grain and output packing) over colour_rows stock colour rows.
The diagnostic pass separates glow and grain so its timings include a row pass.
