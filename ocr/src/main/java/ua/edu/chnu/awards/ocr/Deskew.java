package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

/**
 * Finds the skew of a page from the projection profile of its dark pixels on a downscaled copy and rotates the page
 * straight.
 */
public final class Deskew {

    /** The largest skew that is corrected, in degrees; a page skewed further is read as it came. */
    public static final double MAX_ANGLE = 15.0;

    /** The smallest skew that is corrected, in degrees. */
    public static final double MIN_ANGLE = 0.5;

    private static final double STEP = 0.5;
    private static final double SEARCH_RANGE = MAX_ANGLE + 1;
    private static final int SAMPLE_SIZE = 1000;
    private static final int LEVELS = 256;
    private static final int MAX_LEVEL = LEVELS - 1;
    private static final int MIN_DARK_PIXELS = 200;
    private static final double MIN_GAIN = 1.02;

    /**
     * Estimates the skew of a gray page.
     *
     * @param gray a {@code TYPE_BYTE_GRAY} page
     * @return the clockwise skew in degrees, a multiple of 0.5, or 0 when the page is straight, blank, or skewed
     *         beyond {@link #MAX_ANGLE}
     */
    public double angle(BufferedImage gray) {
        int factor = Math.max(1, (int) Math.ceil(Math.max(gray.getWidth(), gray.getHeight()) / (double) SAMPLE_SIZE));
        int width = gray.getWidth() / factor;
        int height = gray.getHeight() / factor;
        if (width < 2 || height < 2) {
            return 0;
        }
        byte[] sample = downscale(pixels(gray), gray.getWidth(), factor, width, height);
        int[] dark = darkPoints(sample, width, height);
        if (dark.length / 2 < MIN_DARK_PIXELS) {
            return 0;
        }
        int steps = (int) Math.round(SEARCH_RANGE / STEP);
        int bins = (int) Math.ceil(Math.hypot(width, height)) + 2;
        double straight = score(dark, 0, bins);
        double best = straight;
        int bestStep = 0;
        for (int step = -steps; step <= steps; step++) {
            double candidate = step == 0 ? straight : score(dark, Math.toRadians(step * STEP), bins);
            if (candidate > best) {
                best = candidate;
                bestStep = step;
            }
        }
        double skew = bestStep * STEP;
        return Math.abs(skew) > MAX_ANGLE || best < straight * MIN_GAIN ? 0 : skew;
    }

    /**
     * Rotates a gray page about its centre on a canvas of the same size, filling the uncovered corners with white.
     *
     * @param gray a {@code TYPE_BYTE_GRAY} page
     * @param skew the clockwise skew in degrees to take out
     * @return the straightened page
     */
    public BufferedImage rotate(BufferedImage gray, double skew) {
        int width = gray.getWidth();
        int height = gray.getHeight();
        byte[] source = pixels(gray);
        BufferedImage straight = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        byte[] target = pixels(straight);
        double sin = Math.sin(Math.toRadians(skew));
        double cos = Math.cos(Math.toRadians(skew));
        double cx = width / 2.0;
        double cy = height / 2.0;
        for (int y = 0; y < height; y++) {
            double dy = y - cy;
            for (int x = 0; x < width; x++) {
                double dx = x - cx;
                double sx = dx * cos - dy * sin + cx;
                double sy = dx * sin + dy * cos + cy;
                target[y * width + x] = (byte) sample(source, width, height, sx, sy);
            }
        }
        return straight;
    }

    private static int sample(byte[] source, int width, int height, double sx, double sy) {
        int x0 = (int) Math.floor(sx);
        int y0 = (int) Math.floor(sy);
        if (x0 < 0 || y0 < 0 || x0 >= width || y0 >= height) {
            return MAX_LEVEL;
        }
        double fx = sx - x0;
        double fy = sy - y0;
        int row = y0 * width;
        int nextRow = Math.min(y0 + 1, height - 1) * width;
        int x1 = Math.min(x0 + 1, width - 1);
        double top = (source[row + x0] & MAX_LEVEL) * (1 - fx) + (source[row + x1] & MAX_LEVEL) * fx;
        double bottom = (source[nextRow + x0] & MAX_LEVEL) * (1 - fx) + (source[nextRow + x1] & MAX_LEVEL) * fx;
        return (int) Math.round(top * (1 - fy) + bottom * fy);
    }

    private static double score(int[] dark, double radians, int bins) {
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        int offset = bins / 2;
        long[] rows = new long[bins];
        for (int i = 0; i < dark.length; i += 2) {
            int row = (int) Math.round(dark[i + 1] * cos - dark[i] * sin) + offset;
            rows[Math.clamp(row, 0, bins - 1)]++;
        }
        double sum = 0;
        for (long count : rows) {
            sum += (double) count * count;
        }
        return sum;
    }

    private static int[] darkPoints(byte[] sample, int width, int height) {
        int threshold = otsu(sample);
        int count = 0;
        for (byte pixel : sample) {
            if ((pixel & MAX_LEVEL) < threshold) {
                count++;
            }
        }
        int[] points = new int[count * 2];
        int next = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((sample[y * width + x] & MAX_LEVEL) < threshold) {
                    points[next++] = x - width / 2;
                    points[next++] = y - height / 2;
                }
            }
        }
        return points;
    }

    private static int otsu(byte[] sample) {
        long[] histogram = new long[LEVELS];
        for (byte pixel : sample) {
            histogram[pixel & MAX_LEVEL]++;
        }
        double total = sample.length;
        double sumAll = 0;
        for (int level = 0; level < LEVELS; level++) {
            sumAll += level * (double) histogram[level];
        }
        double sumBelow = 0;
        long below = 0;
        double bestVariance = -1;
        int threshold = 0;
        for (int level = 0; level < LEVELS; level++) {
            below += histogram[level];
            if (below == 0 || below == sample.length) {
                continue;
            }
            sumBelow += level * (double) histogram[level];
            double meanBelow = sumBelow / below;
            double meanAbove = (sumAll - sumBelow) / (total - below);
            double variance = below * (total - below) * (meanBelow - meanAbove) * (meanBelow - meanAbove);
            if (variance > bestVariance) {
                bestVariance = variance;
                threshold = level + 1;
            }
        }
        return threshold;
    }

    private static byte[] downscale(byte[] pixels, int sourceWidth, int factor, int width, int height) {
        byte[] sample = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                sample[y * width + x] = (byte) darkest(pixels, sourceWidth, factor, y * factor * sourceWidth
                        + x * factor);
            }
        }
        return sample;
    }

    private static int darkest(byte[] pixels, int sourceWidth, int factor, int corner) {
        int darkest = MAX_LEVEL;
        for (int by = 0; by < factor; by++) {
            int row = corner + by * sourceWidth;
            for (int bx = 0; bx < factor; bx++) {
                darkest = Math.min(darkest, pixels[row + bx] & MAX_LEVEL);
            }
        }
        return darkest;
    }

    private static byte[] pixels(BufferedImage gray) {
        return ((DataBufferByte) gray.getRaster().getDataBuffer()).getData();
    }
}
