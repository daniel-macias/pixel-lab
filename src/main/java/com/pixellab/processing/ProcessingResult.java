package com.pixellab.processing;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

public record ProcessingResult(BufferedImage image, List<Color> palette, int uniqueColors) {
    public ProcessingResult {
        palette = List.copyOf(palette);
    }
}
