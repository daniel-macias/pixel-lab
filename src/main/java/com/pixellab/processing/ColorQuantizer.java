package com.pixellab.processing;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CancellationException;

public final class ColorQuantizer {
    private static final int MAX_SAMPLES = 20_000;

    private ColorQuantizer() {}

    public static List<Color> quantize(BufferedImage image, int count, QuantizationMethod method, long seed) {
        if (count < 1 || count > 256) throw new IllegalArgumentException("Color count must be between 1 and 256");
        List<Color> pixels = opaquePixels(image);
        if (pixels.isEmpty()) return List.of(Color.BLACK);
        return switch (method) {
            case MEDIAN_CUT -> medianCut(pixels, count);
            case K_MEANS -> kMeans(pixels, count, seed);
            case UNIFORM -> uniform(pixels, count);
            case CUSTOM -> throw new IllegalArgumentException("Custom quantization requires a supplied palette");
        };
    }

    public static List<Color> medianCut(List<Color> source, int count) {
        List<Color> colors = source.stream().filter(c -> c.getAlpha() > 0).toList();
        List<Color> distinct = colors.stream().distinct().toList();
        if (colors.isEmpty()) return List.of(Color.BLACK);
        if (distinct.size() <= count) return distinct;
        List<List<Color>> boxes = new ArrayList<>();
        boxes.add(new ArrayList<>(colors));
        while (boxes.size() < count) {
            checkCancelled();
            int splitAt = -1;
            int largestRange = -1;
            for (int i = 0; i < boxes.size(); i++) {
                if (boxes.get(i).size() < 2) continue;
                int range = maxChannelRange(boxes.get(i));
                if (range > largestRange) {
                    largestRange = range;
                    splitAt = i;
                }
            }
            if (splitAt < 0) break;
            List<Color> box = boxes.remove(splitAt);
            int channel = widestChannel(box);
            box.sort(Comparator.comparingInt(c -> channel(c, channel)));
            int middle = box.size() / 2;
            boxes.add(new ArrayList<>(box.subList(0, middle)));
            boxes.add(new ArrayList<>(box.subList(middle, box.size())));
        }
        return boxes.stream().map(ColorQuantizer::average).distinct().toList();
    }

    public static List<Color> kMeans(List<Color> source, int count, long seed) {
        List<Color> pixels = source.stream().filter(c -> c.getAlpha() > 0).toList();
        if (pixels.isEmpty()) return List.of(Color.BLACK);
        List<Color> distinct = pixels.stream().distinct().toList();
        if (distinct.size() <= count) return distinct;
        Random random = new Random(seed);
        List<double[]> centers = new ArrayList<>();
        centers.add(rgb(distinct.get(random.nextInt(distinct.size()))));
        while (centers.size() < count) {
            checkCancelled();
            double[] distances = new double[pixels.size()];
            double total = 0;
            for (int i = 0; i < pixels.size(); i++) {
                if ((i & 4095) == 0) checkCancelled();
                double[] value = rgb(pixels.get(i));
                double nearestDistance = centers.stream().mapToDouble(c -> distanceSquared(value, c)).min().orElse(0);
                distances[i] = nearestDistance;
                total += nearestDistance;
            }
            if (total == 0) break;
            double target = random.nextDouble() * total;
            int chosen = 0;
            while (chosen < distances.length - 1 && (target -= distances[chosen]) > 0) chosen++;
            centers.add(rgb(pixels.get(chosen)));
        }
        int[] assignments = new int[pixels.size()];
        for (int iteration = 0; iteration < 40; iteration++) {
            checkCancelled();
            double[][] sums = new double[centers.size()][3];
            int[] sizes = new int[centers.size()];
            boolean changed = false;
            for (int i = 0; i < pixels.size(); i++) {
                if ((i & 4095) == 0) checkCancelled();
                double[] value = rgb(pixels.get(i));
                int nearest = nearest(value, centers);
                changed |= assignments[i] != nearest;
                assignments[i] = nearest;
                sizes[nearest]++;
                for (int c = 0; c < 3; c++) sums[nearest][c] += value[c];
            }
            for (int i = 0; i < centers.size(); i++) {
                if (sizes[i] > 0) for (int c = 0; c < 3; c++) sums[i][c] /= sizes[i];
                else sums[i] = rgb(distinct.get(random.nextInt(distinct.size())));
            }
            centers = new ArrayList<>();
            for (double[] center : sums) centers.add(center);
            if (!changed) break;
        }
        return centers.stream().map(ColorQuantizer::color).distinct().toList();
    }

    public static List<Color> uniform(List<Color> source, int count) {
        List<Color> colors = source.stream().filter(c -> c.getAlpha() > 0).distinct().toList();
        if (colors.isEmpty()) return List.of(Color.BLACK);
        if (colors.size() <= count) return colors;
        int levels = Math.max(2, (int) Math.ceil(Math.cbrt(count)));
        Set<Color> palette = new HashSet<>();
        for (Color c : colors) {
            int r = quantizeChannel(c.getRed(), levels);
            int g = quantizeChannel(c.getGreen(), levels);
            int b = quantizeChannel(c.getBlue(), levels);
            palette.add(new Color(r, g, b));
        }
        if (palette.size() > count) {
            List<Color> reduced = medianCut(new ArrayList<>(palette), count);
            return reduced;
        }
        return new ArrayList<>(palette);
    }

    public static List<Color> uniform(BufferedImage image, int count) {
        return uniform(opaquePixels(image), count);
    }

    private static List<Color> opaquePixels(BufferedImage image) {
        long totalPixels = (long) image.getWidth() * image.getHeight();
        long stride = Math.max(1, (totalPixels + MAX_SAMPLES - 1) / MAX_SAMPLES);
        List<Color> pixels = new ArrayList<>((int) Math.min(totalPixels, MAX_SAMPLES));
        for (long offset = 0; offset < totalPixels; offset += stride) {
            if ((offset % (image.getWidth() * 128L)) == 0) checkCancelled();
            int y = (int) (offset / image.getWidth());
            int x = (int) (offset % image.getWidth());
            int argb = image.getRGB(x, y);
            if ((argb >>> 24) != 0) pixels.add(new Color(argb & 0xFFFFFF));
        }
        if (pixels.isEmpty()) {
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int argb = image.getRGB(x, y);
                    if ((argb >>> 24) != 0) {
                        pixels.add(new Color(argb & 0xFFFFFF));
                        return pixels;
                    }
                }
            }
        }
        return pixels;
    }

    private static int quantizeChannel(int value, int levels) {
        return (int) Math.round(Math.round(value / 255.0 * (levels - 1)) * 255.0 / (levels - 1));
    }

    private static int maxChannelRange(List<Color> box) {
        int widest = 0;
        for (int channel = 0; channel < 3; channel++) {
            int min = 255, max = 0;
            for (Color color : box) {
                int value = channel(color, channel);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            widest = Math.max(widest, max - min);
        }
        return widest;
    }

    private static int widestChannel(List<Color> box) {
        int selected = 0, range = -1;
        for (int channel = 0; channel < 3; channel++) {
            int min = 255, max = 0;
            for (Color color : box) {
                int value = channel(color, channel);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            if (max - min > range) {
                range = max - min;
                selected = channel;
            }
        }
        return selected;
    }

    private static int channel(Color color, int index) {
        return switch (index) {
            case 0 -> color.getRed();
            case 1 -> color.getGreen();
            default -> color.getBlue();
        };
    }

    private static Color average(List<Color> box) {
        long r = 0, g = 0, b = 0;
        for (Color color : box) {
            r += color.getRed();
            g += color.getGreen();
            b += color.getBlue();
        }
        return new Color((int) (r / box.size()), (int) (g / box.size()), (int) (b / box.size()));
    }

    private static int nearest(double[] value, List<double[]> centers) {
        int nearest = 0;
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < centers.size(); i++) {
            double candidate = distanceSquared(value, centers.get(i));
            if (candidate < distance) {
                nearest = i;
                distance = candidate;
            }
        }
        return nearest;
    }

    private static double[] rgb(Color color) {
        return new double[]{color.getRed(), color.getGreen(), color.getBlue()};
    }

    private static double distanceSquared(double[] a, double[] b) {
        double dr = a[0] - b[0], dg = a[1] - b[1], db = a[2] - b[2];
        return dr * dr + dg * dg + db * db;
    }

    private static Color color(double[] rgb) {
        return new Color(clamp((int) Math.round(rgb[0])), clamp((int) Math.round(rgb[1])), clamp((int) Math.round(rgb[2])));
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException("Processing cancelled");
    }
}
