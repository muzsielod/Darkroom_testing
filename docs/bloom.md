# Bloom A7 test

Based on Focus 939fc2c. Scan runs 27 and 28 disagreed with the stock decoder
on 497,828 RGB pixels each. Bloom keeps the original decoder. The Portra
750×500 sampled preview matched all pixels on _DSC0306.JPG. Bloom uses those
same 63 bands on 6000×4000 HALF with halation. Check preview_path=regions.
On a failed band the file decoder overwrites the entire preview (fallback).
Other geometries use file and disabled halation reports off.

Vertical grain interpolation uses one extra Q8 grid row (4 bytes per lattice
point), keeping the full precision until the horizontal shift. The glow kernel
reuses adjoining edges and skips interpolation when both endpoints round down
to the same channel values. Run tools/BloomParity.java alongside NativeParity
to verify 60 fixed-seed cases against Focus. Compare camera times with Focus
(50.458 s Portra 400 and 34.065 s Tri-X 400 at HALF), excluding capture wait.
