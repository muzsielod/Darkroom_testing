# Prism full-resolution experiment

Compare with Hybrid on _DSC0306.JPG at FULL, default settings, Detail 50.
Use elapsed_ms from SUCCESS. Portra 400 was 60.724 s, Tri-X 400 was 34.887 s.

* Check preview_path=regions with Portra. The 6000×4000 source now uses
  the same 750×500 sampled preview for FULL as for HALF. A failed band
  falls back to the file preview. Tri-X with no glow reports off.
* Compare film_ms. The stock colour loop prepares a 6 KiB stack table
  per strip combining the saturation multiplier, hue sector and ramp.
  The original calculation handles out-of-range multipliers.
* Compare jpeg_encode_ms. Two bit masks per block skip runs of quantized
  zeros. Quantization, sampling, quality, DC prediction and bit order stay
  the same. Run tools/native-parity.sh to compare with the Java encoder.

FULL still uses the original 32-row decode, worker lifetime and cooling pauses.
