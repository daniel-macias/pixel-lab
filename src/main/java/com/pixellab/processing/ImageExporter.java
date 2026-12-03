package com.pixellab.processing;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.awt.image.WritableRaster;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ImageExporter {
    private ImageExporter() {}

    public static void writePng(BufferedImage image, Path path) throws IOException {
        if (!ImageIO.write(image, "png", path.toFile())) throw new IOException("No PNG writer is available");
    }

    public static void writeIndexedPng(BufferedImage image, List<Color> palette, Path path) throws IOException {
        LinkedHashSet<Integer> usedColors = new LinkedHashSet<>();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                usedColors.add(image.getRGB(x, y));
                if (usedColors.size() > 256) throw new IOException("Indexed PNG cannot represent more than 256 used colors including transparency");
            }
        }
        Map<Integer, Integer> indexByArgb = new LinkedHashMap<>();
        List<Color> entries = new ArrayList<>();
        for (Color paletteColor : palette) {
            for (int argb : usedColors) {
                if ((argb & 0xFFFFFF) == (paletteColor.getRGB() & 0xFFFFFF)) addIndexedColor(argb, indexByArgb, entries);
            }
        }
        for (int argb : usedColors) addIndexedColor(argb, indexByArgb, entries);
        if (entries.isEmpty()) entries.add(new Color(0, 0, 0, 0));
        byte[] indexPixels = new byte[Math.multiplyExact(image.getWidth(), image.getHeight())];
        int pixelOffset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                indexPixels[pixelOffset++] = (byte) indexByArgb.get(image.getRGB(x, y)).intValue();
            }
        }
        byte[] reds = new byte[entries.size()], greens = new byte[entries.size()], blues = new byte[entries.size()], alphas = new byte[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Color color = entries.get(i);
            reds[i] = (byte) color.getRed();
            greens[i] = (byte) color.getGreen();
            blues[i] = (byte) color.getBlue();
            alphas[i] = (byte) color.getAlpha();
        }
        IndexColorModel model = new IndexColorModel(8, entries.size(), reds, greens, blues, alphas);
        BufferedImage indexed = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_INDEXED, model);
        WritableRaster raster = indexed.getRaster();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                raster.setSample(x, y, 0, indexPixels[y * image.getWidth() + x] & 0xFF);
            }
        }
        if (!ImageIO.write(indexed, "png", path.toFile())) throw new IOException("No PNG writer is available");
    }

    private static void addIndexedColor(int argb, Map<Integer, Integer> indices, List<Color> entries) {
        if (indices.containsKey(argb)) return;
        indices.put(argb, entries.size());
        entries.add(new Color(argb, true));
    }

    public static void writeGpl(List<Color> palette, Path path) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write("GIMP Palette\nName: Pixel Lab Palette\nColumns: 8\n#\n");
            for (int i = 0; i < palette.size(); i++) {
                Color color = palette.get(i);
                writer.write("%3d %3d %3d Color %d%n".formatted(color.getRed(), color.getGreen(), color.getBlue(), i + 1));
            }
        }
    }

    public static List<Color> readGpl(Path path) throws IOException {
        List<Color> palette = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")
                        || trimmed.startsWith("GIMP Palette")
                        || trimmed.startsWith("Name:")
                        || trimmed.startsWith("Columns:")) continue;
                String[] fields = trimmed.split("\\s+", 4);
                if (fields.length < 3) throw new IOException("Malformed GPL color entry: " + line);
                try {
                    int red = Integer.parseInt(fields[0]);
                    int green = Integer.parseInt(fields[1]);
                    int blue = Integer.parseInt(fields[2]);
                    if (red < 0 || red > 255 || green < 0 || green > 255 || blue < 0 || blue > 255) {
                        throw new IOException("GPL color channels must be between 0 and 255");
                    }
                    palette.add(new Color(red, green, blue));
                } catch (NumberFormatException ex) {
                    throw new IOException("Malformed GPL color entry: " + line, ex);
                }
                if (palette.size() > 256) throw new IOException("GPL palettes cannot contain more than 256 colors");
            }
        }
        if (palette.isEmpty()) throw new IOException("The GPL file contains no colors");
        return List.copyOf(palette);
    }

    public static void writePaletteStrip(List<Color> palette, Path path) throws IOException {
        int columns = Math.max(1, Math.min(16, palette.size()));
        int rows = Math.max(1, (int) Math.ceil(palette.size() / (double) columns));
        BufferedImage strip = new BufferedImage(columns * 16, rows * 16, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < palette.size(); i++) {
            int x0 = (i % columns) * 16, y0 = (i / columns) * 16;
            for (int y = y0; y < y0 + 16; y++) for (int x = x0; x < x0 + 16; x++) strip.setRGB(x, y, palette.get(i).getRGB());
        }
        writePng(strip, path);
    }
}
