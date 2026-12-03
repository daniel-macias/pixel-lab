package com.pixellab.processing;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.CancellationException;

public final class PaletteMapper {
    private PaletteMapper() {}

    public static BufferedImage map(BufferedImage source, List<Color> palette, DitherMethod method,
                                    double strength, boolean serpentine, long seed) {
        if (palette == null || palette.isEmpty()) throw new IllegalArgumentException("Palette cannot be empty");
        int width = source.getWidth(), height = source.getHeight();
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        float[] working = new float[Math.multiplyExact(Math.multiplyExact(width, height), 3)];
        for (int y = 0; y < height; y++) {
            checkCancelled();
            for (int x = 0; x < width; x++) {
                int argb = source.getRGB(x, y);
                int offset = (y * width + x) * 3;
                working[offset] = (argb >>> 16) & 255;
                working[offset + 1] = (argb >>> 8) & 255;
                working[offset + 2] = argb & 255;
            }
        }
        int[][] bayer = switch (method) {
            case BAYER_2X2 -> new int[][]{{0, 2}, {3, 1}};
            case BAYER_4X4 -> new int[][]{{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
            case BAYER_8X8 -> bayer8();
            default -> null;
        };
        RandomSource random = new RandomSource(seed);
        for (int y = 0; y < height; y++) {
            checkCancelled();
            boolean reverse = serpentine && (y & 1) == 1;
            int start = reverse ? width - 1 : 0;
            int end = reverse ? -1 : width;
            int step = reverse ? -1 : 1;
            for (int x = start; x != end; x += step) {
                int index = y * width + x;
                int offset = index * 3;
                int alpha = (source.getRGB(x, y) >>> 24);
                if (alpha == 0) {
                    output.setRGB(x, y, 0);
                    continue;
                }
                double red = working[offset], green = working[offset + 1], blue = working[offset + 2];
                if (bayer != null) {
                    double threshold = ((bayer[y % bayer.length][x % bayer.length] + 0.5)
                            / (bayer.length * bayer.length) - 0.5) * 255 * strength;
                    red = clamp(red + threshold);
                    green = clamp(green + threshold);
                    blue = clamp(blue + threshold);
                } else if (method == DitherMethod.SEEDED_RANDOM) {
                    double randomOffset = (random.nextDouble() - 0.5) * 255 * strength;
                    red = clamp(red + randomOffset);
                    green = clamp(green + randomOffset);
                    blue = clamp(blue + randomOffset);
                }
                Color chosen = nearest(red, green, blue, palette);
                output.setRGB(x, y, (alpha << 24) | (chosen.getRGB() & 0xFFFFFF));
                if (method == DitherMethod.NONE || bayer != null || method == DitherMethod.SEEDED_RANDOM) continue;
                diffuse(working, source, x, y,
                        (red - chosen.getRed()) * strength,
                        (green - chosen.getGreen()) * strength,
                        (blue - chosen.getBlue()) * strength, method, reverse);
            }
        }
        return output;
    }

    private static void diffuse(float[] pixels, BufferedImage source, int x, int y, double errorRed, double errorGreen, double errorBlue,
                                DitherMethod method, boolean reverse) {
        int width = source.getWidth(), height = source.getHeight();
        int[][] kernel;
        int divisor;
        switch (method) {
            case ATKINSON -> {
                kernel = new int[][]{{1, 0, 1}, {2, 0, 1}, {-1, 1, 1}, {0, 1, 1}, {1, 1, 1}, {0, 2, 1}};
                divisor = 8;
            }
            case JARVIS_JUDICE_NINKE -> {
                kernel = new int[][]{{1, 0, 7}, {2, 0, 5}, {-2, 1, 3}, {-1, 1, 5}, {0, 1, 7}, {1, 1, 5}, {2, 1, 3},
                        {-2, 2, 1}, {-1, 2, 3}, {0, 2, 5}, {1, 2, 3}, {2, 2, 1}};
                divisor = 48;
            }
            case STUCKI -> {
                kernel = new int[][]{{1, 0, 8}, {2, 0, 4}, {-2, 1, 2}, {-1, 1, 4}, {0, 1, 8}, {1, 1, 4}, {2, 1, 2},
                        {-2, 2, 1}, {-1, 2, 2}, {0, 2, 4}, {1, 2, 2}, {2, 2, 1}};
                divisor = 42;
            }
            case SIERRA -> {
                kernel = new int[][]{{1, 0, 5}, {2, 0, 3}, {-2, 1, 2}, {-1, 1, 4}, {0, 1, 5}, {1, 1, 4}, {2, 1, 2},
                        {-1, 2, 2}, {0, 2, 3}, {1, 2, 2}};
                divisor = 32;
            }
            default -> {
                kernel = new int[][]{{1, 0, 7}, {-1, 1, 3}, {0, 1, 5}, {1, 1, 1}};
                divisor = 16;
            }
        }
        for (int[] point : kernel) {
            int dx = reverse ? -point[0] : point[0];
            int nx = x + dx, ny = y + point[1];
            if (nx < 0 || nx >= width || ny >= height || (point[1] == 0 && dx == 0)) continue;
            if ((source.getRGB(nx, ny) >>> 24) == 0) continue;
            int offset = (ny * width + nx) * 3;
            double factor = (double) point[2] / divisor;
            pixels[offset] = (float) clamp(pixels[offset] + errorRed * factor);
            pixels[offset + 1] = (float) clamp(pixels[offset + 1] + errorGreen * factor);
            pixels[offset + 2] = (float) clamp(pixels[offset + 2] + errorBlue * factor);
        }
    }

    private static Color nearest(double red, double green, double blue, List<Color> palette) {
        Color best = palette.getFirst();
        double bestDistance = Double.POSITIVE_INFINITY;
        for (Color candidate : palette) {
            double dr = red - candidate.getRed(), dg = green - candidate.getGreen(), db = blue - candidate.getBlue();
            double distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private static int[][] bayer8() {
        int[][] matrix = {{0}};
        for (int size = 1; size < 8; size *= 2) {
            int[][] next = new int[size * 2][size * 2];
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                int value = matrix[y][x] * 4;
                next[y][x] = value;
                next[y][x + size] = value + 2;
                next[y + size][x] = value + 3;
                next[y + size][x + size] = value + 1;
            }
            matrix = next;
        }
        return matrix;
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(255, value));
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Processing cancelled");
    }

    private static final class RandomSource {
        private long state;
        RandomSource(long seed) { state = seed; }
        double nextDouble() {
            state += 0x9E3779B97F4A7C15L;
            long value = state;
            value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
            value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
            value ^= value >>> 31;
            return (value >>> 11) * 0x1.0p-53;
        }
    }
}
