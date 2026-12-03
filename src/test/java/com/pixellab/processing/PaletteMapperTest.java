package com.pixellab.processing;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaletteMapperTest {
    private static final List<Color> BLACK_AND_WHITE = List.of(Color.BLACK, Color.WHITE);

    @Test
    void mapsEveryVisibleOutputPixelToPaletteAndPreservesTransparency() {
        BufferedImage source = new BufferedImage(3, 1, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, new Color(120, 120, 120).getRGB());
        source.setRGB(1, 0, 0);
        source.setRGB(2, 0, new Color(200, 200, 200, 0).getRGB());

        BufferedImage output = PaletteMapper.map(source, BLACK_AND_WHITE, DitherMethod.NONE, 1, false, 1);

        assertTrue(BLACK_AND_WHITE.stream().anyMatch(c -> c.getRGB() == output.getRGB(0, 0)));
        assertEquals(0, output.getRGB(2, 0) >>> 24);
    }

    @Test
    void errorDiffusionChangesTheMappingAndNeverAddsColors() {
        BufferedImage source = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) source.setRGB(x, y, new Color(128, 128, 128).getRGB());
        }

        BufferedImage plain = PaletteMapper.map(source, BLACK_AND_WHITE, DitherMethod.NONE, 1, false, 9);
        BufferedImage dithered = PaletteMapper.map(source, BLACK_AND_WHITE, DitherMethod.FLOYD_STEINBERG, 1, false, 9);
        assertNotEquals(plain.getRGB(1, 0), dithered.getRGB(1, 0));
        assertTrue(ImageProcessor.uniqueRgbColors(dithered) <= BLACK_AND_WHITE.size());
    }

    @Test
    void everyDitherModeKeepsOutputWithinThePalette() {
        BufferedImage source = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 3; x++) source.setRGB(x, y, new Color(40 + x * 50, 90 + y * 60, 130).getRGB());

        for (DitherMethod method : DitherMethod.values()) {
            BufferedImage output = PaletteMapper.map(source, BLACK_AND_WHITE, method, 0.8, true, 123);
            assertTrue(ImageProcessor.uniqueRgbColors(output) <= BLACK_AND_WHITE.size(), method.name());
        }
    }
}
