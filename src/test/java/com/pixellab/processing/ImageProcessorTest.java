package com.pixellab.processing;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageProcessorTest {
    @Test
    void processingKeepsOriginalUnchangedAndPreservesAlpha() {
        BufferedImage original = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        original.setRGB(0, 0, new Color(200, 30, 40, 96).getRGB());
        original.setRGB(1, 0, new Color(40, 180, 90, 0).getRGB());
        int firstPixel = original.getRGB(0, 0);
        ProcessingConfig config = ProcessingConfig.defaults();

        ProcessingResult result = new ImageProcessor().process(original, config, List.of(Color.BLACK, Color.WHITE));

        assertEquals(firstPixel, original.getRGB(0, 0));
        assertEquals(96, result.image().getRGB(0, 0) >>> 24);
        assertEquals(0, result.image().getRGB(1, 0) >>> 24);
        assertTrue(result.uniqueColors() <= 2);
    }

    @Test
    void resizeCanDeriveTheOtherDimensionAndUsesNearestNeighbor() {
        BufferedImage original = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        original.setRGB(0, 0, Color.RED.getRGB());
        original.setRGB(1, 0, Color.BLUE.getRGB());

        BufferedImage resized = ImageProcessor.resize(original, 4, 0);

        assertEquals(4, resized.getWidth());
        assertEquals(2, resized.getHeight());
        assertEquals(Color.RED.getRGB(), resized.getRGB(0, 0));
        assertEquals(Color.BLUE.getRGB(), resized.getRGB(3, 1));
    }
}
