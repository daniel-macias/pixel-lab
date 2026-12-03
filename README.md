# Pixel Lab

Pixel Lab is a small JavaFX image-processing utility for experimenting with indexed-color and pixel-art workflows. The original image is kept in memory unchanged; processing always starts from that original.

## Run

Requires Java 21:

```sh
./gradlew run
./gradlew test
```

## Current features

- Drag/drop or open PNG, JPEG, BMP, and GIF images.
- Original and processed nearest-neighbor previews with synchronized zoom and pan.
- Nearest-neighbor resize, brightness, contrast, saturation, hue, gamma, tint, inversion, grayscale, and two-color gradient mapping.
- Median-cut, seeded k-means, and uniform palette generation; editable, individually lockable swatches and globally locked/custom palettes.
- Floyd–Steinberg, Atkinson, Jarvis–Judice–Ninke, Stucki, Sierra, Bayer 2×2/4×4/8×8, and seeded random dithering.
- PNG and indexed PNG export, GPL palettes, palette-strip PNGs, and clipboard image copy.
- Processing runs away from the JavaFX thread; rapid setting changes are debounced and stale jobs are cancelled/discarded.

The processing core is in `com.pixellab.processing` and does not depend on JavaFX. The palette limit counts visible RGB colors; source alpha is preserved in the regular PNG output.
