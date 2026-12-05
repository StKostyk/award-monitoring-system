package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Describes a text band for the kind classifier: the band, with a margin, is scaled into a 32 by 128 canvas and
 * described by a histogram of oriented gradients (unsigned, so light text on a dark ground reads like dark text on a
 * light one), followed by its aspect ratio, height, top and horizontal offset relative to the page.
 */
public final class KindFeatures {

    /** The canvas height. */
    public static final int HEIGHT = 32;

    /** The canvas width. */
    public static final int WIDTH = 128;

    /** The cell size in canvas pixels. */
    public static final int CELL = 8;

    /** The orientation bins over 0 to 180 degrees. */
    public static final int BINS = 9;

    /** The cells per block side. */
    public static final int BLOCK = 2;

    /** The geometry values after the histogram. */
    public static final int GEOMETRY = 4;

    /** The length of a feature vector. */
    public static final int LENGTH = (HEIGHT / CELL - BLOCK + 1) * (WIDTH / CELL - BLOCK + 1) * BLOCK * BLOCK * BINS
            + GEOMETRY;

    private static final double MARGIN = 0.15;
    private static final double CLIP = 0.2;
    private static final double EPSILON = 1e-6;
    private static final double HALF_TURN = Math.PI;
    private static final double HALF_BIN = 0.5;

    /**
     * Describes a band.
     *
     * @param gray the {@code TYPE_BYTE_GRAY} page
     * @param box the band
     * @return {@link #LENGTH} values
     */
    public double[] of(BufferedImage gray, TextBands.Box box) {
        double[] canvas = canvas(gray, box);
        double[] features = new double[LENGTH];
        double[] histogram = hog(canvas);
        int histogramLength = histogram.length;
        System.arraycopy(histogram, 0, features, 0, histogramLength);
        double[] geometry = {
            Math.log((double) box.width() / box.height()),
            (double) box.height() / gray.getHeight(),
            (double) box.top() / gray.getHeight(),
            Math.abs(box.left() + box.width() / 2.0 - gray.getWidth() / 2.0) / gray.getWidth()
        };
        System.arraycopy(geometry, 0, features, histogramLength, GEOMETRY);
        return features;
    }

    private static double[] canvas(BufferedImage gray, TextBands.Box box) {
        int margin = (int) Math.round(box.height() * MARGIN);
        int left = Math.max(0, box.left() - margin);
        int top = Math.max(0, box.top() - margin);
        int right = Math.min(gray.getWidth(), box.left() + box.width() + margin);
        int bottom = Math.min(gray.getHeight(), box.top() + box.height() + margin);
        int cropWidth = right - left;
        int cropHeight = bottom - top;
        byte[] pixels = GrayUtils.pixels(gray);
        int stride = gray.getWidth();
        double scale = Math.min((double) HEIGHT / cropHeight, (double) WIDTH / cropWidth);
        int targetWidth = Math.max(1, (int) Math.round(cropWidth * scale));
        int targetHeight = Math.max(1, (int) Math.round(cropHeight * scale));
        double[] canvas = new double[HEIGHT * WIDTH];
        Arrays.fill(canvas, border(pixels, stride, left, top, right, bottom));
        int offsetX = (WIDTH - targetWidth) / 2;
        int offsetY = (HEIGHT - targetHeight) / 2;
        for (int ty = 0; ty < targetHeight; ty++) {
            int y0 = top + (int) (ty / scale);
            int y1 = Math.max(y0 + 1, Math.min(bottom, top + (int) ((ty + 1) / scale)));
            for (int tx = 0; tx < targetWidth; tx++) {
                int x0 = left + (int) (tx / scale);
                int x1 = Math.max(x0 + 1, Math.min(right, left + (int) ((tx + 1) / scale)));
                canvas[(offsetY + ty) * WIDTH + offsetX + tx] = mean(pixels, stride, x0, y0, x1, y1);
            }
        }
        return canvas;
    }

    private static double border(byte[] pixels, int stride, int left, int top, int right, int bottom) {
        double sum = 0;
        int count = 0;
        for (int x = left; x < right; x++) {
            sum += (pixels[top * stride + x] & GrayUtils.MAX_LEVEL)
                    + (pixels[(bottom - 1) * stride + x] & GrayUtils.MAX_LEVEL);
            count += 2;
        }
        return sum / count;
    }

    private static double mean(byte[] pixels, int stride, int x0, int y0, int x1, int y1) {
        double sum = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                sum += pixels[y * stride + x] & GrayUtils.MAX_LEVEL;
            }
        }
        return sum / ((x1 - x0) * (y1 - y0));
    }

    private static double[] hog(double... canvas) {
        double[] features = new double[LENGTH - GEOMETRY];
        int cellsY = HEIGHT / CELL;
        int cellsX = WIDTH / CELL;
        double[] cells = new double[cellsY * cellsX * BINS];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                double gx = canvas[y * WIDTH + Math.min(x + 1, WIDTH - 1)] - canvas[y * WIDTH + Math.max(x - 1, 0)];
                double gy = canvas[Math.min(y + 1, HEIGHT - 1) * WIDTH + x] - canvas[Math.max(y - 1, 0) * WIDTH + x];
                double magnitude = Math.hypot(gx, gy);
                double angle = Math.atan2(gy, gx);
                angle = angle < 0 ? angle + HALF_TURN : angle;
                double position = angle / HALF_TURN * BINS - HALF_BIN;
                int low = (int) Math.floor(position);
                double weight = position - low;
                int cell = (y / CELL * cellsX + x / CELL) * BINS;
                cells[cell + Math.floorMod(low, BINS)] += magnitude * (1 - weight);
                cells[cell + Math.floorMod(low + 1, BINS)] += magnitude * weight;
            }
        }
        int next = 0;
        int blockLength = BLOCK * BLOCK * BINS;
        for (int by = 0; by <= cellsY - BLOCK; by++) {
            for (int bx = 0; bx <= cellsX - BLOCK; bx++) {
                block(cells, cellsX, by, bx, features, next);
                normalise(features, next, blockLength);
                next += blockLength;
            }
        }
        return features;
    }

    private static void block(double[] cells, int cellsX, int by, int bx, double[] features, int start) {
        int next = start;
        for (int cy = by; cy < by + BLOCK; cy++) {
            System.arraycopy(cells, (cy * cellsX + bx) * BINS, features, next, BLOCK * BINS);
            next += BLOCK * BINS;
        }
    }

    private static void normalise(double[] values, int start, int length) {
        scale(values, start, length);
        for (int i = start; i < start + length; i++) {
            values[i] = Math.min(values[i], CLIP);
        }
        scale(values, start, length);
    }

    private static void scale(double[] values, int start, int length) {
        double sum = EPSILON * EPSILON;
        for (int i = start; i < start + length; i++) {
            sum += values[i] * values[i];
        }
        double norm = Math.sqrt(sum);
        for (int i = start; i < start + length; i++) {
            values[i] /= norm;
        }
    }
}
