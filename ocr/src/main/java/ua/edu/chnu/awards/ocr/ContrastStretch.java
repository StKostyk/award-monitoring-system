package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

/**
 * Stretches the gray range of a page between its 1st and 99th percentile to the full range, so a faded scan or a
 * photo in poor light reaches Tesseract with dark text on a light ground.
 */
public final class ContrastStretch {

    private static final int LEVELS = 256;
    private static final int MAX_LEVEL = LEVELS - 1;
    private static final double LOW_PERCENTILE = 0.01;
    private static final double HIGH_PERCENTILE = 0.99;
    private static final int MIN_RANGE = 24;
    private static final int FULL_RANGE_MARGIN = 8;

    /**
     * Stretches a gray page in place.
     *
     * @param gray a {@code TYPE_BYTE_GRAY} page
     * @return whether the page changed; a page using (nearly) the full range, or a nearly uniform one, is left
     *         as it is
     */
    public boolean apply(BufferedImage gray) {
        byte[] pixels = pixels(gray);
        long[] histogram = histogram(pixels);
        int low = percentile(histogram, pixels.length, LOW_PERCENTILE);
        int high = percentile(histogram, pixels.length, HIGH_PERCENTILE);
        if (low <= FULL_RANGE_MARGIN && high >= MAX_LEVEL - FULL_RANGE_MARGIN || high - low < MIN_RANGE) {
            return false;
        }
        byte[] map = new byte[LEVELS];
        for (int level = 0; level < LEVELS; level++) {
            int stretched = (int) Math.round((level - low) * (double) MAX_LEVEL / (high - low));
            map[level] = (byte) Math.clamp(stretched, 0, MAX_LEVEL);
        }
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = map[pixels[i] & MAX_LEVEL];
        }
        return true;
    }

    /**
     * Measures the gray range of a page between its 1st and 99th percentile.
     *
     * @param gray a {@code TYPE_BYTE_GRAY} page
     * @return the range as a share of the full range, 0 to 1
     */
    public double grayRange(BufferedImage gray) {
        byte[] pixels = pixels(gray);
        long[] histogram = histogram(pixels);
        int low = percentile(histogram, pixels.length, LOW_PERCENTILE);
        int high = percentile(histogram, pixels.length, HIGH_PERCENTILE);
        return Math.max(0, high - low) / (double) MAX_LEVEL;
    }

    private static byte[] pixels(BufferedImage gray) {
        return ((DataBufferByte) gray.getRaster().getDataBuffer()).getData();
    }

    private static long[] histogram(byte[] pixels) {
        long[] histogram = new long[LEVELS];
        for (byte pixel : pixels) {
            histogram[pixel & MAX_LEVEL]++;
        }
        return histogram;
    }

    private static int percentile(long[] histogram, long total, double share) {
        long target = (long) Math.ceil(total * share);
        long seen = 0;
        for (int level = 0; level < histogram.length; level++) {
            seen += histogram[level];
            if (seen >= target && seen > 0) {
                return level;
            }
        }
        return MAX_LEVEL;
    }
}
