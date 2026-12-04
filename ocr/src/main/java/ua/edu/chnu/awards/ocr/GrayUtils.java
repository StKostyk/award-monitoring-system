package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

/**
 * Pixel access, Otsu threshold and downscaling of {@code TYPE_BYTE_GRAY} pages.
 */
public final class GrayUtils {

    /** The gray levels. */
    public static final int LEVELS = 256;

    /** The largest gray level. */
    public static final int MAX_LEVEL = LEVELS - 1;

    private GrayUtils() {
    }

    /**
     * Returns the backing pixels of a gray image.
     *
     * @param gray a {@code TYPE_BYTE_GRAY} image
     * @return the pixels, row by row
     */
    public static byte[] pixels(BufferedImage gray) {
        return ((DataBufferByte) gray.getRaster().getDataBuffer()).getData();
    }

    /**
     * Finds the Otsu threshold of a sample: levels below it are dark.
     *
     * @param sample the gray levels
     * @return the threshold, 0 for a sample of one level
     */
    public static int otsu(byte[] sample) {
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

    /**
     * Downscales by an integer factor, keeping the darkest pixel of each block so thin strokes survive.
     *
     * @param pixels the source pixels
     * @param sourceWidth the source width
     * @param factor the factor
     * @param width the target width
     * @param height the target height
     * @return the target pixels
     */
    public static byte[] downscaleDarkest(byte[] pixels, int sourceWidth, int factor, int width, int height) {
        byte[] sample = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                sample[y * width + x] = (byte) darkest(pixels, sourceWidth, factor, y * factor * sourceWidth
                        + x * factor);
            }
        }
        return sample;
    }

    /**
     * Downscales by an integer factor, averaging each block.
     *
     * @param pixels the source pixels
     * @param sourceWidth the source width
     * @param factor the factor
     * @param width the target width
     * @param height the target height
     * @return the target pixels
     */
    public static byte[] downscaleMean(byte[] pixels, int sourceWidth, int factor, int width, int height) {
        byte[] sample = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                sample[y * width + x] = (byte) mean(pixels, sourceWidth, factor, y * factor * sourceWidth
                        + x * factor);
            }
        }
        return sample;
    }

    private static int mean(byte[] pixels, int sourceWidth, int factor, int corner) {
        int sum = 0;
        for (int by = 0; by < factor; by++) {
            int row = corner + by * sourceWidth;
            for (int bx = 0; bx < factor; bx++) {
                sum += pixels[row + bx] & MAX_LEVEL;
            }
        }
        return sum / (factor * factor);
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
}
