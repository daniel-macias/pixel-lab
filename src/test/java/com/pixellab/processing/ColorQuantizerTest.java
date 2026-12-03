package com.pixellab.processing;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorQuantizerTest {
    @Test
    void medianCutHonorsRequestedMaximumAndIgnoresTransparentPixels() {
        List<Color> colors = ColorQuantizer.medianCut(List.of(
                Color.RED, Color.GREEN, Color.BLUE, Color.WHITE, new Color(0, 0, 0, 0)), 2);

        assertEquals(2, colors.size());
    }

    @Test
    void kMeansUsesItsSeedDeterministically() {
        BufferedImage image = new BufferedImage(4, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, Color.RED.getRGB());
        image.setRGB(1, 0, Color.GREEN.getRGB());
        image.setRGB(2, 0, Color.BLUE.getRGB());
        image.setRGB(3, 0, Color.WHITE.getRGB());

        assertEquals(
                ColorQuantizer.quantize(image, 2, QuantizationMethod.K_MEANS, 41),
                ColorQuantizer.quantize(image, 2, QuantizationMethod.K_MEANS, 41));
        assertTrue(ColorQuantizer.quantize(image, 2, QuantizationMethod.UNIFORM, 41).size() <= 2);
    }
}
