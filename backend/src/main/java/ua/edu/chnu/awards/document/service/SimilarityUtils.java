package ua.edu.chnu.awards.document.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Text comparison for recognised certificates: NFC, lower case, one kind of apostrophe and quote, single spaces, and
 * a similarity of 1 minus the edit distance over the longer length.
 */
public final class SimilarityUtils {

    private static final Pattern APOSTROPHES = Pattern.compile("[‘’ʼ`']");
    private static final Pattern QUOTES = Pattern.compile("[«»“”„\"]");
    private static final Pattern DASHES = Pattern.compile("[‒–—]");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private SimilarityUtils() {
    }

    /**
     * Normalises a text for comparison.
     *
     * @param text the text, may be null
     * @return the normalised text, empty for null
     */
    public static String normalise(String text) {
        if (text == null) {
            return "";
        }
        String nfc = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        String folded = DASHES.matcher(QUOTES.matcher(APOSTROPHES.matcher(nfc).replaceAll("'")).replaceAll(""))
            .replaceAll("-");
        return SPACES.matcher(folded).replaceAll(" ").strip();
    }

    /**
     * The text in NFC with runs of white space collapsed to one space and the ends stripped; case, quotes and dashes
     * stay as written.
     *
     * @param text the text, may be null
     * @return the collapsed text, empty for null
     */
    public static String collapse(String text) {
        return text == null ? ""
            : SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).replaceAll(" ").strip();
    }

    /**
     * Whether a submitted value equals a read one after {@link #normalise(String)}: the comparison of the document
     * check (3.3) and of the recorded outcome (3.2).
     *
     * @param read      the value read
     * @param submitted the value submitted
     * @return true when the submitted value is not empty and both are equal
     */
    public static boolean same(String read, String submitted) {
        String value = normalise(submitted);
        return !value.isEmpty() && value.equals(normalise(read));
    }

    /**
     * How alike two texts are after {@link #normalise(String)}.
     *
     * @param first  one text
     * @param second the other text
     * @return 1 for equal texts, 0 for nothing in common or an empty text
     */
    public static double similarity(String first, String second) {
        String a = normalise(first);
        String b = normalise(second);
        if (a.isEmpty() || b.isEmpty()) {
            return a.equals(b) && !a.isEmpty() ? 1 : 0;
        }
        return 1 - (double) distance(a, b) / Math.max(a.length(), b.length());
    }

    /**
     * {@link #similarity(String, String)} for a match test: 0 without computing the distance when the lengths alone
     * keep the similarity below the floor.
     *
     * @param first  one text
     * @param second the other text
     * @param floor  the similarity that counts as a match
     * @return the similarity, or 0 when it cannot reach the floor
     */
    public static double similarity(String first, String second, double floor) {
        int a = normalise(first).length();
        int b = normalise(second).length();
        if (a == 0 || b == 0 || (double) Math.min(a, b) / Math.max(a, b) < floor) {
            return 0;
        }
        return similarity(first, second);
    }

    /**
     * The edit distance (insertions, deletions, substitutions) between two strings.
     *
     * @param first  one string
     * @param second the other string
     * @return the distance
     */
    public static int distance(String first, String second) {
        int[] previous = new int[second.length() + 1];
        int[] current = new int[second.length() + 1];
        for (int j = 0; j <= second.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= first.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= second.length(); j++) {
                int substitution = previous[j - 1] + (first.charAt(i - 1) == second.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(previous[j] + 1, current[j - 1] + 1));
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[second.length()];
    }
}
