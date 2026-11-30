package ua.edu.chnu.awards.document.service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The kind line of a certificate («Почесна грамота», «Подяка», «Diploma» and the like), found by similarity after
 * Latin letters that look like Cyrillic ones are folded for the Ukrainian kinds (AC-3.1, AC-3.5).
 */
public final class CertificateKindUtils {

    private static final List<String> KINDS = List.of("почесна грамота", "грамота", "подяка", "диплом", "сертифікат",
        "свідоцтво", "certificate", "diploma", "letter of appreciation");
    private static final String LATIN_LOOK_ALIKES = "abcehikmoptxy";
    private static final String CYRILLIC_LETTERS = "авсенікмортху";
    private static final int ASCII_LIMIT = 128;

    private CertificateKindUtils() {
    }

    /**
     * The kind a line starts with.
     *
     * @param line a recognised line
     * @return the line in sentence case with the kind spelt correctly, empty when it names no kind
     */
    public static Optional<String> kind(String line) {
        String normalised = SimilarityUtils.normalise(line);
        String folded = foldLookAlikes(normalised);
        for (String kind : KINDS) {
            String text = kind.chars().allMatch(c -> c < ASCII_LIMIT) ? normalised : folded;
            if (text.length() >= kind.length()
                && (text.length() == kind.length() || !Character.isLetter(text.charAt(kind.length())))
                && SimilarityUtils.similarity(text.substring(0, kind.length()), kind)
                    >= IssuerMatcher.MATCH_SIMILARITY) {
                return Optional.of(sentenceCase(kind + text.substring(kind.length())));
            }
        }
        return Optional.empty();
    }

    /**
     * A text with its first letter in upper case and the rest in lower case.
     *
     * @param text the text
     * @return the text in sentence case
     */
    public static String sentenceCase(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.isEmpty() ? lower : lower.substring(0, 1).toUpperCase(Locale.ROOT) + lower.substring(1);
    }

    private static String foldLookAlikes(String text) {
        StringBuilder folded = new StringBuilder(text.length());
        text.chars().forEach(c -> {
            int index = LATIN_LOOK_ALIKES.indexOf(c);
            folded.append(index < 0 ? (char) c : CYRILLIC_LETTERS.charAt(index));
        });
        return folded.toString();
    }
}
