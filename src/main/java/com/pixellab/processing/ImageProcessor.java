package com.pixellab.processing;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;

public final class ImageProcessor {
    public ProcessingResult process(BufferedImage original, ProcessingConfig config, List<Color> fixedPalette) {
        return process(original, config, fixedPalette, List.of());
    }

    public ProcessingResult process(BufferedImage original, ProcessingConfig config, List<Color> fixedPalette,
                                    List<Color> lockedColors) {
        if (original == null) throw new IllegalArgumentException("Source image cannot be null");
        BufferedImage resized = config.width() <= 0 && config.height() <= 0
                ? original : resize(original, config.width(), config.height());
        BufferedImage adjusted = adjust(resized, config);
        List<Color> palette;
        if (fixedPalette != null && !fixedPalette.isEmpty()) {
            palette = fixedPalette.stream().distinct().toList();
        } else {
            List<Color> locked = lockedColors == null ? List.of() : lockedColors.stream().distinct()
                    .limit(config.colorCount()).toList();
            int remaining = config.colorCount() - locked.size();
            List<Color> generated = remaining > 0
                    ? ColorQuantizer.quantize(adjusted, remaining, config.quantization(), config.seed()) : List.of();
            java.util.LinkedHashSet<Color> merged = new java.util.LinkedHashSet<>(locked);
            for (Color color : generated) {
                if (merged.size() >= config.colorCount()) break;
                merged.add(color);
            }
            palette = List.copyOf(merged);
        }
        if (palette.isEmpty()) throw new IllegalArgumentException("Palette cannot be empty");
        BufferedImage output = PaletteMapper.map(adjusted, palette, config.dithering(),
                config.ditherStrength(), config.serpentine(), config.seed());
        return new ProcessingResult(output, palette, uniqueRgbColors(output));
    }

    public static BufferedImage resize(BufferedImage source, int requestedWidth, int requestedHeight) {
        int width = requestedWidth > 0 ? requestedWidth : source.getWidth();
        int height = requestedHeight > 0 ? requestedHeight : source.getHeight();
        if (width == source.getWidth() && height == source.getHeight()) return copy(source);
        if (requestedWidth > 0 && requestedHeight <= 0) height = Math.max(1,
                (int) Math.round((double) source.getHeight() * width / source.getWidth()));
        else if (requestedHeight > 0 && requestedWidth <= 0) width = Math.max(1,
                (int) Math.round((double) source.getWidth() * height / source.getHeight()));
        BufferedImage resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            checkCancelled();
            int sourceY = Math.min(source.getHeight() - 1, (int) ((long) y * source.getHeight() / height));
            for (int x = 0; x < width; x++) {
                int sourceX = Math.min(source.getWidth() - 1, (int) ((long) x * source.getWidth() / width));
                resized.setRGB(x, y, source.getRGB(sourceX, sourceY));
            }
        }
        return resized;
    }

    public static BufferedImage adjust(BufferedImage source, ProcessingConfig config) {
        BufferedImage result = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        double contrast = Math.max(-0.99, Math.min(4, config.contrast()));
        double contrastFactor = 1 + contrast;
        double gamma = Math.max(0.01, config.gamma());
        float hue = (float) (config.hueDegrees() / 360.0);
        Color tint = config.tint() == null ? Color.WHITE : config.tint();
        float[] hsb = new float[3];
        for (int y = 0; y < source.getHeight(); y++) {
            checkCancelled();
            for (int x = 0; x < source.getWidth(); x++) {
                int argb = source.getRGB(x, y);
                int alpha = argb >>> 24;
                if (alpha == 0) {
                    result.setRGB(x, y, 0);
                    continue;
                }
                double r = (argb >>> 16) & 255, g = (argb >>> 8) & 255, b = argb & 255;
                r += config.brightness();
                g += config.brightness();
                b += config.brightness();
                r = (r - 127.5) * contrastFactor + 127.5;
                g = (g - 127.5) * contrastFactor + 127.5;
                b = (b - 127.5) * contrastFactor + 127.5;
                Color.RGBtoHSB(clamp((int) r), clamp((int) g), clamp((int) b), hsb);
                float saturation = (float) Math.max(0, Math.min(1, hsb[1] * config.saturation()));
                int shifted = Color.HSBtoRGB((hsb[0] + hue) % 1.0f, saturation, hsb[2]);
                r = (shifted >>> 16) & 255;
                g = (shifted >>> 8) & 255;
                b = shifted & 255;
                r = 255 * Math.pow(clamp01(r / 255.0), 1 / gamma);
                g = 255 * Math.pow(clamp01(g / 255.0), 1 / gamma);
                b = 255 * Math.pow(clamp01(b / 255.0), 1 / gamma);
                r *= tint.getRed() / 255.0;
                g *= tint.getGreen() / 255.0;
                b *= tint.getBlue() / 255.0;
                if (config.invert()) {
                    r = 255 - r;
                    g = 255 - g;
                    b = 255 - b;
                }
                if (config.grayscale()) {
                    double gray = 0.2126 * r + 0.7152 * g + 0.0722 * b;
                    r = g = b = gray;
                }
                if (config.gradientMap()) {
                    double luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
                    r = mix(config.gradientShadow().getRed(), config.gradientHighlight().getRed(), luminance);
                    g = mix(config.gradientShadow().getGreen(), config.gradientHighlight().getGreen(), luminance);
                    b = mix(config.gradientShadow().getBlue(), config.gradientHighlight().getBlue(), luminance);
                }
                result.setRGB(x, y, (alpha << 24) | (clamp((int) Math.round(r)) << 16)
                        | (clamp((int) Math.round(g)) << 8) | clamp((int) Math.round(b)));
            }
        }
        return result;
    }

    public static int uniqueRgbColors(BufferedImage image) {
        Set<Integer> seen = new HashSet<>();
        for (int y = 0; y < image.getHeight(); y++) {
            checkCancelled();
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                if ((argb >>> 24) == 0) continue;
                seen.add(argb & 0xFFFFFF);
            }
        }
        return seen.size();
    }

    public static BufferedImage copy(BufferedImage source) {
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        copy.setData(source.getData());
        return copy;
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Processing cancelled");
    }

    private static double mix(double start, double end, double amount) {
        return start + (end - start) * amount;
    }

    private static double clamp01(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
