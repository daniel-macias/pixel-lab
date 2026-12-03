package com.pixellab.processing;

import java.awt.Color;

public record ProcessingConfig(
        int width,
        int height,
        int colorCount,
        QuantizationMethod quantization,
        DitherMethod dithering,
        double ditherStrength,
        boolean serpentine,
        long seed,
        double brightness,
        double contrast,
        double saturation,
        double hueDegrees,
        double gamma,
        Color tint,
        boolean invert,
        boolean grayscale,
        boolean gradientMap,
        Color gradientShadow,
        Color gradientHighlight) {

    public static ProcessingConfig defaults() {
        return new ProcessingConfig(0, 0, 16, QuantizationMethod.MEDIAN_CUT,
                DitherMethod.NONE, 1.0, false, 1L, 0, 0, 1, 0, 1,
                new Color(255, 255, 255), false, false, false,
                Color.BLACK, Color.WHITE);
    }
}
