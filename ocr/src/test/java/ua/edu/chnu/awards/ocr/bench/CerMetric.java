package ua.edu.chnu.awards.ocr.bench;

import java.text.Normalizer;
import java.util.List;

/**
 * Character error rate: the edit distance between the recognised text and the truth, divided by the length of
 * the truth, after both are normalised (NFC, one space for any run of whitespace, typographic quotes and dashes
 * folded).
 */
public final class CerMetric {

    private static final int MEDIAN_PERCENT = 50;

    private CerMetric() {
    }

    /**
     * Computes the character error rate.
     *
     * @param truth the text as drawn
     * @param recognised the text the engine returned
     * @return 0 for a perfect read; can exceed 1 when the engine adds much noise
     */
    public static double cer(String truth, String recognised) {
        int[] reference = normalise(truth).codePoints().toArray();
        int[] hypothesis = normalise(recognised).codePoints().toArray();
        if (reference.length == 0) {
            return hypothesis.length == 0 ? 0 : 1;
        }
        return (double) distance(reference, hypothesis) / reference.length;
    }

    /**
     * Normalises a text for the comparison.
     *
     * @param text the text
     * @return the normalised text
     */
    public static String normalise(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC)
                .replaceAll("[‘’ʼ`]", "'")
                .replaceAll("[“”«»„]", "\"")
                .replaceAll("[–—‒]", "-")
                .replaceAll("\\s+", " ")
                .strip();
    }

    /**
     * Returns the median of a list.
     *
     * @param values the values
     * @return the median, 0 for an empty list
     */
    public static double median(List<Double> values) {
        return percentile(values, MEDIAN_PERCENT);
    }

    /**
     * Returns a percentile by the nearest-rank method.
     *
     * @param values the values
     * @param percent 0 to 100
     * @return the percentile, 0 for an empty list
     */
    public static double percentile(List<Double> values, int percent) {
        if (values.isEmpty()) {
            return 0;
        }
        List<Double> sorted = values.stream().sorted().toList();
        int rank = (int) Math.ceil(percent / 100.0 * sorted.size());
        return sorted.get(Math.max(0, rank - 1));
    }

    private static int distance(int[] a, int[] b) {
        int[] previous = new int[b.length + 1];
        int[] current = new int[b.length + 1];
        for (int j = 0; j <= b.length; j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length; i++) {
            current[0] = i;
            for (int j = 1; j <= b.length; j++) {
                int substitution = previous[j - 1] + (a[i - 1] == b[j - 1] ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(previous[j] + 1, current[j - 1] + 1));
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length];
    }
}
