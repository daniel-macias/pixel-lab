package com.pixellab.processing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImageExporterTest {
    @TempDir
    Path tempDir;

    @Test
    void indexedPngRetainsAlphaAndPaletteColors() throws Exception {
        BufferedImage source = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, new Color(20, 40, 60, 127).getRGB());
        source.setRGB(1, 0, new Color(80, 90, 100, 0).getRGB());
        Path output = tempDir.resolve("indexed.png");

        ImageExporter.writeIndexedPng(source, List.of(Color.BLACK), output);
        BufferedImage decoded = ImageIO.read(output.toFile());

        assertEquals(source.getRGB(0, 0), decoded.getRGB(0, 0));
        assertEquals(source.getRGB(1, 0), decoded.getRGB(1, 0));
    }

    @Test
    void gplPalettesRoundTrip() throws Exception {
        List<Color> expected = List.of(Color.BLACK, new Color(12, 34, 56));
        Path output = tempDir.resolve("palette.gpl");

        ImageExporter.writeGpl(expected, output);

        assertEquals(expected, ImageExporter.readGpl(output));
    }
}
